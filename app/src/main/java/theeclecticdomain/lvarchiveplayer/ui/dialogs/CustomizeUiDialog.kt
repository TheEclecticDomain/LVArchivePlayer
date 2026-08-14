package theeclecticdomain.lvarchiveplayer.ui.dialogs

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Divider
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import theeclecticdomain.lvarchiveplayer.core.AppMode
import theeclecticdomain.lvarchiveplayer.ui.theme.BackgroundMode
import theeclecticdomain.lvarchiveplayer.ui.theme.BookmarkIconShape
import theeclecticdomain.lvarchiveplayer.ui.theme.ProgressLayout
import theeclecticdomain.lvarchiveplayer.ui.theme.ProgressShape
import theeclecticdomain.lvarchiveplayer.ui.theme.ProgressStyle
import theeclecticdomain.lvarchiveplayer.ui.theme.UiCustomization
import theeclecticdomain.lvarchiveplayer.ui.theme.colorFromArgbInt

@Composable
fun CustomizeUiDialog(
    mode: AppMode,
    ui: UiCustomization,
    themeMode: String,
    mosaicEnabled: Boolean,
    onSetThemeMode: (String) -> Unit,
    onSetMosaicEnabled: (Boolean) -> Unit,
    onClearMosaicCache: () -> Unit,
    onApplyUi: (UiCustomization) -> Unit,
    onClearUi: () -> Unit,
    onDismiss: () -> Unit,
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current

    var cfg by remember { mutableStateOf(ui) }
    LaunchedEffect(ui) { cfg = ui }

    // Pick a custom background image (local file / SAF)
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            try {
                ctx.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) { }
            cfg = cfg.copy(backgroundMode = BackgroundMode.IMAGE, backgroundImageUri = uri.toString(), enabled = true)
            onSetMosaicEnabled(false)
            onApplyUi(cfg)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { Button(onClick = onDismiss) { Text("Done") } },
        title = {
            val modeLabel = if (mode == AppMode.BOOKS) "Books" else "Audiobooks"
            Text("Customize UI — $modeLabel")
        },
        text = {
            val scroll = rememberScrollState()
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 560.dp)
                    .verticalScroll(scroll)
            ) {

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Enable custom UI", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.weight(1f))
                    Switch(
                        checked = cfg.enabled,
                        onCheckedChange = {
                            cfg = cfg.copy(enabled = it)
                            onApplyUi(cfg)
                        }
                    )
                }

                Divider()

                Text("Display", style = MaterialTheme.typography.titleSmall)

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Theme", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.weight(1f))
                    val isSystem = themeMode == "system"
                    OutlinedButton(onClick = { onSetThemeMode(if (isSystem) "dark" else "system") }) {
                        Text(if (isSystem) "System" else "Dark")
                    }
                }

                Divider()

                Text("Background", style = MaterialTheme.typography.titleSmall)

                // Background mode
                val modeLabel = if (mode == AppMode.BOOKS) "Books" else "Audiobooks"

                BackgroundModeRow(
                    label = "Dynamic mosaic ($modeLabel)",
                    selected = cfg.backgroundMode == BackgroundMode.MOSAIC,
                    onSelect = {
                        cfg = cfg.copy(backgroundMode = BackgroundMode.MOSAIC, enabled = true)
                        onSetMosaicEnabled(true)
                        onApplyUi(cfg)
                    }
                )
                BackgroundModeRow(
                    label = "Custom image",
                    selected = cfg.backgroundMode == BackgroundMode.IMAGE,
                    onSelect = {
                        cfg = cfg.copy(backgroundMode = BackgroundMode.IMAGE, enabled = true)
                        onSetMosaicEnabled(false)
                        onApplyUi(cfg)
                    }
                )
                BackgroundModeRow(
                    label = "Solid color",
                    selected = cfg.backgroundMode == BackgroundMode.SOLID,
                    onSelect = {
                        cfg = cfg.copy(backgroundMode = BackgroundMode.SOLID, enabled = true)
                        onSetMosaicEnabled(false)
                        onApplyUi(cfg)
                    }
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = { pickImage.launch(arrayOf("image/*")) },
                        enabled = cfg.backgroundMode == BackgroundMode.IMAGE
                    ) { Text(if (cfg.backgroundImageUri.isNullOrBlank()) "Choose image" else "Change image") }

                    Spacer(Modifier.weight(1f))

                    OutlinedButton(
                        onClick = {
                            cfg = cfg.copy(backgroundImageUri = null)
                            onApplyUi(cfg)
                        },
                        enabled = cfg.backgroundMode == BackgroundMode.IMAGE && !cfg.backgroundImageUri.isNullOrBlank()
                    ) { Text("Clear") }
                }

                ColorRow(
                    label = "Background color (and scrim)",
                    argb = cfg.backgroundColorArgb,
                    onChange = {
                        cfg = cfg.copy(backgroundColorArgb = it, enabled = true)
                        onApplyUi(cfg)
                    }
                )

                if (cfg.backgroundMode == BackgroundMode.MOSAIC) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = onClearMosaicCache) { Text("Clear mosaic cache") }
                    }
                }

                Divider()

                Text("Colors", style = MaterialTheme.typography.titleSmall)

                ColorRow(
                    label = "Text color",
                    argb = cfg.textColorArgb,
                    onChange = {
                        cfg = cfg.copy(textColorArgb = it, enabled = true)
                        onApplyUi(cfg)
                    }
                )

                ColorRow(
                    label = "Button color",
                    argb = cfg.buttonColorArgb,
                    onChange = {
                        cfg = cfg.copy(buttonColorArgb = it, enabled = true)
                        onApplyUi(cfg)
                    }
                )

                Divider()

                Text("Now Playing", style = MaterialTheme.typography.titleSmall)
                EnumDropdown(
                    label = "Bookmark icon shape",
                    current = cfg.bookmarkIconShape.id,
                    options = BookmarkIconShape.values().map { it.id },
                    onSelect = {
                        cfg = cfg.copy(bookmarkIconShape = BookmarkIconShape.parse(it), enabled = true)
                        onApplyUi(cfg)
                    }
                )

                Divider()

                Text("Progress bars", style = MaterialTheme.typography.titleSmall)
                EnumDropdown(
                    label = "Style",
                    current = cfg.progressStyle.id,
                    options = ProgressStyle.values().map { it.id },
                    onSelect = {
                        cfg = cfg.copy(progressStyle = ProgressStyle.parse(it), enabled = true)
                        onApplyUi(cfg)
                    }
                )
                EnumDropdown(
                    label = "Layout",
                    current = cfg.progressLayout.id,
                    options = ProgressLayout.values().map { it.id },
                    onSelect = {
                        cfg = cfg.copy(progressLayout = ProgressLayout.parse(it), enabled = true)
                        onApplyUi(cfg)
                    }
                )
                EnumDropdown(
                    label = "Shape (rect style)",
                    current = cfg.progressShape.id,
                    options = ProgressShape.values().map { it.id },
                    onSelect = {
                        cfg = cfg.copy(progressShape = ProgressShape.parse(it), enabled = true)
                        onApplyUi(cfg)
                    }
                )

                ColorRow(
                    label = "Progress color",
                    argb = cfg.progressColorArgb,
                    onChange = {
                        cfg = cfg.copy(progressColorArgb = it, enabled = true)
                        onApplyUi(cfg)
                    }
                )

                Divider()

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = {
                        onClearUi()
                    }) { Text("Reset UI") }
                    Text(
                        "Resets all custom UI options back to defaults.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    )
}

