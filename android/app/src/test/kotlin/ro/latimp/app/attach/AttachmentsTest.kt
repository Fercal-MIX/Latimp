package ro.latimp.app.attach

import android.content.ContentProvider
import android.content.ContentValues
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.zip.CRC32
import java.util.zip.DeflaterOutputStream
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLog
import ro.latimp.app.AppCore
import ro.latimp.app.R
import ro.latimp.app.account.Msg
import ro.latimp.app.agenda.item
import ro.latimp.app.cloud.Req
import ro.latimp.app.remind.FcmHarness

internal const val A1 = "0123456789abcdef0123456789abcdef"
internal const val A2 = "fedcba9876543210fedcba9876543210"
internal const val SECRET = "Polita-SECRETA.pdf"

internal class PhoneFile(val name: String, val type: String?)

/** Aplicația de fișiere a telefonului: numele și tipul declarat. */
internal class PhoneFiles : ContentProvider() {
    override fun onCreate() = true
    override fun query(uri: Uri, projection: Array<String>?, selection: String?, selectionArgs: Array<String>?, sortOrder: String?) =
        MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME)).apply { all[uri.lastPathSegment!!]?.let { addRow(arrayOf<Any>(it.name)) } }
    override fun getType(uri: Uri): String? = all[uri.lastPathSegment!!]?.type
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?) = 0

    companion object { val all = ConcurrentHashMap<String, PhoneFile>() }
}

/** [FcmHarness] cu coșul `attachments`, ținut ca pe serverul adevărat: fiecare cont doar în dosarul lui, iar refuzurile vin cu 400. */
internal abstract class AttachHarness : FcmHarness() {
    protected val bucket: MutableMap<String, ByteArray> = ConcurrentHashMap() // „cont/id” → conținutul
    @Volatile protected var who = "u1" // al cui e tokenul
    /** Răspunsul în locul coșului; `null` = răspunde el. */
    @Volatile protected var storage: (Req) -> Pair<Int, String>? = { null }
    @Volatile protected var cloudDown = false
    @Volatile protected var config = ""

    @Before fun files() {
        fcm = "false"; PhoneFiles.all.clear(); Robolectric.buildContentProvider(PhoneFiles::class.java).create("test.files")
        refuse = { r ->
            when {
                "/storage/v1/" in r.path -> storage(r) ?: keep(r)
                "user_state" in r.path && cloudDown -> 503 to ""
                "app_config" in r.path -> 200 to """[{"key":"app","value":{"flags":{"fcm":false}$config}}]"""
                r.path.startsWith("/auth/v1/otp") -> 200 to "{}"
                r.path.startsWith("/auth/v1/verify") -> 200 to """{"access_token":"acc","refresh_token":"r2","expires_in":36000,"user":{"id":"u1","email":"a@b.ro"}}"""
                r.path.startsWith("/functions/v1/delete-account") -> { bucket.keys.removeIf { it.startsWith("$who/") }; 200 to "{}" }
                else -> null
            }
        }
    }

    protected fun isUpload(r: Req) = r.path.startsWith("/storage/v1/object/attachments/")
    protected fun keep(r: Req): Pair<Int, String> {
        val name = r.path.substringAfter("attachments/"); val own = name.startsWith("$who/"); val missing = 400 to """{"statusCode":"404","error":"not_found","code":"NoSuchKey","message":"Object not found"}"""
        return when {
            r.method == "DELETE" -> { json(r.body)["prefixes"]!!.jsonArray.map { it.jsonPrimitive.content }.filter { it.startsWith("$who/") }.forEach(bucket::remove); 200 to "[]" }
            "/sign/" in r.path -> if (own && name in bucket) 200 to """{"signedURL":"/object/sign/attachments/$name?token=t"}""" else missing
            own && name !in bucket -> { bucket[name] = r.bytes; 200 to """{"Id":"x","Key":"attachments/$name"}""" }
            else -> 400 to """{"statusCode":"403","error":"Unauthorized","code":"AccessDenied","message":"new row violates row-level security policy"}"""
        }
    }
    protected fun erased() = calls("/storage/").filter { it.method == "DELETE" }

