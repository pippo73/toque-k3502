package app.toque.core.recipes

import app.toque.core.robot.RobotProfiles

/**
 * K3502: recipe steps written for a robot's own programs (Turbo, knead, steam... of the Monsieur
 * Cuisine robots) become manual steps the K3502 can run, close to what the program does. On other
 * robots, and for steps the robot has, nothing changes.
 */
object K3502Steps {
    /** Turbo: each pulse becomes 2 s at speed 10, at most [TURBO_MAX_S]. */
    const val TURBO_S_PER_PULSE = 2
    const val TURBO_MAX_S = 10
    /** Speeds from 8 are limited to 2 minutes on the K3502. */
    private const val FAST_MAX_S = 120

    /** [r] with its steps adapted to the active robot, or [r] itself when there is nothing to change. */
    fun forActiveRobot(r: Recipe): Recipe {
        if (RobotProfiles.active !== RobotProfiles.K3502_PROFILE) return r
        var changed = false
        val steps = r.steps.map { s ->
            val m = s.machine ?: return@map s
            val n = adapt(m) ?: return@map s
            changed = true
            s.copy(machine = n)
        }
        return if (changed) r.copy(steps = steps) else r
    }

    /** The manual step that replaces [m] on the K3502, or null when [m] can run as it is. */
    fun adapt(m: StepMachine): StepMachine? {
        if (RobotProfiles.active.capabilities.has(m.program.feature)) return null
        fun manual(seconds: Int, speed: Int, tempC: Int = 0) =
            StepMachine(StepProgram.MANUAL, seconds = seconds, speed = speed, tempC = tempC, accessory = m.accessory)
        val warm = { default: Int -> if (m.tempC > 0) m.tempC else default }
        return when (m.program) {
            StepProgram.MANUAL -> null
            StepProgram.TURBO -> manual((maxOf(m.pulses, 1) * TURBO_S_PER_PULSE).coerceAtMost(TURBO_MAX_S), 10)
            // The stock app's own programs: Knead (speed 3), Steam (120 °C, blade still), Sauté (120 °C, slow).
            StepProgram.KNEAD -> manual(m.seconds, 3)
            StepProgram.STEAM -> manual(m.seconds, 0, 120)
            StepProgram.TOAST -> manual(m.seconds, 1, 120)
            StepProgram.MIXER -> manual(m.seconds.coerceAtMost(FAST_MAX_S), 8)
            StepProgram.SMOOTHIE -> manual(m.seconds.coerceAtMost(FAST_MAX_S), 10)
            StepProgram.SOUS_VIDE -> manual(m.seconds, 1, warm(60))
            StepProgram.SLOW_COOK -> manual(m.seconds, 0, warm(95))
            StepProgram.FERMENT -> manual(m.seconds, 0, warm(37))
        }
    }
}
