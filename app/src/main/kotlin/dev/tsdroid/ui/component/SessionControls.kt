package dev.tsdroid.ui.component

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tsdroid.data.AwayStatus
import dev.tsdroid.data.UiStyle
import dev.tsdroid.han.R
import dev.tsdroid.ui.icon.AppIcons
import dev.tsdroid.ui.theme.LocalAppearance
import dev.tsdroid.ui.theme.LocalNeuPalette
import dev.tsdroid.ui.theme.LocalNightMode
import dev.tsdroid.ui.theme.LocalUiStyle
import dev.tsdroid.ui.theme.NeuSurfaceStyle
import dev.tsdroid.ui.theme.neuSurface

@Composable
internal fun SessionHeader(
    chat: Boolean,
    onWallpaper: () -> Unit,
    peerAvatar: ImageBitmap?,
    title: String,
    subtitle: String,
    inPanel: Boolean,
    status: AwayStatus,
    outputMuted: Boolean,
    onBack: () -> Unit,
    onStatus: () -> Unit,
    onOutput: () -> Unit,
    onInfo: () -> Unit,
    onFiles: () -> Unit,
    onMode: () -> Unit,
    onDisconnect: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val style = LocalUiStyle.current
    val neu = LocalNeuPalette.current
    val colors = MaterialTheme.colorScheme

    val floatingPill: Modifier = when {
        !chat -> Modifier
        style == UiStyle.NEUMORPHISM && neu != null -> {
            Modifier.neuSurface(neu, CircleShape, NeuSurfaceStyle.Raised, elevation = 4.5.dp, containerColor = neu.base.copy(alpha = 0.94f))
        }
        style == UiStyle.MATERIAL3 -> {
            Modifier
                .background(colors.surfaceContainerHigh.copy(alpha = 0.94f), CircleShape)
                .border(1.dp, colors.outlineVariant.copy(alpha = 0.55f), CircleShape)
        }
        else -> Modifier.background(colors.surfaceContainer.copy(alpha = .9f), CircleShape)
    }

    val headerBackdrop = if (!chat && style == UiStyle.MATERIAL3) {
        Modifier.background(colors.surface)
    } else Modifier

    Row(
        headerBackdrop
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (chat) {
            if (style == UiStyle.NEUMORPHISM) {
                AppIconButton(onClick = onBack, size = 40.dp) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.server))
                }
            } else {
                IconButton(onClick = onBack, modifier = floatingPill) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.server))
                }
            }
            Row(
                Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp)
                    .then(floatingPill)
                    .clip(CircleShape)
                    .clickable(onClickLabel = stringResource(R.string.away_status_title), onClick = onStatus)
                    .padding(start = 6.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box {
                    if (peerAvatar != null) {
                        Image(peerAvatar, null, Modifier.size(37.dp).clip(CircleShape), contentScale = ContentScale.Crop)
                    } else {
                        Icon(
                            AppIcons.Channel, null,
                            Modifier.background(colors.primary, CircleShape).padding(8.dp).size(21.dp),
                            tint = colors.onPrimary,
                        )
                    }
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .size(11.dp)
                            .background(colors.surfaceContainer, CircleShape)
                            .padding(2.dp)
                            .background(awayStatusColor(status), CircleShape),
                    )
                }
                Column(Modifier.padding(start = 7.dp)) {
                    Crossfade(
                        title,
                        animationSpec = tween(if (LocalAppearance.current.reducedMotion) 0 else 160),
                        label = "chatTitle",
                    ) { name ->
                        Text(
                            name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        } else {
            if (style == UiStyle.NEUMORPHISM && neu != null) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .neuSurface(neu, CircleShape, NeuSurfaceStyle.Convex, elevation = 4.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center,
                ) {
                    if (inPanel) Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.server), tint = colors.onSurface)
                    else Icon(AppIcons.ReturnHome, stringResource(R.string.tab_home), tint = colors.primary)
                }
            } else {
                FilledTonalIconButton(onClick = onBack) {
                    if (inPanel) Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.server))
                    else Icon(AppIcons.ReturnHome, stringResource(R.string.tab_home))
                }
            }
            Column(Modifier.weight(1f).padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val statusPillMod = if (style == UiStyle.NEUMORPHISM && neu != null) {
                Modifier
                    .neuSurface(neu, CircleShape, NeuSurfaceStyle.Raised, elevation = 3.5.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onStatus)
                    .heightIn(min = 38.dp)
                    .padding(horizontal = 10.dp)
            } else if (style == UiStyle.MATERIAL3) {
                Modifier
                    .clip(CircleShape)
                    .background(colors.surfaceContainerHigh, CircleShape)
                    .clickable(onClick = onStatus)
                    .heightIn(min = 36.dp)
                    .padding(horizontal = 10.dp)
            } else {
                Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onStatus)
                    .heightIn(min = 44.dp)
                    .padding(horizontal = 5.dp)
            }
            Row(statusPillMod, verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(9.dp).background(awayStatusColor(status), CircleShape))
                Spacer(Modifier.width(5.dp))
                Text(
                    stringResource(
                        when (status) {
                            AwayStatus.ONLINE -> R.string.away_status_online
                            AwayStatus.AWAY -> R.string.away_status_away
                            AwayStatus.DND -> R.string.away_status_dnd
                        }
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    modifier = Modifier.widthIn(max = 74.dp),
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        val trailingContainer = if (!chat && style == UiStyle.NEUMORPHISM && neu != null) {
            Modifier.padding(start = 6.dp).neuSurface(neu, CircleShape, NeuSurfaceStyle.Raised, elevation = 4.dp)
        } else floatingPill
        Row(trailingContainer, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onOutput) {
                Icon(
                    if (outputMuted) AppIcons.SpeakerOff else AppIcons.SpeakerOn,
                    stringResource(if (outputMuted) R.string.notif_unmute else R.string.notif_mute),
                    tint = if (outputMuted) colors.error else LocalContentColor.current,
                )
            }
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(AppIcons.More, stringResource(R.string.more_actions), Modifier.size(21.dp))
                }
                DropdownMenu(
                    expanded = menu,
                    onDismissRequest = { menu = false },
                    containerColor = when (style) {
                        UiStyle.MATERIAL3 -> colors.surfaceContainer
                        UiStyle.NEUMORPHISM -> neu?.elevatedBase ?: colors.surfaceContainer
                        UiStyle.ORIGINAL -> colors.surfaceContainer
                    },
                ) {
                    if (chat) {
                        MenuAction(R.string.chat_background, AppIcons.Palette) { menu = false; onWallpaper() }
                        MenuAction(R.string.away_status_title, AppIcons.Profile) { menu = false; onStatus() }
                    }
                    MenuAction(R.string.server_info, AppIcons.Info) { menu = false; onInfo() }
                    MenuAction(R.string.file_manager, AppIcons.File) { menu = false; onFiles() }
                    MenuAction(R.string.voice_mode_switch, AppIcons.Tune, status != AwayStatus.DND) {
                        menu = false
                        onMode()
                    }
                    HorizontalDivider()
                    MenuAction(R.string.disconnect, AppIcons.Exit) { menu = false; onDisconnect() }
                }
            }
        }
    }
}

