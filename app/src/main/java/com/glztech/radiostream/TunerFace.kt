package com.glztech.radiostream

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

internal val DialBands = listOf("FM", "AM", "Satellite")

/** Every station lives on one of three dials; anything without a frequency is online. */
internal fun dialBand(station: Station): String = station.band().takeIf { it == "FM" || it == "AM" } ?: "Satellite"

internal fun bandLabel(band: String): String = if (band == "Satellite") "Online" else band

/** "93.7" for FM 93.7, or null for online stations. */
internal fun frequencyNumber(station: Station): String? =
    if (dialBand(station) == "Satellite") null
    else station.frequency.orEmpty().replace(Regex("^(FM|AM)\\s*", RegexOption.IGNORE_CASE), "").ifBlank { null }

internal val DialOrder: Comparator<Station> = compareBy<Station> { DialBands.indexOf(dialBand(it)) }
    .thenBy { parseNumericFrequency(it.frequency) }
    .thenBy { it.name.lowercase() }

/** Tagline (or call sign) and city, skipping taglines that only repeat the name. */
internal fun stationSummary(station: Station, withCallSign: Boolean): String {
    val tagline = station.tagline?.trim()?.takeIf { it.isNotEmpty() && stationSlug(it) != stationSlug(station.name) }
    val callSign = station.callSign?.trim()?.takeIf { it.isNotEmpty() }
    val lead = if (withCallSign) listOf(tagline, callSign) else listOf(tagline ?: callSign)
    return (lead + stationCityName(station)).filterNotNull().joinToString(" · ")
}

private class DialScale(
    val from: Double, val to: Double, val dpPerUnit: Double,
    val major: Double, val minor: Double, val firstLabel: Double, val lastLabel: Double
)

private val DialScales = mapOf(
    "FM" to DialScale(87.0, 109.0, 112.0, 1.0, 0.2, 88.0, 108.0),
    "AM" to DialScale(480.0, 1760.0, 1.35, 100.0, 20.0, 530.0, 1710.0)
)
private const val ONLINE_STEP_DP = 150.0

internal class DialStop(val station: Station, val positionDp: Double)

internal fun dialStops(band: String, stations: List<Station>): List<DialStop> {
    val scale = DialScales[band]
    return stations.filter { dialBand(it) == band }.sortedWith(DialOrder).mapIndexed { index, station ->
        val position = if (scale == null) (index + 1) * ONLINE_STEP_DP
        else (parseNumericFrequency(station.frequency) - scale.from) * scale.dpPerUnit
        DialStop(station, position)
    }
}

internal fun nearestStop(stops: List<DialStop>, positionDp: Double): DialStop? =
    stops.minByOrNull { abs(it.positionDp - positionDp) }

/** What the needle points at while the tape is being dragged. */
internal data class DialPreview(val reading: String?, val station: Station?)

@Composable
internal fun BandTabs(band: String, stations: List<Station>, onBand: (String) -> Unit, modifier: Modifier = Modifier) {
    val palette = LocalGlzPalette.current
    val bands = remember(stations) { DialBands.filter { b -> stations.any { dialBand(it) == b } } }
    Row(modifier) {
        bands.forEach { item ->
            val on = item == band
            Text(
                bandLabel(item),
                color = palette.faceInk,
                fontSize = 16.sp,
                fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                modifier = Modifier
                    .clickable(role = Role.Tab) { onBand(item) }
                    .semantics { selected = on }
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .drawBehind {
                        if (on) {
                            drawRect(palette.faceInk, Offset(0f, size.height + 3.dp.toPx()), Size(size.width, 3.dp.toPx()))
                        }
                    }
            )
        }
    }
}

