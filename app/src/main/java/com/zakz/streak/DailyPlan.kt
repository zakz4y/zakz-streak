package com.zakz.streak

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

internal const val ALREADY_SENT = "Dilewati · sudah terkirim hari ini"

internal fun clockLabel(minute: Int) = String.format(Locale.ROOT, "%02d:%02d", minute / 60, minute % 60)

internal fun remainingLabel(millis: Long): String {
    val seconds = (millis.coerceAtLeast(0) + 999) / 1000
    return String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
}

// Rebuild from local calendar time, never add 24 hours to the last alarm.
internal fun nextAlarm(minute: Int, now: ZonedDateTime): Long {
    val time = LocalTime.of(minute / 60, minute % 60)
    val today = now.toLocalDate()
    fun at(day: LocalDate) = day.atTime(time).atZone(now.zone)
    return at(today).takeIf { it.isAfter(now) }?.toInstant()?.toEpochMilli()
        ?: at(today.plusDays(1)).toInstant().toEpochMilli()
}

internal data class DailySlot(val minute: Int, val sender: String, val zone: String, val at: Long) {
    init {
        require(minute in 0..1439 && sender.isUsername() && at > 0)
    }

    fun sameDay(now: ZonedDateTime) = now.zone.id == zone &&
        now.toLocalDate() == Instant.ofEpochMilli(at).atZone(now.zone).toLocalDate()

    fun due(now: ZonedDateTime) = sameDay(now) && (now.toInstant().toEpochMilli() - at) in 0L..900_000L
}

// The per-device ledger covers manual sends too. 0.7 sessions only had a
// bounded log, so treat a missing timestamp conservatively on first import.
internal fun sentDays(plan: Delivery, previous: Map<String, Long>, now: LocalDate, zone: ZoneId): Map<String, Long> {
    val days = previous.toMutableMap()
    val events = plan.log.filter { it.detail.startsWith("Terkirim · ") }.associateBy { it.key }
    for (target in plan.targets) {
        if (target.outcome != Outcome.SENT || target.key in days) continue
        days[target.key] = events[target.key]?.let {
            Instant.ofEpochMilli(it.time).atZone(zone).toLocalDate().toEpochDay()
        } ?: now.toEpochDay()
    }
    return days
}

internal fun Delivery.forDay(day: LocalDate, days: Map<String, Long>): Delivery {
    require(blocked == null)
    val daily = copy(targets = targets.map { row ->
        if ((days[row.key] ?: Long.MIN_VALUE) >= day.toEpochDay())
            row.copy(outcome = Outcome.SENT, note = ALREADY_SENT)
        else row.copy(outcome = Outcome.PENDING, note = "")
    })
    return daily.event("Jadwal $day · ${daily.sent} sudah terkirim, dilewati")
}
