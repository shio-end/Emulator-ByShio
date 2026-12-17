package dev.shio.emulator

/**
 * An educational register-only x86-64 interpreter. All operations use 32-bit
 * operands. RET ends the experiment. No native code, guest memory or system calls.
 */
object MicroCpu {
    enum class Stop { RETURN, UNSUPPORTED, OUT_OF_RANGE, LIMIT, UNINITIALIZED }
    data class Result(val stop: Stop, val eax: Int, val steps: Int, val offset: Int)

    fun run(code: ByteArray): Result {
        val regs = IntArray(8)
        val known = BooleanArray(8)
        var zero: Boolean? = null
        var pc = 0
        var steps = 0
        var start = 0
        fun result(stop: Stop) = Result(stop, regs[0], steps, start)
        fun byte() = code[pc++].toInt() and 255
        fun immediate() = byte() or (byte() shl 8) or (byte() shl 16) or (byte() shl 24)
        fun assign(r: Int, value: Int) {
            regs[r] = value
            known[r] = true
        }

        try {
            while (steps < 10_000) {
                start = pc
                steps++
                when (val op = byte()) {
                    0x90 -> Unit
                    0xc3 -> return result(if (known[0]) Stop.RETURN else Stop.UNINITIALIZED)
                    in 0xb8..0xbf -> assign(op - 0xb8, immediate())
                    0x74, 0x75, 0xeb -> {
                        val delta = code[pc++].toInt()
                        if (op != 0xeb && zero == null) return result(Stop.UNINITIALIZED)
                        if (op == 0xeb || zero == (op == 0x74)) pc += delta
                    }
                    0x05, 0x2d, 0x3d -> {
                        if (!known[0]) return result(Stop.UNINITIALIZED)
                        val arg = immediate()
                        val value = if (op == 0x05) regs[0] + arg else regs[0] - arg
                        zero = value == 0
                        if (op != 0x3d) assign(0, value)
                    }
                    0x0f -> {
                        if (byte() != 0xaf) return result(Stop.UNSUPPORTED)
                        val mod = byte()
                        if (mod < 0xc0) return result(Stop.UNSUPPORTED)
                        val dest = (mod shr 3) and 7
                        val src = mod and 7
                        if (!known[dest] || !known[src]) return result(Stop.UNINITIALIZED)
                        assign(dest, regs[dest] * regs[src])
                        zero = null // IMUL leaves ZF undefined
                    }
                    0xff -> {
                        val mod = byte()
                        if (mod !in 0xc0..0xcf) return result(Stop.UNSUPPORTED)
                        val dest = mod and 7
                        if (!known[dest]) return result(Stop.UNINITIALIZED)
                        assign(dest, regs[dest] + if (mod < 0xc8) 1 else -1)
                        zero = regs[dest] == 0
                    }
                    0x01, 0x29, 0x31, 0x89, 0x83 -> {
                        val mod = byte()
                        if (mod < 0xc0) return result(Stop.UNSUPPORTED)
                        val dest = mod and 7
                        val src = (mod shr 3) and 7
                        if (op == 0x89) {
                            if (!known[src]) return result(Stop.UNINITIALIZED)
                            assign(dest, regs[src])
                            continue
                        }
                        val clear = op == 0x31 && src == dest
                        if (!clear && (!known[dest] || (op != 0x83 && !known[src])))
                            return result(Stop.UNINITIALIZED)
                        val left = regs[dest]
                        val right = if (op == 0x83) code[pc++].toInt() else regs[src]
                        val value = when {
                            op == 0x31 -> left xor right
                            op == 0x01 || op == 0x83 && src == 0 -> left + right
                            op == 0x29 || op == 0x83 && (src == 5 || src == 7) -> left - right
                            else -> return result(Stop.UNSUPPORTED)
                        }
                        zero = value == 0
                        if (op != 0x83 || src != 7) assign(dest, value)
                    }
                    else -> return result(Stop.UNSUPPORTED)
                }
            }
            return result(Stop.LIMIT)
        } catch (_: IndexOutOfBoundsException) {
            return result(Stop.OUT_OF_RANGE)
        }
    }
}
