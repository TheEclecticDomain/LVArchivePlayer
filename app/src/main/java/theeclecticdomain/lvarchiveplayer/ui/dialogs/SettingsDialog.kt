@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package theeclecticdomain.lvarchiveplayer.ui.dialogs

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.*
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.*
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import coil.compose.AsyncImage
import coil.request.ImageRequest
import theeclecticdomain.lvarchiveplayer.core.AppPrefs
import theeclecticdomain.lvarchiveplayer.data.catalog.CatalogDb
import theeclecticdomain.lvarchiveplayer.playback.service.PlayerController
import theeclecticdomain.lvarchiveplayer.util.NetworkUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun SettingsDialog(
    controller: PlayerController,
    wifiOnlyCache: Boolean,
    disallowCellular: Boolean,
    cacheSize: String,
    onDismiss: () -> Unit,
    onOpenCustomizeUi: () -> Unit,
    onSetWifiOnlyCache: (Boolean) -> Unit,
    onSetDisallowCellular: (Boolean) -> Unit,
    onClearCache: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            Button(onClick = onDismiss) { Text("Done") }
        },
        title = { Text("Settings") },
        text = {
            val ctx = LocalContext.current
            val reportScope = rememberCoroutineScope()
            val scroll = rememberScrollState()
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .verticalScroll(scroll)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Wi‑Fi only caching", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = wifiOnlyCache, onCheckedChange = onSetWifiOnlyCache)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Disable cellular playback", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = disallowCellular, onCheckedChange = onSetDisallowCellular)
                }

                Divider()

                Text("Customize UI", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Change background, colors, transparency, Now Playing icon shapes, and progress bar style.",
                    style = MaterialTheme.typography.bodySmall
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = onOpenCustomizeUi) { Text("Open") }
                }

                Divider()

                // Skip buttons
                Text("Skip buttons", style = MaterialTheme.typography.titleSmall)
                val backOpts = listOf(5, 10, 15, 30, 60)
                val fwdOpts = listOf(10, 15, 30, 45, 60)

                fun secondsLabel(s: Int) = "${s}s"

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Back", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.weight(1f))
                    var open by remember { mutableStateOf(false) }
                    val cur = (controller.getSkipBackMs() / 1000).toInt().coerceAtLeast(1)
                    Box {
                        OutlinedButton(onClick = { open = true }) { Text(secondsLabel(cur)) }
                        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                            backOpts.forEach { s ->
                                DropdownMenuItem(text = { Text(secondsLabel(s)) }, onClick = {
                                    open = false
                                    controller.setSkipBackMs(s * 1000L)
                                })
                            }
                        }
                    }
                }

                Divider()
                Text("Resume", style = MaterialTheme.typography.titleSmall)
                var rewind by remember { mutableStateOf((AppPrefs.rewindOnResumeMs(ctx) / 1000).toInt()) }
                Text("Rewind on resume: ${rewind}s", style = MaterialTheme.typography.bodySmall)
                Slider(
                    value = rewind.toFloat(),
                    onValueChange = {
                        rewind = it.toInt().coerceIn(0, 60)
                        AppPrefs.setRewindOnResumeMs(ctx, rewind * 1000L)
                    },
                    valueRange = 0f..60f,
                    steps = 59
                )

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Forward", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.weight(1f))
                    var open by remember { mutableStateOf(false) }
                    val cur = (controller.getSkipForwardMs() / 1000).toInt().coerceAtLeast(1)
                    Box {
                        OutlinedButton(onClick = { open = true }) { Text(secondsLabel(cur)) }
                        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                            fwdOpts.forEach { s ->
                                DropdownMenuItem(text = { Text(secondsLabel(s)) }, onClick = {
                                    open = false
                                    controller.setSkipForwardMs(s * 1000L)
                                })
                            }
                        }
                    }
                }

                // Loudness + silence skip
                Divider()
                Text("Audio", style = MaterialTheme.typography.titleSmall)

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Silence skipping", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.weight(1f))
                    var enabled by remember { mutableStateOf(AppPrefs.silenceSkipEnabled(ctx)) }
                    Switch(checked = enabled, onCheckedChange = {
                        enabled = it
                        controller.setSilenceSkipEnabled(it)
                    })
                }

                val boost = remember { mutableStateOf(controller.getVolumeBoostDb()) }
                Text("Volume boost: ${boost.value} dB", style = MaterialTheme.typography.bodySmall)
                Slider(
                    value = boost.value.toFloat(),
                    onValueChange = { v ->
                        boost.value = v.toInt()
                        controller.setVolumeBoostDb(boost.value)
                    },
                    valueRange = 0f..12f,
                    steps = 11
                )

                Text("Session cache size: $cacheSize", style = MaterialTheme.typography.bodySmall)
                Text("Note: Android may clear cached session files automatically when storage is low.", style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = onClearCache) { Text("Clear cache") }

                Divider()
                Text("Downloads", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Choose whether offline downloads may use mobile data.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                var networkMode by remember { mutableStateOf(AppPrefs.downloadNetworkMode(ctx)) }
                AppPrefs.DownloadNetworkMode.values().forEach { mode ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = networkMode == mode,
                            onClick = {
                                networkMode = mode
                                AppPrefs.setDownloadNetworkMode(ctx, mode)
                            }
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    networkMode = mode
                                    AppPrefs.setDownloadNetworkMode(ctx, mode)
                                }
                        ) {
                            Text(mode.label, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                mode.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                var autoNext by remember { mutableStateOf(AppPrefs.autoDownloadNext(ctx)) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Auto-download next part", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.weight(1f))
                    Switch(checked = autoNext, onCheckedChange = {
                        autoNext = it
                        AppPrefs.setAutoDownloadNext(ctx, it)
                    })
                }

                var delAfter by remember { mutableStateOf(AppPrefs.deleteAfterFinish(ctx)) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Delete downloads after finish", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.weight(1f))
                    Switch(checked = delAfter, onCheckedChange = {
                        delAfter = it
                        AppPrefs.setDeleteAfterFinish(ctx, it)
                    })
                }

                Divider()

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = {
                        // Open system cast settings (lightweight "casting" entry point)
                        try {
                            val intent = Intent("android.settings.CAST_SETTINGS")
                            ctx.startActivity(intent)
                        } catch (_: Exception) {
                        }
                    }) { Text("Cast settings") }

                    OutlinedButton(onClick = {
                        reportScope.launch {
                            val pm = ctx.packageManager
                            val pkgName = ctx.packageName
                            val ver = try { pm.getPackageInfo(pkgName, 0).versionName } catch (_: Exception) { "unknown" }
                            val cat = try { CatalogDb.getMetaMainSafe(ctx, "updated_utc") } catch (_: Exception) { "" }
                            val net = if (NetworkUtils.isOnWifi(ctx)) "WiFi" else "Cellular"
                            val subject = "LV Archive Player issue (v$ver)"
                            val body =
                                "Network: $net\n" +
                                "Catalog updated_utc: $cat\n" +
                                "App: $pkgName v$ver\n" +
                                "Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})\n\n" +
                                "Describe the problem:\n"
                            val intent = Intent(Intent.ACTION_SENDTO).apply {
                                data = Uri.parse("mailto:")
                                putExtra(Intent.EXTRA_SUBJECT, subject)
                                putExtra(Intent.EXTRA_TEXT, body)
                            }
                            try { ctx.startActivity(intent) } catch (_: Exception) { }

                        }
                    }) { Text("Report issue") }
                }
            }
        }
    )
}

// ----------------------------
// UI helpers (covers + time + playlist progress)
// ----------------------------
