package com.zakz.streak

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val success = Color(0xFF76DBB4)
private val attention = Color(0xFFFFCE81)
private val skipped = Color(0xFFA6ACFF)
private val indonesian = Locale.forLanguageTag("id-ID")
private val date = DateTimeFormatter.ofPattern("d MMM yyyy  ·  HH.mm", indonesian)
private val time = DateTimeFormatter.ofPattern("HH.mm.ss", indonesian)

@Composable
internal fun HistoryScreen(close: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val dao = remember { ReportDb.dao(ctx) }
    val warning by archiveWarning.collectAsStateWithLifecycle()
    var error by remember { mutableStateOf("") }
    val reports by remember(dao) {
        dao.observe().catch { error = "Riwayat gagal dibaca. Buka ulang halaman ini." }
    }.collectAsStateWithLifecycle(initialValue = null)
    val all = reports.orEmpty()
    var period by rememberSaveable { mutableStateOf(PeriodFilter.WEEK) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var deletion by remember { mutableStateOf<List<String>?>(null) }
    val owner = LocalLifecycleOwner.current
    var now by remember { mutableStateOf(ZonedDateTime.now()) }
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = ZonedDateTime.now()
                delay(30_000)
            }
        }
    }
    val zone = now.zone
    val visible = remember(all, period, now.toLocalDate(), zone) { all.inPeriod(period, now.toLocalDate(), zone) }
    val detail = all.find { it.id == selected }
    val listState = rememberLazyListState()
    val current = QueueService.activeReportId
    val removable = (detail?.let { listOf(it) } ?: visible).map { it.id }.filter { it != current }

    fun back() { if (detail != null) selected = null else close() }
    BackHandler { back() }
    Surface(Modifier.fillMaxSize(), color = colors.background) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = ::back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Kembali") }
                Text(if (detail == null) "Riwayat" else "Detail sesi", Modifier.weight(1f),
                    style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                if (removable.isNotEmpty()) IconButton(onClick = { deletion = removable }) {
                    Icon(Icons.Default.Delete, if (detail == null) "Hapus laporan periode ini" else "Hapus laporan ini")
                }
            }
            if (warning) Text("Sebagian hasil sesi gagal dicatat. Periksa juga log antrean.", color = attention)
            if (error.isNotBlank()) Text(error, color = colors.error)
            if (reports == null && error.isEmpty()) LinearProgressIndicator(Modifier.fillMaxWidth())
            else if (detail == null) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    PeriodFilter.entries.forEach { choice ->
                        FilterChip(selected = period == choice, onClick = {
                            period = choice
                            scope.launch { listState.scrollToItem(0) }
                        }, label = { Text(choice.label) })
                    }
                }
                LazyColumn(state = listState, modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 10.dp)) {
                    if (visible.isEmpty() && error.isEmpty()) item {
                        Text(if (all.isEmpty()) "Belum ada riwayat" else "Tidak ada sesi dalam periode ini",
                            style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 20.dp))
                        Text(if (all.isEmpty()) "Laporan akan muncul setelah antrean manual atau jadwal mulai dijalankan."
                            else "Pilih periode lain untuk melihat sesi sebelumnya.",
                            color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                    }
                    if (visible.isNotEmpty()) {
                        item {
                            val counts = remember(visible) { visible.flatMap { it.contacts }.countsByStatus() }
                            Summary("${visible.size} sesi  ·  ${period.label}", counts)
                        }
                        item { Text("Sesi pengiriman", style = MaterialTheme.typography.titleMedium) }
                        items(visible, key = { it.id }) { report ->
                            Surface(onClick = { selected = report.id }, color = colors.surface,
                                shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
                                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                        ReportHeading(report, current)
                                        Caption(date.withZone(zone).format(Instant.ofEpochMilli(report.started)))
                                        val counts = report.contacts.countsByStatus()
                                        Text(buildList {
                                            add("${counts.sent} terkirim")
                                            if (counts.skipped > 0) add("${counts.skipped} dilewati")
                                            if (counts.failed > 0) add("${counts.failed} gagal")
                                            if (counts.check > 0) add("${counts.check} perlu diperiksa")
                                            if (counts.pending > 0) add("${counts.pending} tertunda")
                                        }.joinToString("  ·  "), style = MaterialTheme.typography.bodyMedium)
                                        if (report.note.isNotEmpty()) Text(report.note, color = attention, maxLines = 2,
                                            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                                    }
                                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = colors.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    item { Caption("Hingga $REPORT_LIMIT sesi terakhir tersimpan di perangkat ini. Isi pesan tidak disalin ke laporan.") }
                }
            } else key(detail.id) {
                var query by rememberSaveable { mutableStateOf("") }
                val matches = detail.contacts.filter {
                    it.identity.contains(query.trim(), ignoreCase = true) ||
                        it.status.label.contains(query.trim(), ignoreCase = true)
                }
                LazyColumn(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    item {
                        ReportHeading(detail, current)
                        Caption("Mulai ${date.withZone(zone).format(Instant.ofEpochMilli(detail.started))}")
                        Caption("Pembaruan sesi ${date.withZone(zone).format(Instant.ofEpochMilli(detail.updated))}")
                    }
                    item { Summary("${detail.contacts.size} penerima", detail.contacts.countsByStatus()) }
                    if (detail.displayState(current) == RunState.INTERRUPTED)
                        item { Text("Sesi terputus. Periksa chat terakhir sebelum mencoba lagi.", color = attention) }
                    if (detail.note.isNotBlank()) item { Text(detail.note, color = attention) }
                    item {
                        OutlinedTextField(value = query, onValueChange = { query = it }, singleLine = true,
                            label = { Text("Cari penerima atau status") }, modifier = Modifier.fillMaxWidth())
                    }
                    if (matches.isEmpty()) item { Caption("Tidak ada penerima yang cocok.") }
                    items(matches, key = { it.key }) { row ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(row.identity, fontWeight = FontWeight.SemiBold)
                            val stamp = if (row.time == 0L) "" else {
                                val at = Instant.ofEpochMilli(row.time)
                                val day = Instant.ofEpochMilli(detail.started).atZone(zone).toLocalDate()
                                "  ·  " + (if (day == at.atZone(zone).toLocalDate()) time else date).withZone(zone).format(at)
                            }
                            Text(row.status.label + stamp, color = when (row.status) {
                                Receipt.SENT -> success
                                Receipt.SKIPPED -> skipped
                                Receipt.FAILED -> colors.error
                                Receipt.CHECK, Receipt.NOT_SENT -> attention
                                Receipt.WAITING -> colors.onSurfaceVariant
                            }, style = MaterialTheme.typography.bodyMedium)
                            if (row.note.isNotEmpty()) Caption(row.note)
                            HorizontalDivider(Modifier.padding(top = 8.dp), color = colors.surface)
                        }
                    }
                }
            }
        }
    }

    deletion?.let { ids ->
        AlertDialog(onDismissRequest = { deletion = null },
            title = { Text("Hapus ${ids.size} laporan?") },
            text = { Text("Laporan yang dipilih akan dihapus dari perangkat. Antrean, jadwal, dan catatan pencegahan kirim ganda tetap tersimpan.") },
            confirmButton = { TextButton(onClick = {
                deletion = null
                scope.launch {
                    try {
                        dao.delete(ids)
                        selected = null
                    } catch (_: Exception) {
                        error = "Laporan gagal dihapus."
                    }
                }
            }) { Text("Hapus") } },
            dismissButton = { TextButton(onClick = { deletion = null }) { Text("Batal") } })
    }
}

