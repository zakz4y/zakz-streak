package com.zakz.streak

import kotlinx.coroutines.*

internal class QueueRunner(
    private val store: DeliveryStore,
    private val bridge: DeliveryBridge,
    private val allowed: suspend (Delivery) -> Boolean,
    private val gate: suspend () -> Unit,
    private val report: (String) -> Unit,
) {
    suspend fun run(start: Delivery): String {
        var plan = start
        require(plan.next != null)
        suspend fun save(updated: Delivery) {
            withContext(NonCancellable) {
                store.replace(plan, updated)
                plan = updated
            }
        }
        var current: Destination? = null
        try {
            save(plan.event("Antrean dimulai"))
            while (!plan.complete) {
                gate()
                val row = requireNotNull(plan.next)
                current = row
                if (!allowed(plan)) throw RejectedAction("Pilihan penerima berubah.")
                val text = plan.messageFor(row)
                report("Memeriksa chat ${plan.sent + 1} dari ${plan.targets.size}")
                bridge.prepare(row, text, gate)
                if (!allowed(plan)) throw RejectedAction("Pilihan penerima berubah.")
                gate()
                save(plan.reserve(row))
                gate()
                report("Memeriksa hasil kirim ${plan.sent + 1} dari ${plan.targets.size}")
                val proof = bridge.submit(row, text)
                save(plan.update(row.key, Outcome.SENT, proof))
                current = null
                if (plan.complete) break
                val seconds = plan.delaySeconds()
                val info = if (plan.sent % plan.batchSize == 0) "Jeda antarbatch" else "Jeda antarkontak"
                save(plan.event("$info · $seconds detik"))
                for (left in seconds downTo 1) {
                    gate()
                    report("${plan.sent}/${plan.targets.size} terkirim · $info $left dtk")
                    delay(1000)
                }
            }
            save(plan.event("Antrean selesai"))
            return "Selesai · ${plan.sent} terkirim"
        } catch (e: Exception) {
            val note = when (e) {
                is RejectedAction -> e.reason
                is PageUnavailable -> e.note
                is CancellationException -> e.message ?: "Dihentikan"
                else -> "Terjadi kesalahan. Periksa hasil di TikTok."
            }
            // reserve() is persisted before the click. After that boundary only
            // a definite rejection from the page can rule out a submission.
            val outcome = when {
                plan.blocked == null || (e is RejectedAction && e.beforeClick) -> Outcome.NOT_SENT
                e is RejectedAction && e.failed -> Outcome.FAILED
                else -> Outcome.NEEDS_RETRY
            }
            val row = current
            val updated = if (row != null && plan.targets.single { it.key == row.key }.outcome != Outcome.SENT &&
                (e !is CancellationException || plan.blocked != null || e is PageInterrupted)) {
                plan.update(row.key, outcome, note)
            } else plan
            val label = if (e is CancellationException && e !is PageInterrupted) "Dihentikan" else "Dijeda"
            save(updated.event("$label · $note"))
            if (e is CancellationException) throw e
            return "$label · $note"
        }
    }
}

internal class PageInterrupted(reason: String) : CancellationException(reason)
