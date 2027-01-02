package com.zakz.streak

import android.webkit.WebView
import kotlinx.coroutines.delay
import org.json.JSONObject

internal data class DomReport(
    val summary: String,
    val hint: String,
    val metrics: List<Pair<String, String>>,
) {
    fun asText() = buildString {
        appendLine("Zakz Streak 0.7.0 · Diagnostik DOM")
        appendLine(summary)
        metrics.forEach { (label, value) -> appendLine("$label · $value") }
    }.trimEnd()
}

// Never copy a page-supplied string into the UI, logs or clipboard. Only
// counters and flags are allowed across the diagnostic boundary.
internal suspend fun inspectDom(web: WebView, ready: () -> Boolean): DomReport {
    val page = ScanPage.attach(web, ready)
    val start = System.nanoTime()
    var firstHeader: Long? = null
    var lastHeader: Long? = null
    var hitCount = 0
    var consecutive = 0
    var groupSince: Long? = null
    var samples = 0
    while (true) {
        val data = page.read("diagnose")
        if (!data.optBoolean("messages")) throw PageUnavailable("Buka Pesan TikTok dan pilih satu chat terlebih dahulu.")
        if (data.optBoolean("dialog")) throw PageUnavailable("Tutup jendela daftar teman TikTok lalu periksa lagi.")
        val ms = (System.nanoTime() - start) / 1_000_000
        samples++
        if (data.optBoolean("selected")) {
            if (firstHeader == null) firstHeader = ms
            lastHeader = ms
            hitCount++
        }
        consecutive = if (data.optBoolean("unique")) consecutive + 1 else 0
        groupSince = if (data.optBoolean("group")) groupSince ?: ms else null
        val group = groupSince != null && ms - groupSince >= GROUP_SETTLE_MS
        if (consecutive >= 3 || group || ms >= 6000) {
            return domReport(data, firstHeader, lastHeader, hitCount, samples, ms, group)
        }
        delay(300)
    }
}

