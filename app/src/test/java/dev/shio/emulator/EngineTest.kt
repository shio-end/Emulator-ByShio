package dev.shio.emulator

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class EngineTest {
    private fun sample(vararg fields: Pair<Int, Int>): ByteArray {
        val bytes = File("src/main/assets/sum.pe").readBytes()
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        fields.forEach { (offset, value) -> b.putInt(offset, value) }
        return bytes
    }

    private fun run(vararg bytes: Int) = MicroCpu.run(ByteArray(bytes.size) { bytes[it].toByte() })

    @Test fun fullSample() {
        val pe = PeImage.inspect(sample())
        assertEquals(Machine.X64, pe.machine)
        assertEquals(4096, pe.entryRva)
        val result = MicroCpu.run(pe.sampleCode!!)
        assertEquals(MicroCpu.Stop.RETURN, result.stop)
        assertEquals(55, result.eax)
        assertEquals(33, result.steps)
    }

    @Test fun incompleteHeaders() {
        val bytes = sample()
        for (n in 0 until 432)
            assertTrue(runCatching { PeImage.inspect(bytes.copyOf(n)) }.isFailure)
    }

    @Test fun rejectMalformedImages() {
        for (field in listOf(0 to 0, 60 to Int.MAX_VALUE, 128 to 0, 132 to 0,
                150 to 0x2022, 152 to 0x10b, 168 to 0, 260 to 99, 428 to 0)) {
            assertTrue(field.toString(), runCatching { PeImage.inspect(sample(field)) }.isFailure)
        }
    }

    @Test fun noCodeForMissingBytesOrDependentImages() {
        assertNull(PeImage.inspect(sample(412 to Int.MAX_VALUE)).sampleCode)
        for (idx in listOf(1, 9, 13, 14))
            assertNull(PeImage.inspect(sample(264 + idx * 8 to 0x1040)).sampleCode)
    }

    @Test fun recognize32BitAndArm() {
        val x86 = PeImage.inspect(sample(132 to 0x1014c, 152 to 0x10b))
        assertEquals(Machine.X86, x86.machine)
        assertNull(x86.sampleCode)
        val arm = PeImage.inspect(sample(132 to 0x1aa64))
        assertEquals(Machine.ARM64, arm.machine)
        assertNull(arm.sampleCode)
    }

    @Test fun directXProfile() {
        val bytes = sample(272 to 0x1040, 276 to 40, 588 to 0x1080)
        "D3D11.DLL".toByteArray().copyInto(bytes, 640)
        val pe = PeImage.inspect(bytes)
        val device = Device(true, 8192, 0x403000)
        assertEquals(Profile("Box64 + Wine", "DXVK", 60), Profile.suggest(device, pe))
        val d12 = pe.copy(libraries = setOf("d3d12.dll"))
        assertEquals("VKD3D-Proton", Profile.suggest(device, d12).graphics)
        assertEquals(30, Profile.suggest(device.copy(ramMiB = 2048), pe).suggestedFps)
        assertNull(Profile.suggest(device.copy(arm64 = false), pe).runtime)
    }

    @Test fun boundedExecution() {
        val loop = run(0xeb, 0xfe)
        assertEquals(MicroCpu.Stop.LIMIT, loop.stop)
        assertEquals(10_000, loop.steps)
        assertEquals(MicroCpu.Stop.OUT_OF_RANGE, run(0xb8, 1).stop)
        assertEquals(MicroCpu.Stop.OUT_OF_RANGE, run(0xeb, 0x80).stop)
    }

    @Test fun rejectUnknownStateAndMemory() {
        assertEquals(MicroCpu.Stop.UNINITIALIZED, run(0xc3).stop)
        assertEquals(MicroCpu.Stop.UNINITIALIZED, run(0x75, 0).stop)
        assertEquals(MicroCpu.Stop.UNSUPPORTED, run(0x89, 0x00).stop)
        assertEquals(MicroCpu.Stop.UNSUPPORTED, run(0x0f, 0x05).stop)
    }

    @Test fun signedImmediateAndWraparound() {
        assertEquals(-1, run(0x31, 0xc0, 0x83, 0xc0, 0xff, 0xc3).eax)
        val result = run(0xb8, 255, 255, 255, 255, 5, 1, 0, 0, 0, 0x74, 1, 0xcc, 0xc3)
        assertEquals(MicroCpu.Stop.RETURN, result.stop)
        assertEquals(0, result.eax)
    }
}
