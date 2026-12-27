package com.martin.foco.ui.theme

import androidx.core.graphics.ColorUtils
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.martin.foco.R

private val DarkColors = darkColorScheme(
    background = Color.Black,
    onBackground = Color(0xFFEDEDED),
    surface = Color(0xFF0A0A0A),
    onSurface = Color(0xFFEDEDED),
    surfaceVariant = Color(0xFF141414),
    onSurfaceVariant = Color(0xFFBDBDBD),
    primary = Color(0xFFEDEDED),
    onPrimary = Color.Black,
    secondary = Color(0xFF8A8A8A),
    outline = Color(0xFF333333),
    // Tonal surfaces — keep dialogs, sheets and menus on our near-black aesthetic.
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF0C0C0D),
    surfaceContainer = Color(0xFF121214),
    surfaceContainerHigh = Color(0xFF17171A),
    surfaceContainerHighest = Color(0xFF1E1E22),
)

private val LightColors = lightColorScheme(
    // Warm-biased neutrals (a chosen grey, not a default), matching the amber accent.
    background = Color(0xFFF7F6F3),
    onBackground = Color(0xFF1A1917),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1A1917),
    surfaceVariant = Color(0xFFEFEDE7),
    onSurfaceVariant = Color(0xFF5C5A54),
    primary = Color(0xFF1A1917),
    onPrimary = Color(0xFFFFFFFF),
    secondary = Color(0xFF78766F),
    outline = Color(0xFFE3E1DA),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF4F2ED),
    surfaceContainer = Color(0xFFEEECE6),
    surfaceContainerHigh = Color(0xFFE9E6DF),
    surfaceContainerHighest = Color(0xFFE3E0D8),
)

/**
 * Manrope (variable font). Requires app/src/main/res/font/manrope.ttf — download the Manrope
 * variable font from Google Fonts. Falls back to the system font until the file is present.
 */
@OptIn(ExperimentalTextApi::class)
private val Manrope = FontFamily(
    Font(R.font.manrope, weight = FontWeight.Light, variationSettings = FontVariation.Settings(FontVariation.weight(300))),
    Font(R.font.manrope, weight = FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
    Font(R.font.manrope, weight = FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    Font(R.font.manrope, weight = FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
)

private val MinimalTypography = Typography(
    displayLarge = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Light, fontSize = 64.sp, letterSpacing = (-1.5).sp),
    headlineMedium = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Light, fontSize = 24.sp, letterSpacing = (-0.4).sp),
    titleLarge = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Normal, fontSize = 22.sp, letterSpacing = (-0.3).sp),
    titleSmall = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Medium, fontSize = 15.sp, letterSpacing = (-0.1).sp),
    bodyLarge = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Normal, fontSize = 18.sp, letterSpacing = 0.1.sp),
    bodyMedium = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Normal, fontSize = 15.sp, letterSpacing = 0.1.sp),
    labelLarge = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Medium, fontSize = 13.sp, letterSpacing = 0.4.sp),
    titleMedium = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Medium, fontSize = 16.sp),
    labelMedium = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Medium, fontSize = 12.sp),
)

/** The brand's amber: the focus light when no accent color is chosen. Draw with [focusLight]. */
val FocusWarm = Color(0xFFD8A24A)

private val LocalFocusLight = staticCompositionLocalOf { FocusWarm }

/**
 * The "focus light": the chosen accent (a Full setting), or the amber. It means focus and nothing
 * else: an active session, the pauses and the glow. Never use it for selection, upsell or decoration.
 */
val focusLight: Color
    @Composable @ReadOnlyComposable get() = LocalFocusLight.current

/** Preset accent colors; index 0 = default (monochrome). Tints primary (badges, highlights…). */
val AccentColors: List<Color?> = listOf(
    null,               // default: monochrome primary
    Color(0xFF3B82F6),  // blue
    Color(0xFF10B981),  // green
    Color(0xFF8FA98B),  // sage (replaced an amber too close to FocusWarm; same index, no migration)
    Color(0xFF8B5CF6),  // violet
    Color(0xFFEF4444),  // red
)

/**
 * Resolves the stored accent setting into a tint (null = monochrome). A non-negative value indexes
 * [AccentColors]; a **negative value is the color itself**, an opaque custom ARGB. The two can't
 * collide: full alpha sets the sign bit, so every custom color is negative and every preset index
 * isn't — which is why custom colors need no second setting, no new key and no migration.
 */
fun accentColorOf(accent: Int): Color? =
    if (accent < 0) Color(accent) else AccentColors.getOrNull(accent)

/** Packs a custom accent color into the single Int the accent setting stores. */
fun accentValueOf(color: Color): Int = color.copy(alpha = 1f).toArgb()

/**
 * This color, made lighter (or darker, on a light [background]) only as far as it takes to read on
 * it: 4.5:1, the usual minimum for small text. Hue and saturation stay, so a navy turns into a blue
 * and not a grey. Colors that already read come back untouched.
 */
fun Color.legibleOn(background: Color): Color {
    val bg = background.luminance()
    fun reads(c: Color) = c.luminance().let { (maxOf(it, bg) + 0.05f) / (minOf(it, bg) + 0.05f) >= 4.5f }
    if (reads(this)) return this
    val hsl = FloatArray(3).also { ColorUtils.colorToHSL(toArgb(), it) }
    val step = if (bg < 0.5f) 0.02f else -0.02f
    var color: Color
    do {
        hsl[2] = (hsl[2] + step).coerceIn(0f, 1f)
        color = Color(ColorUtils.HSLToColor(hsl))
    } while (!reads(color) && hsl[2] > 0f && hsl[2] < 1f)
    return color
}

@Composable
fun MinimalLauncherTheme(
    amoledDark: Boolean = true,
    accent: Int = 0,
    content: @Composable () -> Unit,
) {
    val base = if (amoledDark) DarkColors else LightColors
    // Any color can be picked, so it's adjusted here, once, against the cards (the closer background).
    val accentColor = accentColorOf(accent)?.legibleOn(base.surfaceVariant)
    // Text/icons sitting *on* the accent (badge counts, switch thumb) can't be a fixed white once
    // the accent is any color in the gamut: pick by luminance so a yellow badge reads black.
    val scheme = if (accentColor != null) {
        base.copy(
            primary = accentColor,
            onPrimary = if (accentColor.luminance() > 0.3f) Color.Black else Color.White,
        )
    } else base
    CompositionLocalProvider(LocalFocusLight provides (accentColor ?: FocusWarm.legibleOn(base.surfaceVariant))) {
        MaterialTheme(
            colorScheme = scheme,
            typography = MinimalTypography,
            content = content,
        )
    }
}