private fun domReport(
    data: JSONObject,
    first: Long?,
    last: Long?,
    hits: Int,
    samples: Int,
    elapsed: Long,
    group: Boolean,
): DomReport {
    fun count(key: String) = data.optInt(key).coerceIn(0, 100_000)
    val chosen = data.optBoolean("selected")
    val unique = data.optBoolean("unique")
    val ambiguous = data.optBoolean("ambiguous")
    val candidates = count("candidates")
    val sidebar = when {
        count("sidebarRows") == 0 -> "Belum dimuat"
        count("sidebarHit") == 0 -> "Baris tertutup"
        data.optBoolean("sidebarBlank") -> "Posisi baris tidak sesuai"
        data.optBoolean("sidebarScroll") -> "Bisa digulir"
        else -> "Baris terlihat"
    }
    val (summary, hint) = when {
        ambiguous -> "Identitas belum pasti" to "Ada beberapa header atau username. Pastikan hanya satu percakapan aktif."
        chosen && unique -> "Username terdeteksi" to when {
            count("sidebarRows") == 0 -> "Baris chat belum dimuat. Tunggu daftar muncul sebelum melanjutkan."
            data.optBoolean("sidebarBlank") -> "Daftar sudah dimuat tetapi ada ruang kosong. Pilih Pulihkan tampilan lalu periksa kembali."
            count("sidebarHit") == 0 -> "Baris chat tertutup. Periksa apakah ada jendela di atas daftar."
            !data.optBoolean("editable") -> "Editor belum siap. Pastikan kotak pesan sudah tampil."
            count("sendButtons") > 1 -> "Ada beberapa kandidat kirim. Aplikasi tidak akan memilih secara acak."
            count("sendButtons") == 1 && !data.optBoolean("sendEnabled") -> "Tombol kirim nonaktif. Periksa izin pesan atau pembatasan TikTok."
            !data.optBoolean("sendEnabled") -> "Tombol kirim bisa tersembunyi saat editor kosong. Periksa lagi setelah mengetik draf tanpa mengirimnya."
            else -> "Editor dan tombol kirim terdeteksi. Pemeriksaan ini tidak mengirim pesan."
        }
        chosen && group -> "Grup terdeteksi" to if (data.optBoolean("groupVerified"))
            "Penanda grup atau jumlah anggota ditemukan. Periksa nama grup sebelum melanjutkan."
            else "Nama terlihat, tetapi bukti grup belum cukup untuk pengiriman."
        chosen -> "Identitas belum terbaca" to "Tunggu sampai @username atau nama grup tampil, lalu periksa lagi."
        hits > 0 -> "Header sempat muncul" to "Tunggu halaman selesai dimuat, lalu ulangi pemeriksaan."
        candidates > 0 -> "Header tersembunyi" to "Geser halaman sampai panel kanan terlihat, lalu periksa lagi."
        count("top") > 0 -> "Blok profil belum pasti" to "Bagian atas panel ditemukan. Pastikan foto dan @username terlihat pada chat pribadi, lalu salin laporan jika tetap gagal."
        count("rejected") > 0 -> "Penanda header tersaring" to "Posisi penanda juga cocok dengan area pesan atau kontrol. Salin laporan untuk pemeriksaan lebih lanjut."
        count("panes") > 0 -> "Header belum dikenali" to "Panel chat terdeteksi. Jika nama terlihat, salin laporan ini untuk memeriksa struktur halaman."
        else -> "Panel chat belum terdeteksi" to "Pastikan satu chat sudah terbuka dalam mode desktop. Jika terlihat, salin laporan ini."
    }
    val location = when {
        !chosen -> "—"
        data.optBoolean("inside") -> "Di dalam panel"
        else -> "Di luar panel"
    }
    val timing = if (first == null) "—" else "$first / $last ms"
    val x = if (chosen) "${data.optInt("x").coerceIn(-100_000, 100_000)} px" else "—"
    val panel = if (count("paneWidth") > 0)
        "${data.optInt("paneX").coerceIn(-100_000, 100_000)} / ${count("paneWidth")} px" else "—"
    fun control(total: String, active: String) = when (val n = count(total)) {
        0 -> "Tidak terdeteksi"
        1 -> if (data.optBoolean(active)) "Aktif" else "Nonaktif"
        else -> "$n kandidat"
    }
    return DomReport(summary, hint, listOf(
        "Ukuran halaman" to "${count("layout")} × ${count("layoutHeight")} px",
        "Gulir luar" to if (data.optBoolean("outerLocked")) "Terkunci" else "Bebas",
        "Sidebar" to sidebar,
        "Dimuat / di layar" to "${count("sidebarRows")} / ${count("sidebarVisible")}",
        "Baris tidak tertutup" to count("sidebarHit").toString(),
        "Gulir / tinggi daftar" to "${count("sidebarY")} / ${count("sidebarHeight")} px",
        "Ruang kosong atas" to "${count("sidebarGap")} px",
        "Sampel antrean" to count("polls").toString(),
        "Daftar bermasalah / setelah klik" to "${count("emptyPolls")} / ${count("emptyAfter")}",
        "Baris dapat disentuh paling sedikit" to if (count("polls") > 0) count("minHit").toString() else "—",
        "Gulir / ruang kosong terbesar" to if (count("polls") > 0) "${count("maxScroll")} / ${count("maxGap")} px" else "—",
        "Tinggi minimum / offset terbesar" to if (count("polls") > 0) "${count("minHeight")} / ${count("maxOffset")} px" else "—",
        "Kolom pesan" to control("fields", "editable"),
        "Tombol kirim" to control("sendButtons", "sendEnabled"),
        "Kandidat / ikon" to "${count("sendButtons")} / ${count("icons")}",
        "Penanda kirim" to when (count("sendMethod")) {
            1 -> "Atribut TikTok"
            2 -> "Label kirim"
            3 -> "Ikon kirim"
            4 -> "Formulir"
            else -> "—"
        },
        "Kunci sentuhan" to if (data.optBoolean("touchLocked")) "Aktif" else "Mati",
        "Tinggi terlihat" to "${count("visibleHeight")} px",
        "Gulir / offset Y" to "${count("scrollY")} / ${count("offsetY")} px",
        "Baris / teks di riwayat" to if (data.optBoolean("dmList"))
            "${count("dmItems")} / ${count("dmTexts")}" else "—",
        "Jarak ke pesan terbaru" to if (data.optBoolean("dmList")) "${count("dmGap")} px" else "—",
        "Baris chat" to count("rows").toString(),
        "Panel / punya ukuran" to "${count("panes")} / ${count("boxes")}",
        "Metode" to when {
            !chosen -> "—"
            data.optBoolean("fallback") -> "Blok profil"
            else -> "Penanda header"
        },
        "Penanda / tersaring" to "${count("markers")} / ${count("rejected")}",
        "Blok atas diperiksa" to count("top").toString(),
        "Avatar / tautan" to "${count("avatars")} / ${count("links")}",
        "ID / pasangan nama" to "${count("ids")} / ${count("pairs")}",
        "Kandidat header" to candidates.toString(),
        "Ditandai tersembunyi" to count("blocked").toString(),
        "Header terlihat" to count("headers").toString(),
        "Letak header" to location,
        "Username unik" to if (unique) "Ya" else "Tidak",
        "Nama grup terdeteksi" to if (group) "Ya" else "Tidak",
        "Header terpilih" to "$hits / $samples kali",
        "Awal / akhir terdeteksi" to timing,
        "Durasi pemeriksaan" to "$elapsed ms",
        "Layar / halaman" to "${count("width")} / ${count("layout")} px",
        "Posisi X / lebar panel" to panel,
        "Gulir horizontal" to "${count("scroll")} px",
        "Posisi X header" to x,
    ))
}
