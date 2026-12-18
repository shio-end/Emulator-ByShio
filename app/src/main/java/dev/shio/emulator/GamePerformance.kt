package dev.shio.emulator

/** Keep desktop dimensions fixed during play. Change pacing without restarting Wine. */
internal enum class GameMemory {
    AUTO, LOW, STANDARD;

    fun compact(device: Device, health: Health) = when (this) {
        LOW -> true
        STANDARD -> false
        AUTO -> device.auto(health) == Mode.ECO
    }

    companion object {
        const val KEY = "game_memory"
        fun read(value: String?) = entries.find { it.name == value } ?: AUTO
    }
}

internal class GamePerformance(eco: Boolean) {
    private val normal = if (eco) 50L else 33L
    private var goodSamples = 0
    var delay = normal
        private set

    fun sample(health: Health): Long {
        val target = when {
            health.low || health.availableMiB in 1..511 || (health.thermal ?: 0) >= 3 -> 100L
            health.pressure -> 66L
            else -> normal
        }
        if (target >= delay) {
            goodSamples = 0
            delay = target
        } else if (++goodSamples >= 3) {
            delay = maxOf(target, if (delay == 100L) 66L else normal)
            goodSamples = 0
        }
        return delay
    }
}
