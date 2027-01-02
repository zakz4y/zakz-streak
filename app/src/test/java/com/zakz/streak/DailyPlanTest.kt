package com.zakz.streak

import org.junit.Assert.*
import org.junit.Test
import java.time.*

class DailyPlanTest {
    private val now = ZonedDateTime.parse("2027-01-02T06:59:58+07:00[Asia/Jakarta]")
    private val day = now.toLocalDate()
    private val plan = Delivery(listOf("Satu", "Dua"),
        listOf(Destination("one", "Nama"), Destination("group:tim", "Tim")))

    @Test fun strictlyFutureLocalAlarmAndCountdown() {
        val at = nextAlarm(420, now)
        assertEquals(now.plusSeconds(2).toInstant().toEpochMilli(), at)
        assertEquals(now.plusDays(1).plusSeconds(2).toInstant().toEpochMilli(), nextAlarm(420, now.plusSeconds(2)))
        assertEquals("07:00", clockLabel(420))
        assertEquals("00:00:00", remainingLabel(-250))
        assertEquals("01:01:01", remainingLabel(3_660_001))
        assertEquals("24:00:00", remainingLabel(86_400_000))
    }

    @Test fun calendarHandlesMidnightAndDaylightSaving() {
        val at = nextAlarm(0, now)
        assertEquals(day.plusDays(1).atStartOfDay(now.zone).toInstant().toEpochMilli(), at)
        val before = ZonedDateTime.parse("2027-03-13T07:00:00-05:00[America/New_York]")
        assertEquals(before.plusHours(23).toInstant().toEpochMilli(), nextAlarm(420, before))
    }

    @Test fun rejectsEarlyStaleAndWrongZoneEvenAtSameInstant() {
        val slot = DailySlot(420, "own", now.zone.id, nextAlarm(420, now))
        assertFalse(slot.due(now))
        assertTrue(slot.due(now.plusSeconds(2)))
        assertTrue(slot.due(now.plusMinutes(15)))
        assertFalse(slot.due(now.plusMinutes(16)))
        assertFalse(slot.due(now.plusSeconds(2).withZoneSameInstant(ZoneOffset.UTC)))
        assertFalse(slot.sameDay(now.plusDays(1)))
        val late = now.withHour(23).withMinute(58)
        assertFalse(DailySlot(1439, "own", now.zone.id, nextAlarm(1439, late)).due(late.plusMinutes(2)))
    }

    @Test fun skipsTodayWithoutShiftingVariantsAndResetsTomorrow() {
        val marks = mapOf("one" to day.toEpochDay(), "group:tim" to day.minusDays(1).toEpochDay())
        val today = plan.forDay(day, marks)
        assertEquals(ALREADY_SENT, today.targets.first().note)
        assertEquals("Dua", today.messageFor(today.next!!))
        val all = marks.mapValues { day.toEpochDay() }
        val complete = today.forDay(day, all)
        assertTrue(complete.complete)
        assertNull(complete.next)
        assertEquals(plan.targets, complete.forDay(day.plusDays(1), all).targets)
        assertTrue(complete.forDay(day.minusDays(1), all).complete)
    }

    @Test fun neverResetsUncertainFailuresOrInterruptedPreparation() {
        val reserve = plan.reserve(plan.next!!)
        listOf(reserve, reserve.update("one", Outcome.FAILED, "failed"),
            plan.update("one", Outcome.NOT_SENT, "interrupted")).forEach {
            assertThrows(IllegalArgumentException::class.java) { it.forDay(day, emptyMap()) }
        }
    }

    @Test fun importsOldSendsWithoutTreatingUnrelatedEventsAsReceipts() {
        val sent = plan.reserve(plan.next!!).update("one", Outcome.SENT, "ok")
        val old = sent.copy(log = listOf(
            QueueEvent(now.minusDays(1).toInstant().toEpochMilli(), "one", "Terkirim · ok"),
            QueueEvent(now.toInstant().toEpochMilli(), "one", "Antrean selesai")))
        val marks = sentDays(old, emptyMap(), day, now.zone)
        assertEquals(day.minusDays(1).toEpochDay(), marks["one"])
        assertEquals(0, old.forDay(day, marks).sent)
        val noLog = sent.copy(log = emptyList())
        assertEquals(day.toEpochDay(), sentDays(noLog, emptyMap(), day, now.zone)["one"])
        assertEquals(marks, sentDays(noLog, marks, day, now.zone))
    }
}
