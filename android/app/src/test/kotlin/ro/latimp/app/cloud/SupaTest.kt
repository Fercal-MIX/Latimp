package ro.latimp.app.cloud

import java.io.File
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Collections
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private class Req(val method: String, val path: String, val headers: Map<String, String>, val body: String) {
    fun header(n: String) = headers[n.lowercase()]
}

/** HttpURLConnection din JDK nu cunoaște PATCH (cel din Android da): testele îl pun în lista statică, în locul lui TRACE. */
internal fun allowPatch() {
    @Suppress("UNCHECKED_CAST")
    val methods = HttpURLConnection::class.java.getDeclaredField("methods").apply { isAccessible = true }.get(null) as Array<String>
    val i = methods.indexOf("TRACE")
    if (i >= 0) methods[i] = "PATCH"
}

class SupaTest {
    @get:Rule val folder = TemporaryFolder()
    private val requests = Collections.synchronizedList(mutableListOf<Req>())
    private var reply: (Req) -> Pair<Int, String> = { 200 to "{}" }
    // Server HTTP minimal pe ServerSocket: com.sun.net.httpserver nu e vizibil la compilarea testelor Android.
    private var raw: String? = null
    private val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1")).also { s ->
        thread(isDaemon = true) { while (!s.isClosed) { val x = runCatching { s.accept() }.getOrNull() ?: break; thread(isDaemon = true) { x.use(::serve) } } }
    }

    private fun serve(x: Socket) {
        val input = x.getInputStream().buffered()
        fun line() = buildString { while (true) { val b = input.read(); if (b < 0 || b == '\n'.code) break; if (b != '\r'.code) append(b.toChar()) } }
        val (method, path) = line().split(" ").also { if (it.size < 2) return }
        val headers = generateSequence { line().ifEmpty { null } }.associate { it.substringBefore(':').lowercase() to it.substringAfter(':').trim() }
        val body = ByteArray(headers["content-length"]?.toInt() ?: 0)
        var read = 0
        while (read < body.size) read += input.read(body, read, body.size - read).also { if (it < 0) return }
        val r = Req(method, path, headers, body.decodeToString())
        requests.add(r)
        raw?.let { x.getOutputStream().apply { write(it.toByteArray()); flush() }; return }
        val (status, text) = reply(r)
        val bytes = text.encodeToByteArray()
        x.getOutputStream().apply { write("HTTP/1.1 $status x\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray()); write(bytes); flush() }
    }
    private val url get() = "http://127.0.0.1:${server.localPort}"
    private val key = aesKey()
    private val store by lazy { SessionStore(File(folder.root, "session.bin")) { key } }
    private val now = 1_000_000_000_000L
    private val expired = Session("old-access", "old-refresh", now / 1000 + 30, "u1", "a@b.ro") // sub 60 s până la expirare
    private val fresh = Session("good-access", "good-refresh", now / 1000 + 3600, "u1", "a@b.ro")
    private fun supa(saved: Session? = null, base: String = url): Supa {
        if (saved != null) store.save(saved)
        return Supa(base, "pub-key", store) { now }
    }
    private fun tokens(access: String, refresh: String) =
        """{"access_token":"$access","refresh_token":"$refresh","expires_in":3600,"token_type":"bearer","user":{"id":"u1","email":"a@b.ro"}}"""
    private fun obj(s: String) = Json.parseToJsonElement(s) as JsonObject
    private fun failure(block: suspend () -> Unit): SupaError = try { runBlocking { block() }; fail("fără eroare"); error("") } catch (e: SupaError) { e }

    @After fun stop() = server.close()

    @Test fun sendCodeAndVerifyMatchSupabaseContract() {
        reply = { if (it.path == "/auth/v1/verify") 200 to tokens("acc", "ref") else 200 to "{}" }
        val s = supa()
        val session = runBlocking { s.sendCode("a@b.ro"); s.verify("a@b.ro", "123456") }
        val (otp, verify) = requests
        for (r in requests) {
            assertEquals("POST", r.method)
            assertEquals("pub-key", r.header("apikey"))
            assertEquals("Bearer pub-key", r.header("Authorization"))
            assertEquals("2024-01-01", r.header("X-Supabase-Api-Version"))
            assertTrue(r.header("Content-Type")!!.startsWith("application/json"))
        }
        assertEquals("/auth/v1/otp", otp.path)
        assertEquals(obj("""{"email":"a@b.ro","data":{},"create_user":true,"gotrue_meta_security":{}}"""), obj(otp.body))
        assertEquals("/auth/v1/verify", verify.path)
        assertEquals(obj("""{"email":"a@b.ro","token":"123456","type":"email","gotrue_meta_security":{}}"""), obj(verify.body))
        assertEquals(Session("acc", "ref", now / 1000 + 3600, "u1", "a@b.ro"), session)
        assertEquals(session, s.session.value)
        assertEquals(session, store.load())
    }

    @Test fun restRpcAndFunctionUseSessionToken() {
        reply = { if (it.method == "PATCH") 200 to """[{"rev":2}]""" else 200 to "" }
        allowPatch()
        val s = supa(fresh)
        runBlocking {
            s.rest("PATCH", "user_state?user_id=eq.u1&select=rev", obj("""{"a":1}"""), "return=representation")
            assertEquals(JsonNull, s.rpc("f", obj("""{"x":1}""")))
            s.function("delete-account", obj("{}"))
        }
        assertEquals(listOf("PATCH /rest/v1/user_state?user_id=eq.u1&select=rev", "POST /rest/v1/rpc/f", "POST /functions/v1/delete-account"), requests.map { "${it.method} ${it.path}" })
        for (r in requests) { assertEquals("Bearer good-access", r.header("Authorization")); assertEquals("pub-key", r.header("apikey")) }
        assertEquals("return=representation", requests[0].header("Prefer"))
        assertEquals("""{"a":1}""", requests[0].body)
    }

    @Test fun signedOutRequestsUsePublishableKey() {
        reply = { 200 to "[]" }
        runBlocking { supa().rest("GET", "app_config?select=*", null, null) }
        assertEquals("Bearer pub-key", requests.single().header("Authorization"))
    }

    @Test fun concurrentRequestsRefreshOnce() {
        reply = { if (it.path.startsWith("/auth/v1/token")) { Thread.sleep(200); 200 to tokens("new-access", "new-refresh") } else 200 to "[]" }
        val s = supa(expired)
        runBlocking { List(5) { async { s.rest("GET", "t", null, null) } }.awaitAll() }
        val refresh = requests.single { it.path.startsWith("/auth/") }
        assertEquals("/auth/v1/token?grant_type=refresh_token", refresh.path)
        assertEquals(obj("""{"refresh_token":"old-refresh"}"""), obj(refresh.body))
        assertEquals("Bearer pub-key", refresh.header("Authorization"))
        assertEquals(List(5) { "Bearer new-access" }, requests.filter { it.path.startsWith("/rest/") }.map { it.header("Authorization") })
        assertEquals("new-refresh", store.load()!!.refresh)
    }

    @Test fun unauthorizedRequestRefreshesAndRetriesOnce() {
        reply = { when { it.path.startsWith("/auth/") -> 200 to tokens("new-access", "new-refresh"); else -> 401 to """{"code":"PGRST301"}""" } }
        val s = supa(fresh)
        val e = failure { s.rest("GET", "t", null, null) }
        assertEquals(401, e.status)
        assertEquals(listOf("/rest/v1/t", "/auth/v1/token?grant_type=refresh_token", "/rest/v1/t"), requests.map { it.path })
        assertEquals("new-access", s.session.value!!.access)
    }

    @Test fun rejectedRefreshEndsSessionOnly() {
        for (status in listOf(400, 401, 403)) {
            requests.clear()
            reply = { status to """{"code":"refresh_token_not_found","message":"x"}""" }
            val other = File(folder.root, "agenda").apply { writeText("a") }
            val s = supa(expired)
            val e = failure { s.rest("GET", "t", null, null) }
            assertEquals(status, e.status); assertEquals("refresh_token_not_found", e.code)
            assertNull(s.session.value); assertNull(store.load())
            assertEquals(1, requests.size) // cererea nu pleacă apoi cu cheia publicabilă
            assertTrue(other.exists())
        }
    }

    @Test fun networkErrorKeepsSession() {
        val offline = supa(expired, "http://127.0.0.1:1")
        assertEquals(0, failure { offline.rest("GET", "t", null, null) }.status)
        assertEquals(expired, offline.session.value); assertEquals(expired, store.load())
        for (status in listOf(429, 500, 503)) {
            reply = { status to "nu e json" }
            val s = supa(expired)
            assertEquals(status, failure { s.rest("GET", "t", null, null) }.status)
            assertEquals(expired, s.session.value); assertEquals(expired, store.load())
        }
    }

    @Test fun errorCodesFollowEachService() {
        val s = supa(fresh)
        reply = { 403 to """{"code":403,"error_code":"otp_expired","msg":"x"}""" }
        assertEquals("otp_expired", failure { s.sendCode("a@b.ro") }.code)
        reply = { 409 to """{"code":"23505","message":"x"}""" }
        assertEquals("23505", failure { s.rest("POST", "t", null, null) }.code)
        reply = { 409 to """{"error":"active_subscription"}""" }
        assertEquals("active_subscription", failure { s.function("delete-account", obj("{}")) }.code)
    }

    @Test fun errorsNeverContainTokens() {
        val secret = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJzZWNyZXQtc2VjcmV0LXNlY3JldC1zZWNyZXQifQ.c2lnbmF0dXJl"
        val s = supa(Session(secret, "refresh-secret", now / 1000 + 3600, "u1", "a@b.ro"))
        val errors = mutableListOf<SupaError>()
        reply = { 500 to """{"code":"$secret","message":"$secret","error":"$secret"}""" }
        errors += failure { s.rest("POST", "t", JsonPrimitive("refresh-secret"), null) }
        reply = { 200 to """{"access_token":"$secret", rupt""" }
        errors += failure { s.verify("a@b.ro", "123456") }
        errors += failure { s.rest("GET", "t", null, null) }
        errors += failure { supa(Session("bad\nrefresh-secret", "r", now / 1000 + 3600, "u1", "")).rest("GET", "t", null, null) }
        for (e in errors) {
            val text = e.stackTraceToString()
            assertFalse(text, text.contains(secret) || text.contains("secret"))
        }
    }

    @Test fun signOutClearsSessionEvenWhenServerFails() {
        for ((localOnly, scope) in listOf(false to "global", true to "local")) {
            requests.clear()
            reply = { 500 to "" }
            val s = supa(fresh)
            runBlocking { s.signOut(localOnly) }
            assertEquals("/auth/v1/logout?scope=$scope", requests.single().path)
            assertEquals("Bearer good-access", requests.single().header("Authorization"))
            assertNull(s.session.value); assertNull(store.load())
        }
    }

    // Keystore stricat la refresh sau la conectarea cu alt cont: pe disc nu rămâne tokenul vechi.
    @Test fun failedSaveLeavesNoStaleSessionOnDisk() {
        var broken = false
        val flaky = SessionStore(File(folder.root, "session.bin")) { if (broken) error("keystore") else key }
        flaky.save(expired)
        val s = Supa(url, "pub-key", flaky) { now }
        broken = true
        reply = { if (it.path.startsWith("/auth/")) 200 to tokens("new-access", "new-refresh") else 200 to "[]" }
        runBlocking { s.rest("GET", "t", null, null) }
        assertEquals("new-access", s.session.value!!.access)
        broken = false
        assertNull(flaky.load())
    }

    @Test fun serverExpiryUsesPhoneClock() {
        reply = { 200 to """{"access_token":"a","refresh_token":"r","expires_in":3600,"expires_at":5,"user":{"id":"u1","email":"a@b.ro"}}""" }
        assertEquals(now / 1000 + 3600, runBlocking { supa().verify("a@b.ro", "123456") }.exp)
        reply = { 200 to """{"access_token":"a","refresh_token":"r","expires_at":5,"user":{"id":"u1"}}""" }
        assertEquals(5, runBlocking { supa().verify("a@b.ro", "123456") }.exp)
    }

    @Test fun connectionLostInBodyIsNoNetwork() {
        raw = "HTTP/1.1 200 x\r\nTransfer-Encoding: chunked\r\nConnection: close\r\n\r\n10\r\n{\"a"
        assertEquals(0, failure { supa(fresh).rest("GET", "t", null, null) }.status)
    }

    @Test fun redirectsAreNotFollowed() {
        raw = "HTTP/1.1 302 x\r\nLocation: $url/elsewhere\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
        assertEquals(302, failure { supa(fresh).rest("GET", "t", null, null) }.status)
        assertEquals(1, requests.size)
    }

    @Test fun cancellationDuringRefreshKeepsRotatedToken() {
        reply = { if (it.path.startsWith("/auth/")) { Thread.sleep(300); 200 to tokens("new-access", "new-refresh") } else 200 to "[]" }
        val s = supa(expired)
        runBlocking {
            val job = launch(Dispatchers.Default) { s.rest("GET", "t", null, null) }
            while (requests.isEmpty()) delay(10)
            job.cancelAndJoin()
        }
        assertEquals("new-refresh", store.load()!!.refresh)
        assertEquals("new-refresh", s.session.value!!.refresh)
    }

    @Test fun cancelledSignOutStillSignsOut() {
        reply = { Thread.sleep(200); 200 to "" }
        val s = supa(fresh)
        runBlocking { launch(start = CoroutineStart.UNDISPATCHED) { s.signOut(false) }.cancelAndJoin() }
        assertNull(s.session.value); assertNull(store.load())
    }
}
