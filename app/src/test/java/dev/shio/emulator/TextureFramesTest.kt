package dev.shio.emulator

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Test

class TextureFramesTest {
    private fun frame(vararg packets: ByteArray, live: Int = 1): ByteArray {
        val buffer = ByteBuffer.allocate(20 + packets.sumOf { it.size }).order(ByteOrder.LITTLE_ENDIAN)
        buffer.putInt(0x39474853).putInt(800).putInt(480).putInt(0).putInt(live)
        for (p in packets) buffer.put(p)
        return buffer.array()
    }

    private fun batch(upload: Boolean, slot: Int = 1, w: Int = 2, h: Int = 1, color: Int = 42,
                      flags: Int = 192): ByteArray {
        val extra = if (upload) 8 + 4*w*h else 0
        val step = when (flags and 193) {
            64 -> 24
            65 -> 28
            193 -> 24
            else -> 20
        }
        val buffer = ByteBuffer.allocate(80 + extra + step*3).order(ByteOrder.LITTLE_ENDIAN)
        buffer.putInt(3).putInt(flags).putInt(4).putInt(slot or (if (upload) 32 else 0))
        repeat(16) { buffer.putFloat(if (it % 5 == 0) 1f else 0f) }
        if (upload) {
            buffer.putInt(w).putInt(h)
            repeat(w*h) { buffer.putInt(color) }
        }
        buffer.putFloat(0.75f)
        return buffer.array()
    }

    private fun D3DFrames.accept(bytes: ByteArray) = load(bytes, bytes.size)

    @Test fun uploadSurvivesSkippedFramesAndLiveUnboundSlots() {
        val frames = D3DFrames()
        frames.accept(frame(batch(true)))
        val pixels = frames.textures[0]!!
        val data = frames.data
        assertEquals(16+80+60, data.limit())
        assertEquals(0.75f, data.getFloat(96), 0f)
        frames.accept(frame())
        frames.accept(frame(batch(false)))
        assertTrue(pixels.dirty)
        pixels.dirty = false
        frames.accept(frame(batch(false)))
        assertFalse(pixels.dirty)
        assertSame(pixels, frames.textures[0])
        frames.accept(frame(batch(true, color=91)))
        assertTrue(pixels.dirty)
        assertSame(pixels, frames.textures[0])
        assertEquals(91, pixels.pixels.order(ByteOrder.LITTLE_ENDIAN).getInt(0))
        assertSame(data, frames.data)
        frames.accept(frame(live=0))
        assertNull(frames.textures[0])
        assertThrows(IllegalArgumentException::class.java) { frames.accept(frame(batch(false))) }
    }

    @Test fun multipleBindingsAndIndependentVertexLayouts() {
        val frames = D3DFrames()
        val packet = frame(batch(true, flags=64), batch(false, flags=65),
            batch(true, slot=16, flags=193), batch(false), live=0x8001)
        frames.accept(packet)
        assertEquals(16 + 4*80 + 3*(24+28+24+20), frames.data.limit())
        assertNotSame(frames.textures[0], frames.textures[15])
        frames.accept(frame(batch(false, slot=16), live=0x8000))
        assertNull(frames.textures[0])
        assertNotNull(frames.textures[15])
    }

    @Test fun rejectMalformedFramesWithoutCorruptingCacheOrLastDraw() {
        val frames = D3DFrames()
        frames.accept(frame(batch(true)))
        val pixels = frames.textures[0]!!
        pixels.dirty = false
        val original = frames.data.duplicate()
        val copy = ByteArray(original.remaining())
        original.get(copy)
        val update = batch(true, color=7)
        for (bad in listOf(frame(batch(true,w=0)), frame(batch(true,h=257)),
            frame(batch(true,w=257)), frame(batch(true,slot=17)), frame(batch(true,slot=0)),
            frame(batch(false,slot=2),live=3), frame(batch(true), live=0),
            frame(live=-1), frame(update,update), frame(batch(false),update),
            frame(batch(true,flags=128)), frame(update, ByteArray(7)),
            frame(update).dropLast(1).toByteArray(), frame(update).copyOf(105))) {
            assertThrows(IllegalArgumentException::class.java) { frames.accept(bad) }
        }
        assertFalse(pixels.dirty)
        assertEquals(42, pixels.pixels.order(ByteOrder.LITTLE_ENDIAN).getInt(0))
        val after = ByteArray(frames.data.remaining())
        frames.data.get(after)
        assertArrayEquals(copy, after)
    }

    @Test fun largeTextureBytesStayOutOfTheVertexBuffer() {
        val frames = D3DFrames()
        frames.accept(frame(batch(true, w=256, h=256)))
        assertEquals(65536, frames.data.capacity())
        assertEquals(262144, frames.textures[0]!!.pixels.capacity())
        frames.accept(frame(batch(true,w=1,h=2)))
        assertEquals(8, frames.textures[0]!!.pixels.capacity())
    }
}
