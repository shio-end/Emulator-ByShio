package dev.shio.emulator

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Test

class GamePerformanceTest {
    private val cool = Health(3200, false, 0, null)
    private val pad = Device(true, 8192, 0x401000, Family.PAD)

    @Test fun compactDefaultsAndOverrides() {
        assertFalse(GameMemory.AUTO.compact(pad, cool))
        assertTrue(GameMemory.AUTO.compact(pad, cool.copy(availableMiB = 768)))
        for (family in listOf(Family.M6_4G, Family.M6_5G)) {
            val poco = pad.copy(family = family)
            assertTrue(GameMemory.AUTO.compact(poco, cool))
            assertFalse(GameMemory.STANDARD.compact(poco, cool))
        }
        assertTrue(GameMemory.LOW.compact(pad, cool))
        assertEquals(GameMemory.AUTO, GameMemory.read(null))
        assertEquals(GameMemory.AUTO, GameMemory.read("unknown"))
        assertEquals(GameMemory.LOW, GameMemory.read("LOW"))
    }

    @Test fun throttleImmediatelyRecoverInSteps() {
        val pace = GamePerformance(false)
        assertEquals(33L, pace.sample(cool))
        assertEquals(66L, pace.sample(cool.copy(availableMiB = 900)))
        assertEquals(100L, pace.sample(cool.copy(thermal = 3)))
        repeat(2) { assertEquals(100L, pace.sample(cool)) }
        assertEquals(100L, pace.sample(cool.copy(low = true)))
        repeat(2) { assertEquals(100L, pace.sample(cool)) }
        assertEquals(66L, pace.sample(cool))
        repeat(2) { assertEquals(66L, pace.sample(cool)) }
        assertEquals(33L, pace.sample(cool))
    }

    @Test fun ecoDoesNotExceedItsBaseline() {
        val pace = GamePerformance(true)
        assertEquals(50L, pace.delay)
        assertEquals(100L, pace.sample(cool.copy(availableMiB = 511)))
        repeat(6) { pace.sample(cool) }
        assertEquals(50L, pace.delay)
        assertEquals(66L, pace.sample(cool.copy(thermal = 2)))
        assertThrows(IllegalArgumentException::class.java) { WineChannel().setPacing(0) }
    }

    private fun packet(sky: Int, flat: Int, mesh: Int) = ByteBuffer
        .allocate(12 + 6 * 20 + 3 * 16).order(ByteOrder.LITTLE_ENDIAN)
        .putInt(sky).putInt(flat).putInt(mesh).array()

    @Test fun sceneIsReusedAndLimitedToValidTriangles() {
        val scene = RelayGeometry()
        val input = packet(3, 6, 3)
        scene.load(input, input.size)
        val first = scene.vertices
        assertTrue(first.isDirect)
        input[12] = 25
        scene.load(input, input.size)
        assertSame(first, scene.vertices)
        assertEquals(25, scene.vertices[0].toInt())
        assertEquals(input.size - 12, scene.vertices.limit())
        for (bad in listOf(packet(9, 6, 3), packet(1, 6, 3), packet(3, 6, 2),
            packet(3, Int.MAX_VALUE, 3), packet(3, 6, -3), input.copyOf(11), input.copyOf(20))) {
            assertThrows(IllegalArgumentException::class.java) { scene.load(bad, bad.size) }
        }
        assertEquals(3, scene.mesh)
        assertSame(first, scene.vertices)
    }
}
