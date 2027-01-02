package com.zakz.streak

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.random.Random
import java.time.ZonedDateTime

internal const val OUTGOING_NOTE = "Pesan keluar terlihat di chat"

internal enum class Outcome(val label: String) {
    PENDING("Menunggu"), SENT("Terkirim"), NOT_SENT("Belum dikirim"),
    FAILED("Gagal"), NEEDS_RETRY("Perlu diperiksa")
}

internal data class Destination(
    val key: String, val label: String,
    val outcome: Outcome = Outcome.PENDING, val note: String = "",
) {
    val group get() = key.startsWith("group:")
    val identity get() = if (group) "$label · Grup" else "@$key"
    val blocked get() = outcome != Outcome.PENDING && outcome != Outcome.SENT
}

internal data class QueueEvent(val time: Long, val key: String, val detail: String)

internal data class Delivery(
    val messages: List<String>,
    val targets: List<Destination>,
    val batchSize: Int = 5,
    val extraSeconds: Int = 0,
    val log: List<QueueEvent> = emptyList(),
) {
    init {
        require(messages.isNotEmpty() && messages.none { it.isBlank() })
        require(batchSize in 5..8 && extraSeconds in 0..120)
        require(targets.isNotEmpty() && targets.distinctBy { it.key }.size == targets.size)
        require(targets.all { Friend(it.key, it.label).validIdentity })
    }

    val sent get() = targets.count { it.outcome == Outcome.SENT }
    val complete get() = sent == targets.size
    val blocked get() = targets.firstOrNull { it.blocked }
    val next get() = if (blocked == null) targets.firstOrNull { it.outcome == Outcome.PENDING } else null
    fun messageFor(row: Destination) = messages[targets.indexOfFirst { it.key == row.key } % messages.size]
    fun delaySeconds(random: Random = Random.Default): Int {
        require(sent > 0 && next != null)
        return random.nextInt(3, 9) + if (sent % batchSize == 0) extraSeconds else 0
    }
    fun matches(choices: RecipientSelection) = choices.queueReady &&
        choices.selected.map { it.key }.toSet() == targets.map { it.key }.toSet() &&
        (choices.source == null || choices.source.key == targets.first().key)

    fun event(detail: String, key: String = "") = copy(
        log = (log + QueueEvent(System.currentTimeMillis(), key, detail)).takeLast(300)
    )

    // Reserve before pressing Send. A process death at any later point leaves
    // this contact blocked, even if the WebView callback never arrives.
    fun reserve(row: Destination): Delivery {
        require(next == row)
        return update(row.key, Outcome.NEEDS_RETRY, "Hasil belum pasti. Periksa chat sebelum mencoba lagi.")
    }

    fun update(key: String, outcome: Outcome, note: String): Delivery {
        val row = targets.single { it.key == key }
        require(when (row.outcome) {
            Outcome.SENT -> false
            Outcome.PENDING -> row == next && outcome in listOf(Outcome.NOT_SENT, Outcome.NEEDS_RETRY)
            Outcome.NOT_SENT -> outcome == Outcome.PENDING
            Outcome.NEEDS_RETRY, Outcome.FAILED -> true
        })
        return copy(targets = targets.map {
            if (it.key == key) it.copy(outcome = outcome, note = note) else it
        }).event("${outcome.label} · $note", key)
    }

    companion object {
        fun create(text: String, choices: RecipientSelection, batch: Int = 5, extra: Int = 0, variants: Boolean = false): Delivery {
            require(choices.queueReady)
            val messages = if (variants) text.lines().map { it.trim() }.filter { it.isNotBlank() }.distinct()
                else listOf(text.trim())
            return Delivery(messages, choices.selected.sortedByDescending { it.isSource }.map {
                Destination(it.key, it.displayName)
            }, batch, extra).event("Antrean disimpan")
        }
    }
}

internal val RecipientSelection.queueReady get() = selected.isNotEmpty() && needsCheck.isEmpty()

