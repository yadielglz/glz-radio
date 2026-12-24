package com.glztech.radiostream

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.AlarmOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal fun stationCityName(station: Station): String {
    val raw = station.location?.trim().orEmpty()
    if (raw.isBlank()) return "Puerto Rico"
    return raw.replace(Regex(",\\s*(PR|Puerto Rico|FL|Florida)$", RegexOption.IGNORE_CASE), "")
        .trim()
        .ifBlank { raw }
}

internal fun stationSlug(name: String): String {
    return name.lowercase()
        .replace(Regex("[^a-z0-9]+"), "-")
        .trim('-')
}

internal fun parseNumericFrequency(frequency: String?): Double {
    val match = Regex("(\\d+(?:\\.\\d+)?)").find(frequency.orEmpty())
    return match?.groupValues?.get(1)?.toDoubleOrNull() ?: 9999.0
}

@Composable
internal fun WakeUpAlarmSheet(
    config: WakeUpAlarmConfig,
    stations: List<Station>,
    currentStation: Station?,
    onSave: (WakeUpAlarmConfig) -> Unit,
    onCancelAlarm: () -> Unit
) {
    val palette = LocalGlzPalette.current
    var hour by remember(config) { mutableIntStateOf(config.hour) }
    var minute by remember(config) { mutableIntStateOf(config.minute) }
    var selectedStation by remember(config, currentStation) {
        mutableStateOf(config.stationName ?: currentStation?.name ?: stations.firstOrNull()?.name)
    }
    var fadeIn by remember(config) { mutableStateOf(config.fadeIn) }

    val previewConfig = WakeUpAlarmConfig(true, hour, minute, selectedStation, fadeIn)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 26.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.Alarm, contentDescription = null, tint = palette.accent)
            Spacer(Modifier.width(10.dp))
            Text(
                "Wake-up alarm",
                color = palette.ink,
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                modifier = Modifier.weight(1f)
            )
        }
        Text(
            "Starts a station at the time you pick.",
            color = palette.muted,
            fontSize = 13.sp
        )

        Surface(
            color = palette.bg,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth().border(1.dp, palette.stroke, RoundedCornerShape(20.dp))
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    previewConfig.formattedTime(),
                    color = palette.accent,
                    fontWeight = FontWeight.Bold,
                    fontSize = 38.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceButton("−1h", false, Modifier.weight(1f)) { hour = (hour + 23) % 24 }
                    ChoiceButton("+1h", false, Modifier.weight(1f)) { hour = (hour + 1) % 24 }
                    ChoiceButton("−5m", false, Modifier.weight(1f)) { minute = (minute + 55) % 60 }
                    ChoiceButton("+5m", false, Modifier.weight(1f)) { minute = (minute + 5) % 60 }
                }
            }
        }

        Text("Station", color = palette.ink, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(stations, key = { it.name }) { station ->
                FilterChip(
                    colors = chipColors(),
                    selected = selectedStation == station.name,
                    onClick = { selectedStation = station.name },
                    label = { Text(station.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.weight(1f)) {
                Text("Fade in", color = palette.ink, fontWeight = FontWeight.Bold)
                Text("Raise the volume over 15 seconds", color = palette.muted, fontSize = 12.sp)
            }
            Switch(checked = fadeIn, onCheckedChange = { fadeIn = it })
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            FilledTonalButton(
                onClick = { onSave(previewConfig) },
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = palette.accent,
                    contentColor = palette.onAccent
                ),
                modifier = Modifier.weight(1f).height(48.dp)
            ) {
                Icon(Icons.Filled.Alarm, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (config.enabled) "Update alarm" else "Set alarm", fontWeight = FontWeight.Bold)
            }
            if (config.enabled) {
                TextButton(
                    onClick = onCancelAlarm,
                    modifier = Modifier.height(48.dp)
                ) {
                    Icon(Icons.Filled.AlarmOff, contentDescription = null, tint = palette.coral, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Turn off", color = palette.coral)
                }
            }
        }
    }
}
