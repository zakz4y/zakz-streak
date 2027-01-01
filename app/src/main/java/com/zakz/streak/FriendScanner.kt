package com.zakz.streak

import android.webkit.WebView
import kotlinx.coroutines.*
import org.json.JSONObject
import kotlin.coroutines.resume

internal data class ScanResult(
    val friends: List<Friend>,
    val note: String,
    val skipped: Boolean,
    val compareInbox: Boolean = false,
)

private typealias Progress = (Int, String) -> Unit
internal const val GROUP_SETTLE_MS = 800L

internal class FriendScanner(private val web: WebView, limit: Int) {
    private val batch = FriendBatch(limit)
    private var skipped = false

    fun result(note: String) = ScanResult(batch.snapshot(), note, skipped)

    suspend fun run(ready: () -> Boolean, progress: Progress): ScanResult {
        try {
            val page = ScanPage.attach(web, ready)
            // The sidebar is often mounted after the rest of the document.
            repeat(21) { attempt ->
                if (attempt > 0) delay(350)
                when (val source = page.read("reset").optString("source")) {
                    "inbox" -> return scanInbox(page, progress)
                    "messages", "people" -> return scanList(page, source, progress)
                }
            }
            return result("Baris chat belum terdeteksi. Buka Pesan dalam mode desktop, tunggu daftar di kiri muncul, lalu ulangi.")
        } catch (e: PageUnavailable) {
            return result(e.note)
        }
    }

    private fun collect(row: JSONObject) {
        val accepted = if (row.has("groupName")) {
            batch.acceptGroup(row.optString("groupName"), row.optString("photo"))
        } else {
            batch.accept(row.optString("username"), row.optString("displayName"), row.optString("photo"))
        }
        if (!accepted) skipped = true
    }

    // Limit the number of conversations opened, including groups and duplicate handles.
    private suspend fun scanInbox(page: ScanPage, progress: Progress): ScanResult {
        var checked = 0
        var missingHeaders = 0
        var ambiguous = false
        var transient = false
        var retryFirst = false
        delay(100)
        for (index in 0 until batch.limit) {
            progress(checked, "Memeriksa chat ${index + 1} dari ${batch.limit} · ${batch.size} kontak")
            val opened = page.openChat(index) ?: break
            checked++
            val header = page.stableHeader(opened) {
                progress(checked - 1, "Menunggu header chat $checked dari ${batch.limit}…")
            }
            ambiguous = ambiguous || header.optBoolean("ambiguous")
            transient = transient || header.optBoolean("disappeared")
            when {
                header.has("username") || header.has("groupName") -> collect(header)
                index == 0 && header.optBoolean("unchanged") -> retryFirst = true
                else -> skipped = true
            }
            missingHeaders = if (header.optBoolean("hasHeader")) 0 else missingHeaders + 1
            progress(checked, "$checked dari ${batch.limit} chat · ${batch.size} kontak")
            if (missingHeaders == 2) break
        }
        page.read("top")
        // A preselected first chat can lack a selected marker. Recheck it only
        // after a confirmed switch, without going outside the requested range.
        if (retryFirst) {
            progress(checked, "Memastikan identitas chat pertama…")
            val first = if (batch.size > 0) {
                delay(100)
                page.openChat(0)?.let { page.stableHeader(it) }
            } else null
            if (first != null) collect(first) else skipped = true
        }
        val note = when {
            checked == 0 -> "Daftar terlihat, tetapi chat teratas belum termuat. Gulir ke atas dan ulangi."
            ambiguous && batch.size == 0 ->
                "Ada beberapa kemungkinan header atau username. Buka satu chat lalu periksa Diagnostik DOM."
            transient && batch.size == 0 ->
                "Header sempat muncul lalu menghilang. Tunggu chat selesai dimuat dan periksa Diagnostik DOM."
            missingHeaders == 2 || (missingHeaders > 0 && batch.size == 0) ->
                "Header chat tidak terlihat setelah membuka $checked chat. Periksa Diagnostik DOM pada chat yang sedang terbuka."
            batch.size == 0 ->
                "$checked chat diperiksa. Belum ada @username atau nama grup yang bisa dipastikan."
            checked < batch.limit -> "$checked chat diperiksa. Baris berikutnya belum termuat atau daftar sudah berakhir."
            else -> "$checked chat teratas diperiksa."
        }
        return result(note).copy(compareInbox = checked > 0 && missingHeaders < 2 && !skipped && batch.size > 0)
    }

