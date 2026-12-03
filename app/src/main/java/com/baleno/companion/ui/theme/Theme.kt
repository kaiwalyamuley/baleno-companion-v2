@file:OptIn(ExperimentalTextApi::class)

package com.baleno.companion.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.baleno.companion.R

// ── Fixed status colours (same in every theme) ──
// In red night mode they turn to dim reds/ambers so nothing glares against the red screen.
val Good: Color get() = if (Look.red) Color(0xFFC0473A) else Color(0xFF22C38E)
val Warn: Color get() = if (Look.red) Color(0xFFD9583F) else Color(0xFFF5A524)
val Bad = Color(0xFFFF4B5C)
val Ink = Color(0xFF06080C)

// ── Premium colour themes ──
@Immutable
data class CarTheme(
    val id: String,
    val name: String,
    val accent: Color,
    val accent2: Color,
    /** Third and fourth ambient glow colours. */
    val glow3: Color,
    val glow4: Color,
    val nightBg: Color,
    val dayBg: Color,
)

val Themes = listOf(
    // v2 default: near-black with one warm accent and a cool secondary glow.
    CarTheme("noir", "Noir", Color(0xFFFF5A3C), Color(0xFFFF8A5C), Color(0xFF6EA8FE), Color(0xFF8B5CF6), Color(0xFF07090D), Color(0xFFEEF1F5)),
    CarTheme("adreno", "Adreno Red", Color(0xFFFF4B3E), Color(0xFFFF9A3C), Color(0xFF3FD0FF), Color(0xFF8B5CF6), Ink, Color(0xFFE8ECF1)),
    CarTheme("celestial", "Celestial Blue", Color(0xFF2F7BFF), Color(0xFF5FD4FF), Color(0xFF7C5CFF), Color(0xFF00E0C6), Color(0xFF050812), Color(0xFFE6EDF7)),
    CarTheme("gold", "Midnight Gold", Color(0xFFD4A64A), Color(0xFFF3D27A), Color(0xFF8C6A3A), Color(0xFF5B4B8A), Color(0xFF0A0907), Color(0xFFF2EEE6)),
    CarTheme("emerald", "Emerald Drive", Color(0xFF10B981), Color(0xFF6EE7B7), Color(0xFF0EA5E9), Color(0xFF84CC16), Color(0xFF04100C), Color(0xFFE5F2EC)),
    CarTheme("aurora", "Aurora", Color(0xFF8B5CF6), Color(0xFFEC4899), Color(0xFF22D3EE), Color(0xFF6366F1), Color(0xFF07050F), Color(0xFFEEEAF7)),
    CarTheme("arctic", "Arctic White", Color(0xFF38BDF8), Color(0xFFBAE6FD), Color(0xFF94A3B8), Color(0xFF6366F1), Color(0xFF060A10), Color(0xFFEFF4F8)),
    CarTheme("lime", "Carbon Lime", Color(0xFFA3E635), Color(0xFFFACC15), Color(0xFF22C55E), Color(0xFF64748B), Color(0xFF070806), Color(0xFFEDF0E6)),
    CarTheme("rose", "Rose Copper", Color(0xFFF472B6), Color(0xFFFB923C), Color(0xFFF43F5E), Color(0xFFA855F7), Color(0xFF0E0709), Color(0xFFF6ECEE)),
    CarTheme("mono", "Monochrome", Color(0xFFE5E7EB), Color(0xFF9CA3AF), Color(0xFF6B7280), Color(0xFF374151), Color(0xFF050505), Color(0xFFEDEDED)),
)

fun themeById(id: String): CarTheme = Themes.firstOrNull { it.id == id } ?: Themes.first()

