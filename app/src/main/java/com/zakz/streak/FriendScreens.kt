package com.zakz.streak

import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import kotlinx.coroutines.*

@Composable
private fun FriendRow(friend: Friend) {
    Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        val placeholder = if (friend.isGroup) colors.primary.copy(alpha = 0.14f) else colors.surfaceVariant
        Box(Modifier.size(42.dp).clip(CircleShape).background(placeholder),
            contentAlignment = Alignment.Center) {
            if (friend.isGroup) {
                Icon(painterResource(R.drawable.ic_group), null, tint = colors.primary)
            } else {
                Text(friend.key.first().uppercase(), fontWeight = FontWeight.Bold)
            }
            friend.photo?.let {
                AsyncImage(it, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
            }
        }
        Column(Modifier.padding(start = 12.dp)) {
            if (friend.displayName.isNotBlank()) {
                Text(friend.displayName, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(if (friend.isGroup) "Grup" else "@${friend.username}", color = colors.primary,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun FriendsScreen(back: () -> Unit, scan: () -> Unit) {
    val context = LocalContext.current
    val dao = remember { FriendsDb.dao(context) }
    val rows by remember { dao.observe() }.collectAsStateWithLifecycle(emptyList())
    val scope = rememberCoroutineScope()
    var clear by remember { mutableStateOf(false) }
    BackHandler(onBack = back)
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Kembali") }
            Text("Teman", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
            if (rows.isNotEmpty()) TextButton(onClick = { clear = true }) { Text("Hapus semua") }
        }
        Text("${rows.counts()} tersimpan", color = colors.onSurfaceVariant)
        if (rows.isEmpty()) {
            Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.Center) {
                Icon(Icons.Default.Person, null, Modifier.size(46.dp), tint = colors.primary)
                Spacer(Modifier.height(12.dp))
                Text("Belum ada teman tersimpan", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(8.dp))
                Text("Buka pesan atau daftar teman di TikTok. Ketuk ⋮ lalu pilih Pindai teman.",
                    color = colors.onSurfaceVariant)
            }
        } else {
            LazyColumn(Modifier.weight(1f).padding(vertical = 12.dp)) {
                items(rows, key = { it.key }) { FriendRow(it) }
            }
        }
        Button(onClick = scan, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text("Buka pesan untuk memindai")
        }
    }
    if (clear) AlertDialog(
        onDismissRequest = { clear = false },
        title = { Text("Hapus daftar lokal?") },
        text = { Text("Daftar tersimpan akan dihapus. Akun dan percakapan di TikTok tidak berubah.") },
        confirmButton = {
            TextButton(onClick = { scope.launch { dao.clear(); clear = false } }) { Text("Hapus") }
        },
        dismissButton = { TextButton(onClick = { clear = false }) { Text("Batal") } }
    )
}

@Composable
internal fun ScanDialog(web: WebView, current: () -> Boolean, close: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    var limit by remember { mutableStateOf("10") }
    var progress by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf("") }
    var running by remember { mutableStateOf<Job?>(null) }
    var result by remember { mutableStateOf<ScanResult?>(null) }
    var replace by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf(false) }
    var diagnosing by remember { mutableStateOf(false) }
    if (diagnosing) {
        DomDialog(web, current) { diagnosing = false }
        return
    }
    val target = limit.toIntOrNull()?.takeIf { it in 1..MAX_FRIENDS }
    val preview = result
    fun start() {
        val scan = FriendScanner(web, target ?: return)
        progress = 0
        status = "Menunggu daftar TikTok…"
        failure = false
        running = scope.launch {
            try {
                result = scan.run(
                    ready = { current() && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) },
                    progress = { count, message -> progress = count; status = message },
                )
            } catch (cancel: CancellationException) {
                result = scan.result("Pemindaian dihentikan.")
                throw cancel
            } catch (_: Exception) {
                result = scan.result("Gagal membaca daftar. Coba muat ulang TikTok.")
            } finally {
                running = null
            }
        }
    }
    fun save(rows: List<Friend>) {
        saving = true
        scope.launch {
            try {
                FriendsDb.dao(context).save(rows, replace)
                android.widget.Toast.makeText(context, "${rows.counts()} disimpan", android.widget.Toast.LENGTH_SHORT).show()
                close()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                failure = true
            } finally {
                saving = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!saving) { if (running != null) running?.cancel() else close() } },
        title = { Text(if (preview == null) "Pindai teman" else "${preview.friends.counts()} ditemukan") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when {
                    running != null -> {
                        Text(status, color = colors.primary)
                        LinearProgressIndicator(progress = { progress.toFloat() / (target ?: 1) },
                            modifier = Modifier.fillMaxWidth())
                        Text("Biarkan daftar tetap terbuka. Kamu bisa berhenti dan meninjau hasil sementara.")
                    }
                    preview != null -> {
                        Text(preview.note)
                        if (preview.friends.isEmpty() || preview.skipped) {
                            OutlinedButton(onClick = { diagnosing = true }, enabled = !saving,
                                modifier = Modifier.fillMaxWidth()) { Text("Diagnostik DOM") }
                        }
                        if (preview.friends.isNotEmpty()) {
                            if (preview.friends.any { it.isGroup }) {
                                Text("Periksa nama grup sebelum menyimpan. Grup dengan nama sama dihitung sekali.",
                                    style = MaterialTheme.typography.bodySmall, color = colors.primary)
                            }
                            Text("Daftar ini dipakai bersama jika kamu berganti akun TikTok.",
                                style = MaterialTheme.typography.bodySmall)
                            LazyColumn(Modifier.heightIn(max = 224.dp)) {
                                items(preview.friends, key = { it.key }) { FriendRow(it) }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = replace, enabled = !saving, onCheckedChange = { replace = it })
                                Text("Ganti seluruh daftar lokal")
                            }
                            Text(if (replace) "Kontak lama yang tidak ditemukan akan dihapus dari daftar lokal."
                                else "Tambahkan kontak baru dan perbarui yang sudah ada.",
                                style = MaterialTheme.typography.bodySmall)
                        }
                        if (failure) Text("Penyimpanan gagal. Coba lagi.", color = colors.error)
                    }
                    else -> {
                        Text("Chat dibuka satu per satu dari atas. Chat tanpa @username dicatat sebagai grup dengan nama yang tampil di bagian atas. Tidak ada pesan yang dikirim.")
                        Text("Chat yang dibuka bisa ditandai sudah dibaca.", color = colors.primary,
                            fontWeight = FontWeight.Medium)
                        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            for (n in listOf("10", "20", "30", "40", "50")) {
                                val selected = limit == n
                                Box(Modifier.weight(1f).heightIn(min = 46.dp)
                                    .clip(MaterialTheme.shapes.medium)
                                    .border(1.dp, if (selected) colors.primary else colors.outline, MaterialTheme.shapes.medium)
                                    .background(if (selected) colors.primary else androidx.compose.ui.graphics.Color.Transparent)
                                    .selectable(selected, role = Role.RadioButton, onClick = { limit = n }),
                                    contentAlignment = Alignment.Center) {
                                    Text(n, color = if (selected) colors.onPrimary else colors.onSurface,
                                        fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                        OutlinedTextField(value = limit,
                            onValueChange = { if (it.length <= 3 && it.all(Char::isDigit)) limit = it },
                            modifier = Modifier.fillMaxWidth(), label = { Text("Batas pindai (1–$MAX_FRIENDS)") },
                            singleLine = true, isError = target == null,
                            supportingText = if (target == null) ({ Text("Masukkan angka 1–$MAX_FRIENDS.") }) else null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                        Text("Batas berlaku untuk jumlah chat teratas, termasuk grup. Di daftar teman, batas berlaku untuk akun unik.",
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            when {
                running != null -> Button(onClick = { running?.cancel() }) { Text("Berhenti") }
                preview == null -> Button(onClick = ::start, enabled = target != null) { Text("Pindai") }
                preview.friends.isEmpty() -> Button(onClick = { result = null }) { Text("Ulangi") }
                else -> Button(enabled = !saving, onClick = { save(preview.friends) }) {
                    Text(if (replace) "Ganti daftar" else "Simpan")
                }
            }
        },
        dismissButton = {
            if (running == null) TextButton(onClick = close, enabled = !saving) { Text("Batal") }
        }
    )
}
