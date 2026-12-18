package com.sofapilot.app

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.Slider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

class MainActivity : ComponentActivity() {
    private val vm: RemoteViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { SofaTheme { RemoteScreen(vm) } }
    }
}

@Composable
fun SofaTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = scheme) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, content = content)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RemoteScreen(vm: RemoteViewModel) {
    val tvState by vm.tv.state.collectAsState()
    val tvMsg by vm.tv.message.collectAsState()
    val inputs by vm.tv.inputs.collectAsState()
    val apps by vm.tv.apps.collectAsState()

    val dConnected by vm.denon.connected.collectAsState()
    val dPower by vm.denon.power.collectAsState()
    val volume by vm.denon.volume.collectAsState()
    val muted by vm.denon.muted.collectAsState()
    val source by vm.denon.source.collectAsState()
    val dMsg by vm.denon.message.collectAsState()

    val scenes by vm.scenes.collectAsState()

    var showSettings by remember { mutableStateOf(vm.prefs.tvIp.isBlank() && vm.prefs.denonIp.isBlank()) }
    var showSceneEditor by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Scene?>(null) }

    LifecycleEventEffect(Lifecycle.Event.ON_START) { vm.connectAll() }

    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Header
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Sofa Pilot", fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(onClick = { vm.reconnectAll() }) { Text("Reconnect") }
            TextButton(onClick = { showSettings = true }) { Text("Settings") }
        }

        // Status
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("TV: ${tvStateLabel(tvState)}", style = MaterialTheme.typography.bodyMedium)
            val dStatus = if (!dConnected) "not connected" else buildString {
                append(if (dPower == true) "on" else if (dPower == false) "standby" else "connected")
                if (source.isNotEmpty()) append(" · $source")
            }
            Text("Denon: $dStatus", style = MaterialTheme.typography.bodyMedium)
            listOf(tvMsg, dMsg).filter { it.isNotBlank() }.forEach {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        }

        // Everything on / off
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = { vm.allOn() }, modifier = Modifier.weight(1f).height(56.dp)) { Text("All on") }
            OutlinedButton(onClick = { vm.allOff() }, modifier = Modifier.weight(1f).height(56.dp)) { Text("All off") }
        }

        // Scenes: one tap powers both on and switches each to the right input
        Section("Scenes") {
            if (scenes.isEmpty()) {
                Text(
                    "Add a scene to turn both on and switch them to the right inputs in one tap, e.g. \"Xbox\" or \"Sky\".",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            scenes.forEach { s ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = { vm.runScene(s) }, modifier = Modifier.weight(1f).height(56.dp)) {
                        Text(s.name, fontSize = 18.sp)
                    }
                    TextButton(onClick = { editing = s; showSceneEditor = true }) { Text("Edit") }
                }
            }
            OutlinedButton(onClick = { editing = null; showSceneEditor = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Add scene")
            }
        }

        // Sound (Denon)
        Section("Sound") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                RepeatRound("−") { vm.denon.volumeDown() }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        volume?.let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() } ?: "–",
                        fontSize = 44.sp, fontWeight = FontWeight.Bold,
                    )
                    Text(if (muted) "Muted" else "Volume · hold to ramp", style = MaterialTheme.typography.labelMedium)
                }
                RepeatRound("+") { vm.denon.volumeUp() }
            }
            VolumeSlider(volume) { vm.denon.setVolume(it) }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilledTonalButton(onClick = { vm.denon.setMute(!muted) }, modifier = Modifier.weight(1f)) {
                    Text(if (muted) "Unmute" else "Mute")
                }
                OutlinedButton(
                    onClick = { if (dPower == true) vm.denon.powerOff() else vm.denon.powerOn() },
                    modifier = Modifier.weight(1f),
                ) { Text(if (dPower == true) "Denon off" else "Denon on") }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Denon.SOURCES.forEach { (label, code) ->
                    FilterChip(
                        selected = source.equals(code, ignoreCase = true),
                        onClick = { vm.denon.selectSource(code) },
                        label = { Text(label) },
                    )
                }
            }
        }

        // TV (LG)
        Section("TV") {
            DPad(onButton = { vm.tv.button(it) })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { vm.tv.button("BACK") }, modifier = Modifier.weight(1f)) { Text("Back") }
                FilledTonalButton(onClick = { vm.tv.button("HOME") }, modifier = Modifier.weight(1f)) { Text("Home") }
                FilledTonalButton(onClick = { vm.tv.button("MENU") }, modifier = Modifier.weight(1f)) { Text("Settings") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("TV speaker volume", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { vm.tv.volumeDown() }) { Text("−") }
                OutlinedButton(onClick = { vm.tv.volumeUp() }) { Text("+") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { vm.tv.play() }, modifier = Modifier.weight(1f)) { Text("Play") }
                OutlinedButton(onClick = { vm.tv.pause() }, modifier = Modifier.weight(1f)) { Text("Pause") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Picker("Inputs", inputs, Modifier.weight(1f)) { vm.tv.switchInput(it.id) }
                Picker("Apps", apps, Modifier.weight(1f)) { vm.tv.launchApp(it.id) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { vm.tv.powerOn() }, modifier = Modifier.weight(1f)) { Text("TV on") }
                OutlinedButton(onClick = { vm.tv.powerOff() }, modifier = Modifier.weight(1f)) { Text("TV off") }
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    if (showSceneEditor) {
        SceneDialog(
            initial = editing,
            tvInputs = inputs.ifEmpty { Scene.DEFAULT_TV_INPUTS },
            tvApps = apps,
            onDismiss = { showSceneEditor = false },
            onDelete = editing?.let { e -> { vm.deleteScene(e); showSceneEditor = false } },
            onSave = { s -> vm.saveScene(s, editing); showSceneEditor = false },
        )
    }

    if (showSettings) {
        val scanning by vm.scanning.collectAsState()
        val found by vm.found.collectAsState()
        SettingsDialog(
            tvIp = vm.prefs.tvIp,
            denonIp = vm.prefs.denonIp,
            tvMac = vm.prefs.tvMacs,
            scanning = scanning,
            found = found,
            onScan = { vm.findDevices() },
            onDismiss = { showSettings = false },
            onSave = { t, d, m ->
                vm.saveSettings(t, d, m)
                showSettings = false
            },
        )
    }
}

private fun tvStateLabel(s: LgTv.State) = when (s) {
    LgTv.State.Disconnected -> "not connected"
    LgTv.State.Connecting -> "connecting…"
    LgTv.State.WaitingForPairing -> "waiting for you to accept on the TV"
    LgTv.State.Connected -> "connected"
    LgTv.State.Error -> "not reachable"
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

/** Round button that steps once on tap and keeps stepping while held. */
@Composable
private fun RepeatRound(label: String, onStep: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val step by rememberUpdatedState(onStep)
    LaunchedEffect(pressed) {
        if (pressed) {
            step()
            delay(400)
            while (isActive) {
                step()
                delay(150)
            }
        }
    }
    Button(
        onClick = {},
        interactionSource = interaction,
        shape = CircleShape,
        modifier = Modifier.size(80.dp),
    ) { Text(label, fontSize = 32.sp) }
}

/** Drag to a level; the command is sent when you let go so the receiver isn't flooded. */
@Composable
private fun VolumeSlider(volume: Double?, onSet: (Int) -> Unit) {
    var dragging by remember { mutableStateOf(false) }
    var value by remember { mutableFloatStateOf(0f) }
    if (!dragging) value = (volume ?: 0.0).toFloat()
    Column {
        Slider(
            value = value,
            onValueChange = { dragging = true; value = it },
            onValueChangeFinished = { dragging = false; onSet(value.roundToInt()) },
            valueRange = 0f..MAX_SLIDER_VOLUME,
            enabled = volume != null,
        )
        if (dragging) Text("Set to ${value.roundToInt()}", style = MaterialTheme.typography.labelMedium)
    }
}

/** Upper end of the slider. The +/- buttons can still go higher. */
private const val MAX_SLIDER_VOLUME = 75f

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SceneDialog(
    initial: Scene?,
    tvInputs: List<LgTv.Item>,
    tvApps: List<LgTv.Item>,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)?,
    onSave: (Scene) -> Unit,
) {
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
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                onSave(Scene(name.trim(), tvKind, tvId, tvLabel, denonCode, volumeText.toIntOrNull()))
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
private fun DPad(onButton: (String) -> Unit) {
    val btn = Modifier.size(64.dp)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        FilledTonalButton(onClick = { onButton("UP") }, modifier = btn, shape = CircleShape) { Text("▲") }
        Row(verticalAlignment = Alignment.CenterVertically) {
            FilledTonalButton(onClick = { onButton("LEFT") }, modifier = btn, shape = CircleShape) { Text("◀") }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = { onButton("ENTER") },
                modifier = Modifier.size(72.dp),
                shape = CircleShape,
                contentPadding = ButtonDefaults.TextButtonContentPadding,
            ) { Text("OK") }
            Spacer(Modifier.width(8.dp))
            FilledTonalButton(onClick = { onButton("RIGHT") }, modifier = btn, shape = CircleShape) { Text("▶") }
        }
        FilledTonalButton(onClick = { onButton("DOWN") }, modifier = btn, shape = CircleShape) { Text("▼") }
    }
}

@Composable
private fun Picker(label: String, items: List<LgTv.Item>, modifier: Modifier, onPick: (LgTv.Item) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton(onClick = { open = true }, enabled = items.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
            Text("$label ▾")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            items.forEach { item ->
                DropdownMenuItem(text = { Text(item.label) }, onClick = {
                    open = false
                    onPick(item)
                })
            }
        }
    }
}

@Composable
private fun SettingsDialog(
    tvIp: String,
    denonIp: String,
    tvMac: String,
    scanning: Boolean,
    found: List<Discovery.Found>?,
    onScan: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit,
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
            }
        },
        confirmButton = { TextButton(onClick = { onSave(t, d, m) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