    protected fun file(name: String, type: String?, bytes: ByteArray): Uri {
        val key = "f${PhoneFiles.all.size}"; PhoneFiles.all[key] = PhoneFile(name, type)
        return Uri.parse("content://test.files/$key").also { shadowOf(ctx.contentResolver).registerInputStreamSupplier(it) { bytes.inputStream() } }
    }
    protected fun pdf(size: Int = 3000) = "%PDF-1.7\n".toByteArray() + ByteArray(size - 9) { (it % 256).toByte() }
    protected fun att(vararg ids: String) = ""","att":[${ids.joinToString { """{"id":"$it","n":"$SECRET","t":"pdf"}""" }}]"""
    protected fun owed(uid: String = "u1"): Set<String> = ctx.getSharedPreferences("attach", 0).getStringSet("owed.$uid", null).orEmpty()
}

/** Documentele atașate, fără ecran: încărcarea, ce ajunge pe server și ștergerea de acolo. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
internal class AttachmentsTest : AttachHarness() {
    private fun again(): AppCore = process().also { c -> var done = false; c.scope.launch { c.ready(); done = true }; until("pornit") { done } }
    private fun start(vararg items: JsonObject): AppCore { imported(state(*items)); return again() }
    private fun rca(vararg ids: String) = item("aaa1111", "2099-03-20", if (ids.isEmpty()) "" else att(*ids))
    private val files get() = checkNotNull(core.attach)
    private lateinit var core: AppCore
    private fun send(uri: Uri): Msg { files.add("aaa1111", uri); until("terminat") { files.sending == null }; return files.line!!.second }
    private fun docs(c: AppCore = core) = c.app.state.value.item("aaa1111")?.docs().orEmpty()
    private fun clearAgenda() = core.edit { JsonObject(it + ("items" to JsonArray(emptyList()))) }
    /** Fișierul ajunge în coș, dar răspunsul așteaptă; întoarce ce îl lasă să vină. */
    private fun held(): CountDownLatch {
        val gate = CountDownLatch(1); storage = { r -> if (isUpload(r)) keep(r).also { gate.await(20, TimeUnit.SECONDS) } else null }
        files.add("aaa1111", file(SECRET, PDF, pdf())); until("pe drum") { bucket.size == 1 }
        return gate
    }
    private fun cleaned() = until("șters de pe server") { bucket.isEmpty() && owed().isEmpty() }

    @Test fun uploadAddsToItemAndCloud() {
        core = start(rca()); val bytes = pdf()
        assertEquals(R.string.att_done, send(file(SECRET, PDF, bytes)).id)
        val d = docs().single(); assertEquals(SECRET, d.name); assertEquals("pdf", core.app.state.value.item("aaa1111")!!["att"]!!.jsonArray.single().let { (it as JsonObject).text("t") })
        assertTrue(bytes.contentEquals(bucket["u1/${d.id}"])); assertEquals(PDF, calls("/storage/").single().header("Content-Type"))
        until("în cont") { d.id in cloud.toString() }; until("fără notiță") { owed().isEmpty() }; assertTrue(erased().isEmpty())
        assertEquals(R.string.att_done, send(file("x".repeat(80) + ".pdf", PDF, bytes)).id); assertEquals(2, docs().map { it.id }.toSet().size); assertEquals(60, docs()[1].name.length)
        assertFalse(ShadowLog.getLogs().any { SECRET in "${it.msg}${it.throwable}" })
    }

    // ---- ce se trimite ----

    private fun jpeg(w: Int, h: Int, draw: (Canvas) -> Unit) = ByteArrayOutputStream().also { o -> Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { draw(Canvas(it)) }.compress(Bitmap.CompressFormat.JPEG, 95, o) }.toByteArray()
    /** [jpg] cu un bloc EXIF: o descriere secretă, locul (emisfera) și [turn], cum a fost ținut telefonul. */
    private fun taken(jpg: ByteArray, turn: Int): ByteArray {
        val tiff = ByteBuffer.allocate(8 + 2 + 3 * 12 + 4 + 2 + 12 + 4 + 12).order(ByteOrder.LITTLE_ENDIAN)
        fun entry(tag: Int, type: Int, n: Int, v: Int) { tiff.putShort(tag.toShort()).putShort(type.toShort()).putInt(n).putInt(v) }
        tiff.put("II".toByteArray()).putShort(42).putInt(8).putShort(3); entry(0x010E, 2, 12, 68); entry(0x0112, 3, 1, turn); entry(0x8825, 4, 1, 50); tiff.putInt(0)
        tiff.putShort(1); entry(1, 2, 2, 'N'.code); tiff.putInt(0); tiff.put("SECRET-LOC!\u0000".toByteArray())
        val app1 = "Exif\u0000\u0000".toByteArray() + tiff.array()
        return jpg.copyOfRange(0, 2) + ByteBuffer.allocate(4).putShort(0xFFE1.toShort()).putShort((app1.size + 2).toShort()).array() + app1 + jpg.copyOfRange(2, jpg.size)
    }
    private fun read(name: String, type: String?, b: ByteArray) = readPicked(ctx.contentResolver, file(name, type, b))
    private fun picture(b: ByteArray) = BitmapFactory.decodeByteArray(b, 0, b.size)
    private fun near(c: Int) = when { Color.red(c) > 200 && Color.green(c) > 200 && Color.blue(c) > 200 -> 'A'; Color.red(c) > 200 -> 'R'; Color.green(c) > 200 -> 'V'; Color.blue(c) > 200 -> 'B'; else -> '?' }
    private fun Canvas.rect(c: Int, l: Int, t: Int, r: Int, b: Int) = drawRect(l.toFloat(), t.toFloat(), r.toFloat(), b.toFloat(), Paint().apply { color = c })

    @Test fun photoIsShrunkUprightWithoutLocation() {
        core = start(rca()); val shot = taken(jpeg(4000, 2000) { it.drawColor(Color.BLUE); it.rect(Color.RED, 0, 0, 2000, 2000) }, 6)
        assertTrue("SECRET-LOC" in shot.toString(Charsets.ISO_8859_1))
        assertEquals(R.string.att_done, send(file("IMG.jpg", "image/jpeg", shot)).id)
        val sent = bucket.values.single(); val p = picture(sent); assertEquals("image/jpeg", calls("/storage/").single().header("Content-Type"))
        assertEquals(800 to 1600, p.width to p.height); assertEquals("RB", "${near(p.getPixel(400, 200))}${near(p.getPixel(400, 1400))}")
        sent.toString(Charsets.ISO_8859_1).let { assertFalse("SECRET" in it || "Exif" in it) }
        assertEquals("img", (core.app.state.value.item("aaa1111")!!["att"]!!.jsonArray.single() as JsonObject).text("t"))
    }

    // Toate cele opt feluri în care un aparat poate nota cum era ținut; cadranele citite de la stânga la dreapta, de sus în jos.
    @Test fun everyOrientationIsApplied() {
        val jpg = jpeg(200, 120) { it.rect(Color.RED, 0, 0, 100, 60); it.rect(Color.GREEN, 100, 0, 200, 60); it.rect(Color.BLUE, 0, 60, 100, 120); it.rect(Color.WHITE, 100, 60, 200, 120) }
        for ((turn, want) in listOf("RVBA", "VRAB", "ABVR", "BARV", "RBVA", "BRAV", "AVBR", "VARB").withIndex()) {
            val p = picture(read("a.jpg", "image/jpeg", taken(jpg, turn + 1)).bytes); val w = p.width; val h = p.height
            assertEquals("${turn + 1}", if (turn < 4) 200 to 120 else 120 to 200, w to h)
            assertEquals("${turn + 1}", want, listOf(w / 4 to h / 4, w * 3 / 4 to h / 4, w / 4 to h * 3 / 4, w * 3 / 4 to h * 3 / 4).map { (x, y) -> near(p.getPixel(x, y)) }.joinToString(""))
        }
    }

    @Test fun transparentPictureStaysReadable() {
        val png = ByteArrayOutputStream().also { Bitmap.createBitmap(50, 40, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        val r = read("scan.png", "image/png", png); assertEquals("image/jpeg", r.type); assertEquals('A', near(picture(r.bytes).getPixel(20, 20)))
    }

    /** O poză albă/neagră de [side] × [side] pixeli, de câțiva kiloocteți. */
    private fun png(side: Int): ByteArray {
        val out = ByteArrayOutputStream(); val d = DataOutputStream(out)
        fun chunk(type: String, data: ByteArray) { d.writeInt(data.size); d.write(type.toByteArray()); d.write(data); d.writeInt(CRC32().apply { update(type.toByteArray()); update(data) }.value.toInt()) }
        d.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        chunk("IHDR", ByteBuffer.allocate(13).putInt(side).putInt(side).put(1).array())
        chunk("IDAT", ByteArrayOutputStream().also { o -> DeflaterOutputStream(o).use { z -> val row = ByteArray(side / 8 + 1); repeat(side) { z.write(row) } } }.toByteArray())
        chunk("IEND", ByteArray(0))
        return out.toByteArray()
    }
    @Test fun hundredMegapixelsFit() { val p = picture(read("mare.png", "image/png", png(10_000)).bytes); assertEquals(1600 to 1600, p.width to p.height) }

    @Test fun rejectsTypeAndSize() {
        core = start(rca()); val heic = byteArrayOf(0, 0, 0, 24) + "ftypheic".toByteArray() + ByteArray(60)
        for ((what, uri, want) in listOf(
            Triple("text", file("a.txt", "text/plain", "ceva".toByteArray()), R.string.att_type),
            Triple("text zis PDF", file("a.pdf", PDF, "ceva".toByteArray()), R.string.att_unreadable),
            Triple("text zis poză", file("a.jpg", "image/jpeg", "ceva".toByteArray()), R.string.att_unreadable),
            Triple("gol", file("a.pdf", PDF, ByteArray(0)), R.string.att_unreadable),
            Triple("HEIC necunoscut", file("a.heic", "image/heic", heic), R.string.att_unreadable),
            Triple("peste 5 MB", file("a.pdf", PDF, pdf(5_000_001)), R.string.att_big),
        )) assertEquals(what, want, send(uri).id)
        assertEquals("nu mai există", R.string.att_unreadable, send(Uri.parse("content://altundeva/$SECRET")).id)
        assertEquals(0, calls("/storage/").size); assertTrue(owed().isEmpty()); assertTrue(docs().isEmpty())
        assertEquals("fix 5 MB", R.string.att_done, send(file("a.pdf", PDF, pdf(5_000_000))).id); assertEquals(5_000_000, bucket.values.single().size)
        assertEquals("PDF zis poză", R.string.att_done, send(file("b.jpg", "image/jpeg", pdf())).id); assertEquals(PDF, calls("/storage/").last { isUpload(it) }.header("Content-Type"))
    }

    @Test fun limitFromPanel() {
        config = ""","plans":{"limits":{"attachments_max":1}}"""; core = start(rca()); core.scope.launch { core.config.refresh() }; until("limita") { files.limit.value == 1 }
        assertEquals(R.string.att_done, send(file("a.pdf", PDF, pdf())).id); assertEquals(R.string.att_max_one, send(file("b.pdf", PDF, pdf())).id); assertEquals(1, docs().size)
    }
    @Test fun threeWithoutPanel() {
        core = start(rca(A1, A2)); assertEquals(R.string.att_done, send(file("a.pdf", PDF, pdf())).id)
        send(file("b.pdf", PDF, pdf())).let { assertEquals(R.string.att_max, it.id); assertEquals(3, it.n) }; assertEquals(3, docs().size)
    }

    // ---- încărcarea întreruptă (Review Focus 1) ----

    @Test fun interruptedUploadLeavesNothing() {
        core = start(rca()); storage = { r -> if (isUpload(r)) { keep(r); 0 to "" } else null } // ajuns, dar răspunsul s-a pierdut
        assertEquals("Nu am putut încărca fișierul. Verifică internetul.", ctx.getString(send(file(SECRET, PDF, pdf())).id)); assertTrue(docs().isEmpty()); cleaned(); assertEquals(1, erased().size)
    }
    @Test fun refusedUploadDoesNotBlameTheInternet() {
        core = start(rca()); storage = { r -> if (isUpload(r)) 500 to "" else null }
        assertEquals("Nu am putut încărca fișierul.", ctx.getString(send(file(SECRET, PDF, pdf())).id)); assertTrue(docs().isEmpty())
    }
    @Test fun stoppedAppLeavesNothing() {
        core = start(rca()); val gate = held(); assertEquals(1, owed().size)
        storage = { null }; core = again(); gate.countDown(); cleaned(); assertTrue(docs().isEmpty())
    }
    @Test fun signOutDuringUploadLeavesNothing() {
        core = start(rca()); val gate = held(); var out = false
        core.scope.launch { core.ending { core.supa.signOut(localOnly = true) }; out = true }; gate.countDown(); until("deconectat") { out }
        assertTrue(bucket.isEmpty()); assertTrue(owed().isEmpty()); assertTrue(docs().isEmpty())
    }
    @Test fun refusedSessionLeavesTheDebt() {
        core = start(rca()); val gate = held(); core.scope.launch { core.supa.forget() }; until("fără sesiune") { core.supa.session.value == null }; gate.countDown(); until("terminat") { files.sending == null }
        assertTrue(docs().isEmpty()); assertEquals(1, owed().size); assertEquals(0, erased().size)
        signIn("u1"); core = again(); cleaned()
    }
    @Test fun itemDeletedDuringUploadRemovesFile() {
        core = start(rca()); val gate = held(); clearAgenda(); gate.countDown(); until("terminat") { files.sending == null }
        assertEquals(R.string.att_failed, files.line!!.second.id); cleaned()
    }
    @Test fun oneUploadAtATime() {
        core = start(rca()); val gate = held(); files.add("aaa1111", file("b.pdf", PDF, pdf())); gate.countDown(); until("terminat") { files.sending == null }; pump(200); assertEquals(1, docs().size); assertEquals(1, bucket.size)
    }

    // ---- ștergerea ----

    @Test fun removeDeletesFile() {
        bucket["u1/$A1"] = pdf(); bucket["u1/$A2"] = pdf(); core = start(rca(A1, A2))
        files.remove("aaa1111", A1); assertEquals(listOf(A2), docs().map { it.id }); assertEquals(setOf(A1), owed())
        later(10_100); until("șters") { bucket.keys == setOf("u1/$A2") && owed().isEmpty() }; assertEquals("""{"prefixes":["u1/$A1"]}""", erased().single().body)
    }

    // Orice scoate termenul din agendă, nu doar „Șterge”: mașina ștearsă, programarea bifată.
    @Test fun failedDeleteIsRetried() {
        bucket["u1/$A1"] = pdf(); core = start(rca(A1)); storage = { r -> if (r.method == "DELETE") 503 to "" else null }
        clearAgenda(); later(10_100); until("încercat") { erased().size == 1 }; pump(100); assertEquals(setOf(A1), owed())
        storage = { null }; later(60_100); cleaned()
    }
    @Test fun restoredItemKeepsFiles() {
        bucket["u1/$A1"] = pdf(); core = start(rca(A1)); val before = core.app.state.value["items"]!!
        clearAgenda(); later(4_000); core.edit { JsonObject(it + ("items" to before)) }; later(10_100); until("fără notiță") { owed().isEmpty() }; assertEquals(1, bucket.size); assertEquals(0, erased().size)
    }
    // Șters, „Anulează” la 2 s, șters iar la 7,5 s, „Anulează” la 12 s: cele 10 s se numără de la ultima ștergere.
    @Test fun secondUndoKeepsFilesToo() {
        bucket["u1/$A1"] = pdf(); core = start(rca(A1)); val before = core.app.state.value["items"]!!
        fun undo() = core.edit { JsonObject(it + ("items" to before)) }
        clearAgenda(); later(2_000); undo(); later(5_500); clearAgenda(); later(4_500); pump(300); assertEquals(0, erased().size); assertEquals(1, bucket.size)
        undo(); later(10_100); until("fără notiță") { owed().isEmpty() }; assertEquals(1, bucket.size); assertEquals(0, erased().size)
    }
    // O agendă care nu e la zi cu contul nu hotărăște ce se șterge.
    @Test fun nothingIsDeletedBeforeSync() {
        bucket["u1/$A1"] = pdf(); core = start(rca(A1)); cloudDown = true
        clearAgenda(); later(10_100); pump(300); assertEquals(0, erased().size); assertEquals(setOf(A1), owed())
        cloudDown = false; later(60_100); cleaned()
    }
    @Test fun signOutDeletesWhatIsLeft() {
        bucket["u1/$A1"] = pdf(); core = start(rca(A1)); storage = { r -> if (r.method == "DELETE") 503 to "" else null }
        clearAgenda(); later(10_100); until("încercat") { erased().size == 1 }; storage = { null }; var out = false
        core.scope.launch { core.ending { core.supa.signOut(localOnly = true) }; out = true }; until("deconectat") { out }; assertTrue(bucket.isEmpty()); assertTrue(owed().isEmpty())
    }
    // La ieșirea din cont „Anulează” nu mai are ce aduce înapoi, iar după golirea telefonului notița s-ar pierde.
    @Test fun signOutDoesNotWaitForUndo() {
        bucket["u1/$A1"] = pdf(); core = start(rca(A1)); clearAgenda(); var out = false
        core.scope.launch { core.ending { core.supa.signOut(localOnly = true) }; out = true }; until("deconectat") { out }; assertTrue(bucket.isEmpty()); assertTrue(owed().isEmpty())
    }
    // Fără rețea la deconectare, sau scos după ea: fișierul se șterge când contul lui se conectează din nou, nu sub alt cont.
    @Test fun debtWaitsForItsAccount() {
        bucket["u1/$A1"] = pdf(); core = start(rca(A1)); until("cunoscut") { core.sync!!.signedIn }; pump(100); core.scope.launch { core.supa.forget() }; until("fără sesiune") { core.supa.session.value == null }
        clearAgenda(); later(10_100); pump(100); assertEquals(setOf(A1), owed()); assertEquals(0, erased().size)
        cloud = core.app.state.value; who = "u2"; signIn("u2"); core = again(); files.kick(); pump(300); assertEquals(setOf(A1), owed()); assertEquals(0, erased().size)
        who = "u1"; signIn("u1"); core = again(); cleaned()
    }
    // Șters pe alt telefon: fișierele le șterge telefonul acela, care știe și de „Anulează”.
    @Test fun itemDeletedElsewhereIsNotOurs() {
        bucket["u1/$A1"] = pdf(); core = start(rca(A1)); synchronized(this) { rev++; cloud = JsonObject(cloud + ("items" to JsonArray(emptyList()))) }
        core.sync!!.kick(); until("dispărut") { docs().isEmpty() }; later(10_100); pump(200); assertEquals(0, erased().size); assertTrue(owed().isEmpty())
    }
}