@Composable
private fun BackgroundModeRow(label: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect)
            .padding(vertical = 2.dp)
    ) {
        RadioButton(selected = selected, onClick = onSelect)
        Spacer(Modifier.padding(2.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun EnumDropdown(
    label: String,
    current: String,
    options: List<String>,
    onSelect: (String) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.weight(1f))
        Box {
            OutlinedButton(onClick = { open = true }) { Text(current) }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEach { opt ->
                    DropdownMenuItem(
                        text = { Text(opt) },
                        onClick = {
                            open = false
                            onSelect(opt)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ColorRow(
    label: String,
    argb: Int,
    onChange: (Int) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    val c = colorFromArgbInt(argb)

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.weight(1f))
        Box(
            modifier = Modifier
                .padding(end = 8.dp)
                .background(c)
                .padding(14.dp)
        )
        OutlinedButton(onClick = { open = true }) { Text("Edit") }
    }

    if (open) {
        ArgbPickerDialog(
            title = label,
            initial = argb,
            onDismiss = { open = false },
            onApply = {
                open = false
                onChange(it)
            }
        )
    }
}

@Composable
private fun ArgbPickerDialog(
    title: String,
    initial: Int,
    onDismiss: () -> Unit,
    onApply: (Int) -> Unit
) {
    var a by remember { mutableIntStateOf((initial ushr 24) and 0xFF) }
    var r by remember { mutableIntStateOf((initial ushr 16) and 0xFF) }
    var g by remember { mutableIntStateOf((initial ushr 8) and 0xFF) }
    var b by remember { mutableIntStateOf(initial and 0xFF) }

    val preview = colorFromArgbInt((a shl 24) or (r shl 16) or (g shl 8) or b)

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            Button(onClick = { onApply((a shl 24) or (r shl 16) or (g shl 8) or b) }) { Text("Apply") }
        },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text("Cancel") } },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Box(Modifier.fillMaxWidth().background(preview).padding(18.dp))
                ChannelSlider("Alpha", a) { a = it }
                ChannelSlider("Red", r) { r = it }
                ChannelSlider("Green", g) { g = it }
                ChannelSlider("Blue", b) { b = it }
                val hex = String.format("#%02X%02X%02X%02X", a, r, g, b)
                Text(hex, style = MaterialTheme.typography.bodySmall)
            }
        }
    )
}

@Composable
private fun ChannelSlider(label: String, value: Int, onChange: (Int) -> Unit) {
    Text("$label: $value", style = MaterialTheme.typography.bodySmall)
    Slider(
        value = value.toFloat(),
        valueRange = 0f..255f,
        onValueChange = { onChange(it.toInt().coerceIn(0, 255)) }
    )
}
