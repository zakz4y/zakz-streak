package com.zakz.streak

import org.junit.Assert.*
import org.junit.Test
import java.time.*

class ReportsTest {
    private val group = Destination("group:tim pagi", "Tim Pagi")
    private val user = Destination("person", "Nama")
    private val plan = Delivery(listOf("private-message"), listOf(user, group))
    private val firstSent = plan.reserve(user).update(user.key, Outcome.SENT, OUTGOING_NOTE)

    @Test fun resumedSessionsCountPriorSuccessOnlyOnce() {
        val initial = RunReport.start(plan, false, 1).progress(firstSent, 2)
        val resumed = RunReport.start(firstSent, false, 3)
        val done = firstSent.reserve(group).update(group.key, Outcome.SENT, "ok")
        val final = resumed.progress(done, 4)
        assertEquals(Receipt.SKIPPED, final.contacts.first().status)
        assertEquals("Tim Pagi · Grup", final.contacts.last().identity)
        assertEquals(ReportCounts(2, 1, 0, 0, 1), (initial.contacts + final.contacts).countsByStatus())
        assertSame(final, final.progress(done.event("Jeda"), 5))
        assertEquals(4L, final.contacts.last().time)
    }

    @Test fun scheduledPreflightIgnoresYesterdayAndSeparatesTodaysSkips() {
        val old = firstSent.reserve(group).update(group.key, Outcome.SENT, "ok")
        val record = RunReport.start(old, true, 100)
        assertEquals(2, record.contacts.countsByStatus().pending)
        val today = LocalDate.of(2027, 1, 2)
        val skipped = old.forDay(today, old.targets.associate { it.key to today.toEpochDay() })
        assertEquals(ReportCounts(0, 2, 0, 0, 0), record.progress(skipped, 200).contacts.countsByStatus())
        val fresh = old.forDay(today, emptyMap())
        assertEquals(Receipt.SENT, record.progress(fresh, 201).progress(firstSent, 202).contacts.first().status)
    }

    @Test fun interruptedReservationIsUncertainUntilManuallyConfirmed() {
        val start = RunReport.start(plan, false, 1)
        val report = start.progress(plan.reserve(user), 2)
        assertEquals(RunState.ACTIVE, report.displayState(start.id))
        assertEquals(RunState.INTERRUPTED, report.displayState(null))
        assertEquals(Receipt.CHECK, report.contacts.first().status)
        assertEquals(report, report.confirm(group.key, 3))
        val confirmed = report.confirm(user.key, 4)
        assertEquals(Receipt.SENT, confirmed.contacts.first().status)
        assertEquals(4L, confirmed.contacts.first().time)
        assertEquals(2L, confirmed.updated)
        assertEquals(confirmed, confirmed.confirm(user.key, 5))
    }

    @Test fun failureAndRejectionBeforeClickRemainDistinct() {
        val start = RunReport.start(plan, false)
        val failure = start.progress(plan.reserve(user).update(user.key, Outcome.FAILED, "failed"), 10)
        val rejection = start.progress(plan.update(user.key, Outcome.NOT_SENT, "before"), 20)
        assertEquals(1, failure.contacts.countsByStatus().failed)
        assertEquals(Receipt.NOT_SENT, rejection.contacts.first().status)
        assertEquals(0, rejection.confirm(user.key, 30).contacts.countsByStatus().sent)
        assertNotEquals(start.id, RunReport.start(plan, false).id)
        assertFalse(failure.toString().contains(plan.messages.first()))
    }

    @Test fun filtersUseLocalCalendarDatesAcrossMonthAndYearBoundaries() {
        val zone = ZoneId.of("Asia/Jakarta")
        val day = LocalDate.of(2027, 1, 2)
        val reports = listOf(-1L, 0L, 1L, 6L, 7L, 29L, 30L).map {
            RunReport.start(plan, true, day.minusDays(it).atStartOfDay(zone).toInstant().toEpochMilli())
        }
        assertEquals(listOf(reports[1]), reports.inPeriod(PeriodFilter.TODAY, day, zone))
        assertEquals(3, reports.inPeriod(PeriodFilter.WEEK, day, zone).size)
        assertEquals(5, reports.inPeriod(PeriodFilter.MONTH, day, zone).size)
        assertEquals(7, reports.inPeriod(PeriodFilter.ALL, day, zone).size)
    }
}
