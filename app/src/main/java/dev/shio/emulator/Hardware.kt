package dev.shio.emulator

enum class Family(val title: String, val chip: String, val gpu: String) {
    PAD("Xiaomi Pad 7 Pro", "Snapdragon 8s Gen 3", "Adreno 735"),
    M6_4G("POCO M6 Pro 4G", "Helio G99 Ultra", "Mali-G57"),
    M6_5G("POCO M6 Pro 5G", "Snapdragon 4 Gen 2", "Adreno 613"),
    OTHER("", "", "");

    companion object {
        fun identify(model: String, code: String, soc: String, renderer: String): Family {
            val name = model.uppercase().replace(" ", "")
            val poco = name == "POCOM6PRO"
            val hardware = "$soc $renderer".uppercase()
            return when {
                name == "XIAOMIPAD7PRO" || name in setOf("24091RPADG", "24091RPADC") ||
                    code == "muyu" -> PAD
                name == "POCOM6PRO5G" || name == "23076PC4BI" -> M6_5G
                name == "POCOM6PRO4G" || name == "2312FPCA6G" -> M6_4G
                poco && ("SM4450" in hardware || "613" in renderer || code == "sky") -> M6_5G
                poco && ("MT6789" in hardware || "G99" in hardware || "MALI" in hardware ||
                    code == "emerald") -> M6_4G
                else -> OTHER
            }
        }
    }
}

data class Device(
    val arm64: Boolean, val ramMiB: Long, val vulkan: Int,
    val family: Family = Family.OTHER, val soc: String = "", val renderer: String = ""
) {
    val gpu get() = renderer.ifBlank { family.gpu }
    val mali get() = gpu.contains("Mali", true) || gpu.contains("Immortalis", true)
    val turnipCandidate get() = family == Family.PAD && arm64 && vulkan >= 0x401000 &&
        gpu.contains("Adreno", true) && "735" in gpu
}

data class Health(val availableMiB: Long, val low: Boolean, val thermal: Int?, val batteryC: Float?) {
    val pressure get() = low || availableMiB in 1..1023 || (thermal ?: 0) >= 2
}

enum class Mode(val resolution: String, val fps: Int) {
    ECO("960×540", 30), BALANCED("1280×720", 45), PERFORMANCE("1280×720", 60)
}

fun Device.auto(health: Health? = null): Mode = when {
    !arm64 || ramMiB < 5600 || vulkan < 0x401000 || health?.pressure == true -> Mode.ECO
    family == Family.M6_4G || family == Family.M6_5G || mali -> Mode.ECO
    family == Family.PAD && turnipCandidate -> Mode.PERFORMANCE
    else -> Mode.BALANCED
}

data class Profile(val runtime: String?, val graphics: String?, val suggestedFps: Int) {
    companion object {
        fun suggest(device: Device, image: PeImage, mode: Mode = device.auto()): Profile {
            val runtime = if (!device.arm64) null else when (image.machine) {
                Machine.X64 -> "Box64 + Wine"
                Machine.X86 -> "Box64 + Wine WoW64"
                Machine.ARM64 -> "Wine ARM64"
            }
            val gfx = when {
                "d3d12.dll" in image.libraries -> "VKD3D-Proton"
                image.libraries.any { it in setOf("d3d9.dll", "d3d10.dll", "d3d11.dll") } ->
                    if (device.vulkan < 0x401000 || device.mali) "WineD3D" else "DXVK"
                else -> null
            }
            return Profile(runtime, gfx, mode.fps)
        }
    }
}
