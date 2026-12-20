package dev.tsdroid.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import dev.tsdroid.data.Appearance
import dev.tsdroid.data.UiStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min

class UiStyleThemeTest {

    private fun contrastRatio(a: Color, b: Color): Float {
        val l1 = max(a.luminance(), b.luminance())
        val l2 = min(a.luminance(), b.luminance())
        return (l1 + 0.05f) / (l2 + 0.05f)
    }

    @Test
    fun uiStyleFromSettingDefaultsToOriginal() {
        assertEquals(UiStyle.ORIGINAL, UiStyle.fromSetting(null))
        assertEquals(UiStyle.ORIGINAL, UiStyle.fromSetting(""))
        assertEquals(UiStyle.ORIGINAL, UiStyle.fromSetting("UNKNOWN_LEGACY"))
        assertEquals(UiStyle.ORIGINAL, UiStyle.fromSetting("ORIGINAL"))
        assertEquals(UiStyle.MATERIAL3, UiStyle.fromSetting("MATERIAL3"))
        assertEquals(UiStyle.NEUMORPHISM, UiStyle.fromSetting("NEUMORPHISM"))
        assertEquals(UiStyle.ORIGINAL, Appearance().style)
    }

    @Test
    fun originalStylePreservesLegacyColors() {
        val light = buildStyleColorScheme(UiStyle.ORIGINAL, accentIndex = 0, dark = false)
        assertEquals(Color(0xFFF4F6FB), light.background)
        assertEquals(Color.White, light.surfaceContainer)

        val dark = buildStyleColorScheme(UiStyle.ORIGINAL, accentIndex = 0, dark = true)
        assertEquals(Color(0xFF101620), dark.background)
        assertEquals(Color(0xFF1C2533), dark.surfaceContainer)
    }

    @Test
    fun material3HasMonotonicTonalElevationHierarchy() {
        for (accent in accents.indices) {
            val light = buildStyleColorScheme(UiStyle.MATERIAL3, accent, dark = false)
            assertTrue(light.surfaceContainerLowest.luminance() >= light.surfaceContainerLow.luminance())
            assertTrue(light.surfaceContainerLow.luminance() >= light.surfaceContainer.luminance())
            assertTrue(light.surfaceContainer.luminance() >= light.surfaceContainerHigh.luminance())
            assertTrue(light.surfaceContainerHigh.luminance() >= light.surfaceContainerHighest.luminance())
            assertTrue(contrastRatio(light.onSurface, light.surface) >= 7f)

            val dark = buildStyleColorScheme(UiStyle.MATERIAL3, accent, dark = true)
            assertTrue(dark.surfaceContainerLowest.luminance() <= dark.surfaceContainerLow.luminance())
            assertTrue(dark.surfaceContainerLow.luminance() <= dark.surfaceContainer.luminance())
            assertTrue(dark.surfaceContainer.luminance() <= dark.surfaceContainerHigh.luminance())
            assertTrue(dark.surfaceContainerHigh.luminance() <= dark.surfaceContainerHighest.luminance())
            assertTrue(contrastRatio(dark.onSurface, dark.surface) >= 7f)
        }
    }

    @Test
    fun neumorphismMaintainsBaseUnityHeadroomAndReadableContrast() {
        for (accent in accents.indices) {
            for (dark in listOf(false, true)) {
                val neu = buildNeuPalette(accent, dark, depthPercent = 55)
                val scheme = buildStyleColorScheme(UiStyle.NEUMORPHISM, accent, dark, neuDepth = 55)

                // Soft UI invariant: card container color matches canvas background.
                assertEquals(neu.base, scheme.background)
                assertEquals(neu.base, scheme.surface)
                assertEquals(neu.base, scheme.surfaceContainer)

                // Base must leave luminance headroom for both light and dark shadows.
                assertNotEquals(Color.White, neu.base)
                assertNotEquals(Color.Black, neu.base)
                assertTrue(neu.lightShadow.luminance() > neu.base.luminance())
                assertTrue(neu.darkShadow.luminance() < neu.base.luminance())

                // High readability for primary & secondary ink across light and dark modes.
                assertTrue(
                    "onSurface contrast too low for accent=$accent dark=$dark",
                    contrastRatio(scheme.onSurface, neu.base) >= 7f,
                )
                assertTrue(
                    "onSurfaceVariant contrast too low for accent=$accent dark=$dark",
                    contrastRatio(scheme.onSurfaceVariant, neu.base) >= 4.2f,
                )
                assertTrue(
                    "accentFill CTA contrast too low for accent=$accent dark=$dark",
                    contrastRatio(neu.onAccentFill, neu.accentFill) >= 4.5f,
                )
            }
        }
    }

    @Test
    fun neumorphismDepthScalesReliefMonotonically() {
        val soft = buildNeuPalette(accentIndex = 0, isDark = false, depthPercent = 25)
        val medium = buildNeuPalette(accentIndex = 0, isDark = false, depthPercent = 55)
        val deep = buildNeuPalette(accentIndex = 0, isDark = false, depthPercent = 100)

        assertTrue(soft.depthScale < medium.depthScale)
        assertTrue(medium.depthScale < deep.depthScale)
        assertTrue(soft.darkShadow.alpha < deep.darkShadow.alpha)
    }
}
