package dev.tsdroid.ui.theme

import android.graphics.BlurMaskFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/**
 * Color & relief tokens for Modern Soft Neumorphism.
 *
 * A real neumorphic surface MUST share the canvas's base luminance (never pure white or pure black)
 * so both a lighter top-left highlight and a darker bottom-right shadow remain clearly visible.
 * Subtle directional rim colors keep controls accessible under bright light and in dark mode.
 */
@Immutable
data class NeuPalette(
    val base: Color,
    val elevatedBase: Color,
    val recessedBase: Color,
    /** Rich sculpted accent fill for primary CTAs & checked toggles (never glaring flat pastel). */
    val accentFill: Color,
    val onAccentFill: Color,
    val lightShadow: Color,
    val darkShadow: Color,
    val rimLight: Color,
    val rimDark: Color,
    /** Normalized relief multiplier derived from user's `neuDepth` (25..100 -> ~0.45..1.75). */
    val depthScale: Float,
    val isDark: Boolean,
)

enum class NeuSurfaceStyle {
    /** Classic extruded soft block casting top-left highlight and bottom-right dark shadow. */
    Raised,
    /** Extruded soft block with subtle convex light gradient (ideal for circular buttons & PTT). */
    Convex,
    /** Recessed / debossed well with inner shadows (ideal for inputs, tracks, pressed keys). */
    Inset,
    /** Flat matte surface with only a delicate specular rim (for dense nested elements). */
    Flat,
}

val LocalNeuPalette = staticCompositionLocalOf<NeuPalette?> { null }

/**
 * Derives a hue-harmonized Neumorphism palette from the selected accent index (0..3) and theme mode.
 *
 * Keeping the base lightly tinted (~2-4%) toward the accent prevents sterile grey flatness while
 * preserving clean contrast (>= 7:1 for body text, >= 4.5:1 for secondary labels).
 */
fun buildNeuPalette(accentIndex: Int, isDark: Boolean, depthPercent: Int): NeuPalette {
    val safeAccent = accentIndex.coerceIn(0, 3)
    val scale = (depthPercent.coerceIn(25, 100) / 55f).coerceIn(0.45f, 1.75f)
    return if (isDark) {
        val base = when (safeAccent) {
            1 -> Color(0xFF282435) // soft violet-slate
            2 -> Color(0xFF212D2E) // soft pine-slate
            3 -> Color(0xFF2F252D) // soft rose-slate
            else -> Color(0xFF232935) // soft cool-slate
        }
        val richAccent = when (safeAccent) {
            1 -> Color(0xFF633BA4)
            2 -> Color(0xFF0E6C60)
            3 -> Color(0xFF9C2E52)
            else -> Color(0xFF245BB5)
        }
        NeuPalette(
            base = base,
            elevatedBase = lerp(base, Color.White, 0.045f),
            recessedBase = lerp(base, Color.Black, 0.18f),
            accentFill = richAccent,
            onAccentFill = Color(0xFFF4F8FF),
            lightShadow = lerp(base, Color(0xFFDCE8FF), 0.24f).copy(alpha = (0.62f * scale).coerceIn(0.36f, 0.88f)),
            darkShadow = Color(0xFF080B10).copy(alpha = (0.82f * scale).coerceIn(0.54f, 0.94f)),
            rimLight = Color.White.copy(alpha = 0.16f),
            rimDark = Color.Black.copy(alpha = 0.38f),
            depthScale = scale,
            isDark = true,
        )
    } else {
        val base = when (safeAccent) {
            1 -> Color(0xFFECE9F4) // soft lavender-mist
            2 -> Color(0xFFE5EFEF) // soft sage-porcelain
            3 -> Color(0xFFF2EAEF) // soft blush-stone
            else -> Color(0xFFE7ECF4) // soft ice-porcelain
        }
        val richAccent = when (safeAccent) {
            1 -> Color(0xFF6E40B4)
            2 -> Color(0xFF007365)
            3 -> Color(0xFFB33258)
            else -> Color(0xFF1F63D1)
        }
        NeuPalette(
            base = base,
            elevatedBase = lerp(base, Color.White, 0.22f),
            recessedBase = lerp(base, Color(0xFF8494AE), 0.13f),
            accentFill = richAccent,
            onAccentFill = Color.White,
            lightShadow = Color.White.copy(alpha = (0.88f * scale).coerceIn(0.58f, 0.98f)),
            darkShadow = lerp(base, Color(0xFF4F5F7B), 0.44f).copy(alpha = (0.66f * scale).coerceIn(0.38f, 0.86f)),
            rimLight = Color.White.copy(alpha = 0.82f),
            rimDark = lerp(base, Color(0xFF4F5F7B), 0.36f).copy(alpha = 0.34f),
            depthScale = scale,
            isDark = false,
        )
    }
}

/**
 * Draws a zero-per-frame-allocation Modern Soft Neumorphic surface (extruded, convex, or concave inset).
 *
 * Uses `drawWithCache` so native `Paint`, `BlurMaskFilter`, and `Path` objects are rebuilt only when
 * geometry, palette, or state changes. Works hardware-accelerated from Android 10 (`minSdk = 29`) up.
 */
