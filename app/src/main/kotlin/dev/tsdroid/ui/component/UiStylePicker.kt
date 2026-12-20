package dev.tsdroid.ui.component

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tsdroid.data.Appearance
import dev.tsdroid.data.UiStyle
import dev.tsdroid.han.R
import dev.tsdroid.ui.icon.AppIcons
import dev.tsdroid.ui.theme.LocalNightMode
import dev.tsdroid.ui.theme.NeuSurfaceStyle
import dev.tsdroid.ui.theme.buildNeuPalette
import dev.tsdroid.ui.theme.buildStyleColorScheme
import dev.tsdroid.ui.theme.neuSurface

fun uiStyleLabelRes(style: UiStyle): Int = when (style) {
    UiStyle.ORIGINAL -> R.string.ui_style_original
    UiStyle.MATERIAL3 -> R.string.ui_style_material3
    UiStyle.NEUMORPHISM -> R.string.ui_style_neumorphism
}

private fun uiStyleDescRes(style: UiStyle): Int = when (style) {
    UiStyle.ORIGINAL -> R.string.ui_style_original_desc
    UiStyle.MATERIAL3 -> R.string.ui_style_material3_desc
    UiStyle.NEUMORPHISM -> R.string.ui_style_neumorphism_desc
}

/**
 * Live 3-style visual selector shown at the top of Appearance settings.
 *
 * Each card draws a miniature live preview of its design language using the user's active dark mode,
 * accent, dynamic color, and neumorphic relief settings so switching styles is immediately tangible.
 */
@Composable
fun UiStylePicker(
    prefs: Appearance,
    onSelect: (UiStyle) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val dark = LocalNightMode.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(14.dp)
            .selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.ui_style_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            UiStyle.entries.forEach { style ->
                val selected = prefs.style == style
                val tileShape = RoundedCornerShape(16.dp)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(tileShape)
                        .selectable(
                            selected = selected,
                            role = Role.RadioButton,
                            onClick = { onSelect(style) },
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(114.dp)
                            .clip(tileShape)
                            .border(
                                width = if (selected) 2.dp else 1.dp,
                                color = if (selected) colors.primary else colors.outlineVariant.copy(alpha = 0.75f),
                                shape = tileShape,
                            ),
                    ) {
                        when (style) {
                            UiStyle.ORIGINAL -> OriginalMiniPreview(prefs, dark)
                            UiStyle.MATERIAL3 -> Material3MiniPreview(prefs, dark)
                            UiStyle.NEUMORPHISM -> NeumorphismMiniPreview(prefs, dark)
                        }

                        if (selected) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp)
                                    .size(20.dp)
                                    .background(colors.primary, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = AppIcons.Confirm,
                                    contentDescription = null,
                                    tint = colors.onPrimary,
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(uiStyleLabelRes(style)),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) colors.primary else colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Text(
            text = stringResource(uiStyleDescRes(prefs.style)),
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun OriginalMiniPreview(prefs: Appearance, dark: Boolean) {
    val scheme = remember(prefs.accent, dark) {
        buildStyleColorScheme(UiStyle.ORIGINAL, prefs.accent, dark)
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                if (prefs.gradient) {
                    Brush.linearGradient(
                        0f to scheme.primaryContainer,
                        0.48f to scheme.surface,
                        1f to lerp(scheme.surface, scheme.primary, 0.10f),
                    )
                } else {
                    Brush.linearGradient(listOf(scheme.surface, scheme.surface))
                }
            )
            .padding(8.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // Mini header + circle + button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Box(Modifier.width(30.dp).height(6.dp).background(scheme.onSurface.copy(alpha = 0.72f), CircleShape))
                Box(
                    Modifier
                        .size(13.dp)
                        .shadow(1.dp, CircleShape)
                        .background(scheme.surfaceContainer, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(5.dp).background(scheme.primary, CircleShape))
                }
            }
            // Mini rounded white/navy cards
            repeat(2) { idx ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(21.dp)
                        .shadow(1.dp, RoundedCornerShape(9.dp))
                        .background(scheme.surfaceContainer, RoundedCornerShape(9.dp))
                        .padding(horizontal = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Box(
                        Modifier
                            .size(10.dp)
                            .background(if (idx == 0) scheme.primary else scheme.tertiary, CircleShape)
                    )
                    Box(
                        Modifier
                            .weight(1f)
                            .height(4.dp)
                            .background(scheme.onSurface.copy(alpha = 0.25f), CircleShape)
                    )
                    Box(
                        Modifier
                            .width(14.dp)
                            .height(8.dp)
                            .background(scheme.primaryContainer, CircleShape)
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            // Floating liquid glass pill dock
            Row(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(56.dp)
                    .height(17.dp)
                    .shadow(3.dp, CircleShape)
                    .background(scheme.surfaceContainer, CircleShape)
                    .border(
                        0.75.dp,
                        Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = if (dark) 0.35f else 0.95f),
                                scheme.outlineVariant.copy(alpha = 0.4f),
                            )
                        ),
                        CircleShape,
                    )
                    .padding(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .background(scheme.primaryContainer, CircleShape)
                        .border(0.6.dp, Color.White.copy(alpha = if (dark) 0.4f else 0.85f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(5.dp).background(scheme.primary, CircleShape))
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(4.5.dp).background(scheme.onSurfaceVariant.copy(alpha = 0.5f), CircleShape))
                }
            }
        }
    }
}

@Composable
private fun Material3MiniPreview(prefs: Appearance, dark: Boolean) {
    val context = LocalContext.current
    val dynamicScheme = if (prefs.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else null
    val scheme = remember(prefs.accent, dark, dynamicScheme) {
        buildStyleColorScheme(UiStyle.MATERIAL3, prefs.accent, dark, dynamicScheme = dynamicScheme)
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.surface),
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 7.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(Modifier.width(34.dp).height(6.dp).background(scheme.onSurface.copy(alpha = 0.78f), CircleShape))
                repeat(2) { idx ->
                    val cardBg = if (prefs.m3OutlinedCards) scheme.surface else scheme.surfaceContainerLow
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(21.dp)
                            .background(cardBg, RoundedCornerShape(7.dp))
                            .then(
                                if (prefs.m3OutlinedCards) Modifier.border(0.8.dp, scheme.outlineVariant, RoundedCornerShape(7.dp))
                                else Modifier
                            )
                            .padding(horizontal = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(
                            Modifier
                                .size(9.dp)
                                .background(if (idx == 0) scheme.primary else scheme.secondary, CircleShape)
                        )
                        Box(
                            Modifier
                                .weight(1f)
                                .height(4.dp)
                                .background(scheme.onSurface.copy(alpha = 0.25f), CircleShape)
                        )
                        Box(
                            Modifier
                                .width(13.dp)
                                .height(8.dp)
                                .background(scheme.secondaryContainer, CircleShape)
                        )
                    }
                }
            }
            // M3 bottom-right FAB
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(16.dp)
                    .background(scheme.primaryContainer, RoundedCornerShape(5.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(6.dp).background(scheme.onPrimaryContainer, CircleShape))
            }
        }
        // Docked M3 NavigationBar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp)
                .background(scheme.surfaceContainer)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            Box(
                Modifier
                    .width(22.dp)
                    .height(11.dp)
                    .background(scheme.secondaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(5.dp).background(scheme.onSecondaryContainer, CircleShape))
            }
            Box(
                Modifier.width(22.dp).height(11.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(5.dp).background(scheme.onSurfaceVariant.copy(alpha = 0.6f), CircleShape))
            }
        }
    }
}

