package com.sofapilot.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Purple strip at the top of the remote when a new build is out, with download progress. */
@Composable
fun UpdateBanner(state: Updater.State, onInstall: () -> Unit) {
    val text = when (state) {
        is Updater.State.Available -> "Update ready: build ${state.release.build}"
        is Updater.State.Downloading -> "Downloading build ${state.release.build}… ${state.percent}%"
        Updater.State.Installing -> "Installing update…"
        else -> return
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Palette.Accent)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f))
            if (state is Updater.State.Available) {
                PillButton(onClick = onInstall, top = Color.White, bottom = Color(0xFFE6E3FF)) {
                    PillText("Install", Palette.Accent)
                }
            }
        }
        if (state is Updater.State.Available && state.release.notes.isNotBlank()) {
            Text(state.release.notes.lines().take(4).joinToString("\n"), color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
        }
        if (state is Updater.State.Downloading) {
            LinearProgressIndicator(
                progress = { state.percent / 100f },
                modifier = Modifier.fillMaxWidth(),
                color = Color.White,
                trackColor = Color.White.copy(alpha = 0.25f),
            )
        }
    }
}

/** "App updates" part of the Settings dialog. */
@Composable
fun UpdateSection(
    currentBuild: Int,
    state: Updater.State,
    autoUpdate: Boolean,
    onCheck: () -> Unit,
    onInstall: () -> Unit,
    onAutoUpdate: (Boolean) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("App updates", style = MaterialTheme.typography.titleSmall)
        Text("This is build $currentBuild.", style = MaterialTheme.typography.bodySmall)
        val status = when (state) {
            Updater.State.Idle -> null
            Updater.State.Checking -> "Checking…"
            Updater.State.UpToDate -> "Up to date."
            is Updater.State.Available -> "Build ${state.release.build} is available."
            is Updater.State.Downloading -> "Downloading… ${state.percent}%"
            Updater.State.Installing -> "Installing…"
            is Updater.State.Failed -> state.message
        }
        if (status != null) {
            Text(
                status, style = MaterialTheme.typography.bodySmall,
                color = if (state is Updater.State.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state is Updater.State.Available) {
                TextButton(onClick = onInstall) { Text("Install") }
            } else {
                TextButton(onClick = onCheck, enabled = state != Updater.State.Checking) { Text("Check now") }
            }
        }
        FilterChip(
            selected = autoUpdate,
            onClick = { onAutoUpdate(!autoUpdate) },
            label = { Text("Install updates automatically") },
        )
    }
}
