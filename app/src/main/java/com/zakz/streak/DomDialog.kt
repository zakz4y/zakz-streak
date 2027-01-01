package com.zakz.streak

import android.webkit.WebView
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.CancellationException

@Composable
internal fun DomDialog(web: WebView, current: () -> Boolean, close: () -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val clipboard = LocalClipboardManager.current
    var attempt by remember { mutableIntStateOf(0) }
    var report by remember(attempt) { mutableStateOf<DomReport?>(null) }
    var error by remember(attempt) { mutableStateOf<String?>(null) }
    var copied by remember(attempt) { mutableStateOf(false) }
    LaunchedEffect(web, attempt) {
        try {
            report = inspectDom(web) { current() && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (unavailable: PageUnavailable) {
            error = unavailable.note
        } catch (_: Exception) {
            error = "Pemeriksaan gagal. Muat ulang halaman TikTok."
        }
    }
    val result = report
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Diagnostik DOM") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when {
                    error != null -> Text(error.orEmpty())
                    result == null -> {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text("Memeriksa header, sidebar, editor dan tombol kirim. Pemeriksaan ini tidak mengubah draf atau mengirim pesan.")
                    }
                    else -> {
                        Text(result.summary, color = colors.primary, fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.titleMedium)
                        Text(result.hint)
                        Text("Laporan hanya berisi status dan angka. Nama, username, foto, dan isi pesan tidak disalin.",
                            style = MaterialTheme.typography.bodySmall)
                        HorizontalDivider()
                        result.metrics.forEach { (key, value) ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(key, modifier = Modifier.weight(1.3f), style = MaterialTheme.typography.bodySmall)
                                Text(value, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                                    textAlign = TextAlign.End, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        HorizontalDivider()
                        OutlinedButton(onClick = { attempt++ }, modifier = Modifier.fillMaxWidth()) {
                            Text("Periksa lagi")
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (result != null) {
                Button(onClick = {
                    clipboard.setText(AnnotatedString(result.asText()))
                    copied = true
                }) { Text(if (copied) "Disalin" else "Salin laporan") }
            } else if (error != null) {
                TextButton(onClick = { attempt++ }) { Text("Periksa lagi") }
            }
        },
        dismissButton = {
            TextButton(onClick = close) { Text("Tutup") }
        }
    )
}