    // Lists with profile metadata can still be scanned without opening anything.
    private suspend fun scanList(page: ScanPage, source: String, progress: Progress): ScanResult {
        var lastPosition = -1
        var stalled = 0
        repeat(600) { step ->
            delay(if (stalled == 0) 650 else 1100)
            val data = page.read(source)
            val items = data.optJSONArray("items") ?: throw PageUnavailable()
            val before = batch.size
            skipped = skipped || data.optInt("skipped") > 0
            for (i in 0 until items.length()) {
                collect(items.getJSONObject(i))
                if (batch.size >= batch.limit) return result("Batas ${batch.limit} username tercapai.")
            }
            progress(batch.size, "${batch.size} akun unik · Langkah ${step + 1}")
            val position = data.optInt("pos")
            stalled = if (batch.size == before && lastPosition == position) stalled + 1 else 0
            lastPosition = position
            if (stalled >= 3) return result(when {
                batch.size == 0 -> "Tidak ada username yang bisa dipastikan. Buka daftar teman yang menampilkan @username atau tautan profil, lalu pindai lagi."
                !data.optBoolean("bottom") -> "Guliran terhenti. Hasil mungkin belum lengkap."
                else -> "Tidak ada akun baru yang termuat."
            })
        }
        return result("Batas waktu gulir tercapai. Hasil mungkin belum lengkap.")
    }
}

internal class PageUnavailable(
    val note: String = "Pemindaian terhenti. Pastikan halaman dan aplikasi tetap terbuka, lalu coba lagi.",
) : Exception()

internal class ScanPage private constructor(
    private val web: WebView,
    private val script: String,
    private val ready: () -> Boolean,
) {
    companion object {
        suspend fun attach(web: WebView, ready: () -> Boolean): ScanPage {
            val url = web.url.orEmpty()
            if (TikTokSite.isLoginPage(url)) throw PageUnavailable("Masuk ke TikTok lalu buka Pesan.")
            val script = withContext(Dispatchers.IO) {
                fun read(name: String) = web.context.assets.open(name).bufferedReader().use { it.readText() }
                "((cmd, index) => ${read("scan.js")}\n(cmd, index, ${read("composer.js")}))"
            }
            return ScanPage(web, script) {
                ready() && web.isAttachedToWindow && TikTokSite.sameScanPage(url, web.url.orEmpty())
            }
        }
    }

    suspend fun read(command: String, index: Int = -1): JSONObject {
        currentCoroutineContext().ensureActive()
        if (!ready()) throw PageUnavailable()
        val raw = withTimeoutOrNull(5000) {
            suspendCancellableCoroutine<String> { continuation ->
                web.evaluateJavascript("$script\n('$command', $index)") { value ->
                    if (continuation.isActive) continuation.resume(value ?: "null")
                }
            }
        } ?: throw PageUnavailable("WebView tidak merespons. Muat ulang TikTok dan coba lagi.")
        if (!ready()) throw PageUnavailable()
        val data = runCatching { JSONObject(raw) }.getOrNull()
            ?: throw PageUnavailable("Struktur halaman tidak bisa dibaca. Coba muat ulang TikTok.")
        if (data.optString("error") == "changed")
            throw PageUnavailable("Daftar berubah saat dipindai. Buka daftar yang sama lalu ulangi.")
        return data
    }

    suspend fun openChat(index: Int): JSONObject? {
        var atEnd = 0
        repeat(16) {
            val opened = read("open", index)
            if (opened.has("previous")) return opened
            if (!opened.optBoolean("wait")) throw PageUnavailable()
            atEnd = if (opened.optBoolean("bottom")) atEnd + 1 else 0
            if (atEnd >= 6) return null
            delay(350)
        }
        return null
    }

    suspend fun stableHeader(opened: JSONObject, waiting: () -> Unit = {}): JSONObject {
        val previous = opened.optString("previous").ifEmpty { opened.optString("previousGroup").asGroupKey() }
        var candidate = ""
        var stableSince = 0L
        var seen = false
        var extended = false
        val start = System.nanoTime()
        while (true) {
            delay(if (extended && candidate.isEmpty()) 250 else 90)
            val header = read("header")
            val present = header.optBoolean("hasHeader")
            seen = seen || present
            val id = header.optString("username").ifEmpty { header.optString("groupName").asGroupKey() }
            val elapsed = (System.nanoTime() - start) / 1_000_000
            if (id != candidate) stableSince = elapsed
            val unchanged = id.isNotEmpty() && id == previous && !opened.optBoolean("alreadyActive")
            // Usernames need two matching reads. A name alone may be the first
            // render of a personal profile, so wait for the handle to arrive.
            if (id.isNotEmpty() && id == candidate && !unchanged &&
                (!header.has("groupName") || elapsed - stableSince >= GROUP_SETTLE_MS)) return header
            if (elapsed >= 3000 && !extended) {
                extended = true
                waiting()
            }
            if (elapsed >= 6250 || (extended && present && id == candidate && (id.isEmpty() || unchanged))) {
                return JSONObject().put("hasHeader", present)
                    .put("disappeared", seen && !present)
                    .put("ambiguous", header.optBoolean("ambiguous"))
                    .put("unchanged", unchanged)
            }
            candidate = id
        }
    }
}
