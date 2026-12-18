package dev.shio.emulator

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Test

class D3DFramesTest {
    private fun packet(flat: Boolean = false, mode: Int = 4, n: Int = 3): ByteBuffer {
        val data = ByteBuffer.allocate(96 + n * (if (flat) 20 else 16)).order(ByteOrder.LITTLE_ENDIAN)
        data.putInt(0x38474853).putInt(800).putInt(480).putInt(0xff123456.toInt())
            .putInt(n).putInt(if (flat) 1 else 6).putInt(mode).putInt(0)
        repeat(16) { data.putFloat(if (it % 5 == 0) 1f else 0f) }
        return data
    }

    @Test fun reuseAndValidateBothLayouts() {
        val scene = D3DFrames()
        assertFalse(scene.ready)
        var first: ByteBuffer? = null
        for (flat in listOf(true, false)) for (mode in 4..6) {
            val bytes = packet(flat, mode, if (mode == 4) 6 else 5).array()
            scene.load(bytes, bytes.size)
            assertTrue(scene.ready)
            assertTrue(scene.data.isDirect)
            assertEquals(bytes.size, scene.data.limit())
            if (first != null) assertSame(first, scene.data)
            first = scene.data
        }
    }

    @Test fun rejectInvalidPacketsBeforeChangingScene() {
        val scene = D3DFrames()
        val original = packet().array()
        scene.load(original, original.size)
        for (bad in listOf(packet().putInt(0, 1), packet().putInt(4, 0), packet().putInt(8, 8193),
            packet().putInt(16, Int.MAX_VALUE), packet().putInt(20, 63),
            packet().putInt(24, 7), packet().putFloat(32, Float.NaN),
            packet(n = 4), packet().putInt(28, 1))) {
            assertThrows(IllegalArgumentException::class.java) { scene.load(bad.array(), bad.capacity()) }
        }
        for (n in listOf(-1, 15, 17, original.size - 1, original.size + 1)) {
            assertThrows(IllegalArgumentException::class.java) { scene.load(original, n) }
        }
        val copy = ByteArray(original.size)
        scene.data.get(copy)
        assertArrayEquals(original, copy)
    }

    @Test fun capDrawCallsEvenWhenTotalBytesFit() {
        val draw = packet().array()
        val output = ByteBuffer.allocate(16 + 513 * (draw.size - 16))
        output.put(draw, 0, 16)
        repeat(513) { output.put(draw, 16, draw.size - 16) }
        val scene = D3DFrames()
        assertThrows(IllegalArgumentException::class.java) { scene.load(output.array(), output.capacity()) }
        assertFalse(scene.ready)
    }

    @Test fun samplesAreOrdinaryD3d9Executables() {
        for ((arch, type) in listOf("i686" to Machine.X86, "x86_64" to Machine.X64)) {
            val bytes = File("../tools/d3d9/SunCatcher-$arch.exe").readBytes()
            val pe = PeImage.inspect(bytes)
            assertEquals(type, pe.machine)
            assertTrue("d3d9.dll" in pe.libraries)
            assertFalse(pe.libraries.any { "shio" in it })
            val dll = File("src/main/assets/runtime/shio9-$arch.dll").readBytes()
            val header = ByteBuffer.wrap(dll).order(ByteOrder.LITTLE_ENDIAN)
            val offset = header.getInt(60)
            assertEquals(type.id, header.getShort(offset + 4).toInt() and 0xffff)
            assertTrue(header.getShort(offset + 22).toInt() and 0x2000 != 0)
        }
    }

    @Test fun meterUsesElapsedTimeAndClearsOnResume() {
        val meter = FrameCounter()
        meter.reset(125)
        repeat(30) { meter.present() }
        assertEquals(20, meter.sample(1625))
        assertEquals(0, meter.sample(2625))
        repeat(10) { meter.present() }
        meter.reset(4000)
        assertEquals(0, meter.sample(5000))
        meter.present()
        assertEquals(1, meter.sample(6000))
    }
}
