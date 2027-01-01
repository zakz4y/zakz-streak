package com.zakz.streak

import android.webkit.WebView
import kotlinx.coroutines.*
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
                "((request) => ${read("delivery.js")}\n(request, () => (\n${read("scan.js")}\n('deliveryHeader', -1))))"
            }
            return DeliveryBridge(web, script) {
                ready() && web.isAttachedToWindow && TikTokSite.sameScanPage(origin, web.url.orEmpty())
            }
        }
    }

    private suspend fun run(action: String, row: Destination, text: String, first: Boolean = false): String {
        currentCoroutineContext().ensureActive()
        if (!ready()) throw PageUnavailable("WebView berubah. Buka kembali halaman Pesan.")
        val input = JSONObject().put("action", action).put("key", row.key).put("label", row.label)
            .put("text", text).put("first", first)
        val raw = withTimeoutOrNull(4500) {
            suspendCancellableCoroutine<String> { c ->
                web.evaluateJavascript("$script\n($input)") { if (c.isActive) c.resume(it ?: "null") }
            }
        } ?: throw PageUnavailable("WebView tidak merespons. Periksa chat.")
        if (!ready()) throw PageUnavailable("Halaman berubah. Periksa chat.")
        val code = runCatching { JSONObject(raw).getString("code") }.getOrNull()
        val note = when (code) {
            "ready", "opened", "scroll", "target", "staged", "clicked", "waiting", "sent" -> return code
            "captcha" -> "TikTok meminta verifikasi. Selesaikan di TikTok."
            "limit" -> "Batas pengiriman TikTok. Tunggu sampai pembatasan berakhir."
            "failed" -> "TikTok melaporkan kegagalan kirim."
            "overlay" -> "Tutup dialog TikTok sebelum melanjutkan."
            "editor" -> "Kolom pesan tidak dikenali. Periksa izin dan tampilan chat."
            "draft" -> "Ada draf lain di TikTok. Draf tidak ditimpa."
            "missing" -> "Kontak belum ditemukan. Buka chat yang sesuai secara manual."
            "ambiguous" -> "Nama ganda. Buka sendiri chat yang sesuai."
            "disabled" -> "Tombol kirim tidak dikenali atau dinonaktifkan."
            else -> "Halaman atau isi editor berubah. Periksa chat."
        }
        throw RejectedAction(note, code == "failed")
    }

    suspend fun prepare(row: Destination, text: String, gate: suspend () -> Unit) {
        var located = false
        for (i in 0..30) {
            gate()
            when (run("locate", row, text, i == 0)) {
                "scroll" -> delay(350)
                "ready", "opened" -> { located = true; break }
                else -> throw PageUnavailable()
            }
        }
        if (!located) throw RejectedAction("Kontak belum termuat. Buka chat secara manual.")
        var hits = 0
        for (i in 1..18) {
            delay(200)
            gate()
            hits = if (run("check", row, text) == "ready") hits + 1 else 0
            if (hits >= (if (row.group) 5 else 2)) break
        }
        if (hits < (if (row.group) 5 else 2)) throw RejectedAction("Identitas chat tidak dapat dipastikan.")
        gate()
        check(run("stage", row, text) == "staged")
        delay(450)
        gate()
        if (run("verify", row, text) != "ready") throw RejectedAction("Tujuan berubah.")
    }

    suspend fun submit(row: Destination, text: String) {
        if (run("commit", row, text) != "clicked") throw RejectedAction("Tujuan berubah sebelum kirim.")
        // Once submitted, finish reading the result even if the user requests a pause.
        repeat(16) {
            delay(500)
            when (run("receipt", row, text)) {
                "sent" -> return
                "waiting" -> Unit
                else -> throw RejectedAction("Chat berubah setelah kirim. Periksa hasilnya.")
            }
        }
        throw RejectedAction("Belum ada tanda terkirim yang jelas. Periksa chat sebelum mencoba lagi.")
    }
}

internal class RejectedAction(val reason: String, val failed: Boolean = false) : Exception(reason)