fun Modifier.neuSurface(
    palette: NeuPalette,
    shape: Shape,
    style: NeuSurfaceStyle = NeuSurfaceStyle.Raised,
    elevation: Dp = 6.dp,
    containerColor: Color = when (style) {
        NeuSurfaceStyle.Inset -> palette.recessedBase
        NeuSurfaceStyle.Convex -> palette.elevatedBase
        else -> palette.base
    },
    rimWidth: Dp = 0.9.dp,
    showRim: Boolean = true,
    accentRimColor: Color? = null,
): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val fillPath = buildAndroidPath(shape, outline, size, this, layoutDirection)
    val scaledElevationPx = (elevation.toPx() * palette.depthScale).coerceIn(1.5f, 26f)
    val offsetPx = (scaledElevationPx * 0.65f).coerceAtLeast(1.2f)
    val blurPx = (scaledElevationPx * 1.45f).coerceAtLeast(2.0f)

    val lightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.lightShadow.toArgb()
        maskFilter = BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL)
    }
    val darkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.darkShadow.toArgb()
        maskFilter = BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL)
    }

    // For Inset (concave), build an inverted frame path: outer rect minus inner shape.
    // Shifting this inverted frame inside a clip casts silky inner shadows for any rounded shape.
    val insetFramePath = if (style == NeuSurfaceStyle.Inset) {
        val pad = blurPx * 2.5f + offsetPx + 8f
        Path().apply {
            fillType = Path.FillType.EVEN_ODD
            addRect(-pad, -pad, size.width + pad, size.height + pad, Path.Direction.CW)
            addPath(fillPath)
        }
    } else null

    val convexBrush = if (style == NeuSurfaceStyle.Convex) {
        val topLeft = lerp(containerColor, Color.White, if (palette.isDark) 0.12f else 0.24f)
        val bottomRight = lerp(containerColor, Color.Black, if (palette.isDark) 0.20f else 0.10f)
        Brush.linearGradient(
            colors = listOf(topLeft, containerColor, bottomRight),
            start = Offset.Zero,
            end = Offset(size.width, size.height),
        )
    } else null

    val rimBrush = when {
        accentRimColor != null -> Brush.linearGradient(listOf(accentRimColor, accentRimColor))
        showRim -> {
            val first = if (style == NeuSurfaceStyle.Inset) palette.rimDark else palette.rimLight
            val last = if (style == NeuSurfaceStyle.Inset) palette.rimLight else palette.rimDark
            Brush.linearGradient(
                colors = listOf(first, Color.Transparent, last),
                start = Offset.Zero,
                end = Offset(size.width, size.height),
            )
        }
        else -> null
    }
    val rimStroke = Stroke(width = if (accentRimColor != null) 1.35.dp.toPx() else rimWidth.toPx())

    onDrawWithContent {
        // 1. Outer dual shadows for Raised / Convex
        if (style == NeuSurfaceStyle.Raised || style == NeuSurfaceStyle.Convex) {
            drawIntoCanvas { canvas ->
                val native = canvas.nativeCanvas
                native.save()
                native.translate(-offsetPx, -offsetPx)
                native.drawPath(fillPath, lightPaint)
                native.restore()

                native.save()
                native.translate(offsetPx, offsetPx)
                native.drawPath(fillPath, darkPaint)
                native.restore()
            }
        }

        // 2. Surface fill
        if (convexBrush != null) {
            drawOutline(outline = outline, brush = convexBrush)
        } else {
            drawOutline(outline = outline, color = containerColor)
        }

        // 3. Inner dual shadows for Inset (concave well)
        if (style == NeuSurfaceStyle.Inset && insetFramePath != null) {
            drawIntoCanvas { canvas ->
                val native = canvas.nativeCanvas
                native.save()
                native.clipPath(fillPath)

                native.save()
                native.translate(offsetPx * 0.85f, offsetPx * 0.85f)
                native.drawPath(insetFramePath, darkPaint)
                native.restore()

                native.save()
                native.translate(-offsetPx * 0.85f, -offsetPx * 0.85f)
                native.drawPath(insetFramePath, lightPaint)
                native.restore()

                native.restore()
            }
        }

        // 4. Specular directional rim (or focus/error highlight ring)
        if (rimBrush != null) {
            drawOutline(outline = outline, brush = rimBrush, style = rimStroke)
        }

        // 5. Child content
        drawContent()
    }
}

private fun buildAndroidPath(
    shape: Shape,
    outline: Outline,
    size: Size,
    density: Density,
    layoutDirection: LayoutDirection,
): Path {
    if (shape is CornerBasedShape) {
        val maxR = size.minDimension / 2f
        val tl = shape.topStart.toPx(size, density).coerceIn(0f, maxR)
        val tr = shape.topEnd.toPx(size, density).coerceIn(0f, maxR)
        val br = shape.bottomEnd.toPx(size, density).coerceIn(0f, maxR)
        val bl = shape.bottomStart.toPx(size, density).coerceIn(0f, maxR)
        val radii = if (layoutDirection == LayoutDirection.Rtl) {
            floatArrayOf(tr, tr, tl, tl, bl, bl, br, br)
        } else {
            floatArrayOf(tl, tl, tr, tr, br, br, bl, bl)
        }
        return Path().apply {
            addRoundRect(RectF(0f, 0f, size.width, size.height), radii, Path.Direction.CW)
        }
    }
    return when (outline) {
        is Outline.Rectangle -> Path().apply {
            addRect(outline.rect.left, outline.rect.top, outline.rect.right, outline.rect.bottom, Path.Direction.CW)
        }
        is Outline.Rounded -> {
            val rr = outline.roundRect
            Path().apply {
                addRoundRect(
                    RectF(rr.left, rr.top, rr.right, rr.bottom),
                    floatArrayOf(
                        rr.topLeftCornerRadius.x, rr.topLeftCornerRadius.y,
                        rr.topRightCornerRadius.x, rr.topRightCornerRadius.y,
                        rr.bottomRightCornerRadius.x, rr.bottomRightCornerRadius.y,
                        rr.bottomLeftCornerRadius.x, rr.bottomLeftCornerRadius.y,
                    ),
                    Path.Direction.CW,
                )
            }
        }
        is Outline.Generic -> Path(outline.path.asAndroidPath())
    }
}
