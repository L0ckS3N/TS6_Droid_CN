package dev.tsdroid.ui.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.tsdroid.data.UiStyle
import dev.tsdroid.ui.icon.AppIcons
import dev.tsdroid.ui.theme.LocalAppearance
import dev.tsdroid.ui.theme.LocalNeuPalette
import dev.tsdroid.ui.theme.LocalUiStyle
import dev.tsdroid.ui.theme.NeuSurfaceStyle
import dev.tsdroid.ui.theme.neuSurface

/**
 * Style-adaptive switch.
 *
 * Renders Material 3 [Switch] in Original/Material3 modes, and a tactile concave-track + convex-thumb
 * toggle with a subtle active accent indicator dot in Neumorphism mode.
 */
@Composable
fun AppSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val neu = LocalNeuPalette.current
    if (LocalUiStyle.current != UiStyle.NEUMORPHISM || neu == null) {
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = modifier,
            enabled = enabled,
        )
        return
    }

    val colors = MaterialTheme.colorScheme
    val reduced = LocalAppearance.current.reducedMotion
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 24.dp else 0.dp,
        animationSpec = if (reduced) tween(0) else spring(dampingRatio = 0.72f, stiffness = 540f),
        label = "neuSwitchThumb",
    )
    val trackColor by animateColorAsState(
        targetValue = if (checked) {
            lerp(neu.recessedBase, neu.accentFill, if (neu.isDark) 0.55f else 0.28f)
        } else {
            neu.recessedBase
        },
        animationSpec = if (reduced) tween(0) else tween(180),
        label = "neuSwitchTrack",
    )

    Box(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.45f)
            .size(width = 54.dp, height = 30.dp)
            .neuSurface(
                palette = neu,
                shape = CircleShape,
                style = NeuSurfaceStyle.Inset,
                elevation = 3.5.dp,
                containerColor = trackColor,
            )
            .clip(CircleShape)
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onValueChange = onCheckedChange,
            )
            .padding(3.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(24.dp)
                .neuSurface(
                    palette = neu,
                    shape = CircleShape,
                    style = NeuSurfaceStyle.Convex,
                    elevation = 3.dp,
                    containerColor = neu.elevatedBase,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .background(
                        if (checked) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.35f),
                        CircleShape,
                    ),
            )
        }
    }
}

/**
 * Style-adaptive checkbox.
 *
 * In Neumorphism mode: unchecked is a concave socket (`Inset`), checked becomes a sculpted convex
 * accent tile with a crisp checkmark.
 */
