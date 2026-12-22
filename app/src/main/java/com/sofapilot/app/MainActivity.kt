package com.sofapilot.app

import android.graphics.Color as AndroidColor
import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private val vm: RemoteViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        setContent { SofaTheme { RemoteScreen(vm) } }
    }

    // While the app is open, the phone's own volume buttons control the Denon (holding repeats).
    // If the Denon isn't connected they work as normal.
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (vm.denon.connected.value) when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> { vm.denon.volumeUp(); return true }
            KeyEvent.KEYCODE_VOLUME_DOWN -> { vm.denon.volumeDown(); return true }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (vm.denon.connected.value &&
            (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)
        ) return true
        return super.onKeyUp(keyCode, event)
    }
}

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

    val context = LocalContext.current
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        context.sofa.screenVisible = true
        vm.connectAll()
        vm.checkForUpdateOnOpen() // once each time the app comes back on screen
    }

    // Keep the TV's status right while the remote is on screen.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(10_000)
                vm.tv.refresh()
            }
        }
    }

    val updateState by vm.updater.state.collectAsState()
    var autoUpdate by remember { mutableStateOf(vm.prefs.autoUpdate) }
    val installUpdate = {
        if (!vm.installUpdate()) {
            // One-time Android permission: let Sofa Pilot install its own updates.
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")),
            )
        }
    }

    // Android 13+: ask once so update and tile notices can show.
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 && !vm.prefs.askedForNotifications) {
            vm.prefs.askedForNotifications = true
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    // Let go of the connections when the app is closed, so other apps (and older Denons,
    // which allow only one connection) aren't blocked.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        context.sofa.screenVisible = false
        vm.disconnectAll()
        StatusWorker.checkSoon(context) // tiles catch up with anything changed in the app
    }

    val tvOn by vm.tv.on.collectAsState()
    val anyOn = tvOn || dPower == true

    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        // Header: settings, name + status, reconnect
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            RoundButton(
                onClick = { showSettings = true }, icon = SofaIcons.Settings, description = "Settings",
                size = 48.dp, iconSize = 22.dp, tint = Palette.TextDim,
            )
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Sofa Pilot", color = Palette.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    // Dots show power: green = on, grey = off / standby, amber = waiting on you.
                    val (tvLabel, tvColor) = tvStatus(tvState, tvOn)
                    StatusDot(tvLabel, tvColor)
                    StatusDot(
                        when {
                            !dConnected -> "Denon off"
                            dPower == true -> "Denon on"
                            else -> "Denon standby"
                        },
                        if (dConnected && dPower == true) Palette.Online else Palette.Offline,
                    )
                }
            }
            RoundButton(
                onClick = { vm.reconnectAll() }, icon = SofaIcons.Refresh, description = "Reconnect",
                size = 48.dp, iconSize = 22.dp, tint = Palette.TextDim,
            )
        }

        UpdateBanner(updateState, onInstall = installUpdate)

        val messages = listOfNotNull(
            tvMsg.takeIf { it.isNotBlank() },
            dMsg.takeIf { it.isNotBlank() },
            "Accept the prompt on the TV".takeIf { tvState == LgTv.State.WaitingForPairing && tvMsg.isBlank() },
        )
        if (messages.isNotEmpty()) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                messages.forEach { Text(it, color = Palette.Error, fontSize = 12.sp) }
            }
        }

        // Power: TV, everything, Denon
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Labeled(if (tvOn) "Turn TV off" else "Turn TV on") {
                RoundButton(
                    onClick = { if (tvOn) vm.tv.powerOff() else vm.tv.powerOn() },
                    icon = SofaIcons.Tv, description = if (tvOn) "Turn TV off" else "Turn TV on",
                    tint = if (tvOn) Palette.Online else Palette.TextDim,
                )
            }
            Labeled(if (anyOn) "Turn all off" else "Turn all on") {
                RoundButton(
                    onClick = { if (anyOn) vm.allOff() else vm.allOn() },
                    icon = SofaIcons.Power, description = if (anyOn) "Turn all off" else "Turn all on",
                    size = 80.dp, iconSize = 36.dp, tint = Color.White,
                    top = Palette.RedTop, bottom = Palette.Red,
                )
            }
            Labeled(if (dPower == true) "Turn Denon off" else "Turn Denon on") {
                RoundButton(
                    onClick = { if (dPower == true) vm.denon.powerOff() else vm.denon.powerOn() },
                    icon = SofaIcons.Power, description = if (dPower == true) "Turn Denon off" else "Turn Denon on",
                    tint = if (dPower == true) Palette.Online else Palette.TextDim,
                )
            }
        }

        // Scenes
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SectionLabel(if (scenes.isEmpty()) "SCENES" else "SCENES · HOLD TO EDIT")
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                scenes.forEach { s ->
                    PillButton(
                        onClick = { vm.runScene(s) },
                        onLongClick = { editing = s; showSceneEditor = true },
                        top = Palette.AccentTop, bottom = Palette.Accent,
                    ) { PillText(s.name, Color.White) }
                }
                PillButton(onClick = { editing = null; showSceneEditor = true }) {
                    Icon(SofaIcons.Add, null, tint = Palette.TextDim, modifier = Modifier.size(20.dp))
                    PillText(if (scenes.isEmpty()) "Add scene" else "Add")
                }
            }
        }

        // Volume
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(Palette.Card)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    SectionLabel(if (muted) "VOLUME · MUTED" else "VOLUME")
                    Text(
                        volume?.let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() } ?: "–",
                        color = if (muted) Palette.TextDim else Palette.Text,
                        fontSize = 48.sp, fontWeight = FontWeight.Bold,
                    )
                }
                RoundButton(
                    onClick = { vm.denon.setMute(!muted) },
                    icon = if (muted) SofaIcons.VolumeOff else SofaIcons.VolumeUp,
                    description = if (muted) "Unmute" else "Mute",
                    tint = Color.White,
                    top = if (muted) Palette.RedTop else Palette.ButtonTop,
                    bottom = if (muted) Palette.Red else Palette.ButtonBottom,
                    enabled = dConnected,
                )
            }
            GlassVolumeSlider(
                volume = volume,
                max = MAX_SLIDER_VOLUME,
                onSet = { vm.denon.setVolume(it) },
                onStepDown = { vm.denon.volumeDown() },
                onStepUp = { vm.denon.volumeUp() },
            )
        }

        // Denon inputs
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SectionLabel("DENON INPUT")
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Denon.SOURCES.forEach { (label, code) ->
                    val selected = source.equals(code, ignoreCase = true)
                    PillButton(
                        onClick = { vm.denon.selectSource(code) },
                        top = if (selected) Palette.AccentTop else Palette.ButtonTop,
                        bottom = if (selected) Palette.Accent else Palette.ButtonBottom,
                    ) { PillText(label, if (selected) Color.White else Palette.Text) }
                }
            }
        }

        // TV
        // The pad drives the TV or the Denon's on-screen menu.
        var padForDenon by rememberSaveable { mutableStateOf(false) }
        PadTargetSwitch(padForDenon) { padForDenon = it }
        DPadRing(
            onKey = { key -> if (padForDenon) vm.denon.send(Denon.MENU_KEYS.getValue(key)) else vm.tv.pad(key) },
            cornerLabels = if (padForDenon) Denon.MENU_LABELS else LgTv.PAD_LABELS,
            modifier = Modifier.widthIn(max = 320.dp).fillMaxWidth().height(320.dp),
        )

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PickerPill("Inputs", SofaIcons.Input, inputs, Modifier.weight(1f)) { vm.tv.switchInput(it.id) }
            PickerPill("Apps", SofaIcons.Apps, apps, Modifier.weight(1f)) { vm.tv.launchApp(it.id) }
        }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Labeled("Play") { RoundButton(onClick = { vm.tv.play() }, icon = SofaIcons.Play, description = "Play") }
            Labeled("Pause") { RoundButton(onClick = { vm.tv.pause() }, icon = SofaIcons.Pause, description = "Pause") }
            Labeled("TV vol −") {
                RoundButton(
                    onClick = { vm.tv.volumeDown() }, icon = SofaIcons.VolumeDown, description = "TV speaker volume down",
                    repeatWhileHeld = true, tint = Palette.TextDim,
                )
            }
            Labeled("TV vol +") {
                RoundButton(
                    onClick = { vm.tv.volumeUp() }, icon = SofaIcons.VolumeUp, description = "TV speaker volume up",
                    repeatWhileHeld = true, tint = Palette.TextDim,
                )
            }
        }

        Spacer(Modifier.height(12.dp))
    }

    if (showSceneEditor) {
        SceneDialog(
            initial = editing,
            tvInputs = inputs.ifEmpty { Scene.DEFAULT_TV_INPUTS },
            tvApps = apps,
            onDismiss = { showSceneEditor = false },
            onDelete = editing?.let { e -> { vm.deleteScene(e); showSceneEditor = false } },
            isPullDownScene = editing != null && vm.prefs.pullDownScene == editing?.name,
            onSave = { s, pullDown -> vm.saveScene(s, editing, pullDown); showSceneEditor = false },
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
            extra = {
                UpdateSection(
                    currentBuild = vm.updater.currentBuild,
                    state = updateState,
                    autoUpdate = autoUpdate,
                    onCheck = { vm.checkForUpdate() },
                    onInstall = installUpdate,
                    onAutoUpdate = { autoUpdate = it; vm.prefs.autoUpdate = it },
                )
            },
        )
    }
}

/** Upper end of the volume slider. The +/− speaker buttons can still go higher. */
private const val MAX_SLIDER_VOLUME = 75f

private fun tvStatus(s: LgTv.State, on: Boolean) = when {
    s == LgTv.State.WaitingForPairing -> "TV: accept prompt" to Palette.Pending
    on -> "TV on" to Palette.Online
    // Includes standby, where the TV stays connected but the screen is off.
    else -> "TV off" to Palette.Offline
}
