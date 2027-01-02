package com.zakz.streak

import android.webkit.WebView
import kotlinx.coroutines.*
import org.json.JSONObject
import kotlin.coroutines.resume

internal class DeliveryBridge private constructor(
    private val web: WebView,
    private val script: String,
    private val sender: String?,
    private val ready: () -> Boolean,
) {
    companion object {
        suspend fun attach(web: WebView, sender: String? = null, ready: () -> Boolean): DeliveryBridge {
            val origin = web.url.orEmpty()
            if (!TikTokSite.isMessagesPage(origin) || TikTokSite.trustedHost(origin) !in setOf("www.tiktok.com", "tiktok.com"))
                throw PageUnavailable("Masuk ke TikTok dan buka halaman Pesan.")
            val script = withContext(Dispatchers.IO) {
                fun read(name: String) = web.context.assets.open(name).bufferedReader().use { it.readText() }
                "((request) => ${read("delivery.js")}\n(request, ${read("scan.js")}, " +
                    "${read("composer.js")}, ${read("receipt.js")}))"
            }
            return DeliveryBridge(web, script, sender) {
                ready() && web.isAttachedToWindow && TikTokSite.sameScanPage(origin, web.url.orEmpty())
            }
        }
    }

    private var firstSearch = true

    suspend fun account(): String = run("account", Destination("", ""), "")

    private suspend fun run(action: String, row: Destination, text: String, first: Boolean = false): String {
        currentCoroutineContext().ensureActive()
        if (!ready()) throw PageUnavailable("WebView berubah. Buka kembali halaman Pesan.")
        val input = JSONObject().put("action", action).put("key", row.key).put("label", row.label)
            .put("text", text).put("first", first).put("resetStats", first && firstSearch)
        if (sender != null) input.put("sender", sender)
        if (first) firstSearch = false
        val raw = withTimeoutOrNull(4500) {
            suspendCancellableCoroutine<String> { c ->
                web.evaluateJavascript("$script\n($input)") { if (c.isActive) c.resume(it ?: "null") }
            }
        } ?: throw PageUnavailable("WebView tidak merespons. Periksa chat.")
        if (!ready()) throw PageUnavailable("Halaman berubah. Periksa chat.")
        val result = runCatching { JSONObject(raw) }.getOrNull()
        val code = result?.optString("code")
        if (action == "account" && code == "account")
            return result.optString("sender").takeIf { it.isUsername() }
                ?: throw RejectedAction("Profil pengirim belum terbaca.")
        if (code == "history" && action == "check") return code
        val note = when (code) {
            "ready", "opened", "scroll", "loading", "end", "target", "staged", "clicked",
            "sent", "outgoing", "noNew", "unclear", "pending", "observing" -> return code
            "sender" -> "Akun pengirim berubah atau profil belum terbaca. Periksa login TikTok."
            "captcha" -> "TikTok meminta verifikasi. Selesaikan di TikTok."
            "limit" -> "Batas pengiriman TikTok. Tunggu sampai pembatasan berakhir."
            "failed" -> "TikTok melaporkan kegagalan kirim."
            "overlay" -> "Tutup dialog TikTok sebelum melanjutkan."
            "editor" -> "Kolom pesan tidak dikenali. Periksa izin dan tampilan chat."
            "draft" -> "Ada draf lain di TikTok. Draf tidak ditimpa."
            "history" -> "Riwayat chat berubah sebelum pengiriman. Periksa chat."
            "ambiguous" -> "Nama ganda. Buka sendiri chat yang sesuai."
            "noButton" -> "Tombol kirim belum ditemukan. Buka Diagnostik DOM saat draf terlihat."
            "multipleButtons" -> "Ada beberapa kandidat tombol kirim. Periksa Diagnostik DOM."
            "disabled" -> "Tombol kirim terdeteksi tetapi nonaktif. Periksa batasan atau izin TikTok."
            "rowDisabled" -> "Chat ini tidak dapat dibuka."
            else -> "Halaman atau isi editor berubah. Periksa chat."
        }
        throw RejectedAction(note, failed = code == "failed", beforeClick = action == "commit" && code != null,
            transient = code in setOf("editor", "noButton", "multipleButtons", "disabled"))
    }

    private fun repaint() {
        web.postVisualStateCallback(0L, object : WebView.VisualStateCallback() {
            override fun onComplete(requestId: Long) {
                if (ready()) web.postInvalidateOnAnimation()
            }
        })
    }

    suspend fun prepare(row: Destination, text: String, gate: suspend () -> Unit) {
        var located = false
        var waits = 0
        // Allow a bounded search in both directions with smaller scroll steps.
        for (i in 0..64) {
            gate()
            when (run("locate", row, text, i == 0)) {
                "scroll" -> { waits = 0; delay(350) }
                "loading", "end" -> {
                    if (++waits >= 6) break
                    if (waits == 1) repaint()
                    delay(350)
                }
                "ready", "opened" -> { located = true; repaint(); break }
                else -> throw PageUnavailable()
            }
        }
        if (!located) throw RejectedAction("Kontak belum termuat. Buka chat secara manual.")
        var hits = 0
        var check = ""
        val required = if (row.group) 5 else 2
        for (i in 1..45) {
            delay(200)
            gate()
            check = run("check", row, text)
            hits = if (check == "ready") hits + 1 else 0
            if (hits >= required) break
            if (i >= 18 && check == "target") break
        }
        if (check == "loading") throw RejectedAction("Daftar chat belum stabil. Gunakan Pulihkan tampilan dan periksa chat.")
        if (check == "history") throw RejectedAction("Riwayat chat belum stabil. Periksa pesan terbaru sebelum melanjutkan.")
        if (hits < required) throw RejectedAction(if (row.group)
            "Grup belum terverifikasi. Periksa nama grup dan keterangan anggota."
            else "Identitas chat tidak dapat dipastikan.")
        // Wait for React to mount the editor and replace the idle icon. Never
        // repeat a successful paste or retry submission on a missing receipt.
        suspend fun waitFor(action: String, expected: String) {
            for (attempt in 0..12) {
                gate()
                try {
                    if (run(action, row, text) != expected) throw RejectedAction("Tujuan berubah.")
                    return
                } catch (e: RejectedAction) {
                    if (!e.transient || attempt == 12) throw e
                    delay(200)
                }
            }
        }
        waitFor("stage", "staged")
        delay(450)
        waitFor("verify", "ready")
    }

    suspend fun submit(row: Destination, text: String): String {
        if (run("commit", row, text) != "clicked")
            throw RejectedAction("Tujuan berubah sebelum kirim.", beforeClick = true)
        repaint()
        var proof = ""
        // Once submitted, finish reading the result even if the user requests a pause.
        repeat(16) {
            delay(500)
            proof = run("receipt", row, text)
            // A contact may move to the top after React commits the new row.
            // Ask for another draw after that change, without clicking again.
            if (it == 0 || it == 3) repaint()
            when (proof) {
                "sent" -> return "Tanda kirim terdeteksi"
                "outgoing" -> return OUTGOING_NOTE
                "observing", "noNew", "pending", "unclear" -> Unit
                else -> throw RejectedAction("Chat berubah setelah kirim. Periksa hasilnya.")
            }
        }
        val reason = when (proof) {
            "pending" -> "TikTok masih memproses pesan."
            "noNew" -> "Pesan baru belum terbaca di halaman."
            "observing" -> "Tampilan pesan baru belum stabil."
            else -> "Pesan baru belum bisa dipastikan sebagai kirimanmu."
        }
        throw RejectedAction("$reason Periksa chat sebelum mencoba lagi.")
    }
}

internal class RejectedAction(
    val reason: String,
    val failed: Boolean = false,
    val transient: Boolean = false,
    val beforeClick: Boolean = false,
) : Exception(reason)