@Composable
fun AppCheckbox(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val neu = LocalNeuPalette.current
    if (LocalUiStyle.current != UiStyle.NEUMORPHISM || neu == null) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = modifier,
            enabled = enabled,
        )
        return
    }

    val boxShape = RoundedCornerShape(8.dp)
    val clickMod = if (onCheckedChange != null) {
        Modifier.toggleable(
            value = checked,
            enabled = enabled,
            role = Role.Checkbox,
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onValueChange = onCheckedChange,
        )
    } else Modifier

    Box(
        modifier = modifier
            .size(44.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .then(clickMod),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .neuSurface(
                    palette = neu,
                    shape = boxShape,
                    style = if (checked) NeuSurfaceStyle.Convex else NeuSurfaceStyle.Inset,
                    elevation = 3.5.dp,
                    containerColor = if (checked) neu.accentFill else neu.recessedBase,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Icon(
                    imageVector = AppIcons.Confirm,
                    contentDescription = null,
                    tint = neu.onAccentFill,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

/**
 * Style-adaptive radio button.
 *
 * In Neumorphism mode: concave circular socket housing an extruded sculpted accent orb when selected.
 */
@Composable
fun AppRadioButton(
    selected: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val neu = LocalNeuPalette.current
    if (LocalUiStyle.current != UiStyle.NEUMORPHISM || neu == null) {
        RadioButton(
            selected = selected,
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
        )
        return
    }

    val clickMod = if (onClick != null) {
        Modifier.selectable(
            selected = selected,
            enabled = enabled,
            role = Role.RadioButton,
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onClick,
        )
    } else Modifier

    Box(
        modifier = modifier
            .size(44.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .then(clickMod),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .neuSurface(
                    palette = neu,
                    shape = CircleShape,
                    style = NeuSurfaceStyle.Inset,
                    elevation = 3.5.dp,
                    containerColor = neu.recessedBase,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .neuSurface(
                            palette = neu,
                            shape = CircleShape,
                            style = NeuSurfaceStyle.Convex,
                            elevation = 2.5.dp,
                            containerColor = neu.accentFill,
                            showRim = false,
                        ),
                )
            }
        }
    }
}

/**
 * Style-adaptive slider.
 *
 * Uses Material 3 [Slider] as the gesture/accessibility backbone in all modes, customizing the track
 * into a recessed neumorphic groove with an extruded tactile thumb in Neumorphism mode.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    val neu = LocalNeuPalette.current
    if (LocalUiStyle.current != UiStyle.NEUMORPHISM || neu == null) {
        Slider(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier,
            enabled = enabled,
            valueRange = valueRange,
            steps = steps,
            onValueChangeFinished = onValueChangeFinished,
        )
        return
    }

    val colors = MaterialTheme.colorScheme
    Slider(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        valueRange = valueRange,
        steps = steps,
        onValueChangeFinished = onValueChangeFinished,
        thumb = {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .neuSurface(
                        palette = neu,
                        shape = CircleShape,
                        style = NeuSurfaceStyle.Convex,
                        elevation = 4.dp,
                        containerColor = neu.elevatedBase,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(8.dp)
                        .background(colors.primary, CircleShape),
                )
            }
        },
        track = { state ->
            val span = (state.valueRange.endInclusive - state.valueRange.start).coerceAtLeast(1e-5f)
            val fraction = ((state.value - state.valueRange.start) / span).coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(12.dp)
                    .neuSurface(
                        palette = neu,
                        shape = CircleShape,
                        style = NeuSurfaceStyle.Inset,
                        elevation = 3.dp,
                        containerColor = neu.recessedBase,
                    )
                    .clip(CircleShape),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (fraction > 0.005f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .fillMaxHeight()
                            .padding(2.dp)
                            .background(neu.accentFill, CircleShape),
                    )
                }
            }
        },
    )
}

/**
 * Style-adaptive filter chip.
 *
 * In Neumorphism mode: unselected is extruded (raised), selected depresses into a concave inset well
 * with primary ink.
 */
@Composable
fun AppFilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val neu = LocalNeuPalette.current
    if (LocalUiStyle.current != UiStyle.NEUMORPHISM || neu == null) {
        FilterChip(
            selected = selected,
            onClick = onClick,
            label = label,
            modifier = modifier,
            enabled = enabled,
        )
        return
    }

    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(14.dp)
    val tint = if (selected) colors.primary else colors.onSurfaceVariant
    val bg = if (selected) {
        lerp(neu.recessedBase, neu.accentFill, if (neu.isDark) 0.24f else 0.12f)
    } else {
        neu.base
    }
    Box(
        modifier = modifier
            .padding(vertical = 3.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .defaultMinSize(minHeight = 36.dp)
            .neuSurface(
                palette = neu,
                shape = shape,
                style = if (selected) NeuSurfaceStyle.Inset else NeuSurfaceStyle.Raised,
                elevation = if (selected) 3.5.dp else 4.dp,
                containerColor = bg,
            )
            .clip(shape)
            .semantics {
                this.role = Role.RadioButton
                this.selected = selected
            }
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides tint) {
            ProvideTextStyle(MaterialTheme.typography.labelLarge) {
                label()
            }
        }
    }
}

/**
 * Style-adaptive primary CTA button.
 *
 * In Neumorphism mode: sculpted deep-accent Convex button (`neu.accentFill`) with bright crisp text
 * that physically depresses into an Inset well when pressed.
 */
@Composable
fun AppPrimaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 11.dp),
    content: @Composable RowScope.() -> Unit,
) {
    val neu = LocalNeuPalette.current
    if (LocalUiStyle.current != UiStyle.NEUMORPHISM || neu == null) {
        Button(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            contentPadding = contentPadding,
            content = content,
        )
        return
    }

    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val shape = CircleShape
    val bg = when {
        !enabled -> neu.recessedBase
        pressed -> lerp(neu.accentFill, Color.Black, 0.14f)
        else -> neu.accentFill
    }
    val ink = if (enabled) neu.onAccentFill else colors.onSurfaceVariant.copy(alpha = 0.6f)

    Row(
        modifier = modifier
            .defaultMinSize(minHeight = 44.dp)
            .neuSurface(
                palette = neu,
                shape = shape,
                style = if (pressed || !enabled) NeuSurfaceStyle.Inset else NeuSurfaceStyle.Convex,
                elevation = if (pressed) 3.5.dp else 5.5.dp,
                containerColor = bg,
            )
            .clip(shape)
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(contentPadding),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalContentColor provides ink) {
            ProvideTextStyle(MaterialTheme.typography.labelLarge) {
                content()
            }
        }
    }
}

