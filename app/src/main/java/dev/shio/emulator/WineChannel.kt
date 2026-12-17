package dev.shio.emulator

import java.io.*
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ArrayBlockingQueue
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Single-use local connection. Both endpoints must prove possession of a 256-bit ticket. */
internal class WineChannel : Closeable {
    private val secret = ByteArray(32).also { SecureRandom().nextBytes(it) }
    private val listener = ServerSocket()
    private val events = ArrayBlockingQueue<String>(32)
    @Volatile private var active: Socket? = null
    @Volatile private var stopped = false

    fun input(event: String) = events.offer(event)

    private fun mac(role: String, nonce: ByteArray): ByteArray {
        val h = Mac.getInstance("HmacSHA256")
        h.init(SecretKeySpec(secret, "HmacSHA256"))
        h.update(role.toByteArray())
        return h.doFinal(nonce)
    }

    private fun authenticate(peer: Socket) {
        peer.soTimeout = 3000
        val nonce = ByteArray(32).also { SecureRandom().nextBytes(it) }
        peer.getOutputStream().write(nonce)
        val response = ByteArray(32)
        DataInputStream(peer.getInputStream()).readFully(response)
        check(MessageDigest.isEqual(mac("host", nonce), response))
        peer.getOutputStream().write(mac("app", nonce))
        peer.soTimeout = 30000
    }

    private fun DataOutputStream.sendJson(json: String) {
        val bytes = json.toByteArray()
        require(bytes.size in 1..8192)
        writeInt(bytes.size)
        write(bytes)
        flush()
    }

    fun run(guest: File?, digest: String?, start: (String) -> Unit, frame: (ByteArray) -> Unit) {
        listener.bind(java.net.InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 2)
        listener.soTimeout = 60000
        start("${listener.localPort}:${hex(secret)}")
        val peer = listener.accept()
        active = peer
        listener.close()
        peer.use {
            if (stopped) return
            authenticate(peer)
            val sink = DataOutputStream(peer.getOutputStream().buffered())
            val source = DataInputStream(peer.getInputStream().buffered())
            if (guest == null) sink.sendJson("""{"app":"notepad"}""") else {
                require(digest != null && digest.matches(Regex("[0-9a-f]{64}")))
                sink.sendJson("""{"app":"file","length":${guest.length()},"sha256":"$digest"}""")
                guest.inputStream().use { it.copyTo(sink) }
                sink.flush()
            }
            while (!stopped) {
                sink.sendJson(events.poll(135, java.util.concurrent.TimeUnit.MILLISECONDS)
                    ?: """{"type":"poll"}""")
                val n = source.readInt()
                if (n in -512..-1) {
                    val reason = ByteArray(-n).also { source.readFully(it) }.decodeToString()
                    if (reason == "Wine exit 0") return
                    throw IOException(reason.take(100))
                }
                require(n in 0..(3 * 1024 * 1024))
                if (n > 0) frame(ByteArray(n).also { source.readFully(it) })
            }
        }
    }

    override fun close() {
        stopped = true
        listener.close()
        active?.close()
    }

    companion object {
        const val LIMIT = 128L * 1024 * 1024
        private fun hex(data: ByteArray) = data.joinToString("") { "%02x".format(it) }

        /** Recheck the exact prefix and document identity shown when the user chose Run. */
        fun stage(input: InputStream, file: File, uri: String, expected: String): String {
            val full = MessageDigest.getInstance("SHA-256")
            val prefix = MessageDigest.getInstance("SHA-256")
            prefix.update(uri.toByteArray())
            prefix.update(0)
            val buffer = ByteArray(65536)
            var total = 0L
            file.outputStream().use { out ->
                while (true) {
                    if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
                    val n = input.read(buffer)
                    if (n < 0) break
                    require(n > 0 && total + n <= LIMIT)
                    val part = minOf(n, PeImage.MAX_BYTES - total.toInt())
                    if (part > 0) prefix.update(buffer, 0, part)
                    full.update(buffer, 0, n)
                    out.write(buffer, 0, n)
                    total += n
                }
            }
            require(total >= 64 && hex(prefix.digest()) == expected)
            return hex(full.digest())
        }
    }
}
