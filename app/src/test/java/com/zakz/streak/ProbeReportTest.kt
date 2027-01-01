package com.zakz.streak

import org.junit.Assert.*
import org.junit.Test

class ProbeReportTest {
    private val run = ProbeReport(active = true, started = 1000L)
    private val front = Condition.VISIBLE
    private val back = Condition.BACKGROUND

    @Test fun countsOnlyNewSlotsAndSeparatesModes() {
        val first = run.tick(1000, front).reply(1, front, 1050)
        val second = first.tick(1800, front).tick(3000, back)
        assertEquals(Checks(1, 1), second.checks[front])
        assertEquals(Checks(1, 0), second.checks[back])
        assertEquals(2, second.sent)
    }

    @Test fun sleepSkipsChecksInsteadOfCatchingUp() {
        val resumed = run.tick(1000, front).tick(11000, Condition.SCREEN_OFF)
        assertEquals(4, resumed.missed)
        assertEquals(2, resumed.sent)
        assertEquals(0, resumed.reply(1, front, 11001).ok)
        assertEquals(0, resumed.reply(6, Condition.SCREEN_OFF, 13000).ok)
    }

    @Test fun pauseDoesNotCountAsMissedOrExtendDeadline() {
        val paused = run.tick(1000, front).copy(paused = true).tick(49000, back)
        assertEquals(1, paused.sent)
        assertEquals(0, paused.missed)
        val finish = paused.tick(95000, front)
        assertFalse(finish.active)
        assertEquals(0L, finish.remaining)
        assertEquals(0, finish.missed)
    }

    @Test fun normalRunStopsAfter45Samples() {
        var state = run
        for (slot in 1..45) {
            val time = 1000L + (slot - 1) * PERIOD_MS
            state = state.tick(time, back).reply(slot, back, time + 70)
        }
        val end = state.tick(91000, back)
        assertFalse(end.active)
        assertEquals(45, end.sent)
        assertEquals(45, end.ok)
        assertEquals(0, end.missed)
        assertEquals(end, end.tick(93000, front))
    }
}
