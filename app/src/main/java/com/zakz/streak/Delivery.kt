package com.zakz.streak

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal const val FORWARD_LIMIT = 10
internal enum class Outcome(val label: String) {
    WAITING("Belum dikirim"), CHECK("Perlu konfirmasi"), SENT("Dikonfirmasi"), FAILED("Gagal")
}

internal data class Destination(val key: String, val label: String, val outcome: Outcome = Outcome.WAITING) {
    val group get() = key.startsWith("group:")
    val identity get() = if (group) "$label · Grup" else "@$key"
}

// The first entry is always the source. An attempt with an uncertain outcome
// blocks the next action, including after Android destroys the activity.
internal data class Delivery(val text: String, val targets: List<Destination>) {
    init {
        require(text.isNotBlank() && targets.isNotEmpty())
        require(targets.distinctBy { it.key }.size == targets.size)
        require(targets.all { Friend(it.key, it.label).validIdentity })
    }

    val source get() = targets.first()
    val pending get() = targets.filter { it.outcome == Outcome.CHECK }
    val confirmed get() = targets.count { it.outcome == Outcome.SENT }
    val failed get() = targets.count { it.outcome == Outcome.FAILED }
    val forwarding get() = source.outcome == Outcome.SENT
    val complete get() = confirmed == targets.size

    fun matches(choices: RecipientSelection) = choices.ready && choices.source?.key == source.key &&
        choices.selected.map { it.key }.toSet() == targets.map { it.key }.toSet()

    fun next(limit: Int = FORWARD_LIMIT): List<Destination> {
        require(limit in 1..FORWARD_LIMIT)
        return when {
            pending.isNotEmpty() -> emptyList()
            source.outcome == Outcome.WAITING -> listOf(source)
            !forwarding -> emptyList()
            else -> targets.drop(1).filter { it.outcome == Outcome.WAITING }.take(limit)
        }
    }

    fun reserve(batch: List<Destination>): Delivery {
        require(batch.isNotEmpty() && batch == next(batch.size))
        val keys = batch.map { it.key }.toSet()
        return copy(targets = targets.map { if (it.key in keys) it.copy(outcome = Outcome.CHECK) else it })
    }

    fun resolve(keys: Set<String>, sent: Boolean): Delivery {
        require(keys.isNotEmpty() && pending.map { it.key }.containsAll(keys))
        return copy(targets = targets.map {
            if (it.key in keys) it.copy(outcome = if (sent) Outcome.SENT else Outcome.FAILED) else it
        })
    }

    fun requeueFailures(): Delivery {
        require(pending.isEmpty() && failed > 0)
        return copy(targets = targets.map {
            if (it.outcome == Outcome.FAILED) it.copy(outcome = Outcome.WAITING) else it
        })
    }

    companion object {
        fun create(text: String, choices: RecipientSelection): Delivery {
            require(choices.ready)
            return Delivery(text.trim(), choices.selected.sortedByDescending { it.isSource }.map {
                Destination(it.key, it.displayName)
            })
        }
    }
}

// Store one user-written message, the frozen recipient list and its outcomes.
// Compare the saved state before modifying it, so stale dialogs cannot resend.
internal class DeliveryStore(context: Context, file: String = "delivery") {
    private val prefs = context.applicationContext.getSharedPreferences(file, Context.MODE_PRIVATE)

    fun load(): Delivery? {
        val raw = prefs.getString("session", null) ?: return null
        val doc = JSONObject(raw)
        val array = doc.getJSONArray("targets")
        return Delivery(doc.getString("text"), List(array.length()) { index ->
            val row = array.getJSONObject(index)
            Destination(row.getString("key"), row.getString("label"), Outcome.valueOf(row.getString("outcome")))
        })
    }

    suspend fun replace(expected: Delivery?, value: Delivery?) = withContext(Dispatchers.IO) {
        synchronized(lock) {
            check(load() == expected)
            val raw = value?.let { plan ->
                val array = JSONArray()
                for (item in plan.targets) array.put(JSONObject().put("key", item.key)
                    .put("label", item.label).put("outcome", item.outcome.name))
                JSONObject().put("text", plan.text).put("targets", array).toString()
            }
            check(prefs.edit().putString("session", raw).commit())
        }
    }

    private companion object { val lock = Any() }
}
