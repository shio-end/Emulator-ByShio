package dev.shio.emulator

import java.io.*
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OfflineRuntimeTest {
    @get:Rule val temp = TemporaryFolder()
    private fun zip(vararg contents: Pair<String, String>): InputStream {
        val buf = ByteArrayOutputStream()
        ZipOutputStream(buf).use { stream ->
            for ((name, value) in contents) {
                stream.putNextEntry(ZipEntry(name))
                stream.write(value.toByteArray())
                stream.closeEntry()
            }
        }
        return buf.toByteArray().inputStream()
    }

    @Test fun restoreModesLinksAndSafeCleanup() {
        val dir = File(temp.root, "new")
        val keep = temp.newFolder("outside")
        File(keep, "safe").writeText("safe")
        val sequence = mutableListOf<Int>()
        val input = zip("usr/bin/test" to "abc", "data" to "d", "@exec" to "usr/bin/test",
            "@links" to "bin\tusr/bin\nexternal\t${keep.absolutePath}")
        OfflineRuntime.unpack(input, dir, 4) { sequence.add(it) }
        assertEquals("abc", File(dir, "bin/test").readText())
        assertTrue(File(dir, "bin/test").canExecute())
        assertFalse(File(dir, "data").canExecute())
        assertTrue(Files.isSymbolicLink(File(dir, "external").toPath()))
        assertEquals(100, sequence.last())
        assertEquals(sequence.sorted(), sequence)
        OfflineRuntime.clear(dir)
        assertFalse(dir.exists())
        assertEquals("safe", File(keep, "safe").readText())
    }

    @Test fun rejectTraversalIncompleteAndOversize() {
        for (input in listOf(zip("../escape" to "abc"), zip("/absolute" to "abc"),
                zip("data" to "no index"), zip("data" to "abc", "@exec" to "", "@links" to "../escape\tdata"),
                zip("data" to "abcd", "@exec" to "", "@links" to ""),
                zip("data" to "ab", "@exec" to "", "@links" to ""))) {
            val dir = File(temp.root, "new")
            assertTrue(runCatching { OfflineRuntime.unpack(input, dir, 3) {} }.isFailure)
            assertFalse(File(temp.root, "escape").exists())
            OfflineRuntime.clear(dir)
        }
    }

    @Test fun cancellingExtractionNeverReportsReady() {
        val dst = File(temp.root, "new")
        val input = zip("f" to "abc", "@exec" to "", "@links" to "")
        val result = runCatching { OfflineRuntime.unpack(input, dst, 3) { throw InterruptedIOException() } }
        assertTrue(result.exceptionOrNull() is InterruptedIOException)
        assertFalse(File(dst, ".version").exists())
        OfflineRuntime.clear(dst)
    }
}
