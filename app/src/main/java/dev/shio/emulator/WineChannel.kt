package dev.shio.emulator

import java.io.*
import java.security.MessageDigest
import java.util.concurrent.ArrayBlockingQueue

/** The guest uses a private pair of pipes. No networking, ports or external apps. */
internal class WineChannel(
    private val demo: Boolean = false,
    private val libraryRequest: String? = null,
    gameDelay: Long = 33
) : Closeable {
    @Volatile private var interval = gameDelay
    fun setPacing(ms: Long) {
        require(ms == 33L || ms == 50L || ms == 66L || ms == 100L)
        interval = ms
    }
    private val game = demo || libraryRequest != null
    private val events = ArrayBlockingQueue<String>(32)
    @Volatile private var active: Process? = null
    @Volatile private var stopped = false
    @Volatile private var foreground = true
    fun visible(value: Boolean) {
        foreground = value
        if (value) events.offer(POLL)
    }
    fun input(event: String) = events.offer(event)

    // Each pad event is a complete state. Never discard a release on a congested pipe.
    fun pad(snapshot: String) {
        if (!events.offer(snapshot)) {
            events.clear()
            events.offer(snapshot)
        }
    }

    private fun DataOutputStream.sendJson(json: String) {
        val bytes = json.toByteArray()
        require(bytes.size in 1..8192)
        writeInt(bytes.size)
        write(bytes)
        flush()
    }

    fun run(guest: File?, digest: String?, process: Process, adapter: ByteArray? = null, frame: (ByteArray, Int) -> Unit) {
        active = process
        try {
            if (stopped) return
            val sink = DataOutputStream(process.outputStream.buffered())
            val source = DataInputStream(process.inputStream.buffered())
            if (libraryRequest != null) {
                sink.sendJson(libraryRequest)
                if (adapter != null) {
                    require(adapter.size in 1024..131072)
                    sink.writeInt(adapter.size)
                    sink.write(adapter)
                    sink.flush()
                }
            } else if (guest == null) sink.sendJson("""{"app":"notepad"}""") else {
                require(digest != null && digest.matches(Regex("[0-9a-f]{64}")))
                sink.sendJson("""{"app":"file","game":$demo,"demo":$demo,"length":${guest.length()},"sha256":"$digest"}""")
                guest.inputStream().use { it.copyTo(sink) }
                sink.flush()
            }
            var buffer = ByteArray(64 * 1024)
            var unchanged = 0
            var next = System.nanoTime()
            while (!stopped) {
                val wait = if (game) (next - System.nanoTime()).coerceAtLeast(0L) else 135_000_000L
                // Drain key releases even when hidden, then sleep until input or resume.
                val event = if (foreground) events.poll(wait, java.util.concurrent.TimeUnit.NANOSECONDS)
                    else events.take()
                if (stopped) break
                if (event != null) unchanged = 0
                val delay = interval
                next = System.nanoTime() + (if (unchanged >= 12) 120L else delay) * 1_000_000L
                sink.sendJson(if (game && (event == null || event == POLL))
                    """{"type":"poll","delay":$delay}""" else event ?: POLL)
                val n = source.readInt()
                if (n in -512..-1) {
                    val reason = ByteArray(-n).also { source.readFully(it) }.decodeToString()
                    if (reason == "Wine exit 0") return
                    throw IOException(reason.take(100))
                }
                require(n in 0..(3 * 1024 * 1024))
                if (n == 0) {
                    if (unchanged < 12) unchanged++
                    continue
                }
                unchanged = 0
                if (n > buffer.size) buffer = ByteArray(maxOf(n, buffer.size * 2).coerceAtMost(3 * 1024 * 1024))
                source.readFully(buffer, 0, n)
                // The callback consumes this frame synchronously before the next pipe read.
                frame(buffer, n)
            }
        } finally {
            active = null
            runCatching { process.outputStream.close() }
            if (!process.waitFor(3, java.util.concurrent.TimeUnit.SECONDS)) process.destroyForcibly()
        }
    }

    override fun close() {
        stopped = true
        events.offer(POLL)
        val process = active ?: return
        kotlin.concurrent.thread(isDaemon = true) { process.destroy() }
    }

    companion object {
        private const val POLL = """{"type":"poll"}"""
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
