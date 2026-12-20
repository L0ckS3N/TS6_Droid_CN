package dev.tsdroid.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import dev.tsdroid.data.UiStyle
import dev.tsdroid.ui.theme.LocalAppearance
import dev.tsdroid.ui.theme.LocalNeuPalette
import dev.tsdroid.ui.theme.LocalUiStyle

@Composable
fun AppBackground() {
    val style = LocalUiStyle.current
    val colors = MaterialTheme.colorScheme
    when (style) {
        UiStyle.ORIGINAL -> {
            if (LocalAppearance.current.gradient) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                0f to colors.primaryContainer,
                                .46f to colors.surface,
                                1f to lerp(colors.surface, colors.primary, .09f),
                            )
                        )
                )
            } else {
                Box(Modifier.fillMaxSize().background(colors.surface))
            }
        }
        UiStyle.MATERIAL3 -> {
            Box(Modifier.fillMaxSize().background(colors.surface))
        }
        UiStyle.NEUMORPHISM -> {
            val base = LocalNeuPalette.current?.base ?: colors.background
            Box(Modifier.fillMaxSize().background(base))
        }
    }
}
