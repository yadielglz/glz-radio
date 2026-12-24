package com.glztech.radiostream

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import java.util.Date
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

internal val Gutter = 20.dp

/** State the home face, the player screen and the bottom bar all draw from. */
internal data class NowPlaying(
    val station: Station?,
    val title: String,
    val isPlaying: Boolean,
    /** Playing or still connecting, so the button offers Pause. */
    val active: Boolean,
    val status: String,
    val trackTitle: String?,
    val saved: Boolean
)

@Composable
internal fun Wordmark(color: Color, modifier: Modifier = Modifier) {
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic, fontSize = 25.sp, letterSpacing = (-0.8).sp)) {
                append("GLZ")
            }
            append(" Radio")
        },
        color = color,
        fontSize = 19.sp,
        maxLines = 1,
        modifier = modifier
    )
}

@Composable
internal fun FrequencyReadout(reading: String?, band: String, size: Int, modifier: Modifier = Modifier) {
    val palette = LocalGlzPalette.current
    Row(modifier) {
        Text(
            reading ?: bandLabel(band),
            color = palette.faceInk,
            fontWeight = FontWeight.Bold,
            fontSize = (if (reading == null) size * 0.62f else size.toFloat()).sp,
            lineHeight = size.sp,
            letterSpacing = (-0.05f * size).sp,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.alignByBaseline().offset(x = (-3).dp)
        )
        if (reading != null) {
            Text(
                band,
                color = palette.faceInk,
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                modifier = Modifier.alignByBaseline().padding(start = 10.dp)
            )
        }
    }
}

@Composable
internal fun PlayButton(active: Boolean, size: Dp, onClick: () -> Unit) {
    val palette = LocalGlzPalette.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(palette.faceInk)
            .clickable(role = Role.Button, onClick = onClick)
    ) {
        Icon(
            if (active) Icons.Filled.Pause else Icons.Filled.PlayArrow,
            contentDescription = if (active) "Pause" else "Play",
            tint = palette.face,
            modifier = Modifier.size(size * 0.5f)
        )
    }
}

@Composable
internal fun FaceIcon(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onClick, modifier = modifier.size(48.dp)) {
        Icon(icon, contentDescription = label, tint = LocalGlzPalette.current.faceInk, modifier = Modifier.size(28.dp))
    }
}

@Composable
internal fun StatusLine(now: NowPlaying, modifier: Modifier = Modifier, fontSize: Int = 16, bold: Boolean = true) {
    val palette = LocalGlzPalette.current
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (now.isPlaying) {
            Box(Modifier.size(9.dp).clip(CircleShape).background(palette.needle))
            Spacer(Modifier.width(8.dp))
        }
        Text(
            now.status,
            color = palette.faceInk,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            fontSize = fontSize.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun TunerHome(
    now: NowPlaying,
    stations: List<Station>,
    band: String,
    weather: WeatherState,
    onBand: (String) -> Unit,
    onTune: (Station) -> Unit,
    onPrev: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onFavorite: () -> Unit,
    onOpenPlayer: () -> Unit,
    onWeather: () -> Unit,
    onMenu: () -> Unit
) {
    val palette = LocalGlzPalette.current
    var preview by remember { mutableStateOf<DialPreview?>(null) }
    val shown = preview?.station ?: now.station
    val shownBand = if (preview != null) band else now.station?.let(::dialBand) ?: band

    Column(Modifier.fillMaxWidth().background(palette.face).statusBarsPadding()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().height(56.dp).padding(start = Gutter, end = 8.dp)
        ) {
            Wordmark(palette.faceInk, Modifier.weight(1f))
            WeatherAndClock(weather, onWeather)
            FaceIcon(Icons.Filled.Menu, "Menu", onMenu)
        }

        Column(
            Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = "Open player",
                    onClick = onOpenPlayer
                )
                .padding(horizontal = Gutter)
        ) {
            FrequencyReadout(
                reading = preview?.reading ?: shown?.let(::frequencyNumber),
                band = shownBand,
                size = 116
            )
            Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(bottom = 10.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(
                        shown?.name ?: now.title,
                        color = palette.faceInk,
                        fontWeight = FontWeight.Bold,
                        fontSize = 28.sp,
                        lineHeight = 32.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        now.trackTitle?.takeIf { preview == null && now.isPlaying }
                            ?: shown?.let { stationSummary(it, withCallSign = true) }.orEmpty(),
                        color = palette.faceInk,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(16.dp))
                StationLogo(shown?.logoUrl, 76)
            }
        }

        BandTabs(band, stations, onBand)
        Spacer(Modifier.height(4.dp))
        TunerTape(band, stations, now.station, onPreview = { preview = it }, onTune = onTune)

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 16.dp)
        ) {
            FaceIcon(Icons.Filled.SkipPrevious, "Previous station", onPrev)
            Spacer(Modifier.width(6.dp))
            PlayButton(now.active, 72.dp, onPlayPause)
            Spacer(Modifier.width(6.dp))
            FaceIcon(Icons.Filled.SkipNext, "Next station", onNext)
            StatusLine(now, Modifier.weight(1f).padding(horizontal = 10.dp))
            FaceIcon(
                if (now.saved) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                if (now.saved) "Remove from saved" else "Save station",
                onFavorite
            )
        }
    }
}

