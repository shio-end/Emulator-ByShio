package dev.shio.emulator

import java.io.File
import java.io.OutputStream
import java.security.MessageDigest
import java.util.Properties
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Private host metadata and reserved runtime directories. No Wine files are initialized here. */
class Workspace private constructor(val dir: File, val name: String, val image: PeImage,
                                    val windowsFile: ByteArray?, val source: String) {
    val id get() = dir.name
    val badge get() = id.take(8)
    private val record get() = File(dir, "profile.properties")
    var override: Mode? = null
        private set

    fun mode(device: Device, health: Health): Mode =
        if (health.pressure) Mode.ECO else override ?: device.auto(health)

    fun save(device: Device, health: Health, selected: Mode? = override) {
        val mode = if (health.pressure) Mode.ECO else selected ?: device.auto(health)
        val plan = Profile.suggest(device, image, mode)
        val props = Properties().apply {
            setProperty("name", name)
            setProperty("machine", image.machine.name)
            setProperty("preference", selected?.name ?: "AUTO")
            setProperty("mode", mode.name)
            setProperty("resolution", mode.resolution)
            setProperty("fps", mode.fps.toString())
            setProperty("runtime", plan.runtime ?: "unsupported")
            setProperty("graphics", plan.graphics ?: "unknown")
        }
        val tmp = File.createTempFile("profile", ".tmp", dir)
        try {
            tmp.outputStream().use { props.store(it, "Shio 0.3") }
            check(tmp.renameTo(record))
            override = selected
        } finally {
            tmp.delete()
        }
    }

    // Only fixed names, generated IDs and numeric settings go into the external kit.
    fun export(out: OutputStream, mode: Mode, script: ByteArray, demo: ByteArray) {
        require(image.machine != Machine.ARM64)
        ZipOutputStream(out).use { zip ->
            fun add(path: String, data: ByteArray) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(data)
                zip.closeEntry()
            }
            add("run.sh", script)
            add("sum.exe", demo)
            add("profile.txt", "$id\n${mode.fps}\n${mode.resolution.replace('×', 'x')}\n".toByteArray())
        }
    }

    companion object {
        fun prepare(root: File, source: String, name: String, bytes: ByteArray,
                    device: Device, health: Health): Workspace {
            val image = PeImage.inspect(bytes)
            val hash = MessageDigest.getInstance("SHA-256")
            hash.update(source.toByteArray())
            hash.update(0)
            val id = hash.digest(bytes).joinToString("") { "%02x".format(it) }
            val dir = File(root, id)
            for (part in listOf("prefix", "cache")) {
                val child = File(dir, part)
                check(child.isDirectory || child.mkdirs() || child.isDirectory)
            }
            val ws = Workspace(dir, name, image, bytes.takeIf {
                it.size <= WinImage.MAX_FILE && image.machine == Machine.X64 &&
                    "user32.dll" in image.libraries
            }, source)
            if (ws.record.isFile) {
                val props = Properties().apply { ws.record.inputStream().use { load(it) } }
                ws.override = Mode.entries.find { it.name == props.getProperty("preference") }
            }
            ws.save(device, health)
            return ws
        }

        fun list(root: File) = root.listFiles().orEmpty().filter {
            it.isDirectory && it.name.matches(Regex("[a-f0-9]{64}"))
        }.sortedByDescending { File(it, "profile.properties").lastModified() }.map { dir ->
            val props = Properties()
            runCatching { File(dir, "profile.properties").inputStream().use { props.load(it) } }
            val title = props.getProperty("name", "PE")
            val mode = props.getProperty("preference", "AUTO")
            dir to "$title  ·  $mode  ·  ${dir.name.take(8)}"
        }
    }
}
