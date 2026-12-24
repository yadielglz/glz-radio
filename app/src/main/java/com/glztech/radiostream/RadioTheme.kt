package com.glztech.radiostream

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

internal val GoogleSans = FontFamily(
    Font(R.font.google_sans_regular, FontWeight.Normal),
    Font(R.font.google_sans_bold, FontWeight.Bold)
)

/**
 * One flat colour for the tuner face, neutral everywhere else.
 * [accent] is the same hue tuned for text and icons on the neutral ground.
 */
@Immutable
internal data class GlzPalette(
    val ink: Color,
    val muted: Color,
    val bg: Color,
    val surface: Color,
    val card: Color,
    val field: Color,
    val stroke: Color,
    val accent: Color,
    val onAccent: Color,
    val coral: Color,
    val gold: Color,
    val ok: Color,
    val face: Color,
    val faceInk: Color,
    val faceKey: Color,
    val needle: Color,
    val isLight: Boolean
)

internal val LocalGlzPalette = staticCompositionLocalOf { buildGlzPalette(light = false, accentName = "Teal") }

internal val ThemeChoices = listOf("Auto", "Light", "Dark")

/** Dial colours, shown as swatches in Settings. */
internal val AccentChoices = listOf(
    "Teal" to Color(0xFF14B5B1),
    "Amber" to Color(0xFFF5A524),
    "Cyan" to Color(0xFF4CC3F0),
    "Lime" to Color(0xFFA5D23C),
    "Coral" to Color(0xFFFF8A7A)
)

/** Maps theme names saved by releases before the tuner redesign. */
internal fun normalizeThemeName(saved: String): String = when (saved) {
    in ThemeChoices -> saved
    "Signal Light" -> "Light"
    else -> "Dark"
}

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

private class DialPaint(val face: Long, val ink: Long, val key: Long, val accent: Long, val needle: Long = 0xFFE8321F)

private val DayDials = mapOf(
    "Teal" to DialPaint(0xFF14B5B1, 0xFF04191B, 0xFF0E9D9A, 0xFF0A716E),
    "Amber" to DialPaint(0xFFF5A524, 0xFF211300, 0xFFDE9012, 0xFF8A5200),
    "Cyan" to DialPaint(0xFF4CC3F0, 0xFF02161F, 0xFF30AAD8, 0xFF0A6A90),
    "Lime" to DialPaint(0xFFA5D23C, 0xFF121B00, 0xFF8FBB29, 0xFF4B6B08),
    "Coral" to DialPaint(0xFFFF8A7A, 0xFF260703, 0xFFF07160, 0xFFB03A2A, needle = 0xFF260703)
)

private val NightDials = mapOf(
    "Teal" to DialPaint(0xFF07575A, 0xFFE8FBFA, 0xFF054547, 0xFF45D0CB),
    "Amber" to DialPaint(0xFF6B4304, 0xFFFFF3DD, 0xFF553402, 0xFFF9B94C),
    "Cyan" to DialPaint(0xFF0B4C69, 0xFFE5F7FF, 0xFF073B53, 0xFF6CCFF5),
    "Lime" to DialPaint(0xFF3B5407, 0xFFF3FFD9, 0xFF2D4203, 0xFFB5DE55),
    "Coral" to DialPaint(0xFF7A261C, 0xFFFFEAE6, 0xFF611B13, 0xFFFF9C8F, needle = 0xFFFFEAE6)
)

internal fun buildGlzPalette(light: Boolean, accentName: String): GlzPalette {
    val dials = if (light) DayDials else NightDials
    val dial = dials[accentName] ?: dials.getValue("Teal")
    val ground = if (light) Color.White else Color(0xFF0C1113)
    val raised = if (light) Color(0xFFEEF2F2) else Color(0xFF182023)
    return GlzPalette(
        ink = if (light) Color(0xFF0D1618) else Color(0xFFEDF3F3),
        muted = if (light) Color(0xFF516165) else Color(0xFF9AABAF),
        bg = ground,
        surface = ground,
        card = raised,
        field = raised,
        stroke = if (light) Color(0xFFD8E0E1) else Color(0xFF263135),
        accent = Color(dial.accent),
        onAccent = if (light) Color.White else Color(0xFF061012),
        coral = if (light) Color(0xFFB3261E) else Color(0xFFFF9C8F),
        gold = if (light) Color(0xFF8A5200) else Color(0xFFF9B94C),
        ok = if (light) Color(0xFF15703A) else Color(0xFF5BD08A),
        face = Color(dial.face),
        faceInk = Color(dial.ink),
        faceKey = Color(dial.key),
        needle = Color(dial.needle),
        isLight = light
    )
}

