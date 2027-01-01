package com.zakz.streak

import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class Prompt { NEW, MANUAL, CONFIRM, RETRY }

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
    var error by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(store.load()) }
    var draft by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    val plan = saved
    var limit by remember(plan) { mutableIntStateOf(FORWARD_LIMIT) }
    var busy by remember { mutableStateOf(false) }
    var prepared by remember(plan, limit, choices) { mutableStateOf<DeliveryBridge?>(null) }
    var prompt by remember { mutableStateOf<Prompt?>(null) }
    val batch = plan?.next(limit).orEmpty()
    val valid = plan?.matches(choices) == true
    val live = { current() && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) }

    fun execute(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = ""
        scope.launch {
            try {
                block()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (e: RejectedAction) {
                error = e.reason
            } catch (e: PageUnavailable) {
                error = e.note
            } catch (_: Exception) {
                error = "Proses terhenti. Periksa status di TikTok dan buka kembali panel ini."
            } finally {
                if (error.isNotEmpty()) prepared = null
                saved = store.load()
                busy = false
            }
        }
    }
    fun persist(value: Delivery?) = execute { store.replace(plan, value) }

    BackHandler { if (!busy) close() }
    Surface(modifier = Modifier.fillMaxSize(), color = colors.background) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Pesan & forward", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold)
                IconButton(onClick = close, enabled = !busy) { Icon(Icons.Filled.Close, "Tutup panel") }
            }
            LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 12.dp)) {
                if (plan == null) {
                    item {
                        OutlinedTextField(value = draft, onValueChange = { draft = it }, modifier = Modifier.fillMaxWidth(),
                            label = { Text("Pesan kustom") }, placeholder = { Text("Tulis pesan untuk temanmu") },
                            minLines = 3, maxLines = 7, enabled = !busy)
                        Row {
                            for (emoji in listOf("🔥", "✨", "🙌", "😊", "👋")) {
                                TextButton(onClick = {
                                    val range = draft.selection
                                    draft = TextFieldValue(draft.text.replaceRange(range.min, range.max, emoji),
                                        TextRange(range.min + emoji.length))
                                }, contentPadding = PaddingValues(4.dp),
                                    modifier = Modifier.width(48.dp)) {
                                    Text(emoji, style = MaterialTheme.typography.titleLarge)
                                }
                            }
                        }
                    }
                    item {
                        Text(if (choices.ready) choices.selected.counts() else "Periksa penerima",
                            style = MaterialTheme.typography.titleMedium)
                        Text(when {
                            choices.needsCheck.isNotEmpty() -> "Ada pilihan yang perlu diperiksa di Kelola penerima."
                            choices.source == null -> "Centang penerima dan pilih satu chat sumber dulu."
                            else -> "Chat sumber · ${choices.source.identity}"
                        }, color = colors.primary)
                        Text("Pesan dan status disimpan di perangkat. Menyimpan rencana belum mengirim pesan.",
                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                    items(choices.selected, key = { it.key }) { FriendRow(it) }
                } else {
                    item {
                        Surface(color = colors.surface, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Sumber · ${plan.source.identity}", color = colors.primary)
                                Text(plan.text)
                                HorizontalDivider()
                                Text("${plan.confirmed} dari ${plan.targets.size} dikonfirmasi · ${plan.failed} gagal",
                                    style = MaterialTheme.typography.bodyMedium)
                                LinearProgressIndicator(progress = { plan.confirmed.toFloat() / plan.targets.size },
                                    modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                    item {
                        Text(when {
                            plan.complete -> "Semua hasil sudah dikonfirmasi."
                            plan.pending.isNotEmpty() -> "Cek hasil di TikTok. Tandai tiap penerima sesuai hasil sebenarnya. Jika ragu, biarkan menunggu."
                            !valid -> "Pilihan penerima atau sumber berubah. Periksa kontak atau buat rencana baru."
                            batch.isEmpty() -> "Periksa yang gagal sebelum mencoba lagi."
                            !plan.forwarding -> "Buka chat ${plan.source.identity} di Pesan TikTok, lalu ketuk Lanjut. Pastikan akun TikTok yang aktif benar."
                            else -> "Tekan lama pesan ini di chat sumber dan pilih Teruskan di TikTok. Buka kembali panel lewat Lanjut untuk memeriksa pilihan."
                        }, color = colors.onSurfaceVariant)
                    }
                    if (batch.isNotEmpty() && valid) {
                        if (plan.forwarding) item {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Penerima forward", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                                TextButton(enabled = !busy && batch.size > 1, onClick = { limit = batch.size - 1 }) { Text("−") }
                                Text(batch.size.toString())
                                TextButton(enabled = !busy && batch.size < plan.next().size, onClick = { limit++ }) { Text("+") }
                            }
                            Text("Maksimal 10 per kelompok. Ikuti batas yang tampil di TikTok.",
                                style = MaterialTheme.typography.bodySmall)
                        }
                        item {
                            Text(batch.joinToString("\n") { it.identity }, color = colors.primary)
                            if (batch.any { it.group } || plan.source.group)
                                Text("Periksa nama grup. Grup dengan nama sama bisa tertukar.", color = colors.onSurfaceVariant)
                            if (web != null) TextButton(enabled = !busy, onClick = { prompt = Prompt.MANUAL }) {
                                Text("Catat hasil manual")
                            }
                        }
                    }
                    if (plan.pending.size > 1) item {
                        OutlinedButton(onClick = { prompt = Prompt.CONFIRM }, enabled = !busy) {
                            Text("Konfirmasi semua yang menunggu")
                        }
                    }
                    item { Text("Status per penerima", style = MaterialTheme.typography.titleMedium) }
                    items(plan.targets.sortedByDescending { it.outcome == Outcome.CHECK }, key = { it.key }) { item ->
                        Column {
                            Text(item.identity, fontWeight = FontWeight.SemiBold)
                            Text(item.outcome.label, color = when (item.outcome) {
                                Outcome.CHECK -> colors.primary
                                Outcome.FAILED -> colors.error
                                else -> colors.onSurfaceVariant
                            }, style = MaterialTheme.typography.bodySmall)
                            if (item.outcome == Outcome.CHECK) Row {
                                TextButton(enabled = !busy, onClick = { persist(plan.resolve(setOf(item.key), true)) }) {
                                    Text("Terkirim")
                                }
                                TextButton(enabled = !busy, onClick = { persist(plan.resolve(setOf(item.key), false)) }) {
                                    Text("Gagal")
                                }
                            }
                        }
                    }
                    if (plan.pending.isEmpty()) item {
                        if (plan.failed > 0 && valid) {
                            OutlinedButton(onClick = { prompt = Prompt.RETRY }, enabled = !busy) {
                                Text("Siapkan ulang yang gagal")
                            }
                        }
                        TextButton(onClick = { prompt = Prompt.NEW }, enabled = !busy) { Text("Buat pesan baru") }
                    }
                }
            }
            if (error.isNotBlank()) Text(error, color = colors.error, modifier = Modifier.padding(vertical = 6.dp))
            if (prepared != null && valid) Text("Periksa pesan, akun aktif dan penerima sebelum mengirim.",
                style = MaterialTheme.typography.bodySmall, color = colors.primary)
            val wide = Modifier.fillMaxWidth().padding(vertical = 6.dp).heightIn(min = 50.dp)
            when {
                busy -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp))
                plan == null && choices.ready -> Button(modifier = wide, enabled = draft.text.isNotBlank(), onClick = {
                    persist(Delivery.create(draft.text, choices))
                }) { Text("Simpan rencana") }
                plan == null || (!valid && !plan.complete && plan.pending.isEmpty()) -> {
                    Button(modifier = wide, onClick = manage ?: close) {
                        Text(if (manage == null) "Tutup panel" else "Kelola penerima")
                    }
                }
                plan.complete -> Button(onClick = close, modifier = wide) { Text("Selesai") }
                web == null && openMessages != null -> Button(onClick = openMessages, modifier = wide) {
                    Text("Buka Pesan TikTok")
                }
                web != null && batch.isNotEmpty() -> Button(modifier = wide, onClick = {
                    val bridge = prepared
                    execute {
                        if (bridge == null) {
                            val next = DeliveryBridge.attach(web, live)
                            next.prepare(plan, batch)
                            prepared = next
                        } else {
                            prepared = null
                            bridge.send(plan, batch, store)
                        }
                    }
                }) {
                    Text(when {
                        prepared == null -> if (plan.forwarding) "Siapkan forward" else "Isi dan periksa pesan"
                        plan.forwarding -> "Teruskan ke ${batch.size} penerima"
                        else -> "Kirim ke chat sumber"
                    })
                }
                else -> Button(onClick = close, modifier = wide) { Text("Kembali ke TikTok") }
            }
        }
    }

    val ask = prompt
    if (ask != null && plan != null) AlertDialog(
        onDismissRequest = { prompt = null },
        title = { Text(when (ask) {
            Prompt.NEW -> "Hapus rencana saat ini?"
            Prompt.MANUAL -> "Sudah mengirim sendiri?"
            Prompt.CONFIRM -> "Semua sudah terkirim?"
            Prompt.RETRY -> "Siapkan kembali yang gagal?"
        }) },
        text = { Text(when (ask) {
            Prompt.NEW -> "Pesan dan laporan ini akan dihapus. Rencana baru bisa mengirim lagi ke kontak yang sama."
            Prompt.MANUAL -> "Gunakan setelah mengirim di TikTok. ${batch.size} penerima akan menunggu konfirmasi per kontak. Tidak ada pesan yang dikirim dari panel ini."
            Prompt.CONFIRM -> "Tandai ${plan.pending.size} penerima yang menunggu sebagai terkirim hanya jika sudah kamu cek di TikTok."
            Prompt.RETRY -> "Pastikan ${plan.failed} penerima ini belum menerima pesan. Tidak ada pengiriman otomatis."
        }) },
        confirmButton = { TextButton(onClick = {
            prompt = null
            when (ask) {
                Prompt.NEW -> { draft = TextFieldValue(); persist(null) }
                Prompt.MANUAL -> persist(plan.reserve(batch))
                Prompt.CONFIRM -> persist(plan.resolve(plan.pending.map { it.key }.toSet(), true))
                Prompt.RETRY -> persist(plan.requeueFailures())
            }
        }) { Text("Ya, lanjutkan") } },
        dismissButton = { TextButton(onClick = { prompt = null }) { Text("Batal") } }
    )
}
