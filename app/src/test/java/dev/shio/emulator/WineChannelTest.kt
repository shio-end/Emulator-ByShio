package dev.shio.emulator

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.*
import java.net.Socket
import java.util.concurrent.FutureTask
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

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

    @Test(timeout = 10000) fun handshakeAndInput() {
        val channel = WineChannel()
        lateinit var peer: FutureTask<Unit>
        var received = false
        channel.use {
            channel.input("""{"type":"key","key":"Tab"}""")
            channel.run(null, null, { ticket ->
                peer = FutureTask {
                    val key = ticket.substringAfter(':').chunked(2).map { it.toInt(16).toByte() }.toByteArray()
                    Socket("127.0.0.1", ticket.substringBefore(':').toInt()).use { client ->
                        val read = DataInputStream(client.getInputStream())
                        val send = DataOutputStream(client.getOutputStream())
                        val nonce = ByteArray(32).also { read.readFully(it) }
                        fun mac(role: String): ByteArray {
                            val hmac = Mac.getInstance("HmacSHA256")
                            hmac.init(SecretKeySpec(key, "HmacSHA256"))
                            hmac.update(role.toByteArray())
                            return hmac.doFinal(nonce)
                        }
                        fun json() = ByteArray(read.readInt()).also { read.readFully(it) }.decodeToString()
                        send.write(mac("host"))
                        assertArrayEquals(mac("app"), ByteArray(32).also { read.readFully(it) })
                        assertEquals("""{"app":"notepad"}""", json())
                        assertTrue(json().contains("Tab"))
                        send.writeInt(2)
                        send.write(byteArrayOf(10, 20))
                        assertTrue(json().contains("poll"))
                        send.writeInt(-11)
                        send.writeBytes("Wine exit 0")
                    }
                }
                Thread(peer).start()
            }) {
                assertArrayEquals(byteArrayOf(10, 20), it)
                received = true
            }
        }
        peer.get()
        assertTrue(received)
    }

    @Test(timeout = 10000) fun wrongKeyCannotReadGuest() {
        WineChannel().use { channel ->
            val result = runCatching {
                channel.run(null, null, { ticket ->
                    Thread {
                        Socket("127.0.0.1", ticket.substringBefore(':').toInt()).use { client ->
                            DataInputStream(client.getInputStream()).readFully(ByteArray(32))
                            client.getOutputStream().write(ByteArray(32))
                        }
                    }.start()
                }) { fail("Unexpected frame") }
            }
            assertTrue(result.exceptionOrNull() is IllegalStateException)
        }
    }
}
