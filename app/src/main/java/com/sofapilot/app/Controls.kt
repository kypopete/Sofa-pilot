package com.sofapilot.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
internal fun Section(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

/** Round button that steps once on tap and keeps stepping while held. */
@Composable
internal fun RepeatRound(label: String, onStep: () -> Unit) {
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
internal fun VolumeSlider(volume: Double?, onSet: (Int) -> Unit) {
    // While dragging, show the finger's position; otherwise follow what the receiver reports.
    var dragValue by remember { mutableStateOf<Float?>(null) }
    val value = dragValue ?: (volume ?: 0.0).toFloat()
    val dragging = dragValue != null
    Column {
        Slider(
            value = value,
            onValueChange = { dragValue = it },
            onValueChangeFinished = {
                dragValue?.let { onSet(it.roundToInt()) }
                dragValue = null
            },
            valueRange = 0f..MAX_SLIDER_VOLUME,
            enabled = volume != null,
        )
        if (dragging) Text("Set to ${value.roundToInt()}", style = MaterialTheme.typography.labelMedium)
    }
}

/** Upper end of the slider. The +/- buttons can still go higher. */
private const val MAX_SLIDER_VOLUME = 75f

@Composable
internal fun DPad(onButton: (String) -> Unit) {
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
internal fun Picker(label: String, items: List<LgTv.Item>, modifier: Modifier, onPick: (LgTv.Item) -> Unit) {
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
