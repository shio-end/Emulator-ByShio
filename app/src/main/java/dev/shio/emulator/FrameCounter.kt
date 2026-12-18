package dev.shio.emulator

import java.util.concurrent.atomic.AtomicInteger

/** Count completed display submissions, not poll requests or a game's internal FPS. */
internal class FrameCounter {
    private val posted = AtomicInteger()
    private var since = 0L
    fun present() { posted.incrementAndGet() }
    fun reset(now: Long) {
        since = now
        posted.set(0)
    }
    fun sample(now: Long): Int {
        val elapsed = now - since
        if (elapsed <= 0L) return 0
        since = now
        return ((posted.getAndSet(0) * 1000L + elapsed / 2L) / elapsed).toInt()
    }
}
