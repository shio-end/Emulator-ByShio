package dev.shio.emulator

import java.io.*
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GameStoreTest {
    @get:Rule val temp = TemporaryFolder()
    private val exe = File("src/main/assets/Relay.exe").readBytes()
    private fun archive(vararg entries: Pair<String, ByteArray>): InputStream {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { stream ->
            for ((path, body) in entries) {
                stream.putNextEntry(ZipEntry(path))
                stream.write(body)
                stream.closeEntry()
            }
        }
        return bytes.toByteArray().inputStream()
    }

    @Test fun libraryReadsHeadersOnlyAndRejectsTruncatedOrInvalidHeaders() {
        val input = DataInputStream(exe.inputStream())
        assertEquals(Machine.X64, PeImage.gameMachine(input, exe.size.toLong()))
        val read = exe.size - input.available()
        assertTrue(read in 64..4096)
        fun inspect(bytes: ByteArray) = PeImage.gameMachine(DataInputStream(bytes.inputStream()), bytes.size.toLong())
        assertThrows(IllegalArgumentException::class.java) { inspect(exe.copyOf(read - 1)) }
        assertThrows(IllegalArgumentException::class.java) { inspect(exe.clone().also { it[0] = 0 }) }
        val badOffset = exe.clone().also { it.fill(127, 60, 64) }
        assertThrows(IllegalArgumentException::class.java) { inspect(badOffset) }
    }

    @Test fun relayIsWindowsDirect3D9() {
        val pe = PeImage.inspect(exe)
        assertEquals(Machine.X64, pe.machine)
        assertTrue("d3d9.dll" in pe.libraries)
    }

    @Test fun importWow64GameWithACompanionFile() {
        val binary = File("../tools/game/Relay32.exe").readBytes()
        assertEquals(Machine.X86, PeImage.inspect(binary).machine)
        val data = archive("Night Relay/Relay32.exe" to binary, "Night Relay/levels.bin" to byteArrayOf(1, 2))
        val store = GameStore(temp.root)
        val item = store.add(data, "Night Relay.zip")
        val path = item.choices.single()
        assertEquals("Night Relay/Relay32.exe", path)
        val root = store.folder(item.id, path)
        assertArrayEquals(binary, File(root, path).readBytes())
        assertTrue(File(root, "Night Relay/levels.bin").exists())
    }

    @Test fun persistSingleExecutableAndReadAfterRestart() {
        val store = GameStore(temp.root)
        val game = store.add(exe.inputStream(), "Space Game.EXE")
        assertEquals(listOf(game), GameStore(temp.root).list())
        assertEquals(listOf("Space Game.EXE"), game.choices)
        assertArrayEquals(exe, File(store.folder(game.id, game.choices.single()), "Space Game.EXE").readBytes())
        assertTrue(runCatching { store.folder(game.id, "../Space Game.EXE") }.isFailure)
        assertTrue(runCatching { store.folder("../outside", "Space Game.EXE") }.isFailure)
    }

    @Test fun keepSidecarsAndDeleteOnlySelectedGame() {
        val store = GameStore(temp.root)
        val zip = archive("pack/" to byteArrayOf(), "pack/Relay.exe" to exe,
            "pack/data/sprites.bin" to byteArrayOf(4, 5, 6), "pack/setup.exe" to exe,
            "pack/ignore.exe" to byteArrayOf())
        val game = store.add(zip, "Test.zip")
        val other = store.add(exe.inputStream(), "Other.exe")
        assertEquals(listOf("pack/Relay.exe", "pack/setup.exe"), game.choices)
        val root = store.folder(game.id, "pack/Relay.exe")
        assertArrayEquals(byteArrayOf(4, 5, 6), File(root, "pack/data/sprites.bin").readBytes())
        val saves = File(temp.root, "wine-home/.local/share/shio4/${game.id}/prefix")
        saves.mkdirs()
        store.remove(game.id)
        assertFalse(saves.exists())
        assertFalse(root.exists())
        assertEquals(listOf(other), store.list())
    }

    @Test fun rejectTraversalDuplicatesAndMissingExecutable() {
        val store = GameStore(temp.root)
        for (path in listOf("../escape", "x/../../escape", "x\\..\\escape", "/abs", "C:/file", "MAIN.exe")) {
            val zip = archive("main.exe" to exe, path to byteArrayOf(42))
            assertTrue(runCatching { store.add(zip, "a.zip") }.isFailure)
        }
        assertTrue(runCatching { store.add(archive("readme.txt" to exe), "bad.zip") }.isFailure)
        assertTrue(runCatching { store.add(byteArrayOf(1, 2).inputStream(), "bad.exe") }.isFailure)
        assertTrue(store.list().isEmpty())
        assertTrue(File(temp.root, "games").listFiles()!!.isEmpty())
    }

    @Test fun cancelledImportIsCleanedUp() {
        val store = GameStore(temp.root)
        val failure = runCatching {
            store.add(exe.inputStream(), "a.exe") { throw InterruptedIOException() }
        }
        assertTrue(failure.exceptionOrNull() is InterruptedIOException)
        assertTrue(File(temp.root, "games").listFiles()!!.isEmpty())
    }

    @Test fun downloadableSunCatcherZipLaunchesTheSameExecutable() {
        val games = GameStore(temp.root)
        val bundle = File("../tools/d3d9/SunCatcher.zip")
        val game = bundle.inputStream().use { games.add(it, bundle.name) }
        assertEquals(listOf("SunCatcher.exe"), game.choices)
        val entry = game.choices.single()
        val saved = File(games.folder(game.id, entry), entry)
        assertArrayEquals(File(bundle.parentFile, "SunCatcher-x86_64.exe").readBytes(), saved.readBytes())
    }
}
