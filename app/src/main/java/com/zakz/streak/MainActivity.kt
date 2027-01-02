package com.zakz.streak

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val colors = darkColorScheme(
    background = Color(0xFF101014),
    surface = Color(0xFF1E1E25),
    onBackground = Color(0xFFF9F7F7),
    onSurface = Color(0xFFF9F7F7),
    onSurfaceVariant = Color(0xFFB7B5C2),
    primary = Color(0xFFFF805F),
    onPrimary = Color(0xFF2F1006),
)

class MainActivity : ComponentActivity() {
    private var openReport by mutableStateOf(false)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openReport = intent.action == "com.zakz.streak.SHOW_QUEUE"
    }

    override fun onResume() {
        super.onResume()
        DailySchedule.restore(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        openReport = savedInstanceState == null && intent.action == "com.zakz.streak.SHOW_QUEUE"
        val dark = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = dark, navigationBarStyle = dark)
        val preferences = getPreferences(MODE_PRIVATE)
        setContent {
            MaterialTheme(colorScheme = colors) {
                var desktop by remember { mutableStateOf(preferences.getBoolean("desktop", true)) }
                var showFriends by rememberSaveable { mutableStateOf(false) }
                var history by rememberSaveable { mutableStateOf(false) }
                var showMessage by rememberSaveable { mutableStateOf(false) }
                LaunchedEffect(openReport) {
                    if (openReport) {
                        history = false
                        showMessage = true
                        openReport = false
                    }
                }
                val onOpen: (String) -> Unit = { url ->
                    startActivity(Intent(this@MainActivity, TikTokBrowser::class.java)
                        .putExtra("desktop", desktop)
                        .putExtra("messages", url == TikTokSite.MESSAGES))
                }
                Surface(Modifier.fillMaxSize(), color = colors.background) {
                    Box(Modifier.safeDrawingPadding()) {
                        if (history) HistoryScreen { history = false }
                        else if (showMessage) DeliveryScreen(
                            close = { showMessage = false },
                            manage = { showMessage = false; showFriends = true },
                            openMessages = {
                                showMessage = false
                                startActivity(Intent(this@MainActivity, TikTokBrowser::class.java)
                                    .putExtra("desktop", true).putExtra("messages", true).putExtra("delivery", true))
                            },
                        ) else if (showFriends) FriendsScreen(
                            back = { showFriends = false },
                            scan = { onOpen(TikTokSite.MESSAGES) },
                        ) else HomeScreen(
                            desktop = desktop,
                            onDesktopChange = {
                                desktop = it
                                preferences.edit().putBoolean("desktop", it).apply()
                            },
                            onOpen = onOpen,
                            onFriends = { showFriends = true },
                            onMessage = { showMessage = true },
                            onHistory = { history = true },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeScreen(desktop: Boolean, onDesktopChange: (Boolean) -> Unit, onOpen: (String) -> Unit, onFriends: () -> Unit, onMessage: () -> Unit, onHistory: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        FlameArtwork()
        Text("Zakz Streak", fontWeight = FontWeight.ExtraBold, fontSize = 36.sp, letterSpacing = (-1).sp)
        Text(
            "Pilih teman dan grup, lalu susun antrean pesan.",
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp, bottom = 32.dp),
        )
        val wide = Modifier.widthIn(max = 440.dp).fillMaxWidth()
        val rounded = RoundedCornerShape(18.dp)
        Row(
            wide.clip(rounded).background(colors.surface)
                .toggleable(desktop, role = Role.Switch, onValueChange = onDesktopChange)
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text("Mode desktop", fontWeight = FontWeight.SemiBold)
                Text(
                    if (desktop) "Pesan 1280 × 1280. Zoom atau geser dengan dua jari, lalu kunci tampilan."
                    else "Gunakan tampilan ponsel.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            Switch(checked = desktop, onCheckedChange = null)
        }
        Spacer(Modifier.height(18.dp))
        Button(
            onClick = { onOpen(TikTokSite.MESSAGES) },
            modifier = wide.heightIn(min = 56.dp),
            shape = rounded,
        ) {
            Icon(Icons.AutoMirrored.Filled.Send, null, Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text("Buka pesan", fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
        Spacer(Modifier.height(12.dp))
        OutlinedButton(
            onClick = { onOpen(TikTokSite.EMAIL) },
            modifier = wide.heightIn(min = 56.dp),
            shape = rounded,
        ) {
            Text("Masuk ke TikTok", color = colors.onSurface, fontSize = 16.sp)
        }
        Spacer(Modifier.height(12.dp))
        Row(wide, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = onMessage, modifier = Modifier.weight(1.25f).heightIn(min = 52.dp),
                contentPadding = PaddingValues(8.dp), shape = rounded) {
                Text("Antrean pesan", fontWeight = FontWeight.SemiBold)
            }
            OutlinedButton(onClick = onHistory, modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                contentPadding = PaddingValues(8.dp), shape = rounded) {
                Text("Riwayat", fontWeight = FontWeight.SemiBold)
            }
        }
        TextButton(onClick = onFriends, modifier = wide.padding(top = 4.dp)) {
            Text("Kelola penerima", fontWeight = FontWeight.SemiBold)
        }
        Row(
            Modifier.padding(top = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Lock, null, Modifier.size(14.dp), tint = colors.onSurfaceVariant)
            Spacer(Modifier.width(6.dp))
            Text("Login langsung di tiktok.com", style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun FlameArtwork() {
    Box(Modifier.size(142.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val r = size.minDimension / 2
            drawCircle(Brush.radialGradient(listOf(Color(0x55FF4C21), Color.Transparent), radius = r))
            for (scale in listOf(0.59f, 0.82f)) {
                drawCircle(colors.primary.copy(alpha = 0.18f), r * scale, style = Stroke(1.dp.toPx()))
            }
            drawCircle(colors.primary, 3.dp.toPx(), center + Offset(0.656f * r, -0.492f * r))
            drawCircle(Color(0xFFFFD081), 2.dp.toPx(), center - Offset(0.472f * r, -0.354f * r))
        }
        Image(painterResource(R.drawable.ic_flame), null, Modifier.size(78.dp))
    }
}
