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

}
