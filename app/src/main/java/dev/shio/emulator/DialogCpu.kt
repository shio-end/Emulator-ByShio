package dev.shio.emulator

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The Win64 integer ABI subset used for modal dialogs. Stops at every imported call. */
internal class DialogCpu(private val image: WinImage, var pc: Int) {
    private val regs = LongArray(16)
    private val stack = ByteBuffer.allocate(8192).order(ByteOrder.LITTLE_ENDIAN)
    private var zero: Boolean? = null
    private var overflow: Boolean? = null
    private var sp: Int
        get() = regs[4].toInt()
        set(value) {
            require(value in 0..stack.capacity())
            regs[4] = value.toLong()
        }
    init { sp = stack.capacity() - 56 }
    fun arg(i: Int) = regs[when (i) { 0 -> 1; 1 -> 2; 2 -> 8; 3 -> 9; else -> error("ABI") }].toInt()
    fun callback(message: Int, command: Int) {
        regs[1] = 1
        regs[2] = message.toLong()
        regs[8] = command.toLong()
    }
    fun argResult() = regs[0].toInt()
    fun result(n: Int) { write(0, n.toLong(), false) }
    fun translated(ptr: Int, ok: Boolean) {
        if (ptr != 0) stack.putInt(ptr, if (ok) 1 else 0)
    }

    private fun write(r: Int, v: Long, wide: Boolean) {
        if (r == 4) {
            require(v in 0L..stack.capacity().toLong())
            sp = v.toInt()
        } else regs[r] = if (wide) v else v and 0xffffffffL
    }
    private fun byte() = image.fetch(pc++)
    private fun signed() = byte().toByte().toInt()
    private fun int() = byte() or (byte() shl 8) or (byte() shl 16) or (byte() shl 24)
    private fun flags(value: Long) {
        zero = value.toInt() == 0
        overflow = value != value.toInt().toLong()
    }
    private fun branch(cond: Int, delta: Int) {
        val taken = when (cond) {
            0 -> checkNotNull(overflow)
            4 -> checkNotNull(zero)
            5 -> !checkNotNull(zero)
            else -> error("Condition")
        }
        if (taken) pc += delta
    }

    fun next(): String {
        repeat(4096) {
            val first = byte()
            val rex = if (first in 0x40..0x4f) first else 0
            val op = if (rex == 0) first else byte()
            val wide = rex and 8 != 0
            val b = (rex and 1) * 8
            val r = (rex and 4) * 2
            when (op) {
                0x90 -> Unit
                0xc3 -> return "RET"
                0xff -> {
                    require(byte() == 0x15)
                    val delta = int()
                    zero = null
                    overflow = null
                    return image.imports.getValue(pc + delta)
                }
                in 0x50..0x57 -> {
                    val value = regs[op - 0x50 + b]
                    sp -= 8
                    stack.putLong(sp, value)
                }
                in 0x58..0x5f -> {
                    val v = stack.getLong(sp)
                    sp += 8
                    write(op - 0x58 + b, v, true)
                }
                in 0xb8..0xbf -> {
                    require(!wide)
                    write(op - 0xb8 + b, int().toLong(), false)
                }
                0x8d -> {
                    val mod = byte()
                    val target = when (mod and 0xc7) {
                        5 -> { val delta = int(); pc + delta }
                        0x44 -> { require(byte() == 0x24); sp + signed() }
                        else -> error("LEA")
                    }
                    write(((mod shr 3) and 7) + r, target.toLong(), wide)
                }
                0xc7 -> {
                    require(byte() == 0x44 && byte() == 0x24)
                    val offset = sp + signed()
                    val v = int()
                    if (wide) stack.putLong(offset, v.toLong()) else stack.putInt(offset, v)
                }
                0x81, 0x83 -> {
                    val mod = byte()
                    val reg = (mod and 7) + b
                    val left = when {
                        mod >= 192 -> regs[reg].toInt()
                        mod == 0x7c && byte() == 0x24 -> stack.getInt(sp + signed())
                        else -> error("Operand")
                    }.toLong()
                    val imm = if (op == 0x81) int() else signed()
                    val kind = (mod shr 3) and 7
                    require(kind == 0 || kind == 5 || kind == 7)
                    val v = if (kind == 0) left + imm else left - imm
                    flags(v)
                    if (kind != 7) write(reg, v, wide)
                }
                0x3d -> flags(regs[0].toInt().toLong() - int())
                0x70, 0x74, 0x75 -> branch(op and 15, signed())
                0xeb, 0xe9 -> {
                    val delta = if (op == 0xeb) signed() else int()
                    pc += delta
                }
                0x99 -> resultHigh(regs[0].toInt() shr 31)
                0xf7 -> {
                    val mod = byte()
                    require(mod in 0xf8..0xff && !wide)
                    val dividend = (regs[2] shl 32) or (regs[0] and 0xffffffffL)
                    val divisor = regs[(mod and 7) + b].toInt()
                    val q = dividend / divisor
                    require(q == q.toInt().toLong())
                    result(q.toInt())
                    resultHigh((dividend % divisor).toInt())
                    zero = null
                    overflow = null
                }
                0x0f -> {
                    val sub = byte()
                    if (sub in 0x80..0x8f) branch(sub and 15, int()) else {
                        require(sub == 0xaf && !wide)
                        val mod = byte()
                        require(mod >= 192)
                        val dest = ((mod shr 3) and 7) + r
                        val value = regs[dest].toInt().toLong() * regs[(mod and 7) + b].toInt()
                        flags(value)
                        zero = null
                        write(dest, value, false)
                    }
                }
                0x89, 0x8b, 0x31, 0x01, 0x29, 0x85 -> {
                    val mod = byte()
                    require(mod >= 192)
                    val dest = (mod and 7) + b
                    val src = ((mod shr 3) and 7) + r
                    val left = regs[dest].toInt().toLong()
                    val right = regs[src].toInt().toLong()
                    when (op) {
                        0x89 -> write(dest, regs[src], wide)
                        0x8b -> write(src, regs[dest], wide)
                        0x85 -> flags(left and right)
                        else -> {
                            val v = when (op) {
                                0x31 -> left xor right
                                0x01 -> left + right
                                else -> left - right
                            }
                            flags(v)
                            write(dest, v, wide)
                        }
                    }
                }
                else -> error("Opcode")
            }
        }
        error("Instruction limit")
    }
    private fun resultHigh(v: Int) = write(2, v.toLong(), false)
}
