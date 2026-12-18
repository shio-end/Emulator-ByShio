package dev.shio.emulator

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Uploaded pixels outlive individual frames, including frames skipped by the GL thread. */
internal class D3DFrames {
    class Texture(val width: Int, val height: Int) {
        val pixels: ByteBuffer = ByteBuffer.allocateDirect(width * height * 4)
        var dirty = true
    }

    val textures = arrayOfNulls<Texture>(16)
    var data = ByteBuffer.allocateDirect(0)
        private set
    var ready = false
        private set

    companion object {
        const val INDEXED = 256
        fun indexBytes(count: Int) = (count * 2 + 3) and -4

        fun stride(flags: Int) = (if (flags and 1 == 0) 12 else 16) +
            (if (flags and 128 == 0) 4 else 0) + (if (flags and 64 != 0) 8 else 0)
    }

    // A packed draw contains a vertex count, interleaved vertices and local
    // unsigned 16-bit indices. Four-byte alignment keeps the next draw aligned.
    private fun geometry(source: ByteBuffer, start: Int, flags: Int, count: Int, validate: Boolean): Int {
        val step = stride(flags)
        if (flags and INDEXED == 0) return count * step
        require(source.limit() - start >= 4)
        val vertices = source.getInt(start)
        require(vertices in 1..48000)
        val indices = start + 4 + vertices * step
        val end = indices + indexBytes(count)
        require(end <= source.limit())
        if (validate) {
            for (i in 0 until count) {
                val index = source.getShort(indices + 2*i).toInt() and 0xffff
                require(index < vertices)
            }
        }
        return end - start
    }

    fun load(bytes: ByteArray, length: Int) {
        require(length in 16..minOf(bytes.size, 1048576))
        val source = ByteBuffer.wrap(bytes, 0, length).order(ByteOrder.LITTLE_ENDIAN)
        val tag = source.int
        val legacy = tag == 0x38474853
        require(legacy || (tag == 0x39474853 && length >= 20))
        require(source.int in 1..8192 && source.int in 1..8192)
        val live = if (legacy) 0 else source.getInt(16)
        require(live in 0..65535)
        val start = if (legacy) 16 else 20
        var offset = start
        var batches = 0
        var sampled = 0
        var compact = 16
        // Validate the complete frame before changing the displayed scene or any cache entry.
        while (offset < length) {
            require(++batches <= 512 && length - offset >= 80)
            val count = source.getInt(offset)
            val flags = source.getInt(offset + 4)
            val mode = source.getInt(offset + 8)
            val binding = source.getInt(offset + 12)
            require(flags in 0..511 && flags and 48 != 48 && flags and 192 != 128)
            require(mode in 4..6 && count in 3..48000 && (mode != 4 || count % 3 == 0))
            if (legacy) require(flags <= 47 && binding == 0)
            for (i in 0..15) require(source.getFloat(offset + 16 + 4*i).isFinite())
            offset += 80
            if (binding != 0) {
                val slot = (binding and 31) - 1
                require(flags and 64 != 0 && binding in 1..4095 && slot in textures.indices)
                val bit = 1 shl slot
                require(live and bit != 0)
                if (binding and 32 != 0) {
                    require(sampled and bit == 0 && length - offset >= 8)
                    val w = source.getInt(offset)
                    val h = source.getInt(offset + 4)
                    require(w in 1..256 && h in 1..256)
                    offset += 8 + w*h*4
                } else require(sampled and bit != 0 || textures[slot] != null)
                sampled = sampled or bit
            }
            val size = geometry(source, offset, flags, count, true)
            compact += 80 + size
            offset += size
            require(offset <= length)
        }
        for (i in textures.indices) if (live and (1 shl i) == 0) textures[i] = null
        if (data.capacity() < compact) {
            data = ByteBuffer.allocateDirect(maxOf(Integer.highestOneBit(compact - 1) * 2, 65536))
                .order(ByteOrder.nativeOrder())
        }
        data.clear()
        data.put(bytes, 0, 16)
        offset = start
        while (offset < length) {
            val flags = source.getInt(offset + 4)
            val count = source.getInt(offset)
            val binding = source.getInt(offset + 12)
            data.put(bytes, offset, 80)
            offset += 80
            if (binding and 32 != 0) {
                val slot = (binding and 31) - 1
                val w = source.getInt(offset)
                val h = source.getInt(offset + 4)
                val texture = textures[slot]?.takeIf { it.width == w && it.height == h }
                    ?: Texture(w, h).also { textures[slot] = it }
                texture.pixels.clear()
                texture.pixels.put(bytes, offset + 8, w*h*4)
                texture.pixels.flip()
                texture.dirty = true
                offset += 8 + w*h*4
            }
            val size = geometry(source, offset, flags, count, false)
            data.put(bytes, offset, size)
            offset += size
        }
        data.flip()
        ready = true
    }
}
