package dev.tsdroid.ui.theme

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.tsdroid.data.Appearance
import dev.tsdroid.data.SettingsStore
import dev.tsdroid.data.UiStyle
import kotlin.math.abs
import kotlin.math.roundToInt

private val AppTypography = Typography(
    displayLarge = TextStyle(fontSize = 57.sp, fontWeight = FontWeight.Normal, lineHeight = 64.sp, letterSpacing = (-0.25).sp),
    displayMedium = TextStyle(fontSize = 45.sp, fontWeight = FontWeight.Normal, lineHeight = 52.sp),
    displaySmall = TextStyle(fontSize = 36.sp, fontWeight = FontWeight.Normal, lineHeight = 44.sp),
    headlineLarge = TextStyle(fontSize = 32.sp, fontWeight = FontWeight.Normal, lineHeight = 40.sp),
    headlineMedium = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.Normal, lineHeight = 36.sp),
    headlineSmall = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Normal, lineHeight = 32.sp),
    titleLarge = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Medium, lineHeight = 28.sp),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium, lineHeight = 24.sp, letterSpacing = 0.15.sp),
    titleSmall = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium, lineHeight = 20.sp, letterSpacing = 0.1.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Normal, lineHeight = 24.sp, letterSpacing = 0.5.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Normal, lineHeight = 20.sp, letterSpacing = 0.25.sp),
    bodySmall = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Normal, lineHeight = 16.sp, letterSpacing = 0.4.sp),
    labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium, lineHeight = 20.sp, letterSpacing = 0.1.sp),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, lineHeight = 16.sp, letterSpacing = 0.5.sp),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, lineHeight = 16.sp, letterSpacing = 0.5.sp),
)

private val M3Shapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

private fun Color.hsl(): Triple<Float, Float, Float> {
    val r = red
    val g = green
    val b = blue
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val l = (max + min) / 2f
    val h: Float
    val s: Float
    if (max == min) {
        h = 0f; s = 0f
    } else {
        val d = max - min
        s = if (l > 0.5f) d / (2f - max - min) else d / (max + min)
        h = when (max) {
            r -> (g - b) / d + (if (g < b) 6f else 0f)
            g -> (b - r) / d + 2f
            else -> (r - g) / d + 4f
        } / 6f
    }
    return Triple(h * 360f, s, l)
}