@Composable
internal fun GlzRadioTheme(
    themeName: String,
    accentName: String,
    content: @Composable () -> Unit
) {
    val light = when (themeName) {
        "Light" -> true
        "Dark" -> false
        else -> !isSystemInDarkTheme()
    }
    val palette = remember(light, accentName) { buildGlzPalette(light, accentName) }
    val view = LocalView.current
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).run {
            isAppearanceLightStatusBars = palette.isLight
            isAppearanceLightNavigationBars = palette.isLight
        }
    }
    val colors = if (palette.isLight) {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            primaryContainer = palette.accent.copy(alpha = 0.16f),
            onPrimaryContainer = palette.ink,
            secondary = palette.accent,
            tertiary = palette.coral,
            background = palette.bg,
            surface = palette.surface,
            surfaceVariant = palette.card,
            secondaryContainer = palette.card,
            onSecondaryContainer = palette.ink,
            surfaceContainer = palette.card,
            surfaceContainerHigh = palette.card,
            surfaceContainerHighest = palette.card,
            onBackground = palette.ink,
            onSurface = palette.ink,
            onSurfaceVariant = palette.muted,
            outline = palette.stroke
        )
    } else {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            primaryContainer = palette.accent.copy(alpha = 0.22f),
            onPrimaryContainer = palette.ink,
            secondary = palette.accent,
            tertiary = palette.coral,
            background = palette.bg,
            surface = palette.surface,
            surfaceVariant = palette.card,
            secondaryContainer = palette.card,
            onSecondaryContainer = palette.ink,
            surfaceContainer = palette.card,
            surfaceContainerHigh = palette.card,
            surfaceContainerHighest = palette.card,
            onBackground = palette.ink,
            onSurface = palette.ink,
            onSurfaceVariant = palette.muted,
            outline = palette.stroke
        )
    }
    CompositionLocalProvider(LocalGlzPalette provides palette) {
        MaterialTheme(
            colorScheme = colors,
            typography = MaterialTheme.typography.copy(
                displayLarge = MaterialTheme.typography.displayLarge.copy(fontFamily = GoogleSans, fontWeight = FontWeight.Bold),
                displayMedium = MaterialTheme.typography.displayMedium.copy(fontFamily = GoogleSans, fontWeight = FontWeight.Bold),
                displaySmall = MaterialTheme.typography.displaySmall.copy(fontFamily = GoogleSans, fontWeight = FontWeight.Bold),
                headlineLarge = MaterialTheme.typography.headlineLarge.copy(fontFamily = GoogleSans, fontWeight = FontWeight.Bold),
                headlineMedium = MaterialTheme.typography.headlineMedium.copy(fontFamily = GoogleSans, fontWeight = FontWeight.Bold),
                headlineSmall = MaterialTheme.typography.headlineSmall.copy(fontFamily = GoogleSans, fontWeight = FontWeight.Bold),
                titleLarge = MaterialTheme.typography.titleLarge.copy(fontFamily = GoogleSans, fontWeight = FontWeight.Bold),
                titleMedium = MaterialTheme.typography.titleMedium.copy(fontFamily = GoogleSans, fontWeight = FontWeight.Bold),
                titleSmall = MaterialTheme.typography.titleSmall.copy(fontFamily = GoogleSans, fontWeight = FontWeight.Bold),
                bodyLarge = MaterialTheme.typography.bodyLarge.copy(fontFamily = GoogleSans, letterSpacing = 0.sp),
                bodyMedium = MaterialTheme.typography.bodyMedium.copy(fontFamily = GoogleSans),
                bodySmall = MaterialTheme.typography.bodySmall.copy(fontFamily = GoogleSans),
                labelLarge = MaterialTheme.typography.labelLarge.copy(fontFamily = GoogleSans, fontWeight = FontWeight.Bold),
                labelMedium = MaterialTheme.typography.labelMedium.copy(fontFamily = GoogleSans, fontWeight = FontWeight.Bold),
                labelSmall = MaterialTheme.typography.labelSmall.copy(fontFamily = GoogleSans, fontWeight = FontWeight.Bold)
            ),
            shapes = AppShapes,
            content = content
        )
    }
}
