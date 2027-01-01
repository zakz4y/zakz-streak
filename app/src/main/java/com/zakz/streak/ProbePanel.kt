package com.zakz.streak

import android.Manifest
import android.app.NotificationManager
import android.os.Build
import android.webkit.WebView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
internal fun ProbeButton(web: WebView?) {
    var show by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val notifications = context.getSystemService(NotificationManager::class.java)
    val report = ProbeService.report
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (web != null) ProbeService.begin(web)
    }
    IconButton(onClick = { show = true }, enabled = web != null || report.started != 0L) {
        if (report.active) {
            CircularProgressIndicator(progress = { report.elapsed.toFloat() / DURATION_MS },
                modifier = Modifier.size(24.dp), strokeWidth = 3.dp)
        } else {
            Icon(Icons.Default.PlayArrow, "Uji latar belakang", tint = colors.primary)
        }
    }
    if (!show) return
    AlertDialog(
        onDismissRequest = { show = false },
        title = { Text("Uji latar belakang") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Selama 90 detik, tekan Home atau buka aplikasi lain. Kembali ke sini untuk melihat hasil.")
                Text("Tes hanya menjalankan perhitungan JavaScript. Tidak membaca atau mengirim chat.",
                    style = MaterialTheme.typography.bodySmall)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(report.status, modifier = Modifier.weight(1f), fontWeight = FontWeight.Bold, color = colors.primary)
                    if (report.active) Text("${report.remaining} dtk")
                }
                LinearProgressIndicator(progress = { report.elapsed.toFloat() / DURATION_MS },
                    modifier = Modifier.fillMaxWidth())
                Text("Respons tepat waktu / pemeriksaan", style = MaterialTheme.typography.labelMedium)
                Condition.entries.forEach { mode ->
                    val count = report.checks[mode]
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(mode.label)
                        Text(if (count == null) "—" else "${count.ok} / ${count.sent}", fontWeight = FontWeight.Bold)
                    }
                }
                Text("Jadwal terlewat  ·  ${report.missed}")
                if (report.batteryStart != null && report.batteryEnd != null) {
                    Text("Baterai perangkat  ·  ${report.batteryStart}% → ${report.batteryEnd}%")
                }
                if (report.paused) Text("Waktu tetap berjalan selama jeda.")
                if (report.active && !notifications.areNotificationsEnabled()) {
                    Text("Notifikasi nonaktif. Gunakan kontrol di sini.", color = colors.primary)
                }
            }
        },
        confirmButton = {
            if (report.active) {
                TextButton(onClick = {
                    ProbeService.command(context, if (report.paused) ProbeService.RESUME else ProbeService.PAUSE)
                }) { Text(if (report.paused) "Lanjut" else "Jeda") }
                Button(onClick = { ProbeService.command(context, ProbeService.STOP) }) { Text("Stop") }
            } else {
                Button(enabled = web != null, onClick = {
                    if (Build.VERSION.SDK_INT >= 33 && !notifications.areNotificationsEnabled()) {
                        permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else if (web != null) ProbeService.begin(web)
                }) { Text(if (report.started == 0L) "Start" else "Uji lagi") }
            }
        },
        dismissButton = { TextButton(onClick = { show = false }) { Text("Tutup") } },
    )
}
