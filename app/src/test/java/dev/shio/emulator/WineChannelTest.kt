package dev.shio.emulator

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.*

class WineChannelTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun verifyStagedDocument() {
        val bytes = File("src/main/assets/Notes.exe").readBytes()
        val uri = "content://files/42"
        val ws = Workspace.prepare(temp.root, uri, "name", bytes, Device(true, 8000, 0),
            Health(2000, false, null, null))
        val file = temp.newFile()
        assertEquals(64, WineChannel.stage(bytes.inputStream(), file, uri, ws.id).length)
        assertArrayEquals(bytes, file.readBytes())
        bytes[150] = 0
        assertTrue(runCatching { WineChannel.stage(bytes.inputStream(), file, uri, ws.id) }.isFailure)
    }

    private class Child(private val reply: ByteArray) : Process() {
        val sent = ByteArrayOutputStream()
        override fun getOutputStream() = sent
        override fun getInputStream() = reply.inputStream()
        override fun getErrorStream() = ByteArrayInputStream(byteArrayOf())
        override fun waitFor() = 0
        override fun exitValue() = 0
        override fun destroy() {}
    }

    @Test fun exchangeFramesOnPrivatePipes() {
        val reply = ByteArrayOutputStream()
        DataOutputStream(reply).use {
            it.writeInt(2)
            it.write(byteArrayOf(1, 2))
            it.writeInt(-11)
            it.writeBytes("Wine exit 0")
        }
        val proc = Child(reply.toByteArray())
        val guest = temp.newFile().apply { writeText("MZsample") }
        var frames = 0
        WineChannel().use { channel ->
            channel.input("""{"type":"key","key":"Tab"}""")
            channel.run(guest, "a".repeat(64), proc) { data, length ->
                frames++
                assertArrayEquals(byteArrayOf(1, 2), data.copyOf(length))
            }
        }
        assertEquals(1, frames)
        val data = DataInputStream(proc.sent.toByteArray().inputStream())
        fun bytes(n: Int) = ByteArray(n).also { data.readFully(it) }.decodeToString()
        assertTrue(bytes(data.readInt()).contains("\"length\":8"))
        assertEquals("MZsample", bytes(8))
        assertTrue(bytes(data.readInt()).contains("Tab"))
        assertTrue(bytes(data.readInt()).contains("poll"))
    }

    @Test fun reusesCompressedBufferWithoutPassingStaleTrailingBytes() {
        val reply = ByteArrayOutputStream()
        DataOutputStream(reply).use {
            it.writeInt(75000)
            it.write(ByteArray(75000) { 7 })
            it.writeInt(1)
            it.write(3)
            it.writeInt(-11)
            it.writeBytes("Wine exit 0")
        }
        var first: ByteArray? = null
        val lengths = mutableListOf<Int>()
        WineChannel(demo = true).use { channel ->
            channel.run(null, null, Child(reply.toByteArray())) { data, length ->
                if (first == null) first = data else {
                    assertSame(first, data)
                    assertEquals(3, data.first().toInt())
                }
                lengths += length
            }
        }
        assertEquals(listOf(75000, 1), lengths)
    }

    @Test fun noPollWhenHiddenAndResumeWakesWorker() {
        val reply = ByteArrayOutputStream()
        DataOutputStream(reply).use {
            repeat(2) { _ -> it.writeInt(1); it.write(3) }
            it.writeInt(-11)
            it.writeBytes("Wine exit 0")
        }
        val first = java.util.concurrent.CountDownLatch(1)
        val second = java.util.concurrent.CountDownLatch(1)
        WineChannel(demo = true).use { channel ->
            val job = java.util.concurrent.FutureTask {
                channel.run(null, null, Child(reply.toByteArray())) { _, _ ->
                    if (first.count > 0) {
                        channel.visible(false)
                        first.countDown()
                    } else second.countDown()
                }
            }
            kotlin.concurrent.thread(isDaemon = true) { job.run() }
            assertTrue(first.await(2, java.util.concurrent.TimeUnit.SECONDS))
            assertFalse(second.await(200, java.util.concurrent.TimeUnit.MILLISECONDS))
            channel.visible(true)
            job.get(2, java.util.concurrent.TimeUnit.SECONDS)
            assertEquals(0L, second.count)
        }
    }

    @Test fun malformedFrameIsRejectedBeforeAllocation() {
        val proc = Child(byteArrayOf(127, -1, -1, -1))
        val result = runCatching { WineChannel().use { it.run(null, null, proc) { _, _ -> fail() } } }
        assertTrue(result.exceptionOrNull() is IllegalArgumentException)
    }
}
