package dev.shio.emulator

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Strict subset of PE32+. Pointers are guest RVAs, never host addresses. */
internal class WinImage(bytes: ByteArray) {
    val entry: Int
    val memory: ByteBuffer
    val imports = mutableMapOf<Int, String>()
    private val executable = mutableListOf<IntRange>()

    companion object {
        const val MAX_FILE = 256 * 1024
        private val allowed = mapOf(
            "kernel32.dll" to setOf("GetModuleHandleW", "ExitProcess"),
            "user32.dll" to setOf("DialogBoxIndirectParamW", "EndDialog", "GetDlgItem",
                "GetWindowTextLengthW", "GetDlgItemInt", "SetDlgItemInt", "SetDlgItemTextW",
                "MessageBeep", "MessageBoxW", "MessageBoxA")
        )
    }

    init {
        require(bytes.size <= MAX_FILE)
        val image = PeImage.inspect(bytes)
        require(image.machine == Machine.X64)
        entry = image.entryRva
        val file = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val pe = file.getInt(60)
        val opt = pe + 24
        val size = file.getInt(opt + 56)
        require(size in 4096..1048576)
        memory = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
        val sections = opt + (file.getShort(pe + 20).toInt() and 65535)
        val occupied = mutableListOf<IntRange>()
        repeat(file.getShort(pe + 6).toInt()) { i ->
            val s = sections + i * 40
            val address = file.getInt(s + 12)
            val offset = file.getInt(s + 20)
            val length = file.getInt(s + 16)
            val extent = maxOf(length, file.getInt(s + 8))
            require(extent in 1..size && address in 1..size - extent)
            require(length in 0..bytes.size && offset in 0..bytes.size - length)
            val range = address until address + extent
            require(occupied.none { it.first <= range.last && range.first <= it.last })
            occupied += range
            bytes.copyInto(memory.array(), address, offset, offset + length)
            if (file.getInt(s + 36) and 0x20000000 != 0)
                executable += address until address + length
        }
        val dirs = file.getInt(opt + 108)
        fun directory(index: Int) = if (index < dirs) file.getInt(opt + 112 + 8 * index) else 0
        require(directory(9) == 0 && directory(13) == 0 && directory(14) == 0)
        var p = directory(1)
        require(p > 0)
        var descriptors = 0
        while (memory.getInt(p + 12) != 0) {
            require(++descriptors <= 8)
            val dll = string(memory.getInt(p + 12), false, 64).lowercase()
            val functions = requireNotNull(allowed[dll])
            val iat = memory.getInt(p + 16)
            val lookup = memory.getInt(p).takeIf { it != 0 } ?: iat
            var i = 0
            while (true) {
                val ptr = memory.getLong(lookup + i * 8)
                if (ptr == 0L) break
                require(i < 48 && ptr in 1L until size.toLong())
                val name = string(ptr.toInt() + 2, false, 80)
                require(name in functions && iat in 1..size - 8 * (i + 1))
                require(imports.put(iat + i * 8, name) == null)
                i++
            }
            p += 20
        }
        require(imports.values.any { it.startsWith("MessageBox") || it == "DialogBoxIndirectParamW" })
    }

    fun fetch(pc: Int): Int {
        require(executable.any { pc in it })
        return memory.get(pc).toInt() and 255
    }

    fun string(start: Int, wide: Boolean = true, limit: Int = 512): String {
        if (start == 0) return ""
        val unit = if (wide) 2 else 1
        for (i in 0..limit) {
            val at = start + unit * i
            if (memory.get(at).toInt() == 0 && (!wide || memory.get(at + 1).toInt() == 0)) {
                return String(memory.array(), start, i * unit,
                    if (wide) Charsets.UTF_16LE else Charsets.US_ASCII)
            }
        }
        error("Unterminated guest string")
    }

    fun dialog(start: Int): WinDialog {
        var pos = start
        fun word() = (memory.getShort(pos).toInt() and 65535).also { pos += 2 }
        fun dword() = memory.getInt(pos).also { pos += 4 }
        fun label() = string(pos, limit = 128).also { pos += (it.length + 1) * 2 }
        val style = dword()
        dword()
        val count = word()
        require(count in 1..32)
        pos += 8
        require(word() == 0 && word() == 0)
        val title = label()
        if (style and 64 != 0) { word(); label() }
        val controls = List(count) {
            pos = (pos + 3) and -4
            val flags = dword()
            dword()
            val x = word()
            val y = word()
            val width = word()
            val height = word()
            val id = word()
            require(word() == 65535)
            val type = word()
            require(type in 128..130 && width in 1..1024 && height in 1..1024)
            val text = label()
            require(word() == 0)
            Control(id, type, flags, x, y, width, height, text)
        }
        require(controls.map { it.id }.distinct().size == count)
        return WinDialog(title, controls)
    }
}

internal data class WinDialog(val title: String, val controls: List<Control>)
internal data class Control(val id: Int, val type: Int, val style: Int, val x: Int, val y: Int,
                            val width: Int, val height: Int, var text: String) {
    val multiline get() = type == 129 && style and 4 != 0
}
