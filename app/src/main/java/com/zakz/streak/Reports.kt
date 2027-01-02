package com.zakz.streak

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

internal const val REPORT_LIMIT = 100

internal enum class RunState(val label: String) {
    ACTIVE("Berjalan"), FINISHED("Selesai"), PAUSED("Dijeda"), STOPPED("Dihentikan"), INTERRUPTED("Terputus")
}

internal enum class Receipt(val label: String) {
    SENT("Terkirim"), SKIPPED("Dilewati"), FAILED("Gagal"), CHECK("Perlu diperiksa"),
    NOT_SENT("Belum dikirim"), WAITING("Menunggu")
}

internal data class ReportContact(
    val key: String, val identity: String, val status: Receipt = Receipt.WAITING,
    val note: String = "", val time: Long = 0,
)

@Entity(tableName = "reports")
internal data class RunReport(
    @PrimaryKey val id: String,
    val scheduled: Boolean,
    val started: Long,
    val updated: Long,
    val state: RunState,
    val note: String,
    val contacts: List<ReportContact>,
) {
    fun displayState(activeId: String?) =
        if (state == RunState.ACTIVE && id != activeId) RunState.INTERRUPTED else state

    // A resumed manual queue keeps the old SENT rows. A daily run starts
    // with forDay() and may skip a different set of contacts each morning.
    fun progress(plan: Delivery, now: Long): RunReport {
        require(plan.targets.map { it.key } == contacts.map { it.key })
        val rows = contacts.zip(plan.targets) { previous, row ->
            val status = when (row.outcome) {
                Outcome.SENT -> if (previous.status == Receipt.SKIPPED || row.note == ALREADY_SENT)
                    Receipt.SKIPPED else Receipt.SENT
                Outcome.FAILED -> Receipt.FAILED
                Outcome.NEEDS_RETRY -> Receipt.CHECK
                Outcome.NOT_SENT -> Receipt.NOT_SENT
                Outcome.PENDING -> Receipt.WAITING
            }
            val text = if (status == Receipt.SKIPPED && previous.status == status) previous.note else row.note
            if (status == previous.status && text == previous.note) previous
            else previous.copy(status = status, time = now, note = text)
        }
        return if (rows == contacts) this else copy(contacts = rows, updated = now)
    }

    fun confirm(key: String, now: Long): RunReport {
        val confirmed = contacts.map {
            if (it.key == key && it.status in setOf(Receipt.CHECK, Receipt.FAILED))
                it.copy(status = Receipt.SENT, time = now, note = "Dikonfirmasi manual")
            else it
        }
        // Preserve the original session's end state and time, even when a
        // recipient is confirmed manually the next day.
        return copy(contacts = confirmed)
    }

    companion object {
        fun start(plan: Delivery, scheduled: Boolean, now: Long = System.currentTimeMillis()): RunReport {
            return RunReport(UUID.randomUUID().toString(), scheduled, now, now, RunState.ACTIVE, "",
                plan.targets.map { row ->
                    if (!scheduled && row.outcome == Outcome.SENT)
                        ReportContact(row.key, row.identity, Receipt.SKIPPED, "Sudah terkirim pada sesi sebelumnya", now)
                    else ReportContact(row.key, row.identity)
                })
        }
    }
}

internal enum class PeriodFilter(val label: String, val days: Long?) {
    TODAY("Hari ini", 1), WEEK("7 hari", 7), MONTH("30 hari", 30), ALL("Semua", null)
}

internal fun List<RunReport>.inPeriod(period: PeriodFilter, today: LocalDate, zone: ZoneId): List<RunReport> {
    val days = period.days ?: return this
    val start = today.minusDays(days - 1)
    return filter { Instant.ofEpochMilli(it.started).atZone(zone).toLocalDate() in start..today }
}

internal data class ReportCounts(val sent: Int, val skipped: Int, val failed: Int, val check: Int, val pending: Int)

internal fun List<ReportContact>.countsByStatus() = ReportCounts(
    count { it.status == Receipt.SENT }, count { it.status == Receipt.SKIPPED },
    count { it.status == Receipt.FAILED }, count { it.status == Receipt.CHECK },
    count { it.status == Receipt.NOT_SENT || it.status == Receipt.WAITING },
)