/**
 * Style-adaptive tonal / secondary button.
 */
@Composable
fun AppTonalButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    outlined: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
    content: @Composable RowScope.() -> Unit,
) {
    val neu = LocalNeuPalette.current
    if (LocalUiStyle.current != UiStyle.NEUMORPHISM || neu == null) {
        if (outlined) {
            OutlinedButton(
                onClick = onClick,
                modifier = modifier,
                enabled = enabled,
                contentPadding = contentPadding,
                content = content,
            )
        } else {
            FilledTonalButton(
                onClick = onClick,
                modifier = modifier,
                enabled = enabled,
                contentPadding = contentPadding,
                content = content,
            )
        }
        return
    }

    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val shape = CircleShape
    val tint = if (enabled) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.55f)

    Row(
        modifier = modifier
            .defaultMinSize(minHeight = 42.dp)
            .neuSurface(
                palette = neu,
                shape = shape,
                style = if (pressed || !enabled) NeuSurfaceStyle.Inset else NeuSurfaceStyle.Convex,
                elevation = if (pressed) 3.dp else 4.5.dp,
                containerColor = if (pressed || !enabled) neu.recessedBase else neu.elevatedBase,
            )
            .clip(shape)
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(contentPadding),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalContentColor provides tint) {
            ProvideTextStyle(MaterialTheme.typography.labelLarge) {
                content()
            }
        }
    }
}

/**
 * Style-adaptive text/dialog action button.
 *
 * Renders standard [TextButton] in Original/M3, and a compact raised-to-inset tactile soft pill
 * in Neumorphism so dialog/sheet/toolbar actions feel genuinely physical instead of plain text.
 */
@Composable
fun AppTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    destructive: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
    content: @Composable RowScope.() -> Unit,
) {
    val neu = LocalNeuPalette.current
    if (LocalUiStyle.current != UiStyle.NEUMORPHISM || neu == null) {
        TextButton(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            content = content,
        )
        return
    }

    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val shape = CircleShape
    val tint = when {
        !enabled -> colors.onSurfaceVariant.copy(alpha = 0.45f)
        destructive -> colors.error
        else -> colors.primary
    }

    Row(
        modifier = modifier
            .defaultMinSize(minHeight = 36.dp)
            .neuSurface(
                palette = neu,
                shape = shape,
                style = if (pressed || !enabled) NeuSurfaceStyle.Inset else NeuSurfaceStyle.Raised,
                elevation = if (pressed) 2.5.dp else 3.5.dp,
                containerColor = if (pressed || !enabled) neu.recessedBase else neu.base,
            )
            .clip(shape)
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(contentPadding),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalContentColor provides tint) {
            ProvideTextStyle(MaterialTheme.typography.labelLarge) {
                content()
            }
        }
    }
}

/**
 * Style-adaptive icon button.
 *
 * In Neumorphism mode: sculpted circular tactile button (`Convex` when resting, `Inset` when pressed
 * or toggled `active`). Keeps crisp spacing so dual shadows never get clipped.
 */
