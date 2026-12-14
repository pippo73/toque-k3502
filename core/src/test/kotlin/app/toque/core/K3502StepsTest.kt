package app.toque.core

import app.toque.core.recipes.K3502Steps
import app.toque.core.recipes.Recipe
import app.toque.core.recipes.Step
import app.toque.core.recipes.StepMachine
import app.toque.core.recipes.StepProgram
import app.toque.core.robot.RobotProfiles
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class K3502StepsTest {
    @After fun reset() { RobotProfiles.active = RobotProfiles.MC_CONNECT }

    private fun k3502() { RobotProfiles.active = RobotProfiles.K3502_PROFILE }

    @Test fun turboBecomesShortSpeed10() {
        k3502()
        val m = K3502Steps.adapt(StepMachine(StepProgram.TURBO, pulses = 3))!!
        assertEquals(StepProgram.MANUAL, m.program)
        assertEquals(10, m.speed)
        assertEquals(6, m.seconds)
        assertEquals(0, m.tempC)
        assertEquals(10, K3502Steps.adapt(StepMachine(StepProgram.TURBO, pulses = 20))!!.seconds)
        assertEquals(2, K3502Steps.adapt(StepMachine(StepProgram.TURBO))!!.seconds)
    }

    @Test fun everyProgramBecomesARunnableManualStep() {
        k3502()
        for (p in StepProgram.values().filter { it != StepProgram.MANUAL }) {
            val m = K3502Steps.adapt(StepMachine(p, seconds = 300, pulses = 2))!!
            assertEquals(p.name, StepProgram.MANUAL, m.program)
            assertTrue("$p: ${m.violations()}", m.valid)
        }
    }

    @Test fun manualStepsAndOtherRobotsUnchanged() {
        k3502()
        assertNull(K3502Steps.adapt(StepMachine(StepProgram.MANUAL, seconds = 60, speed = 3)))
        RobotProfiles.active = RobotProfiles.MC_CONNECT
        assertNull(K3502Steps.adapt(StepMachine(StepProgram.TURBO, pulses = 3)))
        val r = Recipe(id = "x", title = "x", steps = listOf(Step("t", StepMachine(StepProgram.TURBO, pulses = 2))))
        assertSame(r, K3502Steps.forActiveRobot(r))
    }

    @Test fun recipeStepsAreReplaced() {
        k3502()
        val r = Recipe(id = "x", title = "x", steps = listOf(
            Step("a", StepMachine(StepProgram.MANUAL, seconds = 60, speed = 2)),
            Step("b", StepMachine(StepProgram.STEAM, seconds = 900))))
        val a = K3502Steps.forActiveRobot(r)
        assertEquals(StepProgram.MANUAL, a.steps[1].machine!!.program)
        assertEquals(120, a.steps[1].machine!!.tempC)
        assertEquals("b", a.steps[1].text)
    }
}