@Composable
private fun Caption(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
}

@Composable
private fun ReportHeading(report: RunReport, current: String?) {
    val state = report.displayState(current)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(if (report.scheduled) "Terjadwal" else "Manual", Modifier.weight(1f), fontWeight = FontWeight.Bold)
        Text(if (state == RunState.ACTIVE && QueueService.paused) "Dijeda" else state.label,
            color = when (state) {
                RunState.FINISHED -> success
                RunState.ACTIVE -> colors.primary
                else -> attention
            }, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun Summary(title: String, counts: ReportCounts) {
    val parts = listOf(
        Triple("Terkirim", counts.sent, success), Triple("Dilewati", counts.skipped, skipped),
        Triple("Gagal", counts.failed, colors.error), Triple("Perlu diperiksa", counts.check, attention),
        Triple("Tertunda", counts.pending, colors.onSurfaceVariant)
    )
    Surface(color = colors.surface, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Caption(title)
            Text("${counts.sent} terkirim", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth().height(7.dp)) {
                parts.forEach { (_, count, color) ->
                    if (count > 0) Spacer(Modifier.weight(count.toFloat()).fillMaxHeight().background(color))
                }
            }
            parts.drop(1).chunked(2).forEach { pair ->
                Row {
                    pair.forEach { (label, count, color) ->
                        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                            Text("$count", color = color, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(6.dp))
                            Caption(label)
                        }
                    }
                }
            }
        }
    }
}
