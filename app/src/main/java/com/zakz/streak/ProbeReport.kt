package com.zakz.streak

internal const val DURATION_MS = 90_000L
internal const val PERIOD_MS = 2_000L

internal enum class Condition(val label: String) {
    VISIBLE("Aplikasi terlihat"), BACKGROUND("Latar belakang"),
    SCREEN_OFF("Layar mati"), LOCKED("Layar kunci menyala")
}

internal data class Checks(val sent: Int = 0, val ok: Int = 0)

internal data class ProbeReport(
    val started: Long = 0,
    val active: Boolean = false,
    val paused: Boolean = false,
    val checks: Map<Condition, Checks> = emptyMap(),
    val slots: Int = 0,
    val missed: Int = 0,
    val elapsed: Long = 0,
    val batteryStart: Int? = null,
    val batteryEnd: Int? = null,
    val status: String = "Belum diuji",
) {
    val sent get() = checks.values.sumOf { it.sent }
    val ok get() = checks.values.sumOf { it.ok }
    val remaining get() = (DURATION_MS - elapsed + 999) / 1000

    // Count skipped time separately. Never fire a burst of checks after sleep.
    fun tick(now: Long, condition: Condition): ProbeReport {
        if (!active) return this
        val duration = (now - started).coerceIn(0, DURATION_MS)
        val done = duration == DURATION_MS
        val due = if (done) (DURATION_MS / PERIOD_MS).toInt() else (duration / PERIOD_MS).toInt() + 1
        val send = !done && !paused && due > slots
        val skip = if (paused) 0 else (due - slots - if (send) 1 else 0).coerceAtLeast(0)
        val count = checks[condition] ?: Checks()
        return copy(
            active = !done, paused = paused && !done, elapsed = duration, slots = due,
            missed = missed + skip,
            checks = if (send) checks + (condition to count.copy(sent = count.sent + 1)) else checks,
            status = if (done) "Selesai" else status,
        )
    }

    fun reply(slot: Int, condition: Condition, now: Long): ProbeReport {
        val count = checks[condition] ?: return this
        if (!active || slot != slots || now - started >= slot * PERIOD_MS || count.ok >= count.sent) return this
        return copy(checks = checks + (condition to count.copy(ok = count.ok + 1)))
    }
}
