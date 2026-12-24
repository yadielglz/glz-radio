package com.glztech.radiostream

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun MenuSheet(
    alarmTime: String?,
    sleepMinutes: Int?,
    onSleepTimer: () -> Unit,
    onWakeAlarm: () -> Unit,
    onRecordings: () -> Unit,
    onSchedule: () -> Unit,
    onTrackHistory: () -> Unit,
    onWeather: () -> Unit,
    onStationEditor: () -> Unit,
    onSettings: () -> Unit,
    onAbout: () -> Unit
) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
        MenuRow(Icons.Filled.Bedtime, "Sleep timer", sleepMinutes?.let { "$it min left" }, onSleepTimer)
        MenuRow(Icons.Filled.Alarm, "Wake-up alarm", alarmTime, onWakeAlarm)
        MenuRow(Icons.Filled.FiberManualRecord, "Recordings", null, onRecordings)
        MenuRow(Icons.Filled.Schedule, "Schedule a recording", null, onSchedule)
        MenuRow(Icons.Filled.History, "Song history", null, onTrackHistory)
        MenuRow(Icons.Filled.Cloud, "Forecast", null, onWeather)
        MenuRow(Icons.Filled.Radio, "Edit and test stations", null, onStationEditor)
        MenuRow(Icons.Filled.Settings, "Settings", null, onSettings)
        MenuRow(Icons.Filled.Info, "About", null, onAbout)
    }
}

@Composable
private fun MenuRow(icon: ImageVector, label: String, value: String?, onClick: () -> Unit) {
    val palette = LocalGlzPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 24.dp)
    ) {
        Icon(icon, contentDescription = null, tint = palette.ink, modifier = Modifier.size(24.dp))
        Text(label, color = palette.ink, fontSize = 17.sp, modifier = Modifier.weight(1f).padding(start = 18.dp))
        if (value != null) Text(value, color = palette.accent, fontWeight = FontWeight.Bold, fontSize = 16.sp)
    }
}

/** Full-screen page with a back arrow, used by settings and the forecast. */
@Composable
internal fun SettingsScreen(
    themeName: String,
    accentName: String,
    stationCount: Int,
    savedCount: Int,
    catalogSource: String,
    updateStatus: String,
    onClose: () -> Unit,
    onTheme: (String) -> Unit,
    onAccent: (String) -> Unit,
    onSyncGlzHub: () -> Unit,
    onClearSaved: () -> Unit,
    onCheckForUpdates: () -> Unit
) {
    val palette = LocalGlzPalette.current
    var confirmClear by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(palette.bg).clickable(enabled = false) {}.systemBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(64.dp).padding(horizontal = 8.dp)) {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = palette.ink)
            }
            SectionTitle("Settings", 24, Modifier.padding(start = 4.dp))
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Gutter).padding(bottom = 32.dp)
        ) {
            SettingsHeading("Appearance")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeChoices.forEach { choice -> ChoiceButton(choice, choice == themeName, Modifier.weight(1f)) { onTheme(choice) } }
            }

            SettingsHeading("Dial color")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AccentChoices.forEach { (name, color) ->
                    val on = name == accentName
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .weight(1f)
                            .clickable(role = Role.RadioButton) { onAccent(name) }
                            .semantics { selected = on }
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .border(3.dp, if (on) palette.ink else Color.Transparent, RoundedCornerShape(16.dp))
                                .padding(6.dp)
                                .height(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(color)
                        )
                        Text(
                            name, color = palette.ink, fontSize = 14.sp,
                            fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                            modifier = Modifier.padding(vertical = 6.dp)
                        )
                    }
                }
            }

            SettingsHeading("Stations")
            SettingsRow("In the list", stationCount.toString())
            SettingsRow("Source", catalogSource)
            Spacer(Modifier.height(10.dp))
            ChoiceButton("Sync GlzHub", false, Modifier.fillMaxWidth(), onSyncGlzHub)
            if (savedCount > 0) {
                Spacer(Modifier.height(8.dp))
                ChoiceButton(
                    if (confirmClear) "Tap again to remove all $savedCount" else "Clear saved stations",
                    confirmClear,
                    Modifier.fillMaxWidth()
                ) {
                    if (confirmClear) onClearSaved()
                    confirmClear = !confirmClear
                }
            }

            SettingsHeading("App updates")
            SettingsRow("Version", BuildConfig.VERSION_NAME)
            Text(updateStatus, color = palette.muted, fontSize = 15.sp, modifier = Modifier.padding(vertical = 6.dp))
            Spacer(Modifier.height(4.dp))
            ChoiceButton("Check for updates", false, Modifier.fillMaxWidth(), onCheckForUpdates)
        }
    }
}

@Composable
private fun SettingsHeading(text: String) = SectionTitle(text, 18, Modifier.padding(top = 28.dp, bottom = 10.dp))

@Composable
private fun SettingsRow(label: String, value: String) {
    val palette = LocalGlzPalette.current
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(label, color = palette.muted, fontSize = 16.sp, modifier = Modifier.weight(1f))
        Text(value, color = palette.ink, fontSize = 16.sp, textAlign = TextAlign.End, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun ChoiceButton(label: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val palette = LocalGlzPalette.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (on) palette.ink else palette.card)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { selected = on }
            .heightIn(min = 48.dp)
            .padding(horizontal = 12.dp)
    ) {
        Text(
            label,
            color = if (on) palette.bg else palette.ink,
            fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
            fontSize = 16.sp
        )
    }
}

@Composable
internal fun chipColors() = LocalGlzPalette.current.let { palette ->
    FilterChipDefaults.filterChipColors(
        labelColor = palette.ink,
        selectedContainerColor = palette.ink,
        selectedLabelColor = palette.bg
    )
}