/** A frequency tape that slides under a fixed needle. Drag it, or tap a station on it. */
@Composable
internal fun TunerTape(
    band: String,
    stations: List<Station>,
    current: Station?,
    onPreview: (DialPreview?) -> Unit,
    onTune: (Station) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalGlzPalette.current
    val density = LocalDensity.current.density
    val scope = rememberCoroutineScope()
    val measurer = rememberTextMeasurer(cacheSize = 64)
    val stops = remember(band, stations) { dialStops(band, stations) }
    val scale = DialScales[band]
    val currentIndex = stops.indexOfFirst { it.station.name == current?.name }
    val restingDp = (stops.getOrNull(currentIndex) ?: stops.firstOrNull())?.positionDp ?: 0.0

    // Position under the needle, in dp along the tape. Rebuilt per band so bands never glide into each other.
    val position = remember(band) { Animatable(restingDp.toFloat()) }
    var dragging by remember(band) { mutableStateOf(false) }
    var settle by remember(band) { mutableStateOf(0) }
    LaunchedEffect(band, restingDp, settle) {
        if (!dragging) position.animateTo(restingDp.toFloat(), tween(420, easing = FastOutSlowInEasing))
    }

    val latestPreview by rememberUpdatedState(onPreview)
    val latestTune by rememberUpdatedState(onTune)
    val latestStops by rememberUpdatedState(stops)

    fun release() {
        dragging = false
        latestPreview(null)
        nearestStop(latestStops, position.value.toDouble())?.let { latestTune(it.station) }
        settle += 1
    }

    val markStyle = TextStyle(fontFamily = GoogleSans, fontSize = 14.sp, color = palette.faceInk)
    val stopStyle = TextStyle(fontFamily = GoogleSans, fontSize = if (scale == null) 16.sp else 13.sp, color = palette.faceInk)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(104.dp)
            .clipToBounds()
            .semantics {
                contentDescription = "Tuner"
                stateDescription = current?.let { "${it.frequency.orEmpty()} ${it.name}" } ?: "No station"
                if (stops.size > 1) {
                    progressBarRangeInfo = ProgressBarRangeInfo(
                        currentIndex.coerceAtLeast(0).toFloat(), 0f..(stops.size - 1).toFloat(), (stops.size - 2).coerceAtLeast(0)
                    )
                    setProgress { target ->
                        stops.getOrNull(target.roundToInt())?.let { onTune(it.station); true } ?: false
                    }
                }
            }
            .pointerInput(band) {
                detectTapGestures { tap ->
                    val at = position.value + (tap.x - size.width / 2f) / density
                    nearestStop(latestStops, at.toDouble())
                        ?.takeIf { abs(it.positionDp - at) < 44 }
                        ?.let { latestTune(it.station) }
                }
            }
            .draggable(
                orientation = Orientation.Horizontal,
                enabled = stops.isNotEmpty(),
                state = rememberDraggableState { delta ->
                    val list = latestStops
                    if (list.isEmpty()) return@rememberDraggableState
                    val next = (position.value - delta / density).coerceIn(
                        list.first().positionDp.toFloat() - 50f, list.last().positionDp.toFloat() + 50f
                    )
                    scope.launch { position.snapTo(next) }
                    val reading = scale?.let {
                        val value = it.from + next / it.dpPerUnit
                        if (band == "FM") String.format(java.util.Locale.US, "%.1f", value) else value.roundToInt().toString()
                    }
                    latestPreview(DialPreview(reading, nearestStop(list, next.toDouble())?.station))
                },
                onDragStarted = { dragging = true },
                onDragStopped = { release() }
            )
    ) {
        val ink = palette.faceInk
        fun x(dpPosition: Double) = center.x + ((dpPosition - position.value) * density).toFloat()
        val rule = 2.dp.toPx()
        drawRect(ink, size = Size(size.width, rule))
        drawRect(ink, Offset(0f, size.height - rule), Size(size.width, rule))

        if (scale != null) {
            val ticks = ((scale.to - scale.from) / scale.minor).roundToInt()
            for (i in 0..ticks) {
                val left = x(i * scale.minor * scale.dpPerUnit)
                if (left < -2f || left > size.width + 2f) continue
                val value = scale.from + i * scale.minor
                val whole = abs(value / scale.major - (value / scale.major).roundToInt()) < 0.001
                drawLine(
                    ink.copy(alpha = 0.8f), Offset(left, 0f),
                    Offset(left, (if (whole) 24.dp else 12.dp).toPx()),
                    (if (whole) 2.dp else 1.dp).toPx()
                )
            }
            var value = ceil(scale.firstLabel / scale.major) * scale.major
            while (value <= scale.lastLabel) {
                val at = x((value - scale.from) * scale.dpPerUnit)
                if (at > -60 && at < size.width + 60) {
                    val text = measurer.measure(value.roundToInt().toString(), markStyle)
                    drawText(text, topLeft = Offset(at - text.size.width / 2f, 27.dp.toPx()))
                }
                value += scale.major
            }
        }

        val under = nearestStop(stops, position.value.toDouble())
        stops.forEachIndexed { index, stop ->
            val at = x(stop.positionDp)
            if (at < -200 * density || at > size.width + 200 * density) return@forEachIndexed
            // A label may only grow into the space its neighbours leave.
            val gap = minOf(
                stop.positionDp - (stops.getOrNull(index - 1)?.positionDp ?: -1e6),
                (stops.getOrNull(index + 1)?.positionDp ?: 1e6) - stop.positionDp
            )
            val room = ((gap - 8).coerceIn(36.0, 150.0) * density).roundToInt()
            val text = measurer.measure(
                stop.station.name,
                if (stop === under) stopStyle.copy(fontWeight = FontWeight.Bold) else stopStyle,
                overflow = TextOverflow.Ellipsis, maxLines = 1, constraints = Constraints(maxWidth = room)
            )
            val top = size.height - text.size.height - 11.dp.toPx()
            drawCircle(ink, 4.dp.toPx(), Offset(at, top - 7.dp.toPx()))
            drawText(text, topLeft = Offset(at - text.size.width / 2f, top))
        }

        val needleWidth = 4.dp.toPx()
        drawRect(
            palette.needle, Offset(center.x - needleWidth / 2f, 0f),
            Size(needleWidth, size.height - (if (scale == null) 46.dp else 38.dp).toPx())
        )
    }
}
