package com.zakz.streak

import android.Manifest
import android.app.ActivityManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

private enum class Prompt { NEW, START, RETRY, SENT, STOP }

@Composable
internal fun DeliveryScreen(
    close: () -> Unit,
    web: WebView? = null,
    current: () -> Boolean = { true },
    openMessages: (() -> Unit)? = null,
    manage: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    val store = remember { DeliveryStore(context) }
    val dao = remember { FriendsDb.dao(context) }
    val rows by remember { dao.observe() }.collectAsStateWithLifecycle(emptyList())
    val choices = remember(rows) { RecipientSelection(rows) }
    var saved by remember { mutableStateOf(store.load()) }
    DisposableEffect(store) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> saved = store.load() }
        store.prefs.registerOnSharedPreferenceChangeListener(listener)
        saved = store.load()
        onDispose { store.prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    var draft by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var variants by rememberSaveable { mutableStateOf(false) }
    var batch by rememberSaveable { mutableIntStateOf(5) }
    var extra by rememberSaveable { mutableIntStateOf(0) }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var prompt by remember { mutableStateOf<Prompt?>(null) }
    var history by rememberSaveable { mutableStateOf(false) }
    var showLog by remember { mutableStateOf(false) }
    var help by rememberSaveable { mutableStateOf(false) }
    val plan = saved
    val blocked = plan?.blocked
    val active = QueueService.active
    val scheduled = DailySchedule.state.slot != null
    val valid = plan?.matches(choices) == true

    fun persist(value: Delivery?) {
        if (QueueService.active || DailySchedule.state.slot != null || busy) return
        busy = true
        error = ""
        scope.launch {
            try {
                store.replace(plan, value)
            } catch (_: Exception) {
                error = "Penyimpanan gagal atau antrean berubah. Periksa status sebelum melanjutkan."
            } finally {
                saved = store.load()
                busy = false
            }
        }
    }

    fun begin() {
        if (web != null && plan != null && valid && current() &&
            lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            error = ""
            QueueService.begin(web, plan)
        } else error = "Buka ulang halaman Pesan dan periksa pilihan."
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) begin() else {
            error = "Izinkan notifikasi agar tombol Jeda dan Stop tersedia."
            help = true
        }
    }

    if (history) {
        HistoryScreen { history = false }
        return
    }
    BackHandler { if (!busy) close() }
    Surface(modifier = Modifier.fillMaxSize(), color = colors.background) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Antrean pesan", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold)
                TextButton(onClick = { history = true }, enabled = !busy) { Text("Riwayat") }
                IconButton(onClick = close, enabled = !busy) { Icon(Icons.Filled.Close, "Tutup panel") }
            }
            LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 12.dp)) {
                if (plan == null) {
                    item {
                        OutlinedTextField(value = draft, onValueChange = { draft = it }, modifier = Modifier.fillMaxWidth(),
                            label = { Text(if (variants) "Satu pesan per baris" else "Pesan kustom") },
                            placeholder = { Text("Semangat hari ini! 🔥") }, minLines = 2, maxLines = 6, enabled = !busy)
                        Row {
                            for (emoji in listOf("🔥", "✨", "🙌", "😊", "👋")) {
                                TextButton(onClick = {
                                    val range = draft.selection
                                    draft = TextFieldValue(draft.text.replaceRange(range.min, range.max, emoji),
                                        TextRange(range.min + emoji.length))
                                }, contentPadding = PaddingValues(4.dp), modifier = Modifier.width(48.dp)) {
                                    Text(emoji, style = MaterialTheme.typography.titleLarge)
                                }
                            }
                        }
                        Row(Modifier.toggleable(variants, role = Role.Switch, onValueChange = { variants = it })
                            .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Variasi bergiliran", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                            Switch(checked = variants, onCheckedChange = null)
                        }
                        if (variants) {
                            Text("Tulis beberapa versi, satu per baris. Periksa versi tiap kontak sebelum mulai.",
                                color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = {
                                draft = TextFieldValue("Jaga streak 🔥\nLanjut streak hari ini ✨\nSemangat! 🔥")
                            }, enabled = draft.text.isBlank()) { Text("Gunakan contoh variasi") }
                        }
                    }
                    item {
                        Surface(color = colors.surface, shape = MaterialTheme.shapes.large) {
                            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                                Text("Chat per batch", style = MaterialTheme.typography.titleMedium)
                                Options((5..8).toList(), batch) { batch = it }
                                Text("Jeda ekstra antarbatch (detik)", style = MaterialTheme.typography.titleSmall)
                                Options(listOf(0, 15, 30, 60), extra) { extra = it }
                                Text("Jeda acak 3–8 detik setelah setiap kontak. Jeda ekstra ditambahkan setelah tiap batch.",
                                    color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    item {
                        Text(if (choices.queueReady) choices.selected.counts() else "Periksa pilihan di Kelola penerima",
                            style = MaterialTheme.typography.titleMedium)
                        Text("Menyimpan belum mengirim pesan. Pilih hanya teman dan grup yang setuju.",
                            color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                    items(choices.selected.sortedByDescending { it.isSource }, key = { it.key }) { FriendRow(it) }
                } else {
                    item {
                        Surface(color = colors.surface, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (scheduled && !active) Text("Antrean terakhir", color = colors.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelLarge)
                                Text("${plan.sent} dari ${plan.targets.size} terkirim", style = MaterialTheme.typography.titleLarge)
                                LinearProgressIndicator(progress = { plan.sent.toFloat() / plan.targets.size },
                                    modifier = Modifier.fillMaxWidth())
                                Text("${plan.batchSize} chat per batch  ·  3–8 dtk  ·  +${plan.extraSeconds} dtk antarbatch",
                                    color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                                if (plan.messages.size == 1) Text(plan.messages.first())
                                else Text("${plan.messages.size} variasi bergiliran")
                            }
                        }
                    }
                    if (!busy && (!active || scheduled)) item(key = "schedule:daily") {
                        ScheduleCard(plan, web, current, valid)
                    }
                    item {
                        Text(when {
                            QueueService.paused -> "Dijeda. Pesan yang sudah diproses tetap diperiksa."
                            active -> QueueService.status
                            scheduled -> "Matikan jadwal untuk mengganti antrean atau memulai secara manual."
                            blocked?.outcome == Outcome.NOT_SENT -> "Belum dikirim · ${blocked.identity}\n${blocked.note}"
                            blocked != null -> "Dijeda · ${blocked.identity}\n${blocked.note.ifBlank { "Periksa hasil di TikTok." }}"
                            plan.complete -> "Semua penerima sudah diproses."
                            !valid -> "Pilihan berubah. Periksa daftar atau buat antrean baru."
                            web == null -> "Buka Pesan TikTok, periksa akun aktif, lalu ketuk Lanjut."
                            else -> "Pastikan akun aktif dan penerima benar. Buka chat pertama jika kontak sulit ditemukan."
                        }, color = if (blocked != null && !active) colors.error else colors.onSurfaceVariant)
                        if (blocked != null && !active) {
                            Row {
                                if (blocked.outcome != Outcome.NOT_SENT)
                                    TextButton(onClick = { prompt = Prompt.SENT }, enabled = !busy) { Text("Sudah terkirim") }
                                TextButton(onClick = { prompt = Prompt.RETRY }, enabled = !busy) { Text("Coba lagi") }
                            }
                        }
                    }
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Penerima", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            TextButton(onClick = { showLog = !showLog }) { Text(if (showLog) "Tutup log" else "Log status") }
                        }
                    }
                    if (showLog) {
                        val clock = DateFormat.getTimeInstance(DateFormat.MEDIUM)
                        items(plan.log.asReversed()) { event ->
                            val name = plan.targets.find { it.key == event.key }?.identity.orEmpty()
                            Text("${clock.format(Date(event.time))}  $name  ${event.detail}",
                                color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    items(plan.targets, key = { it.key }) { row ->
                        Column {
                            Text(row.identity, fontWeight = FontWeight.SemiBold)
                            if (plan.messages.size > 1) Text(plan.messageFor(row), style = MaterialTheme.typography.bodyMedium)
                            Text(if (row.outcome == Outcome.SENT && row.note == ALREADY_SENT) ALREADY_SENT
                                else if (row.outcome == Outcome.SENT && row.note == OUTGOING_NOTE)
                                "Terkirim · terlihat di chat" else row.outcome.label,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (row.blocked) colors.primary else colors.onSurfaceVariant)
                        }
                    }
                    if (!active && !scheduled && blocked?.outcome != Outcome.NEEDS_RETRY) item {
                        TextButton(onClick = { prompt = Prompt.NEW }, enabled = !busy) { Text("Buat antrean baru") }
                    }
                }
            }
            if (!active) {
                TextButton(onClick = { help = true }) { Text("Pengaturan latar belakang · HyperOS") }
                if (web != null && QueueService.status.isNotBlank() && blocked == null && plan?.complete == false &&
                    !QueueService.status.startsWith("Selesai") && !QueueService.status.startsWith("Dijeda"))
                    Text(QueueService.status, style = MaterialTheme.typography.bodySmall, color = colors.primary)
            }
            if (error.isNotEmpty()) Text(error, color = colors.error)
            val wide = Modifier.fillMaxWidth().padding(vertical = 6.dp).heightIn(min = 50.dp)
            when {
                busy -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp))
                active -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = {
                        QueueService.command(if (QueueService.paused) QueueService.RESUME else QueueService.PAUSE)
                    }, modifier = Modifier.weight(1f)) { Text(if (QueueService.paused) "Lanjut" else "Jeda") }
                    OutlinedButton(onClick = { prompt = Prompt.STOP }, modifier = Modifier.weight(1f)) { Text("Stop") }
                }
                plan == null && choices.queueReady -> Button(modifier = wide, enabled = draft.text.isNotBlank(),
                    onClick = { persist(Delivery.create(draft.text, choices, batch, extra, variants)) }) { Text("Simpan antrean") }
                scheduled -> Button(onClick = close, modifier = wide) { Text("Kembali ke Pesan") }
                plan?.complete == true && (web != null || !valid) ->
                    Button(onClick = close, modifier = wide) { Text("Selesai") }
                plan == null || !valid -> Button(modifier = wide, onClick = manage ?: close) {
                    Text(if (manage == null) "Tutup panel" else "Kelola penerima")
                }
                web == null && openMessages != null -> Button(onClick = openMessages, modifier = wide) { Text("Buka Pesan TikTok") }
                blocked != null -> Button(onClick = close, modifier = wide) { Text("Periksa di TikTok") }
                else -> Button(modifier = wide, onClick = { prompt = Prompt.START }) { Text("Mulai antrean") }
            }
        }
    }
    if (help) BackgroundHelp { help = false }
    val ask = prompt
    if (ask != null && plan != null) AlertDialog(
        onDismissRequest = { prompt = null },
        title = { Text(when (ask) {
            Prompt.NEW -> "Hapus antrean dan log?"
            Prompt.START -> "Kirim ke ${plan.targets.size - plan.sent} chat?"
            Prompt.RETRY -> "Siapkan ulang ${blocked?.identity}?"
            Prompt.SENT -> "Sudah terkirim ke ${blocked?.identity}?"
            Prompt.STOP -> "Hentikan antrean?"
        }) },
        text = { Text(when (ask) {
            Prompt.NEW -> "Log antrean ini akan dihapus. Laporan sesi di Riwayat tetap tersimpan. Antrean manual baru bisa mengirim ulang ke penerima yang sama."
            Prompt.START -> "Mulai dari ${plan.next?.identity}. Pesan sungguhan akan dikirim satu per satu, termasuk saat aplikasi di latar belakang. Pastikan akun benar dan penerima setuju. Navigasi bisa menandai chat sebagai dibaca."
            Prompt.RETRY -> if (blocked?.outcome == Outcome.NOT_SENT)
                "Pesan belum dikirim. Penerima ini akan diperiksa ulang saat kamu memulai antrean. Penerima yang sudah selesai tetap dilewati."
                else "Pastikan pesan belum terkirim dan pembatasan sudah berakhir. Kontak akan kembali menunggu sampai kamu menekan Mulai."
            Prompt.SENT -> "Konfirmasi hanya setelah melihat pesan terkirim di TikTok. Kontak ini tidak akan dikirimi lagi dalam antrean ini."
            Prompt.STOP -> "Pesan yang sudah dikirim tidak dapat dibatalkan. Jadwal aktif juga akan dijeda."
        }) },
        confirmButton = { TextButton(onClick = {
            prompt = null
            when (ask) {
                Prompt.NEW -> { draft = TextFieldValue(); showLog = false; persist(null) }
                Prompt.START -> if (Build.VERSION.SDK_INT >= 33 && !context.getSystemService(NotificationManager::class.java).areNotificationsEnabled())
                    permission.launch(Manifest.permission.POST_NOTIFICATIONS) else begin()
                Prompt.RETRY -> if (blocked != null) persist(plan.update(blocked.key, Outcome.PENDING, "Disiapkan ulang secara manual"))
                Prompt.SENT -> if (blocked != null && blocked.outcome != Outcome.NOT_SENT)
                    persist(plan.update(blocked.key, Outcome.SENT, "Dikonfirmasi manual"))
                Prompt.STOP -> QueueService.command(QueueService.STOP)
            }
        }) { Text(if (ask == Prompt.START) "Mulai kirim" else "Ya, lanjutkan") } },
        dismissButton = { TextButton(onClick = { prompt = null }) { Text("Batal") } }
    )
}

