package dev.shio.emulator

import android.content.Context
import android.os.Build
import java.io.*
import java.nio.file.*
import java.nio.file.attribute.BasicFileAttributes
import java.util.zip.ZipInputStream

internal object OfflineRuntime {
    class NoSpace : IOException()
    class Missing : IOException()
    private const val RESERVE = 1024L * 1024 * 1024

    // Extract regular files first. Never follow an archive symlink during extraction.
    internal fun unpack(input: InputStream, root: File, size: Long, progress: (Int) -> Unit) {
        check(root.mkdir())
        fun target(name: String): File {
            require(name.split('/').none { it.isEmpty() || it == "." || it == ".." })
            return File(root, name).also { it.parentFile!!.mkdirs() }
        }
        var written = 0L
        var last = -1
        var links: List<String>? = null
        var modes: List<String>? = null
        val buffer = ByteArray(128 * 1024)
        ZipInputStream(input.buffered(buffer.size)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                when (entry.name) {
                    "@exec" -> modes = zip.readBytes().decodeToString().lines().filter { it.isNotEmpty() }
                    "@links" -> links = zip.readBytes().decodeToString().lines().filter { it.isNotEmpty() }
                    else -> {
                        val file = target(entry.name)
                        check(file.createNewFile())
                        file.outputStream().use { out ->
                            while (true) {
                                if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
                                val n = zip.read(buffer)
                                if (n < 0) break
                                written += n
                                require(written <= size)
                                out.write(buffer, 0, n)
                                val pct = (written * 99 / size).toInt()
                                if (pct != last) { last = pct; progress(pct) }
                            }
                        }
                    }
                }
            }
        }
        require(written == size && size > 0)
        for (name in requireNotNull(modes)) check(target(name).setExecutable(true, true))
        val pending = requireNotNull(links).map {
            val (path, dest) = it.split('\t', limit = 2)
            target(path).toPath() to Paths.get(dest)
        }
        for ((path, dest) in pending) Files.createSymbolicLink(path, dest)
        progress(100)
    }

    // No FOLLOW_LINKS: an interrupted installation can already contain absolute links.
    internal fun clear(dir: File) {
        if (!Files.exists(dir.toPath(), LinkOption.NOFOLLOW_LINKS)) return
        Files.walkFileTree(dir.toPath(), object : SimpleFileVisitor<Path>() {
            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                Files.delete(file)
                return FileVisitResult.CONTINUE
            }
            override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
                if (exc != null) throw exc
                Files.delete(dir)
                return FileVisitResult.CONTINUE
            }
        })
    }

    @Synchronized
    fun prepare(context: Context, progress: (Int) -> Unit): File {
        val assets = context.assets
        val meta = try { assets.open("runtime/system.txt").bufferedReader().use { it.readLines() } }
            catch (_: FileNotFoundException) { throw Missing() }
        if (meta[0] !in Build.SUPPORTED_ABIS) throw Missing()
        val base = context.noBackupFilesDir
        val root = File(base, "system")
        val staging = File(base, "unpacking")
        val id = meta[2]
        val size = meta[1].toLong()
        if (File(root, ".version").let { it.isFile && it.readText() == id }) return root
        clear(staging)
        if (base.usableSpace < size + RESERVE) throw NoSpace()
        try {
            assets.open("runtime/system.zip").use { unpack(it, staging, size, progress) }
            for (dir in listOf("dev", "proc", "sys", "tmp", "root", "run", "var/tmp", "var/cache/fontconfig"))
                File(staging, dir).mkdirs()
            File(staging, "etc/hosts").writeText("127.0.0.1 localhost\n")
            File(staging, ".version").writeText(id)
            // Wine documents live in a separate bind mount and survive runtime replacement.
            clear(root)
            check(staging.renameTo(root))
        } finally { clear(staging) }
        return root
    }

    fun start(context: Context, root: File, game: File?, size: DesktopSize, eco: Boolean, relayGl: Boolean): Process {
        val lib = File(context.applicationInfo.nativeLibraryDir)
        val home = File(context.noBackupFilesDir, "wine-home").apply { mkdirs() }
        val shm = File(root, "tmp/shm").apply { mkdirs() }
        val script = context.assets.open("runtime/desktop.py").bufferedReader().use { it.readText() }
        val mount = if (game == null) emptyArray() else {
            File(root, "game").mkdirs()
            arrayOf("-b", "${game.path}:/game")
        }
        val builder = ProcessBuilder(
            File(lib, "libproot.so").absolutePath, "--kill-on-exit", "--sysvipc", "--link2symlink",
            "-0", "-k", "6.1.0", "-r", root.path, "-b", "/dev", "-b", "${shm.path}:/dev/shm", "-b", "/proc", "-b", "/sys",
            "-b", "${home.path}:/root", *mount, "-w", "/root", "/usr/bin/env", "-i",
            "HOME=/root", "PATH=/usr/local/bin:/usr/bin:/bin", "LANG=C.UTF-8", "TMPDIR=/tmp",
            "USER=root", "TZ=UTC", "WINELOADERNOEXEC=1", "MALLOC_ARENA_MAX=2",
            *if (relayGl) arrayOf("SHIO_RELAY_GL=1") else emptyArray(),
            *if (eco) arrayOf("SHIO_ECO=1") else emptyArray(),
            if (context.packageName.endsWith(".smoke")) "SHIO_TRACE=1" else "SHIO_TRACE=0", "PYTHONDONTWRITEBYTECODE=1",
            "/usr/bin/xvfb-run", "-a", "-s", "-screen 0 ${size.w}x${size.h}x24 -noreset -nolisten tcp -extension MIT-SHM",
            "/usr/bin/python3", "-u", "-c", script
        ).directory(context.filesDir)
        builder.environment().apply {
            clear()
            put("LD_LIBRARY_PATH", lib.path)
            put("PROOT_LOADER", File(lib, "libloader.so").path)
            put("PROOT_TMP_DIR", context.cacheDir.path)
            put("PATH", "/system/bin")
        }
        return builder.start().also { process ->
            kotlin.concurrent.thread(isDaemon = true) {
                runCatching {
                    process.errorStream.bufferedReader().useLines { lines ->
                        lines.forEach { line ->
                            if (context.packageName.endsWith(".smoke"))
                                android.util.Log.d("ShioRuntime", line.take(240))
                        }
                    }
                }
            }
        }
    }
}
