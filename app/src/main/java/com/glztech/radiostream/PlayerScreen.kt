package com.glztech.radiostream

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal data class RewindState(val available: Boolean, val position: Long, val duration: Long, val unsupported: Boolean)

/** The full player: the same face with the recording, rewind and timer controls opened up. */
@Composable
internal fun PlayerScreen(
    now: NowPlaying,
    stations: List<Station>,
    band: String,
    streamInfo: String,
    rewind: RewindState,
    recording: Boolean,
    sleepMinutes: Int?,
    alarmTime: String?,
    onBand: (String) -> Unit,
    onTune: (Station) -> Unit,
    onSeek: (Long) -> Unit,
    onClose: () -> Unit,
    onPrev: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onStop: () -> Unit,
    onRecord: () -> Unit,
    onSchedule: () -> Unit,
    onSleep: () -> Unit,
    onAlarm: () -> Unit,
    onShare: () -> Unit,
    onFavorite: () -> Unit
) {
    val palette = LocalGlzPalette.current
    var preview by remember { mutableStateOf<DialPreview?>(null) }
    val shown = preview?.station ?: now.station
    val shownBand = if (preview != null) band else now.station?.let(::dialBand) ?: band

    Column(
        Modifier
            .fillMaxSize()
            .background(palette.face)
            // Swallow touches so the guide underneath stays put.
            .clickable(enabled = false) {}
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(bottom = 16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp)) {
            FaceIcon(Icons.Filled.KeyboardArrowDown, "Close player", onClose)
            Spacer(Modifier.weight(1f))
            FaceIcon(Icons.Filled.Share, "Share station", onShare)
            FaceIcon(
                if (now.saved) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                if (now.saved) "Remove from saved" else "Save station",
                onFavorite
            )
        }

        Column(Modifier.padding(horizontal = Gutter)) {
            StationLogo(shown?.logoUrl, 168)
            Spacer(Modifier.height(10.dp))
            FrequencyReadout(preview?.reading ?: shown?.let(::frequencyNumber), shownBand, 84)
            Text(
                shown?.name ?: now.title, color = palette.faceInk, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 32.sp,
                maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            Text(shown?.let { stationSummary(it, withCallSign = true) }.orEmpty(), color = palette.faceInk, fontSize = 15.sp)
            now.trackTitle?.let {
                Text(
                    it, color = palette.faceInk, fontWeight = FontWeight.Bold, fontSize = 17.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp)
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        BandTabs(band, stations, onBand)
        Spacer(Modifier.height(4.dp))
        TunerTape(band, stations, now.station, onPreview = { preview = it }, onTune = onTune)

        if (rewind.available) RewindControls(rewind, onSeek)

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 16.dp)
        ) {
            FaceIcon(Icons.Filled.SkipPrevious, "Previous station", onPrev)
            Spacer(Modifier.width(6.dp))
            PlayButton(now.active, 72.dp, onPlayPause)
            Spacer(Modifier.width(6.dp))
            FaceIcon(Icons.Filled.SkipNext, "Next station", onNext)
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                StatusLine(now)
                val detail = if (rewind.unsupported) listOf(streamInfo, "no rewind").filter { it.isNotBlank() }.joinToString(" · ") else streamInfo
                if (detail.isNotBlank()) Text(detail, color = palette.faceInk, fontSize = 14.sp)
            }
            FaceIcon(Icons.Filled.Stop, "Stop", onStop)
        }

        Column(Modifier.background(palette.faceKey)) {
            DeckRow(
                Icons.Filled.FiberManualRecord,
                if (recording) "Stop recording" else "Record",
                if (recording) "On" else null,
                onRecord,
                tintNeedle = recording
            )
            DeckRow(Icons.Filled.Schedule, "Schedule a recording", null, onSchedule)
            DeckRow(Icons.Filled.Bedtime, "Sleep timer", sleepMinutes?.let { "$it min left" }, onSleep)
            DeckRow(Icons.Filled.Alarm, "Wake-up alarm", alarmTime, onAlarm)
        }
    }
}

@Composable
private fun DeckRow(icon: ImageVector, label: String, value: String?, onClick: () -> Unit, tintNeedle: Boolean = false) {
    val palette = LocalGlzPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = Gutter)
    ) {
        Icon(icon, contentDescription = null, tint = if (tintNeedle) palette.needle else palette.faceInk, modifier = Modifier.size(24.dp))
        Text(label, color = palette.faceInk, fontSize = 16.sp, modifier = Modifier.weight(1f).padding(horizontal = 16.dp))
        if (value != null) Text(value, color = palette.faceInk, fontWeight = FontWeight.Bold, fontSize = 16.sp)
    }
}

@Composable
private fun RewindControls(rewind: RewindState, onSeek: (Long) -> Unit) {
    val palette = LocalGlzPalette.current
    val behind = rewind.duration - rewind.position
    val live = behind < 2_000L
    Column(Modifier.padding(horizontal = Gutter).padding(top = 10.dp)) {
        Slider(
            value = rewind.position.toFloat().coerceIn(0f, rewind.duration.toFloat()),
            onValueChange = { onSeek(it.toLong()) },
            valueRange = 0f..rewind.duration.toFloat().coerceAtLeast(1f),
            colors = SliderDefaults.colors(
                thumbColor = palette.faceInk,
                activeTrackColor = palette.faceInk,
                inactiveTrackColor = palette.faceInk.copy(alpha = 0.3f)
            )
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                if (live) "At the live edge" else "${formatElapsed(behind)} behind live",
                color = palette.faceInk, fontSize = 15.sp, modifier = Modifier.weight(1f)
            )
            TextButton(onClick = { onSeek(rewind.position - 30_000L) }) { Text("-30s", color = palette.faceInk) }
            TextButton(onClick = { onSeek(rewind.position + 15_000L) }, enabled = !live) {
                Text("+15s", color = palette.faceInk.copy(alpha = if (live) 0.5f else 1f))
            }
            TextButton(onClick = { onSeek(rewind.duration) }, enabled = !live) {
                Text("Go live", color = palette.faceInk.copy(alpha = if (live) 0.5f else 1f))
            }
        }
    }
}
