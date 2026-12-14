package app.toque.core.recipes

import app.toque.core.robot.RobotProfile
import app.toque.core.robot.RobotProfiles

/**
 * K3502: recipe steps written for a robot's own programs (Turbo, knead, steam... of the Monsieur
 * Cuisine robots) become manual steps the K3502 can run, close to what the program does. On other
 * robots, and for steps the robot has, nothing changes.
 */
object K3502Steps {
    /** Turbo: its time at speed 10 (2 s per pulse when it has none), at most [TURBO_MAX_S]. */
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
    fun adapt(m: StepMachine, robot: RobotProfile = RobotProfiles.active): StepMachine? {
        if (robot !== RobotProfiles.K3502_PROFILE) return null
        val caps = robot.capabilities
        if (m.program == StepProgram.MANUAL) return adaptManual(m, robot)
        if (caps.has(m.program.feature)) return null
        fun manual(seconds: Int, speed: Int, tempC: Int = 0) =
            StepMachine(StepProgram.MANUAL, seconds = seconds, speed = speed, tempC = tempC, accessory = m.accessory)
        val warm = { default: Int -> if (m.tempC > 0) m.tempC else default }
        return when (m.program) {
            StepProgram.MANUAL -> adaptManual(m, robot)
            StepProgram.TURBO -> manual((if (m.seconds > 0) m.seconds else maxOf(m.pulses, 1) * TURBO_S_PER_PULSE)
                .coerceIn(1, TURBO_MAX_S), 10)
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

    /**
     * A manual step the robot cannot run as written: reverse rotation (used to stir without cutting)
     * runs forwards at speed 1 at most, which barely cuts; a temperature above the robot's highest
     * (the Connect's 125 and 130 C) becomes its highest. Null when the step is fine as it is.
     */
    private fun adaptManual(m: StepMachine, robot: RobotProfile): StepMachine? {
        val caps = robot.capabilities
        val maxC = caps.temperaturesC.maxOrNull() ?: return null
        val noReverse = m.reverse && !caps.reverse
        val tooHot = m.tempC > maxC
        if (!noReverse && !tooHot) return null
        return m.copy(
            reverse = if (noReverse) false else m.reverse,
            speed = if (noReverse) m.speed.coerceAtMost(1) else m.speed,
            tempC = if (tooHot) maxC else m.tempC,
        )
    }
}