@Composable
private fun MenuAction(label: Int, icon: ImageVector, enabled: Boolean = true, action: () -> Unit) {
    DropdownMenuItem(
        text = { Text(stringResource(label)) },
        leadingIcon = { Icon(icon, null) },
        enabled = enabled,
        onClick = action,
    )
}

@Composable
internal fun SessionDock(
    channel: String,
    selectedTab: Int,
    pager: PagerState?,
    onTab: (Int) -> Unit,
    channelUnread: Int,
    privateUnread: Int,
    ptt: Boolean,
    dnd: Boolean,
    whisperCount: Int,
    whisperNames: String?,
    onTargets: () -> Unit,
    onWhisperText: () -> Unit,
    onTalk: (Boolean) -> Unit,
    onMode: () -> Unit,
    onWhisper: (Boolean) -> Unit,
) {
    val prefs = LocalAppearance.current
    val style = LocalUiStyle.current
    val neu = LocalNeuPalette.current
    val scheme = MaterialTheme.colorScheme
    val night = LocalNightMode.current
    val gold = if (night) Color(0xFF49321C) else Color(0xFFFFEED6)
    val ink = if (night) Color(0xFFFFD19A) else Color(0xFF844308)
    var held by remember { mutableStateOf<Int?>(null) }
    val inChat = selectedTab >= 0
    val keyHeight = if (inChat) 52.dp else 60.dp
    // The dock owns bottom insets. Scaffold reserves its measured height for the message list.
    val bottomInsets = WindowInsets.navigationBars.union(WindowInsets.ime.only(WindowInsetsSides.Bottom))
    Column(
        Modifier
            .fillMaxWidth()
            .then(
                if (style == UiStyle.MATERIAL3 && !inChat) {
                    Modifier.background(scheme.surfaceContainerLow)
                } else Modifier
            )
            .windowInsetsPadding(bottomInsets)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        if (!inChat || whisperCount > 0) {
            val whisperBarMod = when {
                style == UiStyle.NEUMORPHISM && neu != null -> {
                    val activeBg = if (whisperCount > 0) lerp(neu.recessedBase, gold, 0.55f) else neu.base
                    Modifier.neuSurface(
                        palette = neu,
                        shape = CircleShape,
                        style = if (whisperCount > 0) NeuSurfaceStyle.Inset else NeuSurfaceStyle.Raised,
                        elevation = 4.dp,
                        containerColor = activeBg,
                    )
                }
                style == UiStyle.MATERIAL3 -> {
                    val bg = if (whisperCount > 0) gold else scheme.surfaceContainerHigh
                    Modifier
                        .background(bg, CircleShape)
                        .border(1.dp, scheme.outlineVariant.copy(alpha = 0.45f), CircleShape)
                }
                else -> Modifier.background(if (whisperCount > 0) gold else scheme.surfaceContainer, CircleShape)
            }
            Row(
                Modifier.fillMaxWidth().then(whisperBarMod),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .clickable(enabled = held == null, onClick = onTargets)
                        .heightIn(min = 44.dp)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(AppIcons.Whisper, null, Modifier.size(18.dp), if (whisperCount > 0) ink else scheme.primary)
                    Text(
                        whisperNames ?: stringResource(R.string.whisper_edit),
                        Modifier.weight(1f),
                        color = if (whisperCount > 0) ink else scheme.onSurface,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        if (whisperCount > 0) stringResource(R.string.whisper_edit_count, whisperCount)
                        else "+ " + stringResource(R.string.whisper_new),
                        color = scheme.primary,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
                if (whisperCount > 0) {
                    AppTextButton(
                        onClick = onWhisperText,
                        enabled = held == null,
                        modifier = Modifier.padding(end = 4.dp),
                    ) {
                        Text(stringResource(R.string.whisper_sms), color = ink, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AppSegmentedTabs(
                items = listOf(
                    LiquidGlassNavItem(AppIcons.GroupChat, stringResource(R.string.group_chat), channelUnread),
                    LiquidGlassNavItem(AppIcons.Sms, stringResource(R.string.tab_private), privateUnread),
                ),
                pager = pager,
                selectedIndex = selectedTab,
                onSelect = { if (held == null) onTab(it) },
                modifier = Modifier.weight(1.12f).height(keyHeight),
            )
            val shape = when {
                inChat -> CircleShape
                style == UiStyle.MATERIAL3 -> RoundedCornerShape(18.dp)
                else -> RoundedCornerShape(prefs.radius.dp)
            }
            val disabled = scheme.surfaceContainerHighest
            val live = held == 0
            val liveGreen = Color(0xFF007961)

            // PTT / Voice Mode primary key: in Neumorphism, physically depresses from Convex to Inset on hold!
            val pttSurfaceMod = if (style == UiStyle.NEUMORPHISM && neu != null) {
                val bg = when {
                    dnd -> neu.recessedBase
                    live -> lerp(neu.recessedBase, liveGreen, 0.82f)
                    else -> neu.elevatedBase
                }
                Modifier.neuSurface(
                    palette = neu,
                    shape = shape,
                    style = if (dnd || live) NeuSurfaceStyle.Inset else NeuSurfaceStyle.Convex,
                    elevation = if (live) 4.dp else 5.5.dp,
                    containerColor = bg,
                )
            } else {
                Modifier.background(
                    when {
                        dnd -> disabled
                        live -> liveGreen
                        else -> scheme.primary
                    },
                    shape,
                )
            }
            val pttTint = if (style == UiStyle.NEUMORPHISM) {
                when {
                    dnd -> scheme.onSurfaceVariant
                    live -> Color.White
                    else -> scheme.primary
                }
            } else {
                when {
                    dnd -> scheme.onSurfaceVariant
                    live -> Color.White
                    else -> scheme.onPrimary
                }
            }

            Column(
                Modifier
                    .weight(1f)
                    .height(keyHeight)
                    .then(pttSurfaceMod)
                    .clip(shape)
                    .then(
                        when {
                            dnd -> Modifier
                            ptt -> Modifier.holdVoice(held == null || live, depressInNeu = style == UiStyle.NEUMORPHISM) { down ->
                                held = if (down) 0 else null
                                onTalk(down)
                            }
                            else -> Modifier.clickable(enabled = held == null, onClick = onMode)
                        }
                    ),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
                    Icon(if (dnd || !ptt) AppIcons.MicOff else AppIcons.MicOn, null, Modifier.size(17.dp), pttTint)
                    Spacer(Modifier.width(3.dp))
                    Text(
                        stringResource(
                            when {
                                dnd -> R.string.away_status_dnd
                                live -> R.string.on_air
                                ptt -> R.string.hold_channel
                                else -> R.string.mute
                            }
                        ),
                        color = pttTint,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (style == UiStyle.NEUMORPHISM) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!inChat) {
                    Text(
                        channel,
                        Modifier.padding(horizontal = 6.dp),
                        color = if (style == UiStyle.NEUMORPHISM && !live) scheme.onSurfaceVariant else pttTint,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            val whispering = held == 1
            val blocked = dnd && whisperCount > 0
            val whisperTint = when {
                blocked -> scheme.onSurfaceVariant
                whispering -> if (style == UiStyle.NEUMORPHISM) Color.White else gold
                else -> ink
            }
            val whisperSurfaceMod = if (style == UiStyle.NEUMORPHISM && neu != null) {
                val bg = when {
                    blocked -> neu.recessedBase
                    whispering -> Color(0xFFD98200)
                    else -> lerp(neu.elevatedBase, gold, 0.45f)
                }
                Modifier.neuSurface(
                    palette = neu,
                    shape = shape,
                    style = if (blocked || whispering) NeuSurfaceStyle.Inset else NeuSurfaceStyle.Convex,
                    elevation = if (whispering) 4.dp else 5.dp,
                    containerColor = bg,
                )
            } else {
                Modifier.background(
                    when {
                        blocked -> disabled
                        whispering -> ink
                        else -> gold
                    },
                    shape,
                )
            }
            Column(
                Modifier
                    .width(62.dp)
                    .height(keyHeight)
                    .then(whisperSurfaceMod)
                    .clip(shape)
                    .then(
                        when {
                            whisperCount == 0 -> Modifier.clickable(enabled = held == null, onClick = onTargets)
                            blocked -> Modifier
                            else -> Modifier.holdVoice(held == null || whispering, depressInNeu = style == UiStyle.NEUMORPHISM) { down ->
                                held = if (down) 1 else null
                                onWhisper(down)
                            }
                        }
                    ),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(AppIcons.Whisper, stringResource(R.string.whisper_hold_mic), Modifier.size(20.dp), whisperTint)
                Text(
                    stringResource(R.string.whisper_key) + if (whisperCount > 0) " $whisperCount" else " +",
                    style = MaterialTheme.typography.labelSmall,
                    color = whisperTint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun Modifier.holdVoice(
    enabled: Boolean,
    depressInNeu: Boolean = false,
    onHold: (Boolean) -> Unit,
): Modifier {
    val vibrateOnPress = rememberVoiceHaptics()
    val action by rememberUpdatedState(onHold)
    var pressed by remember { mutableStateOf(false) }
    val targetScale = when {
        !pressed || LocalAppearance.current.reducedMotion -> 1f
        depressInNeu -> 0.97f // physical inward press for Neumorphism
        else -> 1.045f
    }
    val scale by animateFloatAsState(targetScale, label = "voicePress")
    return graphicsLayer { scaleX = scale; scaleY = scale }.pointerInput(enabled) {
        if (enabled) detectTapGestures(
            onPress = {
                pressed = true
                try {
                    vibrateOnPress()
                    action(true)
                    tryAwaitRelease()
                } finally {
                    action(false)
                    pressed = false
                }
            }
        )
    }
}