@Composable
private fun Options(options: List<Int>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { value ->
            FilterChip(selected = value == selected, onClick = { onSelect(value) },
                label = { Text(value.toString()) }, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun BackgroundHelp(close: () -> Unit) {
    val context = LocalContext.current
    val power = context.getSystemService(PowerManager::class.java)
    val activity = context.getSystemService(ActivityManager::class.java)
    var summary by remember { mutableStateOf("") }
    LifecycleResumeEffect(Unit) {
        val restricted = Build.VERSION.SDK_INT >= 28 && activity.isBackgroundRestricted
        val mode = if (power.isPowerSaveMode) "aktif" else "mati"
        val idle = if (power.isIgnoringBatteryOptimizations(context.packageName)) "dikecualikan" else "standar"
        summary = "Hemat daya $mode · Optimasi Android $idle" +
            if (restricted) "\nAndroid membatasi aplikasi di latar belakang." else ""
        onPauseOrDispose { }
    }
    AlertDialog(onDismissRequest = close, title = { Text("Latar belakang") }, text = {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Text("${Build.MANUFACTURER} ${Build.MODEL}\n$summary", color = colors.primary) }
            item { Text("1. Izinkan notifikasi untuk mengakses Jeda, Lanjut dan Stop.") }
            item { Text("2. Di Xiaomi atau POCO, misalnya X7 Pro, buka Info aplikasi → Penghemat baterai → Tanpa batasan (No restrictions), jika tersedia.") }
            item { Text("3. Kunci Zakz Streak di Aplikasi terkini (Recent Apps). Atau buka Keamanan → Setelan → Peningkatan kecepatan → Kunci aplikasi.") }
            item { Text("4. Tekan Home tanpa menghapus aplikasi dari daftar. Nama menu bisa berbeda. Status kunci HyperOS tidak dapat diperiksa di sini.") }
            item { Text("Pengaturan ini bisa menambah pemakaian baterai. Jika WebView berhenti, periksa chat terakhir sebelum mencoba lagi.") }
        }
    }, confirmButton = { TextButton(onClick = {
        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
    }) { Text("Info aplikasi") } }, dismissButton = { TextButton(onClick = close) { Text("Tutup") } })
}
