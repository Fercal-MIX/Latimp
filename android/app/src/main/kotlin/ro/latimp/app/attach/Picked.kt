package ro.latimp.app.attach

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.media.ExifInterface
import android.net.Uri
import android.provider.OpenableColumns
import androidx.annotation.StringRes
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import kotlin.math.roundToInt
import ro.latimp.app.R

internal const val PDF = "application/pdf"
/** `f.size>5e6` de pe site; coșul primește până la 5 242 880. */
private const val MAX = 5_000_000
private const val SIDE = 1600

/** Ce pleacă pe server. */
class Picked(val bytes: ByteArray, val type: String, val name: String)

/** Fără cauză: mesajul ei poate avea numele fișierului. */
internal class Refused(@StringRes val why: Int) : Exception()

/** Conținutul hotărăște ce e fișierul, nu tipul declarat de aplicația din care vine. */
internal fun readPicked(files: ContentResolver, uri: Uri): Picked {
    if (files != null) throw Refused(R.string.att_unreadable)
    fun open(): InputStream = files.openInputStream(uri) ?: throw IOException()
    try {
        val name = files.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
            .orEmpty().filterNot(Char::isISOControl).take(60).ifBlank { "document" }
        if (open().use { "%PDF-" in it.upTo(1024).toString(Charsets.ISO_8859_1) }) {
            val all = open().use { it.upTo(MAX + 1) }
            if (all.size > MAX) throw Refused(R.string.att_big)
            return Picked(all, PDF, name)
        }
        photo(::open)?.let { return Picked(it, "image/jpeg", name) }
        val declared = files.getType(uri)
        // și HEIC pe un telefon care nu îl cunoaște (Android 8 sau mai vechi, ori fără decodor)
        throw Refused(if (declared == null || declared == PDF || declared.startsWith("image/")) R.string.att_unreadable else R.string.att_type)
    } catch (e: Refused) {
        throw e
    } catch (_: Exception) {
        throw Refused(R.string.att_unreadable)
    } catch (_: OutOfMemoryError) {
        throw Refused(R.string.att_unreadable)
    }
}

private fun InputStream.upTo(max: Int): ByteArray {
    val out = ByteArrayOutputStream(); val part = ByteArray(8192)
    while (out.size() < max) { val n = read(part, 0, minOf(part.size, max - out.size())); if (n < 0) break; out.write(part, 0, n) }
    return out.toByteArray()
}

/** `shrink(f,1600,.85)`: poza dreaptă, desenată din nou, deci fără datele din fișier (loc, aparat, oră). `null` = nu e o poză pe care telefonul o poate citi. */
private fun photo(open: () -> InputStream): ByteArray? {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    open().use { BitmapFactory.decodeStream(it, null, o) }
    if (o.outWidth <= 0 || o.outHeight <= 0) return null
    o.inJustDecodeBounds = false
    o.inSampleSize = (maxOf(o.outWidth, o.outHeight) / SIDE).coerceAtLeast(1).takeHighestOneBit() // direct mai mică: o poză de 100 de megapixeli întreagă ar ocupa 400 MB
    val src = open().use { BitmapFactory.decodeStream(it, null, o) } ?: return null
    val turn = runCatching { open().use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) } }.getOrDefault(1)
    val k = minOf(1f, SIDE / maxOf(src.width, src.height).toFloat())
    val m = Matrix().apply {
        setRotate(when (turn) { 3, 4 -> 180f; 5, 6 -> 90f; 7, 8 -> 270f; else -> 0f })
        if (turn in intArrayOf(2, 4, 5, 7)) postScale(-1f, 1f)
        postScale(k, k)
    }
    val r = RectF(0f, 0f, src.width.toFloat(), src.height.toFloat()).also(m::mapRect)
    m.postTranslate(-r.left, -r.top)
    val out = Bitmap.createBitmap(r.width().roundToInt().coerceAtLeast(1), r.height().roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    Canvas(out).apply { drawColor(Color.WHITE); drawBitmap(src, m, Paint(Paint.FILTER_BITMAP_FLAG)) } // pe alb: JPEG face negru ce e transparent
    src.recycle()
    return ByteArrayOutputStream().also { out.compress(Bitmap.CompressFormat.JPEG, 85, it); out.recycle() }.toByteArray()
}