internal class DeliveryStore(
    context: Context, file: String = "delivery", private val recorder: RunRecorder? = null,
) {
    private val app = context.applicationContext
    val prefs = context.applicationContext.getSharedPreferences(file, Context.MODE_PRIVATE)

    fun load(): Delivery? {
        val raw = prefs.getString("session", null) ?: return null
        val doc = JSONObject(raw)
        val array = doc.getJSONArray("targets")
        val messages = doc.optJSONArray("messages")
        val log = doc.optJSONArray("log") ?: JSONArray()
        return Delivery(
            if (messages == null) listOf(doc.getString("text")) else List(messages.length()) { messages.getString(it) },
            List(array.length()) { index ->
                val row = array.getJSONObject(index)
                val old = row.getString("outcome")
                val status = when (old) {
                    "WAITING" -> Outcome.PENDING
                    "CHECK" -> Outcome.NEEDS_RETRY
                    else -> Outcome.valueOf(old.uppercase())
                }
                val note = row.optString("note")
                // 0.6.x emitted this exact error only in prepare(), before the click.
                val beforeClick = status == Outcome.NEEDS_RETRY && note == "Identitas chat tidak dapat dipastikan."
                Destination(row.getString("key"), row.getString("label"),
                    if (beforeClick) Outcome.NOT_SENT else status, note)
            }, doc.optInt("batch", 5), doc.optInt("extra", 0),
            List(log.length()) { index ->
                val row = log.getJSONObject(index)
                QueueEvent(row.getLong("time"), row.getString("key"), row.getString("detail"))
            }
        )
    }

    private fun ledger(plan: Delivery?, now: ZonedDateTime): Map<String, Long> {
        val doc = JSONObject(prefs.getString("sentDays", "{}")!!)
        val saved = doc.keys().asSequence().associateWith { doc.getLong(it) }
        return if (plan == null) saved else sentDays(plan, saved, now.toLocalDate(), now.zone)
    }

    fun dailyPlan(plan: Delivery, now: ZonedDateTime): Delivery =
        plan.forDay(now.toLocalDate(), ledger(plan, now))

    suspend fun replace(expected: Delivery?, value: Delivery?) = withContext(Dispatchers.IO) {
        val sessionId = synchronized(lock) {
            check(load() == expected)
            val raw = value?.let { plan ->
                val array = JSONArray()
                for (item in plan.targets) array.put(JSONObject().put("key", item.key)
                    .put("label", item.label).put("outcome", item.outcome.name.lowercase()).put("note", item.note))
                val log = JSONArray()
                for (event in plan.log) log.put(JSONObject().put("time", event.time)
                    .put("key", event.key).put("detail", event.detail))
                JSONObject().put("messages", JSONArray(plan.messages)).put("batch", plan.batchSize)
                    .put("extra", plan.extraSeconds).put("targets", array).put("log", log).toString()
            }
            // Commit both in one write. Clearing a session must not erase today's receipts.
            val now = ZonedDateTime.now()
            val days = ledger(expected, now).toMutableMap()
            val sent = expected?.targets.orEmpty().filter { it.outcome == Outcome.SENT }.map { it.key }.toSet()
            for (row in value?.targets.orEmpty()) {
                if (row.outcome == Outcome.SENT && row.key !in sent && row.note != ALREADY_SENT)
                    days[row.key] = now.toLocalDate().toEpochDay()
            }
            val recent = days.filterValues { it >= now.toLocalDate().minusDays(7).toEpochDay() }
            val id = if (expected == null || value == null) null else recorder?.id ?: prefs.getString("reportId", null)
            check(prefs.edit().putString("session", raw).putString("sentDays", JSONObject(recent).toString())
                .putString("reportId", id).commit())
            id
        }
        if (value != null && sessionId != null) {
            if (recorder != null) recorder.progress(value)
            else {
                val previous = expected?.blocked
                if (previous != null && value.targets.any { it.key == previous.key && it.outcome == Outcome.SENT })
                    recordSafely { ReportDb.dao(app).confirm(sessionId, previous.key, System.currentTimeMillis()) }
            }
        }
        Unit
    }

    private companion object { val lock = Any() }
}
