package com.zakz.streak

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class Panel { SOURCE, REVIEW, DELETE }

@Composable
internal fun FriendsScreen(back: () -> Unit, scan: () -> Unit) {
    val context = LocalContext.current
    val dao = remember { FriendsDb.dao(context) }
    val rows by remember { dao.observe() }.collectAsStateWithLifecycle(emptyList())
    val choices = remember(rows) { RecipientSelection(rows) }
    val scope = LocalLifecycleOwner.current.lifecycleScope
    var menu by remember { mutableStateOf(false) }
    var panel by rememberSaveable { mutableStateOf<Panel?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(RecipientFilter.ALL) }
    val visible = remember(rows, query, filter) { rows.matching(query, filter) }
    val list = rememberLazyListState()
    LaunchedEffect(query, filter) { list.scrollToItem(0) }

    // Finish writes even when the user immediately returns to the home screen.
    fun write(block: suspend FriendsDao.() -> Unit) {
        scope.launch {
            try {
                dao.block()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Toast.makeText(context, "Pilihan gagal disimpan. Coba lagi.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    BackHandler(onBack = back)
    Column(Modifier.fillMaxSize().imePadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Kembali") }
            Column(Modifier.weight(1f)) {
                Text("Penerima", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(rows.counts(), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            if (rows.isNotEmpty()) Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Menu penerima") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Hapus semua kontak", color = colors.error) },
                        onClick = { menu = false; panel = Panel.DELETE })
                }
            }
        }
        if (rows.isEmpty()) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).fillMaxWidth(),
                verticalArrangement = Arrangement.Center) {
                Icon(Icons.Default.Person, null, Modifier.size(46.dp), tint = colors.primary)
                Text("Belum ada kontak", style = MaterialTheme.typography.titleLarge)
                Text("Buka Pesan di TikTok lalu pilih ⋮ → Pindai teman. Simpan hasilnya untuk memilih penerima.",
                    color = colors.onSurfaceVariant)
            }
            Button(onClick = scan, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text("Buka pesan untuk memindai")
            }
        } else {
            LazyColumn(state = list, modifier = Modifier.weight(1f).fillMaxWidth()) {
                item("tools") {
                    SourceCard(choices) { panel = Panel.SOURCE }
                    RecipientSearch(query) { query = it }
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (option in RecipientFilter.entries) {
                            val title = when (option) {
                                RecipientFilter.ALL -> "Semua"
                                RecipientFilter.SELECTED -> "Dipilih · ${choices.selected.size}"
                                RecipientFilter.CHECK -> "Periksa · ${rows.count { !it.canChoose }}"
                            }
                            FilterChip(selected = filter == option, onClick = { filter = option },
                                label = { Text(title) }, colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = colors.primary.copy(alpha = 0.17f),
                                    selectedLabelColor = colors.primary))
                        }
                    }
                    if (filter == RecipientFilter.CHECK) {
                        Text("Kontak mungkin di luar batas pindai. Pindai ulang dengan batas lebih besar untuk memeriksanya.",
                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${visible.size} kontak", Modifier.weight(1f), color = colors.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall)
                        TextButton(enabled = visible.any { !it.selected && it.canChoose }, onClick = {
                            val keys = visible.filter { it.canChoose }.map { it.key }
                            write { select(keys, true) }
                        }) { Text(if (query.isBlank()) "Pilih semua" else "Pilih hasil") }
                        TextButton(enabled = visible.any { it.selected }, onClick = {
                            val keys = visible.map { it.key }
                            write { select(keys, false) }
                        }) { Text("Batal pilih") }
                    }
                    HorizontalDivider(color = colors.surfaceVariant)
                }
                if (visible.isEmpty()) item("empty") {
                    Text(when {
                        query.isNotBlank() -> "Tidak ada kontak yang cocok."
                        filter == RecipientFilter.CHECK -> "Tidak ada kontak yang perlu diperiksa."
                        else -> "Pilih penerima dari tab Semua."
                    }, modifier = Modifier.padding(vertical = 28.dp), color = colors.onSurfaceVariant)
                }
                items(visible, key = { "contact/${it.key}" }) { row ->
                    val enabled = row.selected || row.canChoose
                    FriendRow(row, Modifier.toggleable(row.selected, enabled = enabled, role = Role.Checkbox) {
                        write { select(listOf(row.key), it) }
                    }) {
                        if (row.isSource) Icon(Icons.Filled.Star, "Urutan pertama", Modifier.size(18.dp), tint = colors.primary)
                        Checkbox(checked = row.selected, enabled = enabled, onCheckedChange = null,
                            modifier = Modifier.padding(horizontal = 12.dp))
                    }
                }
            }
            Row(Modifier.padding(top = 8.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = scan, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                    Text("Pindai ulang")
                }
                Button(onClick = { panel = Panel.REVIEW }, enabled = choices.selected.isNotEmpty(),
                    modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                    Text("Tinjau (${choices.selected.size})", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
    when (panel) {
        Panel.DELETE -> AlertDialog(
            onDismissRequest = { panel = null },
            title = { Text("Hapus semua kontak?") },
            text = { Text("Daftar lokal, pilihan penerima, dan urutan pertama akan dihapus. Percakapan di TikTok tetap ada.") },
            confirmButton = {
                TextButton(onClick = {
                    panel = null
                    write { clear() }
                    query = ""
                    filter = RecipientFilter.ALL
                }) { Text("Hapus", color = colors.error) }
            },
            dismissButton = { TextButton(onClick = { panel = null }) { Text("Batal") } }
        )
        Panel.SOURCE -> SourcePicker(choices, close = { panel = null }) { key ->
            write { chooseSource(key) }
            panel = null
        }
        Panel.REVIEW -> ReviewDialog(choices, close = { panel = null },
            check = {
                panel = null
                query = ""
                filter = RecipientFilter.CHECK
            })
        null -> Unit
    }
}

@Composable
private fun RecipientSearch(query: String, change: (String) -> Unit) {
    OutlinedTextField(value = query, onValueChange = change, singleLine = true,
        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
        leadingIcon = { Icon(Icons.Filled.Search, null) },
        placeholder = { Text("Cari nama atau @username", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailingIcon = if (query.isBlank()) null else {
            { IconButton(onClick = { change("") }) { Icon(Icons.Filled.Close, "Hapus pencarian") } }
        })
}

@Composable
private fun SourceCard(choices: RecipientSelection, open: () -> Unit) {
    val source = choices.source
    val enabled = source != null || choices.selected.any { it.canChoose }
    Surface(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
        color = colors.surface, shape = RoundedCornerShape(18.dp)) {
        Row(modifier = Modifier.clickable(enabled = enabled, role = Role.Button, onClick = open).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Filled.Star, null, tint = colors.primary)
            Column(Modifier.weight(1f)) {
                Text("Urutan pertama", fontWeight = FontWeight.SemiBold)
                Text(when {
                    source != null && !source.canChoose -> "Periksa ${source.identity}"
                    source != null -> source.identity
                    enabled -> "Opsional · ikuti urutan daftar"
                    else -> "Centang penerima dulu"
                }, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (source != null && !source.canChoose) colors.error else colors.onSurfaceVariant)
            }
            if (enabled) Text(if (source == null) "Pilih" else "Ubah", color = colors.primary,
                fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun SourcePicker(choices: RecipientSelection, close: () -> Unit, choose: (String?) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val options = choices.selected.filter { it.canChoose }.matching(query, RecipientFilter.ALL)
    AlertDialog(onDismissRequest = close, title = { Text("Pilih penerima pertama") },
        text = {
            LazyColumn {
                item {
                    Text("Opsional. Kontak ini akan diproses lebih dulu.",
                        style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(12.dp))
                    RecipientSearch(query) { query = it }
                }
                if (options.isEmpty()) item { Text("Tidak ada penerima yang cocok.", Modifier.padding(top = 16.dp)) }
                items(options, key = { it.key }) { row ->
                    FriendRow(row, Modifier.selectable(row.isSource, role = Role.RadioButton,
                        onClick = { choose(row.key) })) {
                        RadioButton(selected = row.isSource, onClick = null)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text("Tutup") } },
        dismissButton = if (choices.source == null) null else {
            { TextButton(onClick = { choose(null) }) { Text("Urutan biasa") } }
        })
}

@Composable
private fun ReviewDialog(choices: RecipientSelection, close: () -> Unit, check: () -> Unit) {
    val issues = choices.needsCheck.size
    AlertDialog(onDismissRequest = close, title = { Text("Tinjau penerima") },
        text = {
            LazyColumn {
                item {
                    Text(choices.selected.counts(), style = MaterialTheme.typography.titleMedium)
                    Text(when {
                        issues > 0 -> "$issues pilihan perlu diperiksa. Kontak yang tidak terlihat mungkin berada di luar batas pindai."
                        choices.source != null -> "Urutan pertama · ${choices.source.identity}"
                        choices.queueReady -> "Mengikuti urutan daftar"
                        else -> "Pilih kontak untuk memulai antrean."
                    }, color = if (issues > 0) colors.error else colors.primary, modifier = Modifier.padding(vertical = 8.dp))
                    if (choices.selected.any { it.isGroup }) {
                        Text("Cek nama grup. Dua grup bernama sama tidak bisa dibedakan.", style = MaterialTheme.typography.bodySmall)
                    }
                    Text("Pilihan disimpan di perangkat. Belum ada pesan yang dikirim.",
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 8.dp))
                    HorizontalDivider()
                }
                items(choices.selected.sortedByDescending { it.isSource }, key = { it.key }) { row ->
                    FriendRow(row) {
                        if (row.isSource) Icon(Icons.Filled.Star, "Urutan pertama", tint = colors.primary)
                    }
                }
            }
        },
        confirmButton = {
            when {
                issues > 0 -> TextButton(onClick = check) { Text("Periksa kontak") }
                !choices.queueReady -> TextButton(onClick = close) { Text("Pilih kontak") }
                else -> TextButton(onClick = close) { Text("Selesai") }
            }
        },
        dismissButton = if (choices.queueReady) null else {
            { TextButton(onClick = close) { Text("Tutup") } }
        })
}