@Composable
fun AppIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    active: Boolean = false,
    size: Dp = 38.dp,
    content: @Composable () -> Unit,
) {
    val neu = LocalNeuPalette.current
    if (LocalUiStyle.current != UiStyle.NEUMORPHISM || neu == null) {
        IconButton(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            content = content,
        )
        return
    }

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val depressed = pressed || active || !enabled

    Box(
        modifier = modifier
            .padding(3.dp)
            .size(size)
            .alpha(if (enabled) 1f else 0.45f)
            .neuSurface(
                palette = neu,
                shape = CircleShape,
                style = if (depressed) NeuSurfaceStyle.Inset else NeuSurfaceStyle.Convex,
                elevation = if (depressed) 3.dp else 4.dp,
                containerColor = if (depressed) neu.recessedBase else neu.elevatedBase,
            )
            .clip(CircleShape)
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/**
 * Style-adaptive text field for dialogs and forms.
 *
 * - Original: glass-tinted [OutlinedTextField].
 * - Material 3: crisp M3 [OutlinedTextField] with 12dp corners.
 * - Neumorphism: genuine Soft UI field — clean label positioned above a pure concave [NeuSurfaceStyle.Inset]
 *   well built on [BasicTextField], eliminating Material's conflicting notched outline border completely.
 */
@Composable
fun AppTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    label: (@Composable () -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
) {
    val style = LocalUiStyle.current
    val colors = MaterialTheme.colorScheme
    val neu = LocalNeuPalette.current

    if (style == UiStyle.NEUMORPHISM && neu != null) {
        val interaction = remember { MutableInteractionSource() }
        val focused by interaction.collectIsFocusedAsState()
        val fieldShape = RoundedCornerShape(16.dp)
        val labelColor = when {
            isError -> colors.error
            focused -> colors.primary
            else -> colors.onSurfaceVariant
        }
        val ringColor = when {
            isError -> colors.error.copy(alpha = 0.85f)
            focused -> colors.primary.copy(alpha = 0.65f)
            else -> null
        }

        Column(modifier = modifier.alpha(if (enabled) 1f else 0.55f)) {
            if (label != null) {
                Box(Modifier.padding(start = 6.dp, bottom = 6.dp)) {
                    CompositionLocalProvider(LocalContentColor provides labelColor) {
                        ProvideTextStyle(MaterialTheme.typography.labelMedium) {
                            label()
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 52.dp)
                    .neuSurface(
                        palette = neu,
                        shape = fieldShape,
                        style = NeuSurfaceStyle.Inset,
                        elevation = 4.dp,
                        containerColor = neu.recessedBase,
                        accentRimColor = ringColor,
                    )
                    .padding(
                        start = 16.dp,
                        end = if (trailingIcon != null) 6.dp else 16.dp,
                        top = 12.dp,
                        bottom = 12.dp,
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    if (value.isEmpty() && placeholder != null) {
                        CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant.copy(alpha = 0.65f)) {
                            ProvideTextStyle(MaterialTheme.typography.bodyLarge) {
                                placeholder()
                            }
                        }
                    }
                    BasicTextField(
                        value = value,
                        onValueChange = onValueChange,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = enabled,
                        singleLine = singleLine,
                        maxLines = maxLines,
                        visualTransformation = visualTransformation,
                        keyboardOptions = keyboardOptions,
                        interactionSource = interaction,
                        cursorBrush = SolidColor(colors.primary),
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                    )
                }
                if (trailingIcon != null) {
                    CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant) {
                        trailingIcon()
                    }
                }
            }

            if (supportingText != null) {
                Box(Modifier.padding(start = 6.dp, top = 5.dp)) {
                    CompositionLocalProvider(
                        LocalContentColor provides if (isError) colors.error else colors.onSurfaceVariant,
                    ) {
                        ProvideTextStyle(MaterialTheme.typography.bodySmall) {
                            supportingText()
                        }
                    }
                }
            }
        }
    } else if (style == UiStyle.MATERIAL3) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier,
            enabled = enabled,
            label = label,
            placeholder = placeholder,
            trailingIcon = trailingIcon,
            supportingText = supportingText,
            isError = isError,
            visualTransformation = visualTransformation,
            keyboardOptions = keyboardOptions,
            singleLine = singleLine,
            maxLines = maxLines,
            shape = RoundedCornerShape(12.dp),
        )
    } else {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier,
            enabled = enabled,
            label = label,
            placeholder = placeholder,
            trailingIcon = trailingIcon,
            supportingText = supportingText,
            isError = isError,
            visualTransformation = visualTransformation,
            keyboardOptions = keyboardOptions,
            singleLine = singleLine,
            maxLines = maxLines,
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = colors.surface.copy(alpha = 0.26f),
                focusedContainerColor = colors.surface.copy(alpha = 0.44f),
                unfocusedBorderColor = colors.outline,
                focusedBorderColor = colors.primary,
            ),
        )
    }
}
