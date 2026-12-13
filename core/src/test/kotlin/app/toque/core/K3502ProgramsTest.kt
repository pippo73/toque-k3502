package app.toque.core

import app.toque.core.machine.JobState
import app.toque.core.machine.K3502Programs
import app.toque.core.machine.Limits
import app.toque.core.machine.SafetyPolicy
import app.toque.core.protocol.K3502
import app.toque.core.robot.RobotProfiles
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class K3502ProgramsTest {
    @Before fun k3502() { RobotProfiles.active = RobotProfiles.K3502_PROFILE }
    @After fun reset() { RobotProfiles.active = RobotProfiles.MC_CONNECT }

    @Test fun eighteenProgramsAllAccepted() {
        assertEquals(18, K3502Programs.ALL.size)
        for (p in K3502Programs.ALL) {
            val v = SafetyPolicy.checkJob(K3502Programs.job(p), 25)
            assertTrue("${p.number}: $v", v.isEmpty())
        }
    }

    @Test fun neverFastWhileHeating() {
        for (p in K3502Programs.ALL) for (s in p.steps)
            if (s.celsius > 0) assertTrue("${p.number}", s.speed <= Limits.MAX_SPEED_HEATED)
    }

    @Test fun adjustedValuesStayAccepted() {
        for (p in K3502Programs.ALL.filter { it.adjust != null }) {
            val a = p.adjust!!
            val st = p.steps[0]
            for (sec in listOf(a.minSeconds, a.maxSeconds)) for (sp in a.speeds?.let { listOf(it.first, it.last) } ?: listOf(st.speed))
                for (c in a.celsius?.let { K3502Programs.celsiusChoices(it).let { l -> listOf(l.first(), l.last()) } } ?: listOf(st.celsius)) {
                    val v = SafetyPolicy.checkJob(K3502Programs.job(p, sec, sp, c, st.power), 25)
                    assertTrue("${p.number} $sec s, speed $sp, $c °C: $v", v.isEmpty())
                }
        }
    }

    @Test fun kneadOffersColdOr37() {
        assertEquals(listOf(0, 37), K3502Programs.celsiusChoices(0..37))
        assertEquals(90, K3502Programs.celsiusChoices(90..120).first())
    }

    @Test fun boilWaitsForBoilingWater() {
        val b = K3502Bench().ready()
        assertTrue(b.c.startJob(K3502Programs.job(K3502Programs.byNumber(12)!!)).ok)
        b.step(3_000)
        assertTrue(b.board.running)
        assertEquals(100, b.board.celsius)
        b.board.actualC = 95
        b.step(30_000)
        assertTrue("not steady for 60 s yet", b.board.running)
        b.board.actualC = 100
        b.step(4_000)
        assertFalse(b.board.running)
        assertEquals(JobState.FINISHED.name, b.snap.jobState)
    }

    @Test fun boilAcceptsSteadyWaterBelowHundred() {
        val b = K3502Bench().ready()
        assertTrue(b.c.startJob(K3502Programs.job(K3502Programs.byNumber(12)!!)).ok)
        b.board.actualC = 97
        b.step(70_000)
        assertEquals(JobState.FINISHED.name, b.snap.jobState)
    }

    @Test fun soupBlendsOnlyOnceCool() {
        val b = K3502Bench().ready()
        assertTrue(b.c.startJob(K3502Programs.job(K3502Programs.byNumber(3)!!)).ok)
        b.board.actualC = 100
        b.step(5_000)
        // Cooking 20 min at 110 °C, blade still.
        b.step(20 * 60_000L)
        assertEquals(K3502.speedByte(3), b.board.speedByte)
        assertEquals(0, b.board.celsius)
        b.step(60_000)
        assertEquals("still stirring slowly while hot", K3502.speedByte(3), b.board.speedByte)
        b.board.actualC = 50
        b.step(5_000)
        assertEquals(K3502.speedByte(6), b.board.speedByte)
    }

    @Test fun soupStopsIfItDoesNotCool() {
        val b = K3502Bench().ready()
        assertTrue(b.c.startJob(K3502Programs.job(K3502Programs.byNumber(3)!!)).ok)
        b.board.actualC = 100
        b.step(5_000 + 20 * 60_000L + K3502Programs.MAX_WAIT_MS + 5_000)
        assertEquals(JobState.ABORTED.name, b.snap.jobState)
        assertFalse(b.board.running)
        assertTrue("never blended", b.board.received.none {
            K3502.command(it) == K3502.CMD_PARAMS && (it[7].toInt() and 0xFF) >= K3502.speedByte(6) })
    }

    @Test fun risottoHeatsTo90ThenCooks() {
        val b = K3502Bench().ready()
        assertTrue(b.c.startJob(K3502Programs.job(K3502Programs.byNumber(14)!!)).ok)
        b.step(3_000)
        assertEquals(100, b.board.celsius)
        b.board.actualC = 91
        b.step(3_000)
        assertEquals(96, b.board.celsius)
    }
}
