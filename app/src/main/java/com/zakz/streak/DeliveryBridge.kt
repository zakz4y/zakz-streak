package com.zakz.streak

import android.webkit.WebView
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.resume

internal class DeliveryBridge private constructor(
    private val web: WebView,
    private val script: String,
    private val ready: () -> Boolean,
) {
    companion object {
        suspend fun attach(web: WebView, ready: () -> Boolean): DeliveryBridge {
            val origin = web.url.orEmpty()
            if (!TikTokSite.isMessagesPage(origin) || TikTokSite.trustedHost(origin) !in setOf("www.tiktok.com", "tiktok.com"))
                throw PageUnavailable("Masuk ke TikTok dan buka halaman Pesan.")
            val script = withContext(Dispatchers.IO) {
                fun read(name: String) = web.context.assets.open(name).bufferedReader().use { it.readText() }
                // Evaluate header and action in one JS turn, including at commit.
                "((request) => ${read("delivery.js")}\n(request, () => (\n${read("scan.js")}\n('deliveryHeader', -1))))"
            }
            return DeliveryBridge(web, script) {
                ready() && web.isAttachedToWindow && web.url == origin
            }
        }
    }

    private suspend fun run(action: String, plan: Delivery, batch: List<Destination>, previous: Int = -1): String {
        currentCoroutineContext().ensureActive()
        if (!ready()) throw PageUnavailable("Halaman berubah. Periksa chat sumber.")
        val input = JSONObject().put("action", action).put("source", plan.source.key)
            .put("text", plan.text).put("keys", JSONArray(batch.map { it.key }))
            .put("forward", plan.forwarding).put("previous", previous)
        val raw = withTimeoutOrNull(4500) {
            suspendCancellableCoroutine<String> { c ->
                web.evaluateJavascript("$script\n($input)") { if (c.isActive) c.resume(it ?: "null") }
            }
        } ?: throw PageUnavailable("WebView tidak merespons. Periksa langsung di TikTok.")
        if (!ready()) throw PageUnavailable("Halaman berubah. Periksa langsung di TikTok.")
        val result = runCatching { JSONObject(raw) }.getOrNull()
            ?: throw PageUnavailable("Struktur halaman belum dikenali. Periksa langsung di TikTok.")
        val code = result.optString("code")
        val message = when (code) {
            "ok", "staged", "clicked" -> return code
            "selecting" -> return result.getInt("count").toString()
            "source" -> "Buka chat sumber ${plan.source.identity}. Pastikan nama dan akun TikTok sudah benar."
            "overlay" -> "Tutup jendela lain di TikTok sebelum mengisi pesan."
            "editor" -> "Kolom pesan tidak tersedia. Periksa chat dan izin pesan di TikTok."
            "draft" -> "Ada draf lain di TikTok. Draf tidak ditimpa."
            "text" -> "Isi editor tidak cocok dengan pesan yang disimpan."
            "picker" -> "Di chat sumber, tekan lama pesan yang benar dan pilih Teruskan di TikTok."
            "limit" -> "TikTok menampilkan batas ${result.optInt("limit")} penerima. Kurangi jumlah terlebih dahulu."
            "extra" -> "Ada pilihan tambahan atau jumlah tidak cocok. Kosongkan pilihan di TikTok lalu periksa lagi."
            "missing" -> "Hanya ${result.optInt("count")} dari ${batch.size} identitas terbaca. Periksa daftar di TikTok."
            "ambiguous" -> "Ada identitas ganda. Periksa akun dan nama grup langsung di TikTok."
            "disabled" -> "Kontrol dinonaktifkan oleh TikTok. Periksa batas atau izin di TikTok."
            "manual" -> "Pratinjau atau jumlah belum bisa diverifikasi. Periksa pesan dan semua penerima di TikTok sebelum mengirim sendiri."
            "controls", "button" -> "Kontrol belum dikenali. Periksa pilihan dan selesaikan langsung di TikTok."
            "changed", "targets", "preview", "page" -> "Isi, halaman atau penerima berubah. Periksa lagi sebelum mengirim."
            else -> throw PageUnavailable("Hasil belum diketahui. Periksa langsung di TikTok.")
        }
        throw RejectedAction(message)
    }

    suspend fun prepare(plan: Delivery, batch: List<Destination>) {
        require(batch.isNotEmpty() && batch == plan.next(batch.size))
        check(run("check", plan, batch) == "ok")
        delay(if (plan.source.group) GROUP_SETTLE_MS else 150)
        // Toggle at most one checkbox per frame. A picker that isn't updating
        // stops instead of toggling the same recipient a second time.
        var previous = -1
        repeat(batch.size + 1) {
            val state = run("stage", plan, batch, previous)
            if (state.toIntOrNull() != null) {
                previous = state.toInt()
                delay(280)
            } else {
                if (state == "staged") delay(400)
                check(run("verify", plan, batch) == "ok")
                return
            }
        }
        throw RejectedAction("Pilihan belum stabil. Periksa langsung di TikTok.")
    }

    suspend fun send(plan: Delivery, batch: List<Destination>, store: DeliveryStore): Delivery {
        val pending = plan.reserve(batch)
        check(run("verify", plan, batch) == "ok")
        // Durably block retry before the one and only submit. Only roll back
        // a definite rejection before click, never an unknown WebView result.
        store.replace(plan, pending)
        try {
            check(run("commit", plan, batch) == "clicked")
        } catch (e: RejectedAction) {
            store.replace(pending, plan)
            throw e
        }
        return pending
    }
}

internal class RejectedAction(val reason: String) : Exception()
