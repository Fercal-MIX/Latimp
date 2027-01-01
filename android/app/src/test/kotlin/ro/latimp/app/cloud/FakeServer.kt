package ro.latimp.app.cloud

import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

internal class Req(val method: String, val path: String, val headers: Map<String, String>, val body: String, val bytes: ByteArray = ByteArray(0)) {
    fun header(n: String) = headers[n.lowercase()]
}

/** HttpURLConnection din JDK nu cunoaște PATCH (cel din Android da): testele îl pun în lista statică, în locul lui TRACE. */
internal fun allowPatch() {
    @Suppress("UNCHECKED_CAST")
    val methods = HttpURLConnection::class.java.getDeclaredField("methods").apply { isAccessible = true }.get(null) as Array<String>
    val i = methods.indexOf("TRACE")
    if (i >= 0) methods[i] = "PATCH"
}

/** Server HTTP minimal pe ServerSocket: com.sun.net.httpserver nu e vizibil la compilarea testelor Android. */
internal class FakeServer {
    val requests: MutableList<Req> = CopyOnWriteArrayList() // testele o parcurg cât firele serverului adaugă
    @Volatile var reply: (Req) -> Pair<Int, String> = { 200 to "{}" }
    @Volatile var raw: String? = null
    /** Ora serverului, pentru antetul `Date`; `null` = fără antet. */
    @Volatile var date: (() -> Instant)? = null
    private val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1")).also { s ->
        thread(isDaemon = true) { while (!s.isClosed) { val x = runCatching { s.accept() }.getOrNull() ?: break; thread(isDaemon = true) { x.use(::serve) } } }
    }
    val url get() = "http://127.0.0.1:${server.localPort}"

    fun close() = server.close()

    private fun serve(x: Socket) {
        val input = x.getInputStream().buffered()
        fun line() = buildString { while (true) { val b = input.read(); if (b < 0 || b == '\n'.code) break; if (b != '\r'.code) append(b.toChar()) } }
        val (method, path) = line().split(" ").also { if (it.size < 2) return }
        val headers = generateSequence { line().ifEmpty { null } }.associate { it.substringBefore(':').lowercase() to it.substringAfter(':').trim() }
        val body = ByteArray(headers["content-length"]?.toInt() ?: 0)
        var read = 0
        while (read < body.size) read += input.read(body, read, body.size - read).also { if (it < 0) return }
        val r = Req(method, path, headers, body.decodeToString(), body)
        requests.add(r)
        raw?.let { x.getOutputStream().apply { write(it.toByteArray()); flush() }; return }
        val (status, text) = reply(r)
        // 0 = cererea a fost primită, dar răspunsul se pierde pe drum
        if (status == 0) { x.getOutputStream().apply { write("HTTP/1.1 200 x\r\nTransfer-Encoding: chunked\r\nConnection: close\r\n\r\n10\r\n[{".toByteArray()); flush() }; return }
        val bytes = text.encodeToByteArray()
        x.getOutputStream().apply { write("HTTP/1.1 $status x\r\n${date?.let { "Date: ${DateTimeFormatter.RFC_1123_DATE_TIME.format(it().atOffset(ZoneOffset.UTC))}\r\n" }.orEmpty()}Content-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray()); write(bytes); flush() }
    }
}
