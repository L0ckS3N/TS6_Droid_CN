package dev.tsdroid.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.SentimentSatisfied
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.tsdroid.data.UiStyle
import dev.tsdroid.han.R
import dev.tsdroid.ui.icon.AppIcons
import dev.tsdroid.ui.theme.LocalNeuPalette
import dev.tsdroid.ui.theme.LocalUiStyle
import dev.tsdroid.ui.theme.NeuSurfaceStyle
import dev.tsdroid.ui.theme.neuSurface

@Composable
internal fun QuoteStrip(text: String, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primary
    Row(
        modifier
            .background(color.copy(alpha = .09f), RoundedCornerShape(6.dp))
            .height(IntrinsicSize.Min),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(color, CircleShape))
        Text(
            text,
            Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
internal fun ChatComposer(
    value: String,
    onChange: (String) -> Unit,
    enabled: Boolean,
    placeholder: String,
    quote: String?,
    onCancelQuote: () -> Unit,
    onAttach: (() -> Unit)?,
    onSend: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val style = LocalUiStyle.current
    val neu = LocalNeuPalette.current
    var emojis by remember { mutableStateOf(false) }

    Row(
        Modifier
            .fillMaxWidth()
            .padding(
                horizontal = if (style == UiStyle.NEUMORPHISM) 10.dp else 6.dp,
                vertical = if (style == UiStyle.NEUMORPHISM) 6.dp else 4.dp,
            ),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        val composerShape = RoundedCornerShape(if (style == UiStyle.MATERIAL3) 28.dp else 24.dp)
        val innerContent: @Composable () -> Unit = {
            Column {
                if (quote != null) {
                    Row(Modifier.padding(start = 14.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        QuoteStrip(quote, Modifier.weight(1f))
                        IconButton(onClick = onCancelQuote) {
                            Icon(AppIcons.Close, stringResource(R.string.cancel))
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box {
                        IconButton(onClick = { emojis = true }, enabled = enabled) {
                            Icon(Icons.Outlined.SentimentSatisfied, stringResource(R.string.chat_emoji))
                        }
                        DropdownMenu(expanded = emojis && enabled, onDismissRequest = { emojis = false }) {
                            listOf("😄", "😂", "👍", "👋", "🙌", "🥹", "😎", "🤔", "🎉", "❤️", "🔥", "🌙")
                                .chunked(4).forEach { group ->
                                    Row {
                                        group.forEach { emoji ->
                                            IconButton(onClick = { onChange(value + emoji); emojis = false }) {
                                                Text(emoji, fontSize = 21.sp)
                                            }
                                        }
                                    }
                                }
                        }
                    }
                    BasicTextField(
                        value = value,
                        onValueChange = onChange,
                        modifier = Modifier.weight(1f).padding(vertical = 9.dp, horizontal = 2.dp),
                        enabled = enabled,
                        maxLines = 4,
                        cursorBrush = SolidColor(scheme.primary),
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
                        decorationBox = { field ->
                            Box {
                                if (value.isEmpty()) Text(
                                    placeholder,
                                    color = scheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                field()
                            }
                        },
                    )
                    if (onAttach != null) {
                        IconButton(onClick = onAttach, enabled = enabled) {
                            Icon(AppIcons.Attach, stringResource(R.string.attach_file))
                        }
                    } else Spacer(Modifier.width(12.dp))
                }
            }
        }

        if (style == UiStyle.NEUMORPHISM && neu != null) {
            Box(
                Modifier
                    .weight(1f)
                    .neuSurface(neu, composerShape, NeuSurfaceStyle.Inset, elevation = 4.dp)
                    .clip(composerShape),
            ) {
                CompositionLocalProvider(LocalContentColor provides scheme.onSurface) {
                    innerContent()
                }
            }
        } else if (style == UiStyle.MATERIAL3) {
            Surface(
                Modifier
                    .weight(1f)
                    .border(1.dp, scheme.outlineVariant.copy(alpha = 0.55f), composerShape),
                shape = composerShape,
                color = scheme.surfaceContainerHigh,
                contentColor = scheme.onSurface,
                shadowElevation = 0.dp,
            ) {
                innerContent()
            }
        } else {
            Surface(
                Modifier.weight(1f),
                shape = composerShape,
                color = scheme.surfaceContainer,
                contentColor = scheme.onSurface,
                shadowElevation = 1.dp,
            ) {
                innerContent()
            }
        }

        val canSend = enabled && value.isNotBlank()
        if (style == UiStyle.NEUMORPHISM && neu != null) {
            val interaction = remember { MutableInteractionSource() }
            val pressed by interaction.collectIsPressedAsState()
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .neuSurface(
                        palette = neu,
                        shape = CircleShape,
                        style = if (pressed || !canSend) NeuSurfaceStyle.Inset else NeuSurfaceStyle.Convex,
                        elevation = 4.5.dp,
                        containerColor = if (canSend) neu.accentFill else neu.recessedBase,
                    )
                    .clip(CircleShape)
                    .clickable(
                        enabled = canSend,
                        interactionSource = interaction,
                        indication = null,
                        onClick = onSend,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Send,
                    stringResource(R.string.send),
                    tint = if (canSend) neu.onAccentFill else scheme.onSurfaceVariant.copy(alpha = 0.5f),
                )
            }
        } else {
            FilledIconButton(
                onClick = onSend,
                enabled = canSend,
                modifier = Modifier.size(48.dp),
                colors = IconButtonDefaults.filledIconButtonColors(
                    disabledContainerColor = scheme.primary.copy(alpha = .58f),
                    disabledContentColor = scheme.onPrimary,
                ),
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, stringResource(R.string.send))
            }
        }
    }
}