@Composable
private fun WeatherAndClock(weather: WeatherState, onWeather: () -> Unit) {
    val palette = LocalGlzPalette.current
    val context = LocalContext.current
    var clock by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        while (true) {
            clock = android.text.format.DateFormat.getTimeFormat(context).format(Date())
            delay(5_000)
        }
    }
    val label = (weather as? WeatherState.Ready)?.let { "${it.temperature.roundToInt()}° ${it.description}" }
    if (label != null) {
        Text(
            label,
            color = palette.faceInk,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .clickable(role = Role.Button, onClickLabel = "Open forecast", onClick = onWeather)
                .padding(horizontal = 6.dp, vertical = 14.dp)
        )
    }
    Text(clock, color = palette.faceInk, fontSize = 14.sp, maxLines = 1, modifier = Modifier.padding(horizontal = 6.dp))
}

/** Six car-radio keys: press to tune, hold to store the current station. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PresetKeys(
    presets: List<String?>,
    stations: List<Station>,
    current: Station?,
    onTapSlot: (Int) -> Unit,
    onLongPressSlot: (Int) -> Unit
) {
    val palette = LocalGlzPalette.current
    val divider = palette.faceInk.copy(alpha = 0.28f)
    Row(Modifier.fillMaxWidth().background(palette.faceKey).height(IntrinsicSize.Min)) {
        presets.forEachIndexed { index, name ->
            val station = name?.let { saved -> stations.firstOrNull { it.name.equals(saved, true) } }
            val on = station != null && station.name == current?.name
            val ink = if (on) palette.face else palette.faceInk
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(if (on) palette.faceInk else Color.Transparent)
                    .drawBehind {
                        if (index > 0) drawLine(divider, Offset.Zero, Offset(0f, size.height), 1.dp.toPx())
                    }
                    .combinedClickable(
                        role = Role.Button,
                        onLongClickLabel = "Store current station",
                        onLongClick = { onLongPressSlot(index) },
                        onClick = { onTapSlot(index) }
                    )
                    .semantics(mergeDescendants = true) {
                        selected = on
                        contentDescription = "Preset ${index + 1}, ${station?.name ?: "empty"}"
                    }
                    .heightIn(min = 76.dp)
                    .padding(horizontal = 3.dp, vertical = 7.dp)
            ) {
                Text("${index + 1}", color = ink, fontSize = 13.sp, lineHeight = 16.sp)
                Text(
                    station?.let { frequencyNumber(it) ?: it.name } ?: "+",
                    color = ink,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    lineHeight = 23.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    station?.let { if (frequencyNumber(it) == null) "Online" else it.name } ?: "Set",
                    color = ink,
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
internal fun RecentRow(recent: List<Station>, onSelect: (Station) -> Unit) {
    val palette = LocalGlzPalette.current
    Column(Modifier.padding(top = 24.dp)) {
        SectionTitle("Recent", 20, Modifier.padding(horizontal = Gutter))
        LazyRow(
            contentPadding = PaddingValues(horizontal = Gutter),
            horizontalArrangement = Arrangement.spacedBy(22.dp),
            modifier = Modifier.padding(top = 8.dp)
        ) {
            items(recent, key = { it.name }) { station ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable(role = Role.Button) { onSelect(station) }.heightIn(min = 48.dp)
                ) {
                    StationLogo(station.logoUrl, 40)
                    Text(station.name, color = palette.ink, fontSize = 16.sp, modifier = Modifier.padding(start = 10.dp))
                }
            }
        }
    }
}

@Composable
internal fun SectionTitle(text: String, size: Int, modifier: Modifier = Modifier) {
    Text(
        text,
        color = LocalGlzPalette.current.ink,
        fontWeight = FontWeight.Bold,
        fontSize = size.sp,
        lineHeight = (size * 1.2f).sp,
        modifier = modifier.semantics { heading() }
    )
}

@Composable
internal fun GuideHeader(
    query: String,
    filter: String,
    cities: List<String>,
    city: String,
    onQuery: (String) -> Unit,
    onFilter: (String) -> Unit,
    onCity: (String) -> Unit
) {
    val palette = LocalGlzPalette.current
    var cityMenu by remember { mutableStateOf(false) }
    Column(Modifier.padding(top = 28.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = Gutter, end = 10.dp)) {
            SectionTitle("Stations", 28, Modifier.weight(1f))
            Box {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(role = Role.DropdownList) { cityMenu = true }
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 10.dp)
                ) {
                    Text(city, color = palette.ink, fontSize = 16.sp, maxLines = 1)
                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null, tint = palette.ink)
                }
                DropdownMenu(expanded = cityMenu, onDismissRequest = { cityMenu = false }, containerColor = palette.card) {
                    cities.forEach { item ->
                        DropdownMenuItem(
                            text = {
                                Text(item, color = palette.ink, fontWeight = if (item == city) FontWeight.Bold else FontWeight.Normal)
                            },
                            onClick = { onCity(item); cityMenu = false }
                        )
                    }
                }
            }
        }
        TextField(
            value = query,
            onValueChange = onQuery,
            singleLine = true,
            placeholder = { Text("Name, frequency or city") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQuery("") }) { Icon(Icons.Filled.Close, contentDescription = "Clear search") }
                }
            },
            shape = RoundedCornerShape(12.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = palette.card,
                unfocusedContainerColor = palette.card,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                focusedTextColor = palette.ink,
                unfocusedTextColor = palette.ink,
                cursorColor = palette.accent,
                focusedLeadingIconColor = palette.muted,
                unfocusedLeadingIconColor = palette.muted,
                focusedPlaceholderColor = palette.muted,
                unfocusedPlaceholderColor = palette.muted
            ),
            modifier = Modifier.fillMaxWidth().padding(horizontal = Gutter, vertical = 8.dp)
        )
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp)) {
            (listOf("All", "Saved") + DialBands).forEach { item ->
                Pill(bandLabel(item), item == filter) { onFilter(item) }
            }
        }
    }
}

@Composable
internal fun Pill(label: String, on: Boolean, onClick: () -> Unit) {
    val palette = LocalGlzPalette.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .heightIn(min = 44.dp)
            .clip(CircleShape)
            .background(if (on) palette.ink else Color.Transparent)
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics { selected = on }
            .padding(horizontal = 15.dp)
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
internal fun StationRow(
    station: Station,
    current: Boolean,
    saved: Boolean,
    note: String?,
    onTune: () -> Unit,
    onFavorite: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalGlzPalette.current
    val ink = if (current) palette.faceInk else palette.ink
    val soft = if (current) palette.faceInk else palette.muted
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .padding(horizontal = 8.dp)
            .fillMaxWidth()
            .drawBehind {
                if (!current) {
                    val inset = 12.dp.toPx()
                    drawLine(palette.stroke, Offset(inset, size.height), Offset(size.width - inset, size.height), 1.dp.toPx())
                }
            }
            .clip(RoundedCornerShape(12.dp))
            .background(if (current) palette.face else Color.Transparent)
            .clickable(role = Role.Button, onClickLabel = "Tune", onClick = onTune)
            .semantics { selected = current }
            .heightIn(min = 74.dp)
            .padding(start = 12.dp)
    ) {
        Box(Modifier.width(76.dp)) {
            val number = frequencyNumber(station)
            if (number != null) {
                Text(number, color = ink, fontWeight = FontWeight.Bold, fontSize = 26.sp, letterSpacing = (-0.8).sp, maxLines = 1)
            } else {
                Box(Modifier.size(28.dp, 4.dp).background(if (current) ink else palette.stroke))
            }
        }
        StationLogo(station.logoUrl, 48)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(
                station.name, color = ink, fontWeight = FontWeight.Bold, fontSize = 17.sp, lineHeight = 22.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                note ?: stationSummary(station, withCallSign = false),
                color = if (note != null && !current) palette.coral else soft,
                fontSize = 14.sp, lineHeight = 19.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onFavorite, modifier = Modifier.size(48.dp)) {
            Icon(
                if (saved) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                contentDescription = if (saved) "Remove ${station.name} from saved" else "Save ${station.name}",
                tint = if (saved) ink else soft
            )
        }
    }
}

@Composable
internal fun EmptyGuide(message: String) {
    Text(
        message,
        color = LocalGlzPalette.current.muted,
        fontSize = 16.sp,
        modifier = Modifier.fillMaxWidth().padding(horizontal = Gutter, vertical = 40.dp)
    )
}

/** Stands in for the tuner once it has scrolled away. */
@Composable
internal fun BottomPlayerBar(now: NowPlaying, onOpen: () -> Unit, onPlayPause: () -> Unit, onNext: () -> Unit) {
    val palette = LocalGlzPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.face)
            .clickable(onClickLabel = "Open player", onClick = onOpen)
            .navigationBarsPadding()
            .padding(start = Gutter, end = 8.dp, top = 9.dp, bottom = 9.dp)
    ) {
        now.station?.let(::frequencyNumber)?.let {
            Text(it, color = palette.faceInk, fontWeight = FontWeight.Bold, fontSize = 31.sp, letterSpacing = (-1.2).sp)
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                now.title, color = palette.faceInk, fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 21.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            StatusLine(
                now.trackTitle?.takeIf { now.isPlaying }?.let { now.copy(status = it) } ?: now,
                fontSize = 14, bold = false
            )
        }
        Spacer(Modifier.width(8.dp))
        PlayButton(now.active, 56.dp, onPlayPause)
        FaceIcon(Icons.Filled.SkipNext, "Next station", onNext)
    }
}

@Composable
internal fun StationLogo(url: String?, sizeDp: Int) {
    val palette = LocalGlzPalette.current
    val shape = RoundedCornerShape((sizeDp * 0.18f).coerceIn(8f, 24f).dp)
    val fallback = painterResource(R.drawable.app_icon)
    AsyncImage(
        model = url?.takeIf { it.isNotBlank() } ?: R.drawable.app_icon,
        contentDescription = null,
        contentScale = ContentScale.Fit,
        placeholder = fallback,
        error = fallback,
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(shape)
            .background(Color.White)
            .border(1.dp, palette.stroke, shape)
            .padding((sizeDp * 0.07f).dp)
    )
}

@Composable
internal fun LoadingFace() {
    val palette = LocalGlzPalette.current
    Box(Modifier.fillMaxWidth().fillMaxHeight().background(palette.face), contentAlignment = Alignment.Center) {
        Wordmark(palette.faceInk)
    }
}