@Composable
private fun NeumorphismMiniPreview(prefs: Appearance, dark: Boolean) {
    val scheme = remember(prefs.accent, dark, prefs.neuDepth) {
        buildStyleColorScheme(UiStyle.NEUMORPHISM, prefs.accent, dark, neuDepth = prefs.neuDepth)
    }
    val neu = remember(prefs.accent, dark, prefs.neuDepth) {
        buildNeuPalette(prefs.accent, dark, prefs.neuDepth)
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(neu.base)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(Modifier.width(30.dp).height(5.5.dp).background(scheme.onSurface.copy(alpha = 0.72f), CircleShape))
            Box(
                Modifier
                    .size(13.dp)
                    .neuSurface(neu, CircleShape, NeuSurfaceStyle.Convex, elevation = 2.5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(4.5.dp).background(scheme.primary, CircleShape))
            }
        }
        // Raised soft card
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp)
                .neuSurface(neu, RoundedCornerShape(8.dp), NeuSurfaceStyle.Raised, elevation = 3.dp)
                .padding(horizontal = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(Modifier.size(9.dp).background(scheme.primary, CircleShape))
            Box(Modifier.weight(1f).height(4.dp).background(scheme.onSurface.copy(alpha = 0.28f), CircleShape))
        }
        // Inset concave well
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
                .neuSurface(neu, CircleShape, NeuSurfaceStyle.Inset, elevation = 2.5.dp)
                .padding(horizontal = 5.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(Modifier.width(26.dp).height(4.dp).background(scheme.primary.copy(alpha = 0.8f), CircleShape))
        }
        Spacer(Modifier.weight(1f))
        // Floating soft tactile dock
        Row(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .width(58.dp)
                .height(17.dp)
                .neuSurface(neu, CircleShape, NeuSurfaceStyle.Raised, elevation = 3.dp)
                .padding(2.5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .neuSurface(neu, CircleShape, NeuSurfaceStyle.Inset, elevation = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(4.5.dp).background(scheme.primary, CircleShape))
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Box(Modifier.size(4.5.dp).background(scheme.onSurfaceVariant.copy(alpha = 0.55f), CircleShape))
            }
        }
    }
}
