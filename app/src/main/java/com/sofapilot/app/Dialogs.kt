package com.sofapilot.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SceneDialog(
    initial: Scene?,
    tvInputs: List<LgTv.Item>,
    tvApps: List<LgTv.Item>,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)?,
    isPullDownScene: Boolean,
    onSave: (Scene, pullDown: Boolean) -> Unit,
) {
    var pullDown by remember { mutableStateOf(isPullDownScene) }
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var tvKind by remember { mutableStateOf(initial?.tvKind ?: "input") }
    var tvId by remember { mutableStateOf(initial?.tvId ?: "") }
    var tvLabel by remember { mutableStateOf(initial?.tvLabel ?: "") }
    var denonCode by remember { mutableStateOf(initial?.denonCode ?: "") }
    var volumeText by remember { mutableStateOf(initial?.volume?.toString() ?: "") }

    val tvOptions = tvInputs.map { "input" to it } + tvApps.map { "app" to it }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "New scene" else "Edit scene") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(name, { name = it }, label = { Text("Name, e.g. Xbox") }, singleLine = true)

                Text("TV switches to", style = MaterialTheme.typography.labelLarge)
                var open by remember { mutableStateOf(false) }
                Box {
                    OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (tvKind.isEmpty() || tvId.isEmpty()) "Leave TV as it is ▾" else "$tvLabel ▾")
                    }
                    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                        DropdownMenuItem(text = { Text("Leave TV as it is") }, onClick = {
                            tvKind = ""; tvId = ""; tvLabel = ""; open = false
                        })
                        tvOptions.forEach { (kind, item) ->
                            val label = if (kind == "app") "App: ${item.label}" else item.label
                            DropdownMenuItem(text = { Text(label) }, onClick = {
                                tvKind = kind; tvId = item.id; tvLabel = label; open = false
                            })
                        }
                    }
                }
                if (tvApps.isEmpty()) {
                    Text(
                        "Connect to the TV to see its real input names and apps.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                Text("Denon switches to", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = denonCode.isEmpty(), onClick = { denonCode = "" }, label = { Text("No change") })
                    Denon.SOURCES.forEach { (label, code) ->
                        FilterChip(selected = denonCode == code, onClick = { denonCode = code }, label = { Text(label) })
                    }
                }

                OutlinedTextField(
                    volumeText, { volumeText = it.filter(Char::isDigit).take(2) },
                    label = { Text("Start volume (optional)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )

                FilterChip(
                    selected = pullDown,
                    onClick = { pullDown = !pullDown },
                    label = { Text("Use for the pull-down tile") },
                )
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                onSave(Scene(name.trim(), tvKind, tvId, tvLabel, denonCode, volumeText.toIntOrNull()), pullDown)
            }) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (onDelete != null) TextButton(onClick = onDelete) { Text("Delete") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

@Composable
internal fun SettingsDialog(
    tvIp: String,
    denonIp: String,
    tvMac: String,
    scanning: Boolean,
    found: List<Discovery.Found>?,
    onScan: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit,
    extra: @Composable () -> Unit = {},
) {
    var t by remember { mutableStateOf(tvIp) }
    var d by remember { mutableStateOf(denonIp) }
    var m by remember { mutableStateOf(tvMac) }

    // When a scan finishes, fill in any empty box that has exactly one match.
    LaunchedEffect(found) {
        val list = found ?: return@LaunchedEffect
        list.filter { it.kind == Discovery.Kind.Tv }.singleOrNull()?.let { if (t.isBlank()) t = it.ip }
        list.filter { it.kind == Discovery.Kind.Denon }.singleOrNull()?.let { if (d.isBlank()) d = it.ip }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Settings") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "Tap Find, or type the addresses from your router's device list. Saved on this phone only.",
                    style = MaterialTheme.typography.bodySmall,
                )
                FilledTonalButton(onClick = onScan, enabled = !scanning, modifier = Modifier.fillMaxWidth()) {
                    Text(if (scanning) "Searching…" else "Find on network")
                }
                if (found != null && !scanning) {
                    if (found.isEmpty()) {
                        Text(
                            "Nothing found. Check the phone is on the same Wi-Fi and both boxes are on or set to stay on the network.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    found.forEach { f ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(f.name, style = MaterialTheme.typography.bodyMedium)
                                Text(f.ip, style = MaterialTheme.typography.bodySmall)
                            }
                            TextButton(onClick = {
                                if (f.kind == Discovery.Kind.Tv) t = f.ip else d = f.ip
                            }) { Text(if (f.kind == Discovery.Kind.Tv) "Use as TV" else "Use as Denon") }
                        }
                    }
                }
                OutlinedTextField(
                    t, { t = it }, label = { Text("LG TV IP address") }, singleLine = true,
                    placeholder = { Text("192.168.1.50") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                )
                OutlinedTextField(
                    d, { d = it }, label = { Text("Denon IP address") }, singleLine = true,
                    placeholder = { Text("192.168.1.51") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                )
                OutlinedTextField(
                    m, { m = it }, label = { Text("TV MAC (optional, auto-filled)") }, singleLine = true,
                )
                extra()
            }
        },
        confirmButton = { TextButton(onClick = { onSave(t, d, m) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
