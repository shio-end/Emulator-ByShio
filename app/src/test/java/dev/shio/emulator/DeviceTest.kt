package dev.shio.emulator

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream

class DeviceTest {
    @get:Rule val temp = TemporaryFolder()
    private val pad = Device(true, 7400, 0x403000, Family.PAD, "SM8635", "Adreno (TM) 735")
    private val normal = Health(3200, false, 0, 32f)
    private val bytes = File("src/main/assets/sum.pe").readBytes()

    @Test fun modelsAndAmbiguity() {
        fun detect(model: String, code: String = "", soc: String = "", gpu: String = "") =
            Family.identify(model, code, soc, gpu)
        assertEquals(Family.PAD, detect("24091RPADG"))
        assertEquals(Family.PAD, detect("Xiaomi Pad 7 Pro"))
        assertEquals(Family.PAD, detect("tablet", "muyu"))
        assertEquals(Family.M6_4G, detect("2312FPCA6G"))
        assertEquals(Family.M6_4G, detect("POCO M6 Pro", gpu = "Mali-G57 MC2"))
        assertEquals(Family.M6_5G, detect("23076PC4BI"))
        assertEquals(Family.M6_5G, detect("POCO M6 Pro", soc = "SM4450"))
        assertEquals(Family.OTHER, detect("POCO M6 Pro"))
        assertEquals(Family.OTHER, detect("Redmi", "emerald"))
    }

    @Test fun padAndPocoProfiles() {
        assertTrue(pad.turnipCandidate)
        assertEquals(Mode.PERFORMANCE, pad.auto(normal))
        assertEquals("1280×720", pad.auto().resolution)
        val mali = pad.copy(family = Family.M6_4G, renderer = "Mali-G57 MC2")
        val poco5 = pad.copy(family = Family.M6_5G, renderer = "Adreno (TM) 613")
        for (poco in listOf(mali, poco5)) {
            assertFalse(poco.turnipCandidate)
            assertEquals(Mode.ECO, poco.auto())
            assertEquals("960×540", poco.auto().resolution)
            assertEquals(30, poco.auto().fps)
        }
        val game = PeImage.inspect(bytes).copy(libraries = setOf("d3d11.dll"))
        assertEquals("WineD3D", Profile.suggest(mali, game).graphics)
        assertEquals("DXVK", Profile.suggest(pad, game).graphics)
        assertFalse(pad.copy(renderer = "Mali").turnipCandidate)
        assertEquals(Mode.ECO, pad.copy(vulkan = 0).auto())
    }

    @Test fun healthLimits() {
        assertEquals(Mode.ECO, pad.auto(normal.copy(thermal = 2)))
        assertEquals(Mode.ECO, pad.auto(normal.copy(low = true)))
        assertEquals(Mode.ECO, pad.auto(normal.copy(availableMiB = 750)))
        assertEquals(Mode.PERFORMANCE, pad.auto(normal.copy(thermal = null, batteryC = null)))
    }

    private fun prepare(uri: String, data: ByteArray = bytes) =
        Workspace.prepare(temp.root, uri, "../game.exe", data, pad, normal)

    @Test fun separateFoldersAndRestore() {
        val first = prepare("content://a")
        val second = prepare("content://b")
        assertNotEquals(first.id, second.id)
        assertEquals(temp.root, first.dir.parentFile)
        assertTrue(File(first.dir, "prefix").isDirectory)
        assertTrue(File(first.dir, "cache").isDirectory)
        first.save(pad, normal, Mode.BALANCED)
        val restored = prepare("content://a")
        assertEquals(Mode.BALANCED, restored.mode(pad, normal))
        assertEquals(Mode.ECO, restored.mode(pad, normal.copy(thermal = 3)))
        assertEquals(Mode.BALANCED, restored.mode(pad, normal))
        assertNull(second.override)
        assertEquals(2, Workspace.list(temp.root).size)
        assertNotEquals(first.id, prepare("content://a", bytes + 0.toByte()).id)
    }

    @Test fun invalidDoesNotCreateFolders() {
        assertTrue(runCatching { prepare("bad", byteArrayOf(0)) }.isFailure)
        assertTrue(temp.root.listFiles()!!.isEmpty())
    }

    @Test fun exportOnlyGeneratedContent() {
        val ws = prepare("content://private")
        val out = ByteArrayOutputStream()
        val script = File("src/main/assets/run.sh").readBytes()
        ws.export(out, Mode.ECO, script, bytes)
        val files = mutableMapOf<String, ByteArray>()
        ZipInputStream(out.toByteArray().inputStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                files[entry.name] = zip.readBytes()
            }
        }
        assertEquals(setOf("run.sh", "profile.txt", "sum.exe"), files.keys)
        assertEquals("${ws.id}\n30\n960x540\n", files.getValue("profile.txt").decodeToString())
        assertArrayEquals(script, files["run.sh"])
        assertArrayEquals(bytes, files["sum.exe"])
    }

    @Test fun factorialAndFlags() {
        val pe = PeImage.inspect(File("src/main/assets/factorial.pe").readBytes())
        val r = MicroCpu.run(pe.sampleCode!!)
        assertEquals(MicroCpu.Stop.RETURN, r.stop)
        assertEquals(720, r.eax)
        assertEquals(21, r.steps)
        val undefined = requireNotNull(pe.sampleCode).copyOf().apply { this[13] = 0x74 }
        assertEquals(MicroCpu.Stop.UNINITIALIZED, MicroCpu.run(undefined).stop)
        assertEquals(MicroCpu.Stop.UNSUPPORTED, MicroCpu.run(byteArrayOf(-1, 0)).stop)
    }
}
