package com.zakz.streak

import android.Manifest
import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.webkit.WebView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

@Composable
internal fun ScheduleCard(plan: Delivery, web: WebView?, current: () -> Boolean, valid: Boolean) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val state = DailySchedule.state
    val slot = state.slot
    var minute by rememberSaveable { mutableIntStateOf(state.minute) }
    var account by remember(plan) { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val time = clockLabel(slot?.minute ?: minute)

    fun verify(confirm: String? = null) {
        if (web == null || checking) return
        checking = true
        error = ""
        scope.launch {
            try {
                val id = DeliveryBridge.attach(web) { current() }.account()
                if (confirm == null) account = id
                else if (id != confirm || !current() || !valid ||
                    !owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) ||
                    !DailySchedule.enable(web, plan, minute, id))
                    error = "Sesi atau antrean berubah. Periksa kembali akun dan izin."
            } catch (e: CancellationException) {
                throw e
            } catch (e: RejectedAction) {
                error = e.reason
            } catch (_: Exception) {
                error = "Buka Pesan TikTok dan tunggu profil akun dimuat."
            } finally {
                checking = false
            }
        }
    }

    val alarmPermission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (DailySchedule.exact(ctx)) verify()
        else error = "Izinkan Alarm & pengingat untuk menjalankan jadwal."
    }

    fun requestAlarm() {
        if (!QueueService.notifications(ctx)) {
            error = "Aktifkan notifikasi Antrean pesan di Info aplikasi."
        } else if (Build.VERSION.SDK_INT >= 31 && !DailySchedule.exact(ctx)) {
            runCatching {
                alarmPermission.launch(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    Uri.parse("package:${ctx.packageName}")))
            }.onFailure { error = "Izinkan Alarm & pengingat di Setelan Android, lalu coba lagi." }
        } else verify()
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) requestAlarm()
        else error = "Aktifkan notifikasi agar kontrol dan laporan jadwal tersedia."
    }

    Surface(Modifier.fillMaxWidth(), color = colors.surface, shape = MaterialTheme.shapes.large) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Jadwal harian", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Text(when {
                    state.running -> "Berjalan"
                    slot != null -> "Aktif"
                    state.note.isNotEmpty() -> "Dijeda"
                    else -> "Nonaktif"
                }, color = if (slot != null) colors.primary else colors.onSurfaceVariant,
                    style = MaterialTheme.typography.labelLarge)
            }
            if (slot != null) {
                Text("$time  ·  @${slot.sender}", style = MaterialTheme.typography.titleLarge)
                if (!state.running) {
                    var now by remember(slot) { mutableLongStateOf(System.currentTimeMillis()) }
                    LaunchedEffect(slot, owner) {
                        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                            while (true) {
                                now = System.currentTimeMillis()
                                delay(1000)
                            }
                        }
                    }
                    Text(if (now >= slot.at) "Menunggu alarm Android" else "Kirim dalam ${remainingLabel(slot.at - now)}",
                        color = colors.primary, fontWeight = FontWeight.SemiBold)
                    Text("Tekan Home dan biarkan Pesan terbuka di Recent Apps. Menutup halaman akan menjeda jadwal.",
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    TextButton(onClick = { DailySchedule.disable(ctx) }) { Text("Matikan jadwal") }
                }
            } else if (plan.blocked != null || !valid) {
                Text("Periksa penerima dan selesaikan status yang tertunda sebelum menjadwalkan.",
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            } else if (web == null) {
                Text("Buka Pesan TikTok, lalu ketuk Lanjut untuk memilih jam dan memeriksa akun pengirim.",
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(time, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = {
                        TimePickerDialog(ctx, { _, h, m -> minute = h * 60 + m },
                            minute / 60, minute % 60, true).show()
                    }, enabled = !checking) { Text("Ubah jam") }
                }
                Text("Waktu HP · ${ZoneId.systemDefault().id}. Jadwal melewati penerima yang sudah dikirimi hari ini.",
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                OutlinedButton(modifier = Modifier.fillMaxWidth(), enabled = !checking,
                    onClick = {
                        error = ""
                        if (Build.VERSION.SDK_INT >= 33 && !QueueService.notifications(ctx))
                            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else requestAlarm()
                    }) { Text(if (checking) "Memeriksa akun…" else "Cek akun & jadwalkan") }
            }
            if (state.note.isNotEmpty()) Text(state.note, color = if (slot == null) colors.error else colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall)
            if (error.isNotEmpty()) Text(error, color = colors.error, style = MaterialTheme.typography.bodySmall)
        }
    }
    account?.let { sender ->
        val now = ZonedDateTime.now()
        val first = Instant.ofEpochMilli(nextAlarm(minute, now)).atZone(now.zone)
        val day = if (first.toLocalDate() == now.toLocalDate()) "hari ini" else "besok"
        AlertDialog(onDismissRequest = { account = null },
            title = { Text("Kirim setiap hari pukul $time?") },
            text = { Text("Mulai $day dari @$sender ke ${plan.targets.size} chat. Pesan dalam antrean ini akan dikirim otomatis setiap hari, termasuk saat layar mati.\n\nPastikan semua penerima setuju. Membuka chat bisa menandainya terbaca. Kamu bisa mematikan jadwal kapan saja.") },
            confirmButton = { TextButton(onClick = { account = null; verify(sender) }) { Text("Aktifkan jadwal") } },
            dismissButton = { TextButton(onClick = { account = null }) { Text("Batal") } })
    }
}