private fun hslToColor(h: Float, s: Float, l: Float): Color {
    val hue = ((h % 360f) + 360f) % 360f
    val sat = s.coerceIn(0f, 1f)
    val light = l.coerceIn(0f, 1f)
    val c = (1f - abs(2f * light - 1f)) * sat
    val x = c * (1f - abs((hue / 60f) % 2f - 1f))
    val m = light - c / 2f
    val (r, g, b) = when {
        hue < 60 -> Triple(c, x, 0f)
        hue < 120 -> Triple(x, c, 0f)
        hue < 180 -> Triple(0f, c, x)
        hue < 240 -> Triple(0f, x, c)
        hue < 300 -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    return Color(
        ((r + m) * 255).roundToInt().coerceIn(0, 255),
        ((g + m) * 255).roundToInt().coerceIn(0, 255),
        ((b + m) * 255).roundToInt().coerceIn(0, 255),
    )
}

/**
 * Generates a Material 3 tonal color scheme from a seed color, with subtle seed-tinted neutral
 * surface container roles matching Google's Material 3 baseline tonal elevation system.
 */
fun generateColorScheme(seed: Color, isDark: Boolean): ColorScheme {
    val (h, s) = seed.hsl()
    val priSat = (s * 0.85f).coerceIn(0.32f, 0.88f)
    val secH = (h + 18f) % 360f
    val secSat = (s * 0.28f).coerceIn(0.14f, 0.34f)
    val terH = (h + 56f) % 360f
    val terSat = (s * 0.42f).coerceIn(0.22f, 0.50f)
    val neutralSat = 0.08f
    val neutralVarSat = 0.14f

    return if (isDark) {
        val surface = hslToColor(h, neutralSat, 0.082f)
        val onSurface = hslToColor(h, 0.10f, 0.90f)
        darkColorScheme(
            primary = hslToColor(h, priSat, 0.78f),
            onPrimary = hslToColor(h, priSat, 0.16f),
            primaryContainer = hslToColor(h, priSat * 0.82f, 0.27f),
            onPrimaryContainer = hslToColor(h, priSat * 0.75f, 0.90f),
            secondary = hslToColor(secH, secSat, 0.78f),
            onSecondary = hslToColor(secH, secSat, 0.18f),
            secondaryContainer = hslToColor(secH, secSat, 0.27f),
            onSecondaryContainer = hslToColor(secH, secSat, 0.90f),
            tertiary = hslToColor(terH, terSat, 0.78f),
            onTertiary = hslToColor(terH, terSat, 0.18f),
            tertiaryContainer = hslToColor(terH, terSat, 0.28f),
            onTertiaryContainer = hslToColor(terH, terSat, 0.90f),
            error = Color(0xFFFFB4AB),
            onError = Color(0xFF690005),
            errorContainer = Color(0xFF93000A),
            onErrorContainer = Color(0xFFFFDAD6),
            background = surface,
            onBackground = onSurface,
            surface = surface,
            onSurface = onSurface,
            surfaceVariant = hslToColor(h, neutralVarSat, 0.27f),
            onSurfaceVariant = hslToColor(h, neutralVarSat, 0.78f),
            outline = hslToColor(h, neutralVarSat, 0.56f),
            outlineVariant = hslToColor(h, neutralVarSat, 0.28f),
            inverseSurface = hslToColor(h, 0.08f, 0.90f),
            inverseOnSurface = hslToColor(h, 0.08f, 0.18f),
            inversePrimary = hslToColor(h, priSat, 0.42f),
            surfaceDim = hslToColor(h, neutralSat, 0.068f),
            surfaceBright = hslToColor(h, neutralSat, 0.22f),
            surfaceContainerLowest = hslToColor(h, neutralSat, 0.055f),
            surfaceContainerLow = hslToColor(h, neutralSat, 0.108f),
            surfaceContainer = hslToColor(h, neutralSat, 0.130f),
            surfaceContainerHigh = hslToColor(h, neutralSat, 0.168f),
            surfaceContainerHighest = hslToColor(h, neutralSat, 0.212f),
        )
    } else {
        val surface = hslToColor(h, 0.18f, 0.982f)
        val onSurface = hslToColor(h, 0.14f, 0.12f)
        lightColorScheme(
            primary = hslToColor(h, priSat, 0.40f),
            onPrimary = Color.White,
            primaryContainer = hslToColor(h, priSat * 0.85f, 0.89f),
            onPrimaryContainer = hslToColor(h, priSat * 0.90f, 0.14f),
            secondary = hslToColor(secH, secSat, 0.39f),
            onSecondary = Color.White,
            secondaryContainer = hslToColor(secH, secSat, 0.89f),
            onSecondaryContainer = hslToColor(secH, secSat, 0.14f),
            tertiary = hslToColor(terH, terSat, 0.40f),
            onTertiary = Color.White,
            tertiaryContainer = hslToColor(terH, terSat, 0.90f),
            onTertiaryContainer = hslToColor(terH, terSat, 0.15f),
            error = Color(0xFFBA1A1A),
            onError = Color.White,
            errorContainer = Color(0xFFFFDAD6),
            onErrorContainer = Color(0xFF410002),
            background = surface,
            onBackground = onSurface,
            surface = surface,
            onSurface = onSurface,
            surfaceVariant = hslToColor(h, neutralVarSat, 0.89f),
            onSurfaceVariant = hslToColor(h, neutralVarSat, 0.31f),
            outline = hslToColor(h, neutralVarSat, 0.47f),
            outlineVariant = hslToColor(h, neutralVarSat, 0.78f),
            inverseSurface = hslToColor(h, 0.10f, 0.19f),
            inverseOnSurface = hslToColor(h, 0.10f, 0.94f),
            inversePrimary = hslToColor(h, priSat, 0.78f),
            surfaceDim = hslToColor(h, neutralSat, 0.865f),
            surfaceBright = surface,
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = hslToColor(h, 0.18f, 0.962f),
            surfaceContainer = hslToColor(h, 0.20f, 0.942f),
            surfaceContainerHigh = hslToColor(h, 0.22f, 0.918f),
            surfaceContainerHighest = hslToColor(h, 0.22f, 0.892f),
        )
    }
}

/** Builds the exact color scheme for each of the 3 UI styles (pure & unit-testable). */
fun buildStyleColorScheme(
    style: UiStyle,
    accentIndex: Int,
    dark: Boolean,
    neuDepth: Int = 55,
    dynamicScheme: ColorScheme? = null,
): ColorScheme {
    val safeAccent = accentIndex.coerceIn(0, accents.lastIndex)
    val seed = accents[safeAccent]
    return when (style) {
        UiStyle.ORIGINAL -> {
            val base = generateColorScheme(seed, dark)
            val primary = if (dark) lightAccents[safeAccent] else accents[safeAccent]
            val bg = if (dark) Color(0xFF101620) else Color(0xFFF4F6FB)
            val card = if (dark) Color(0xFF1C2533) else Color.White
            val ink = if (dark) Color(0xFFF0F5FF) else Color(0xFF16203A)
            base.copy(
                primary = primary,
                onPrimary = if (primary.luminance() > 0.18f) Color(0xFF061326) else Color.White,
                primaryContainer = lerp(card, primary, if (dark) .19f else .13f),
                onPrimaryContainer = ink,
                background = bg,
                surface = bg,
                surfaceContainer = card,
                onBackground = ink,
                onSurface = ink,
                surfaceContainerLow = card,
                surfaceContainerLowest = bg,
                surfaceContainerHigh = if (dark) Color(0xFF263346) else Color(0xFFEBF0F9),
                surfaceContainerHighest = if (dark) Color(0xFF304059) else Color(0xFFE2EAF6),
                onSurfaceVariant = if (dark) Color(0xFFA9BBD3) else Color(0xFF59667C),
                outlineVariant = if (dark) Color(0xFF334257) else Color(0xFFDFE5EF),
            )
        }
        UiStyle.MATERIAL3 -> dynamicScheme ?: generateColorScheme(seed, dark)
        UiStyle.NEUMORPHISM -> {
            val neu = buildNeuPalette(safeAccent, dark, neuDepth)
            val base = generateColorScheme(seed, dark)
            val primary = if (dark) lightAccents[safeAccent] else accents[safeAccent]
            val ink = if (dark) Color(0xFFEDF2FC) else Color(0xFF1D273B)
            val mutedInk = if (dark) Color(0xFF9BA9BF) else Color(0xFF57657C)
            val outline = if (dark) Color(0xFF4B576B) else Color(0xFF9EABC0)
            val outlineVar = if (dark) Color(0xFF343D4D) else Color(0xFFCFD8E6)
            base.copy(
                primary = primary,
                onPrimary = if (primary.luminance() > 0.22f) Color(0xFF081427) else Color.White,
                primaryContainer = lerp(neu.base, primary, if (dark) 0.22f else 0.15f),
                onPrimaryContainer = ink,
                secondaryContainer = lerp(neu.base, primary, if (dark) 0.18f else 0.13f),
                onSecondaryContainer = ink,
                background = neu.base,
                surface = neu.base,
                onBackground = ink,
                onSurface = ink,
                surfaceVariant = neu.recessedBase,
                onSurfaceVariant = mutedInk,
                surfaceContainerLowest = neu.recessedBase,
                surfaceContainerLow = neu.base,
                surfaceContainer = neu.base,
                surfaceContainerHigh = neu.elevatedBase,
                surfaceContainerHighest = if (dark) lerp(neu.base, Color.White, 0.08f) else lerp(neu.base, Color(0xFF7B8CA6), 0.14f),
                outline = outline,
                outlineVariant = outlineVar,
            )
        }
    }
}

val LocalAppearance = staticCompositionLocalOf { Appearance() }
val LocalNightMode = staticCompositionLocalOf { false }
val LocalUiStyle = staticCompositionLocalOf { UiStyle.ORIGINAL }

val accents = listOf(Color(0xFF1765DE), Color(0xFF7845BD), Color(0xFF007466), Color(0xFFB9365C))
private val lightAccents = listOf(Color(0xFF87BCFF), Color(0xFFD3ACFF), Color(0xFF81E2D2), Color(0xFFFFB0C8))

fun supportsDynamicColor(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

@Composable
private fun animateScheme(target: ColorScheme, reducedMotion: Boolean): ColorScheme {
    if (reducedMotion) return target
    val spec = tween<Color>(220)
    val primary by animateColorAsState(target.primary, spec, label = "primary")
    val onPrimary by animateColorAsState(target.onPrimary, spec, label = "onPrimary")
    val primaryContainer by animateColorAsState(target.primaryContainer, spec, label = "primaryContainer")
    val onPrimaryContainer by animateColorAsState(target.onPrimaryContainer, spec, label = "onPrimaryContainer")
    val secondaryContainer by animateColorAsState(target.secondaryContainer, spec, label = "secondaryContainer")
    val onSecondaryContainer by animateColorAsState(target.onSecondaryContainer, spec, label = "onSecondaryContainer")
    val background by animateColorAsState(target.background, spec, label = "background")
    val onBackground by animateColorAsState(target.onBackground, spec, label = "onBackground")
    val surface by animateColorAsState(target.surface, spec, label = "surface")
    val onSurface by animateColorAsState(target.onSurface, spec, label = "onSurface")
    val surfaceContainerLow by animateColorAsState(target.surfaceContainerLow, spec, label = "surfaceContainerLow")
    val surfaceContainer by animateColorAsState(target.surfaceContainer, spec, label = "surfaceContainer")
    val surfaceContainerHigh by animateColorAsState(target.surfaceContainerHigh, spec, label = "surfaceContainerHigh")
    val surfaceContainerHighest by animateColorAsState(target.surfaceContainerHighest, spec, label = "surfaceContainerHighest")
    val onSurfaceVariant by animateColorAsState(target.onSurfaceVariant, spec, label = "onSurfaceVariant")
    val outlineVariant by animateColorAsState(target.outlineVariant, spec, label = "outlineVariant")
    return target.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onSecondaryContainer,
        background = background,
        onBackground = onBackground,
        surface = surface,
        onSurface = onSurface,
        surfaceContainerLow = surfaceContainerLow,
        surfaceContainer = surfaceContainer,
        surfaceContainerHigh = surfaceContainerHigh,
        surfaceContainerHighest = surfaceContainerHighest,
        onSurfaceVariant = onSurfaceVariant,
        outlineVariant = outlineVariant,
    )
}

@Composable
fun TsDroidTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    overrideAppearance: Appearance? = null,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val stored by remember(context) { SettingsStore(context).appearance }
        .collectAsStateWithLifecycle(initialValue = Appearance())
    val prefs = overrideAppearance ?: stored
    val dark = when (prefs.mode) { 1 -> false; 2 -> true; else -> darkTheme }
    val dynamicScheme = if (
        prefs.style == UiStyle.MATERIAL3 &&
        prefs.dynamicColor &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    ) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else null

    val targetScheme = remember(prefs.style, dark, prefs.accent, prefs.neuDepth, dynamicScheme) {
        buildStyleColorScheme(
            style = prefs.style,
            accentIndex = prefs.accent,
            dark = dark,
            neuDepth = prefs.neuDepth,
            dynamicScheme = dynamicScheme,
        )
    }
    val scheme = animateScheme(targetScheme, prefs.reducedMotion)
    val neuPalette = remember(prefs.style, prefs.accent, dark, prefs.neuDepth) {
        if (prefs.style == UiStyle.NEUMORPHISM) {
            buildNeuPalette(prefs.accent, dark, prefs.neuDepth)
        } else null
    }
    val shapes = remember(prefs.style, prefs.radius) {
        when (prefs.style) {
            UiStyle.MATERIAL3 -> M3Shapes
            else -> Shapes(
                extraSmall = RoundedCornerShape(6.dp),
                small = RoundedCornerShape(10.dp),
                medium = RoundedCornerShape((prefs.radius * 0.7f).roundToInt().coerceIn(10, 20).dp),
                large = RoundedCornerShape(prefs.radius.dp),
                extraLarge = RoundedCornerShape(28.dp),
            )
        }
    }

    CompositionLocalProvider(
        LocalAppearance provides prefs,
        LocalNightMode provides dark,
        LocalUiStyle provides prefs.style,
        LocalNeuPalette provides neuPalette,
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = AppTypography,
            shapes = shapes,
            content = content,
        )
    }
}