// ── Dashboard font styles ──
private val OrbitronFamily = FontFamily(
    Font(R.font.orbitron, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
    Font(R.font.orbitron, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    Font(R.font.orbitron, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
    Font(R.font.orbitron, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
)
private val RajdhaniFamily = FontFamily(
    Font(R.font.rajdhani_medium, FontWeight.Medium),
    Font(R.font.rajdhani_bold, FontWeight.Bold),
)

/** A family built from the head unit's own system fonts (nothing to download). */
private fun device(light: String, regular: String, bold: String) = FontFamily(
    Font(DeviceFontFamilyName(light), FontWeight.Thin),
    Font(DeviceFontFamilyName(light), FontWeight.Light),
    Font(DeviceFontFamilyName(light), FontWeight.Normal),
    Font(DeviceFontFamilyName(regular), FontWeight.Medium),
    Font(DeviceFontFamilyName(bold), FontWeight.SemiBold),
    Font(DeviceFontFamilyName(bold), FontWeight.Bold),
)

@Immutable
data class DashFont(val id: String, val name: String, val display: FontFamily, val label: FontFamily)

val DashFonts = listOf(
    // v2 default: thin system numerals with clean Roboto labels (bundled on every head unit).
    DashFont("v2", "Minimal", device("sans-serif-thin", "sans-serif-light", "sans-serif-medium"), device("sans-serif", "sans-serif-medium", "sans-serif-medium")),
    DashFont("sport", "Sport", OrbitronFamily, RajdhaniFamily),
    DashFont("tech", "Tech", RajdhaniFamily, RajdhaniFamily),
    DashFont("elegant", "Elegant", device("sans-serif-thin", "sans-serif-light", "sans-serif"), device("sans-serif-light", "sans-serif", "sans-serif-medium")),
    DashFont("condensed", "Condensed", device("sans-serif-condensed-light", "sans-serif-condensed", "sans-serif-condensed"), device("sans-serif-condensed", "sans-serif-condensed", "sans-serif-condensed")),
    DashFont("luxury", "Luxury Serif", device("serif", "serif", "serif"), device("sans-serif-light", "sans-serif", "sans-serif-medium")),
    DashFont("classic", "Classic", FontFamily.SansSerif, FontFamily.SansSerif),
    DashFont("mono", "Mono", FontFamily.Monospace, device("sans-serif-condensed", "sans-serif-condensed", "sans-serif-condensed")),
    DashFont("gothic", "Gothic Caps", device("sans-serif-smallcaps", "sans-serif-smallcaps", "sans-serif-smallcaps"), device("sans-serif-smallcaps", "sans-serif-smallcaps", "sans-serif-smallcaps")),
)

fun fontById(id: String): DashFont = DashFonts.firstOrNull { it.id == id } ?: DashFonts.first()

/** Current look, chosen in Settings. Reading these from composition or drawing re-renders on change. */
object Look {
    var theme by mutableStateOf(Themes.first())
    var font by mutableStateOf(DashFonts.first())
    var nightVision by mutableStateOf(false)
    /** Red night mode is on: every accent turns dim red (no bright blue/green buttons). */
    var red by mutableStateOf(false)
}

/** Accent set used in red night mode. */
val RedTheme = CarTheme("red", "Red night", Color(0xFFB8392C), Color(0xFF8E2A20), Color(0xFF9C3A2E), Color(0xFF6E241C), Color.Black, Color.Black)
private val cur: CarTheme get() = if (Look.red) RedTheme else Look.theme

val Accent: Color get() = cur.accent
val Accent2: Color get() = cur.accent2
val Glow3: Color get() = cur.glow3
val Glow4: Color get() = cur.glow4
/** Info/secondary highlight — follows the theme's third colour. */
val Cyan: Color get() = cur.glow3
val Violet: Color get() = cur.glow4
val AccentBrush: Brush get() = Brush.horizontalGradient(listOf(Accent, Accent2))
/** Text/icon colour that reads well on top of [AccentBrush]. */
val OnAccent: Color get() = if (Look.red) Color(0xFFFFC2B8) else if (Look.theme.accent.luminance() > 0.45f) Ink else Color.White
/** Text on warning banners (white; dim pink in red night mode). */
val OnAlert: Color get() = if (Look.red) Color(0xFFFFC2B8) else Color.White

/** Display font (digits/headings) and label font for the chosen style. */
val Orbitron: FontFamily get() = Look.font.display
val Rajdhani: FontFamily get() = Look.font.label

/** Colours that change between day (light) and night (dark). */
@Immutable
data class CarPalette(
    val dark: Boolean,
    val bg: Color,
    val text: Color,
    val muted: Color,
    val info: Color,
    val glassTop: Color,
    val glassBottom: Color,
    val borderTop: Color,
    val borderBottom: Color,
    val track: Color,
    val tick: Color,
    val tickMinor: Color,
    val chip: Color,
    val rail: Color,
    val glow: Float,
)

val NightPalette = CarPalette(
    dark = true,
    bg = Ink,
    text = Color(0xFFECEFF4),
    muted = Color(0xFF8B95A5),
    info = Color(0xFF3FD0FF),
    glassTop = Color(0x14FFFFFF),
    glassBottom = Color(0x08FFFFFF),
    borderTop = Color(0x2EFFFFFF),
    borderBottom = Color(0x0DFFFFFF),
    track = Color(0x1AFFFFFF),
    tick = Color(0x99FFFFFF),
    tickMinor = Color(0x40FFFFFF),
    chip = Color(0x1FFFFFFF),
    rail = Color(0x59000000),
    glow = 1f,
)

val DayPalette = CarPalette(
    dark = false,
    bg = Color(0xFFE8ECF1),
    text = Color(0xFF0F1620),
    muted = Color(0xFF5E6A7A),
    info = Color(0xFF0A84C6),
    glassTop = Color(0xC7FFFFFF),
    glassBottom = Color(0x73FFFFFF),
    borderTop = Color(0xF2FFFFFF),
    borderBottom = Color(0x1A0F1620),
    track = Color(0x1A0F1620),
    tick = Color(0x990F1620),
    tickMinor = Color(0x330F1620),
    chip = Color(0x140F1620),
    rail = Color(0x99FFFFFF),
    glow = 0.6f,
)

/** Night vision: pure black, brighter text and edges, dimmer glow, for maximum contrast after dark. */
val NightVisionPalette = NightPalette.copy(
    bg = Color.Black,
    text = Color.White,
    muted = Color(0xFFB4BCC8),
    glassTop = Color(0x1FFFFFFF),
    glassBottom = Color(0x05FFFFFF),
    borderTop = Color(0x99FFFFFF),
    borderBottom = Color(0x33FFFFFF),
    track = Color(0x33FFFFFF),
    tick = Color(0xFFFFFFFF),
    tickMinor = Color(0x80FFFFFF),
    chip = Color(0x29FFFFFF),
    rail = Color(0xFF000000),
    glow = 0.45f,
)

/** Red night mode (highways after dark): dim red text on black keeps your night vision. */
val RedNightPalette = NightPalette.copy(
    bg = Color.Black,
    text = Color(0xFFFF6B5A),
    muted = Color(0xFFB0453A),
    info = Color(0xFFFF6B5A),
    glassTop = Color(0x14FF3B2F),
    glassBottom = Color(0x05FF3B2F),
    borderTop = Color(0x55FF3B2F),
    borderBottom = Color(0x15FF3B2F),
    track = Color(0x33FF3B2F),
    tick = Color(0xFFFF6B5A),
    tickMinor = Color(0x80FF6B5A),
    chip = Color(0x22FF3B2F),
    rail = Color(0xFF000000),
    glow = 0.3f,
)

val LocalPalette = compositionLocalOf { NightPalette }

/** Shortcuts for the current day/night palette. */
val Muted: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.muted
val TextHi: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.text

private fun nightScheme(t: CarTheme) = darkColorScheme(
    primary = t.accent, onPrimary = if (t.id == "mono" || t.id == "lime" || t.id == "arctic") Ink else Color.White,
    secondary = t.glow3, onSecondary = Ink, tertiary = t.accent2,
    background = t.nightBg, onBackground = NightPalette.text,
    surface = Color(0xFF10141B), onSurface = NightPalette.text,
    surfaceVariant = Color(0xFF1A2029), onSurfaceVariant = NightPalette.muted,
    surfaceContainerHigh = Color(0xFF151A22),
    outline = Color(0x33FFFFFF), error = Bad,
)

private fun dayScheme(t: CarTheme) = lightColorScheme(
    primary = if (t.id == "mono") Color(0xFF1F2937) else t.accent, onPrimary = if (t.id == "lime" || t.id == "arctic") Ink else Color.White,
    secondary = DayPalette.info, onSecondary = Color.White, tertiary = t.accent2,
    background = t.dayBg, onBackground = DayPalette.text,
    surface = Color.White, onSurface = DayPalette.text,
    surfaceVariant = Color(0xFFDDE3EA), onSurfaceVariant = DayPalette.muted,
    surfaceContainerHigh = Color(0xFFF4F6F9),
    outline = Color(0x330F1620), error = Bad,
)

private fun typography(f: DashFont): Typography {
    val base = Typography()
    return Typography(
        displayLarge = base.displayLarge.copy(fontFamily = f.display),
        headlineSmall = base.headlineSmall.copy(fontFamily = f.display, fontWeight = FontWeight.Medium, fontSize = 22.sp),
        titleLarge = base.titleLarge.copy(fontFamily = f.label, fontWeight = FontWeight.Bold, fontSize = 26.sp),
        titleMedium = base.titleMedium.copy(fontFamily = f.label, fontWeight = FontWeight.Bold, fontSize = 21.sp),
        bodyLarge = base.bodyLarge.copy(fontSize = 19.sp),
        bodyMedium = base.bodyMedium.copy(fontSize = 16.sp),
        labelLarge = base.labelLarge.copy(fontFamily = f.label, fontWeight = FontWeight.Bold, fontSize = 18.sp),
        labelMedium = base.labelMedium.copy(fontFamily = f.label, fontWeight = FontWeight.Bold, fontSize = 15.sp),
    )
}

@Composable
private fun animatedPalette(target: CarPalette): CarPalette {
    val spec = tween<Color>(1500)
    return CarPalette(
        dark = target.dark,
        bg = animateColorAsState(target.bg, spec, label = "bg").value,
        text = animateColorAsState(target.text, spec, label = "text").value,
        muted = animateColorAsState(target.muted, spec, label = "muted").value,
        info = animateColorAsState(target.info, spec, label = "info").value,
        glassTop = animateColorAsState(target.glassTop, spec, label = "glassTop").value,
        glassBottom = animateColorAsState(target.glassBottom, spec, label = "glassBottom").value,
        borderTop = animateColorAsState(target.borderTop, spec, label = "borderTop").value,
        borderBottom = animateColorAsState(target.borderBottom, spec, label = "borderBottom").value,
        track = animateColorAsState(target.track, spec, label = "track").value,
        tick = animateColorAsState(target.tick, spec, label = "tick").value,
        tickMinor = animateColorAsState(target.tickMinor, spec, label = "tickMinor").value,
        chip = animateColorAsState(target.chip, spec, label = "chip").value,
        rail = animateColorAsState(target.rail, spec, label = "rail").value,
        glow = target.glow,
    )
}

/** [dark] = night look. Colours cross-fade over 1.5 s when it switches. */
@Composable
fun BalenoTheme(dark: Boolean = true, red: Boolean = false, content: @Composable () -> Unit) {
    val redOn = dark && red
    androidx.compose.runtime.SideEffect { Look.red = redOn }
    val t = if (redOn) RedTheme else Look.theme
    val f = Look.font
    val target = when {
        dark && red -> RedNightPalette
        dark && Look.nightVision -> NightVisionPalette
        dark -> NightPalette.copy(bg = t.nightBg)
        else -> DayPalette.copy(bg = t.dayBg)
    }
    val palette = animatedPalette(target)
    val scheme = remember(t, dark) { if (dark) nightScheme(t) else dayScheme(t) }
    val type = remember(f) { typography(f) }
    MaterialTheme(colorScheme = scheme, typography = type) {
        // Default text/icon colour for everything not on a Material surface.
        CompositionLocalProvider(LocalPalette provides palette, LocalContentColor provides palette.text, content = content)
    }
}
