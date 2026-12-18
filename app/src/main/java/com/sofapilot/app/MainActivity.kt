package com.sofapilot.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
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
