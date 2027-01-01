package ro.latimp.app.cloud

import java.io.File
import java.time.Instant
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

class SupaTest {
    @get:Rule val folder = TemporaryFolder()
    private val server = FakeServer()
    private val requests get() = server.requests
    private var reply by server::reply
    private var raw by server::raw
    private val url get() = server.url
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

    // Ora serverului merge mai departe cu ceasul care nu se poate schimba; un răspuns fără antet o lasă cum era, unul refuzat o spune și el.
    @Test fun serverTimeComesFromTheDateHeader() {
        var up = 5_000L; val s = Supa(url, "pub-key", store, { up }) { now }
        assertNull(s.serverNow); reply = { 200 to "[]" }; runBlocking { s.rest("GET", "t", null, null) }; assertNull(s.serverNow)
        server.date = { Instant.parse("2027-03-10T08:00:00Z") }; reply = { 503 to "" }; failure { s.rest("GET", "t", null, null) }
        up += 60_000; server.date = null; assertEquals(Instant.parse("2027-03-10T08:01:00Z"), s.serverNow)
    }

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

    @Test fun storageMatchesSupabaseContract() {
        reply = { if ("/sign/" in it.path) 200 to """{"signedURL":"/object/sign/attachments/u1/f?token=t"}""" else 200 to "[]" }
        val s = supa(fresh); val file = byteArrayOf(0, -1, 13, 10, 127)
        val link = runBlocking { s.upload("u1/f", file, "application/pdf"); s.erase(listOf("u1/f", "u1/g")); s.signed("u1/f", 120) }
        assertEquals("$url/storage/v1/object/sign/attachments/u1/f?token=t", link)
        assertEquals(listOf("POST /storage/v1/object/attachments/u1/f", "DELETE /storage/v1/object/attachments", "POST /storage/v1/object/sign/attachments/u1/f"), requests.map { "${it.method} ${it.path}" })
        for (r in requests) { assertEquals("Bearer good-access", r.header("Authorization")); assertEquals("pub-key", r.header("apikey")) }
        assertTrue(file.contentEquals(requests[0].bytes)); assertEquals("application/pdf", requests[0].header("Content-Type")); assertEquals("false", requests[0].header("x-upsert"))
        assertEquals(obj("""{"prefixes":["u1/f","u1/g"]}"""), obj(requests[1].body)); assertEquals(obj("""{"expiresIn":120}"""), obj(requests[2].body))
    }

    // Storage refuză un token expirat cu 400, nu cu 401. Fără sesiune nu pleacă nimic: la ștergere, serverul ar răspunde că a mers.
    @Test fun storageRefreshesRefusedTokenAndNeedsSession() {
        reply = { r -> if (r.path.startsWith("/auth/")) 200 to tokens("new-access", "new-refresh") else if (r.header("Authorization") == "Bearer new-access") 200 to "[]" else 400 to """{"statusCode":"403","error":"Unauthorized","code":"AccessDenied","message":"jwt expired"}""" }
        val s = supa(fresh); runBlocking { s.erase(listOf("u1/f")) }
        assertEquals(listOf("Bearer good-access", "Bearer new-access"), requests.filter { it.method == "DELETE" }.map { it.header("Authorization") })
        reply = { 204 to "" }; runBlocking { s.forget() }; val n = requests.size
        assertEquals(401, failure { s.erase(listOf("u1/f")) }.status); assertEquals(n, requests.size)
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
