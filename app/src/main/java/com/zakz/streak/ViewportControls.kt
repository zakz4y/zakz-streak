package com.zakz.streak

import android.content.res.Configuration
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@Composable
internal fun ViewportControls(viewport: MessageViewport) {
    val unlocked = !viewport.locked
    val zoom = viewport.pose.zoom
    Surface(color = colors.surface) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            if (LocalConfiguration.current.orientation == Configuration.ORIENTATION_PORTRAIT) {
                Text(if (unlocked) "Dua jari untuk zoom dan geser · Satu jari untuk gulir"
                    else "Posisi dan zoom terkunci · Gulir satu jari tetap aktif",
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp, start = 12.dp, end = 12.dp))
            }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { viewport.zoomBy(.8f) }, enabled = unlocked && zoom > 1f,
                    modifier = Modifier.semantics { contentDescription = "Perkecil" }) {
                    Text("−", style = MaterialTheme.typography.headlineSmall)
                }
                Text("${(zoom * 100).roundToInt()}%", style = MaterialTheme.typography.titleSmall)
                IconButton(onClick = { viewport.zoomBy(1.25f) }, enabled = unlocked && zoom < MAX_ZOOM,
                    modifier = Modifier.semantics { contentDescription = "Perbesar" }) {
                    Text("+", style = MaterialTheme.typography.headlineSmall)
                }
                TextButton(onClick = viewport::resetZoom, enabled = unlocked, contentPadding = PaddingValues(8.dp),
                    modifier = Modifier.widthIn(min = 48.dp)) { Text("Pas") }
                TextButton(onClick = viewport::fill, enabled = unlocked, contentPadding = PaddingValues(8.dp),
                    modifier = Modifier.widthIn(min = 48.dp)) { Text("Isi") }
                FilledTonalButton(onClick = viewport::toggleLock, contentPadding = PaddingValues(horizontal = 12.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = if (unlocked) colors.background else colors.primary,
                        contentColor = if (unlocked) colors.onBackground else colors.onPrimary)) {
                    Icon(Icons.Filled.Lock, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (unlocked) "Kunci" else "Buka")
                }
            }
        }
    }
}
