package dev.shio.emulator

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Test

class IndexedFramesTest {
    private fun frame(vararg batches: ByteArray): ByteArray {
        val data = ByteBuffer.allocate(20 + batches.sumOf { it.size }).order(ByteOrder.LITTLE_ENDIAN)
        data.putInt(0x39474853).putInt(800).putInt(480).putInt(0).putInt(1)
        for (batch in batches) data.put(batch)
        return data.array()
    }

    private fun batch(indices: IntArray, vertexCount: Int, mode: Int = 4, textured: Boolean = false): ByteArray {
        val stride = if (textured) 20 else 16
        val size = 84 + (if (textured) 12 else 0) + vertexCount*stride + ((indices.size+1)/2)*4
        val out = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
        out.putInt(indices.size).putInt(if (textured) 448 else 256).putInt(mode).putInt(if (textured) 33 else 0)
        repeat(16) { out.putFloat(if (it % 5 == 0) 1f else 0f) }
        if (textured) out.putInt(1).putInt(1).putInt(0x12345678)
        out.putInt(vertexCount)
        repeat(vertexCount) {
            out.putFloat(it.toFloat()).putFloat(0f).putFloat(1f)
            if (textured) out.putFloat(1f).putFloat(0f) else out.putInt(-1)
        }
        for (index in indices) out.putShort(index.toShort())
        return out.array()
    }

    private val quad = intArrayOf(0,1,2,0,2,3)
    private fun D3DFrames.accept(bytes: ByteArray) = load(bytes, bytes.size)
    private fun ByteArray.patch(offset: Int, value: Int) = clone().also {
        ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN).putInt(offset, value)
    }

    @Test fun mixedBatchesKeepAlignmentAndTextureOutsideGeometry() {
        val frames = D3DFrames()
        val strip = batch(intArrayOf(0,1,2,0,2),3,5)
        val tile = batch(quad,4,textured=true)
        val fan = batch(intArrayOf(0,1,2,3),4,6)
        frames.accept(frame(strip,tile,fan))
        val b = frames.data
        assertEquals(16+strip.size+tile.size-12+fan.size, b.limit())
        assertEquals(5, b.getInt(16))
        val middle = 16+strip.size
        assertEquals(6, b.getInt(middle))
        assertEquals(4, b.getInt(middle+80))
        for (i in quad.indices) assertEquals(quad[i], b.getShort(middle+84+80+i*2).toInt())
        assertEquals(6, b.getInt(middle+tile.size-12+8))
        assertEquals(4, frames.textures[0]!!.pixels.capacity())
    }

    @Test fun rejectInvalidIndexCountAndTruncationBeforeCommitting() {
        val frames = D3DFrames()
        val valid = frame(batch(quad,4))
        frames.accept(valid)
        val existing = ByteArray(frames.data.limit())
        frames.data.duplicate().get(existing)
        for (bad in listOf(valid.patch(100,0), valid.patch(100,Int.MAX_VALUE), valid.patch(100,-1),
                valid.patch(20,48001), valid.patch(24,512), valid.copyOf(103), valid.copyOf(104),
                valid.copyOf(valid.size-1), frame(batch(intArrayOf(0,1,4),4)),
                frame(batch(quad,4,textured=true),batch(intArrayOf(0,1,65535),3)),
                frame(batch(intArrayOf(0,1,2),3)).dropLast(2).toByteArray())) {
            assertThrows(IllegalArgumentException::class.java) { frames.accept(bad) }
            assertNull(frames.textures[0])
        }
        val copy = ByteArray(frames.data.limit())
        frames.data.duplicate().get(copy)
        assertArrayEquals(existing, copy)
    }

    @Test fun indexAboveSignedShortLimitIsCheckedAsUnsigned() {
        val frames = D3DFrames()
        frames.accept(frame(batch(intArrayOf(0,1,47999),48000)))
        assertEquals(47999,frames.data.getShort(16+84+48000*16+4).toInt() and 65535)
        assertThrows(IllegalArgumentException::class.java) {
            frames.accept(frame(batch(intArrayOf(0,1,48000),48000)))
        }
    }
}
