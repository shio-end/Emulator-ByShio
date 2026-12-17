package dev.shio.emulator

import java.io.DataInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

enum class Machine(val id: Int, val label: String) {
    X86(0x14c, "x86"), X64(0x8664, "x86-64"), ARM64(0xaa64, "ARM64")
}

data class PeImage(
    val machine: Machine,
    val entryRva: Int,
    val hasImports: Boolean,
    val sampleCode: ByteArray?,
    val libraries: Set<String>
) {
    companion object {
        const val MAX_BYTES = 4 * 1024 * 1024

        // The game picker only needs executable and machine validation. Read through
        // the section table, not the import data or the first 4 MiB of every EXE.
        internal fun gameMachine(input: DataInputStream, size: Long): Machine {
            val limit = minOf(MAX_BYTES.toLong(), size).toInt()
            require(limit >= 64)
            val dos = ByteArray(64).also { input.readFully(it) }
            val header = ByteBuffer.wrap(dos).order(ByteOrder.LITTLE_ENDIAN)
            val pe = header.getInt(60)
            require(header.getShort(0).toInt() == 0x5a4d && pe in 64..limit - 24)
            input.skipBytes(pe - 64).also { require(it == pe - 64) }
            val coff = ByteArray(24).also { input.readFully(it) }
            val file = ByteBuffer.wrap(coff).order(ByteOrder.LITTLE_ENDIAN)
            val count = file.getShort(6).toInt() and 0xffff
            val optional = file.getShort(20).toInt() and 0xffff
            val rest = optional + count * 40
            require(count in 1..96 && pe + 24 + rest <= limit)
            val compact = coff.copyOf(24 + rest)
            input.readFully(compact, 24, rest)
            return parsePe(compact, 0, headersOnly = true).machine
        }

        // Inspect a bounded prefix. Missing import names are never proof of compatibility.
        fun inspect(bytes: ByteArray): PeImage {
            val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            require(bytes.size >= 64 && b.getShort(0).toInt() == 0x5a4d)
            val pe = b.getInt(60)
            require(pe in 64..bytes.size - 24)
            return parsePe(bytes, pe, headersOnly = false)
        }

        private fun parsePe(bytes: ByteArray, pe: Int, headersOnly: Boolean): PeImage {
            val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            fun word(i: Int) = b.getShort(i).toInt() and 0xffff
            fun positive(i: Int) = b.getInt(i).also { require(it >= 0) }
            require(b.getInt(pe) == 0x4550)
            val machine = Machine.entries.firstOrNull { it.id == word(pe + 4) }
                ?: error("Unsupported machine")
            require(word(pe + 22) and 0x2002 == 2) // executable, not a DLL
            val count = word(pe + 6)
            val opt = pe + 24
            val sections = opt + word(pe + 20)
            val x86 = machine == Machine.X86
            val dirs = opt + if (x86) 96 else 112
            require(count in 1..96 && sections + count * 40 <= bytes.size)
            require(sections >= dirs && word(opt) == (if (x86) 0x10b else 0x20b))
            require(word(opt + 68) in 2..3)
            val entry = positive(opt + 16)
            val n = positive(dirs - 4)
            require(n <= (sections - dirs) / 8)
            fun directory(i: Int) = if (i < n) b.getInt(dirs + i * 8) else 0
            val imports = directory(1)
            val requiresLoader = listOf(1, 9, 13, 14).any { directory(it) != 0 }
            val ranges = List(count) {
                val s = sections + it * 40
                Section(positive(s + 12), positive(s + 20), positive(s + 16),
                    b.getInt(s + 36) and 0x20000000 != 0)
            }
            val text = ranges.first { it.executable && it.contains(entry) }
            if (headersOnly) return PeImage(machine, entry, requiresLoader, null, emptySet())
            fun offset(rva: Int) = ranges.firstOrNull { it.contains(rva) }?.offset(rva)
            val names = mutableSetOf<String>()
            if (imports > 0) for (i in 0 until 128) {
                val p = offset(imports + 20 * i) ?: break
                if (p !in 0..bytes.size - 20) break
                val name = b.getInt(p + 12)
                if (name == 0) break
                val start = offset(name) ?: break
                if (start !in bytes.indices) break
                val end = (start until minOf(start + 128, bytes.size)).firstOrNull {
                    bytes[it].toInt() == 0
                } ?: continue
                names.add(String(bytes, start, end - start, Charsets.US_ASCII).lowercase())
            }
            val start = text.offset(entry)
            val code = if (!requiresLoader && machine == Machine.X64 && start in bytes.indices) {
                val length = minOf(4096, bytes.size - start, text.size - (entry - text.rva))
                bytes.copyOfRange(start, start + length)
            } else null
            return PeImage(machine, entry, requiresLoader, code, names)
        }
    }

    private data class Section(val rva: Int, val raw: Int, val size: Int, val executable: Boolean) {
        fun contains(address: Int) = address >= rva && address - rva < size
        fun offset(address: Int) = raw + (address - rva)
    }
}
