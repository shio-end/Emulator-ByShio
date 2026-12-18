package dev.shio.emulator

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Private transport for the fixed-function D3D9 subset, never GL code from the guest. */
internal class D3DFrames {
    var data = ByteBuffer.allocateDirect(0)
        private set
    var ready = false
        private set

    fun load(bytes: ByteArray, length: Int) {
        require(length in 16..minOf(bytes.size, 1048576))
        val source = ByteBuffer.wrap(bytes, 0, length).order(ByteOrder.LITTLE_ENDIAN)
        require(source.int == 0x38474853 && source.int in 1..8192 && source.int in 1..8192)
        var offset = 16
        var batches = 0
        while (offset < length) {
            require(++batches <= 512 && length - offset >= 80)
            val count = source.getInt(offset)
            val flags = source.getInt(offset + 4)
            val mode = source.getInt(offset + 8)
            require(flags in 0..47 && mode in 4..6 && count in 3..48000)
            require(mode != 4 || count % 3 == 0)
            require(source.getInt(offset + 12) == 0)
            for (i in 0..15) require(source.getFloat(offset + 16 + 4*i).isFinite())
            val stride = if (flags and 1 == 0) 16 else 20
            offset += 80 + stride * count
            require(offset <= length)
        }
        if (data.capacity() < length) {
            data = ByteBuffer.allocateDirect(maxOf(length, 256 * 1024)).order(ByteOrder.nativeOrder())
        }
        data.clear()
        data.put(bytes, 0, length)
        data.flip()
        ready = true
    }
}
