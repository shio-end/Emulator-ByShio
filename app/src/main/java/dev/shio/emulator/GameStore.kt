package dev.shio.emulator

import java.io.*
import java.nio.file.Files
import java.security.SecureRandom
import java.util.Locale
import java.util.zip.ZipInputStream

/** Only game copies are writable by Wine. The user's original URI is never mounted. */
internal class GameStore(private val base: File) {
    data class Install(val id: String, val label: String, val choices: List<String>)
    private val games = File(base, "games")
    private val idPattern = Regex("[0-9a-f]{64}")

    private fun directory(id: String): File {
        require(idPattern.matches(id))
        return File(games, id)
    }

    fun list(): List<Install> = games.listFiles().orEmpty().mapNotNull { dir ->
        runCatching {
            if (!idPattern.matches(dir.name) || Files.isSymbolicLink(dir.toPath())) return@runCatching null
            val index = File(dir, "launch.txt")
            require(index.length() in 1..65536 && !Files.isSymbolicLink(index.toPath()))
            val lines = index.readLines()
            require(lines.size in 2..33)
            Install(dir.name, lines.first(), lines.drop(1))
        }.getOrNull()
    }.sortedBy { it.label.lowercase(Locale.ROOT) }

    private fun path(name: String): String {
        val clean = name.replace('\\', '/')
        require(clean.length in 1..400 && clean.none { it.isISOControl() || it == ':' })
        val parts = clean.split('/')
        require(parts.size <= 24 && parts.all { it.isNotBlank() && it != "." && it != ".." &&
            !it.endsWith('.') && !it.endsWith(' ') })
        return clean
    }

    fun folder(id: String, entry: String): File {
        val dir = directory(id)
        val root = File(dir, "files")
        val exe = File(root, path(entry))
        require(entry.endsWith(".exe", true) && exe.isFile)
        require(root.canonicalFile == File(base.canonicalFile, "games/$id/files"))
        require(exe.canonicalFile.toPath().startsWith(root.canonicalFile.toPath()))
        require(list().any { it.id == id && entry in it.choices })
        return root
    }

    fun remove(id: String) {
        val dir = directory(id)
        OfflineRuntime.clear(File(base, "wine-home/.local/share/shio4/$id"))
        OfflineRuntime.clear(dir)
    }

    fun add(source: InputStream, filename: String, onProgress: (Long) -> Unit = {}): Install {
        val id = ByteArray(32).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        val label = filename.filterNot { it.isISOControl() }.take(96).ifBlank { "Game" }
        games.mkdirs()
        val temp = Files.createTempDirectory(games.toPath(), ".import-").toFile()
        val files = File(temp, "files")
        val buffer = ByteArray(65536)
        val choices = mutableListOf<String>()
        val available = base.usableSpace - 512L * 1024 * 1024
        var written = 0L
        var shown = -1L
        fun copy(input: InputStream, relative: String) {
            val out = File(files, relative)
            out.parentFile!!.mkdirs()
            require(out.createNewFile())
            out.outputStream().use { target ->
                while (true) {
                    if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
                    val n = input.read(buffer)
                    if (n < 0) break
                    written += n
                    require(n > 0 && written <= 1024L * 1024 * 1024 && written <= available)
                    target.write(buffer, 0, n)
                    val mib = written / 1048576
                    if (mib != shown) { onProgress(mib); shown = mib }
                }
            }
            if (out.name.endsWith(".exe", true)) {
                // Skip helpers such as DOS launchers and unsupported PE formats.
                val header = ByteArray(minOf(out.length(), PeImage.MAX_BYTES.toLong()).toInt())
                DataInputStream(out.inputStream()).use { it.readFully(header) }
                val image = runCatching { PeImage.inspect(header) }.getOrNull()
                if (image != null && image.machine != Machine.ARM64) choices += relative
            }
        }
        try {
            check(files.mkdir())
            val input = source.buffered()
            input.mark(4)
            val zip = input.read() == 80 && input.read() == 75
            input.reset()
            if (zip) {
                val seen = mutableSetOf<String>()
                var count = 0
                var executables = 0
                ZipInputStream(input).use { stream ->
                    while (true) {
                        val member = stream.nextEntry ?: break
                        require(++count <= 4096)
                        val relative = path(member.name.removeSuffix("/"))
                        require(seen.add(relative.lowercase(Locale.ROOT)))
                        if (member.isDirectory) {
                            require(stream.read() == -1)
                            File(files, relative).mkdirs()
                        } else {
                            if (relative.endsWith(".exe", true)) require(++executables <= 32)
                            copy(stream, relative)
                        }
                    }
                }
            } else {
                val name = label.takeIf { it.endsWith(".exe", true) && '/' !in it && '\\' !in it } ?: "Game.exe"
                copy(input, path(name))
            }
            require(choices.isNotEmpty())
            val index = listOf(label) + choices.sorted()
            File(temp, "launch.txt").writeText(index.joinToString("\n"))
            check(temp.renameTo(directory(id)))
            return Install(id, label, index.drop(1))
        } finally {
            OfflineRuntime.clear(temp)
        }
    }
}
