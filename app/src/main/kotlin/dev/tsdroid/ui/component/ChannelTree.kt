package dev.tsdroid.ui.component

import android.os.SystemClock
import android.util.Log
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlin.math.abs
import kotlin.math.max
import dev.tsdroid.data.PrivateConversations
import dev.tsdroid.data.UiStyle
import dev.tsdroid.han.R
import dev.tsdroid.ui.icon.AppIcons
import dev.tsdroid.ui.theme.LocalAppearance
import dev.tsdroid.ui.theme.LocalNeuPalette
import dev.tsdroid.ui.theme.LocalUiStyle
import dev.tsdroid.ui.theme.NeuSurfaceStyle
import dev.tsdroid.ui.theme.neuSurface
import dev.tslib.Channel
import dev.tslib.ChannelTree as JChannelTree
import dev.tslib.User

sealed class TreeItem {
    data class ChannelNode(val channel: Channel, val depth: Int) : TreeItem()
    data class UserNode(val user: User, val depth: Int) : TreeItem()
}

private data class ChannelCardBlock(
    val channel: Channel,
    val depth: Int,
    val users: List<User>,
    val isSpacer: Boolean,
)

private fun groupChannelBlocks(rows: List<TreeItem>): List<ChannelCardBlock> {
    val result = mutableListOf<ChannelCardBlock>()
    var i = 0
    while (i < rows.size) {
        val node = rows[i] as? TreeItem.ChannelNode
        if (node == null) {
            i++
            continue
        }
        val users = mutableListOf<User>()
        var j = i + 1
        while (j < rows.size) {
            val userNode = rows[j] as? TreeItem.UserNode ?: break
            users.add(userNode.user)
            j++
        }
        result.add(
            ChannelCardBlock(
                channel = node.channel,
                depth = node.depth,
                users = users,
                isSpacer = parseSpacer(node.channel.name) != null,
            )
        )
        i = j
    }
    return result
}

@Composable
fun ChannelTree(
    channels: List<Channel>,
    users: List<User>,
    onChannelClick: (Long) -> Unit,
    onUserClick: ((User) -> Unit)? = null,
    onUserLongClick: ((User) -> Unit)? = null,
    onUserLongPress: ((User) -> Unit)? = null,
    onMoveUser: ((User, Channel) -> Unit)? = null,
    onChannelLongPress: ((Channel) -> Unit)? = null,
    onWhisperClick: ((User) -> Unit)? = null,
    mutedUserIds: Set<Int> = emptySet(),
    whisperChannelIds: Set<Long> = emptySet(),
    whisperTargetKeys: Set<String> = emptySet(),
    whisperTalkingUserIds: Set<Int> = emptySet(),
    whisperModeActive: Boolean = false,
    channelIcons: Map<Long, ImageBitmap> = emptyMap(),
    userAvatars: Map<String, ImageBitmap> = emptyMap(),
    selfId: Int? = null,
    modifier: Modifier = Modifier,
) {
    // Filter nulls early — JNI arrays can contain null elements
    @Suppress("USELESS_CAST")
    val safeUsers = remember(users) { users.filterNotNull() }
    val safeChannels = remember(channels) { channels.filterNotNull() }
    val channelsById = remember(safeChannels) { safeChannels.associateBy { it.id } }
    val flattened = remember(safeChannels, safeUsers) { buildTreeItems(safeChannels, safeUsers) }
    val current = safeUsers.find { it.id == selfId }?.channelId
    val expandable = remember(safeChannels) {
        safeChannels.filter { parseSpacer(it.name) == null }.map { it.id }.toSet()
    }
    var folded by remember { mutableStateOf(emptySet<Long>()) }
    LaunchedEffect(current, expandable) {
        val parents = safeChannels.associate { it.id to it.parentId }
        folded = folded.intersect(expandable) - channelPath(current, parents)
    }
    val treeItems = remember(flattened, folded) { visibleTreeItems(flattened, folded) }
    val prefs = LocalAppearance.current
    val style = LocalUiStyle.current
    val neu = LocalNeuPalette.current
    val radius = when (style) {
        UiStyle.MATERIAL3 -> 16.dp
        else -> prefs.radius.dp
    }
    val reduced = prefs.reducedMotion
    val userCountByChannel = remember(safeUsers) {
        safeUsers.groupingBy { it.channelId }.eachCount()
    }

    val dragEnabled = onMoveUser != null
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val originalListState = rememberLazyListState()
    val cardListState = rememberLazyListState()
    val activeListState = if (style == UiStyle.ORIGINAL) originalListState else cardListState

    var containerCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var viewportWidthPx by remember { mutableFloatStateOf(0f) }
    var viewportHeightPx by remember { mutableFloatStateOf(0f) }
    val userHitTargets = remember { TokenizedRegistry<Int, UserTargetCoordinates>() }
    val channelDropZones = remember { TokenizedRegistry<String, ChannelZoneCoordinates>() }

    var draggingUser by remember { mutableStateOf<User?>(null) }
    var dragPointer by remember { mutableStateOf(Offset.Zero) }
    var hoveredChannelId by remember { mutableStateOf<Long?>(null) }
    var suppressClickUntilUptimeMs by remember { mutableLongStateOf(0L) }

    val latestUsers by rememberUpdatedState(safeUsers)
    val latestChannelsById by rememberUpdatedState(channelsById)
    val latestOnMoveUser by rememberUpdatedState(onMoveUser)

    fun pointerToRoot(localPos: Offset): Offset? {
        val coords = containerCoords ?: return null
        if (!coords.isAttached) return null
        return coords.localToRoot(localPos)
    }

    fun snapshotUserHitTargets(): List<UserHitTarget> =
        userHitTargets.values().mapNotNull { entry ->
            val rect = entry.coordinates.liveDropRect() ?: return@mapNotNull null
            UserHitTarget(userId = entry.userId, rect = rect)
        }

    fun snapshotChannelDropZones(): List<ChannelDropZone> =
        channelDropZones.values().mapNotNull { entry ->
            val rect = entry.coordinates.liveDropRect() ?: return@mapNotNull null
            ChannelDropZone(channelId = entry.channelIdState.value, rect = rect)
        }

    LaunchedEffect(style, dragEnabled) {
        draggingUser = null
        hoveredChannelId = null
    }

    // Cancel drag cleanly if the dragged user leaves the server mid-drag.
    LaunchedEffect(safeUsers) {
        val active = draggingUser ?: return@LaunchedEffect
        val live = safeUsers.firstOrNull { it.id == active.id }
        if (live == null) {
            draggingUser = null
            hoveredChannelId = null
        } else if (live !== active) {
            draggingUser = live
        }
    }

    // Auto-scroll the channel list when dragging near its top or bottom edge.
    val edgeZonePx = with(density) { 64.dp.toPx() }
    val maxAutoScrollPxPerSec = with(density) { 540.dp.toPx() }
    LaunchedEffect(draggingUser != null, activeListState) {
        if (draggingUser == null) return@LaunchedEffect
        var lastFrameNanos = 0L
        while (draggingUser != null) {
            val frameNanos = withFrameNanos { it }
            val dtSeconds = if (lastFrameNanos == 0L) {
                0.016f
            } else {
                ((frameNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
            }
            lastFrameNanos = frameNanos
            val speedPxPerSec = computeAutoScrollDelta(
                pointerY = dragPointer.y,
                viewportHeight = viewportHeightPx,
                edgeZonePx = edgeZonePx,
                maxStepPx = maxAutoScrollPxPerSec,
            )
            if (speedPxPerSec != 0f) {
                activeListState.scrollBy(speedPxPerSec * dtSeconds)
                pointerToRoot(dragPointer)?.let { rootPos ->
                    hoveredChannelId = findDropChannelId(
                        rootPos.x,
                        rootPos.y,
                        snapshotChannelDropZones(),
                    )
                }
            }
        }
    }

    val safeUserClick: ((User) -> Unit)? = onUserClick?.let { callback ->
        { user ->
            if (draggingUser == null && SystemClock.uptimeMillis() >= suppressClickUntilUptimeMs) {
                callback(user)
            }
        }
    }

    Column(modifier) {
        Row(
            Modifier.fillMaxWidth().padding(start = 10.dp, end = 6.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.room_list),
                Modifier.weight(1f),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            AppTextButton(onClick = { folded = if (folded.isEmpty()) expandable else emptySet() }) {
                Text(stringResource(if (folded.isEmpty()) R.string.collapse_all else R.string.expand_all))
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .onGloballyPositioned { coords ->
                    containerCoords = coords
                    viewportWidthPx = coords.size.width.toFloat()
                    viewportHeightPx = coords.size.height.toFloat()
                }
                .pointerInput(dragEnabled) {
                    if (!dragEnabled) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        if (currentEvent.changes.count { it.pressed } > 1) {
                            return@awaitEachGesture
                        }
                        val downRoot = pointerToRoot(down.position) ?: return@awaitEachGesture
                        val hitUserId = findHitUserId(downRoot.x, downRoot.y, snapshotUserHitTargets())
                            ?: return@awaitEachGesture
                        val hitUser = latestUsers.firstOrNull { it.id == hitUserId }
                            ?: return@awaitEachGesture
                        Log.d(
                            DRAG_LOG_TAG,
                            "down hit user=${hitUser.id}(${hitUser.nickname}) ch=${hitUser.channelId} root=(${downRoot.x.toInt()},${downRoot.y.toInt()})",
                        )

                        var currentPos = down.position
                        val longPressTimeoutMs = viewConfiguration.longPressTimeoutMillis
                        // Observe on Final pass after child clickables & LazyColumn process each
                        // frame: UserItem's clickable consumes the initial DOWN frame on Main, so
                        // changedToDownIgnoreConsumed() must not abort the hold timer, while any
                        // subsequent consumed MOVE (e.g. LazyColumn scroll) aborts immediately.
                        val waitResult = withTimeoutOrNull(longPressTimeoutMs) {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Final)
                                val change = event.changes.firstOrNull { it.id == down.id }
                                val decision = evaluateLongPressStep(
                                    downX = down.position.x,
                                    downY = down.position.y,
                                    downUptimeMs = down.uptimeMillis,
                                    longPressTimeoutMs = longPressTimeoutMs,
                                    touchSlop = viewConfiguration.touchSlop,
                                    pressedCount = event.changes.count { it.pressed },
                                    pointerPressed = change?.pressed,
                                    pointerX = change?.position?.x ?: down.position.x,
                                    pointerY = change?.position?.y ?: down.position.y,
                                    pointerUptimeMs = change?.uptimeMillis ?: down.uptimeMillis,
                                    changedToDownIgnoreConsumed = change?.changedToDownIgnoreConsumed() == true,
                                    isConsumed = change?.isConsumed == true,
                                )
                                when (decision) {
                                    LongPressStepDecision.CANCEL -> return@withTimeoutOrNull false
                                    LongPressStepDecision.TRIGGER -> {
                                        if (change != null) currentPos = change.position
                                        return@withTimeoutOrNull true
                                    }
                                    LongPressStepDecision.CONTINUE -> {
                                        if (change != null) currentPos = change.position
                                    }
                                }
                            }
                        }
                        val longPressTriggered = waitResult != false

                        if (!longPressTriggered) return@awaitEachGesture

                        val liveUser = latestUsers.firstOrNull { it.id == hitUser.id }
                            ?: return@awaitEachGesture
                        Log.d(
                            DRAG_LOG_TAG,
                            "long-press triggered user=${liveUser.id}(${liveUser.nickname}) from ch=${liveUser.channelId}",
                        )
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        draggingUser = liveUser
                        dragPointer = currentPos
                        hoveredChannelId = pointerToRoot(currentPos)?.let { startRoot ->
                            findDropChannelId(startRoot.x, startRoot.y, snapshotChannelDropZones())
                        }
                        suppressClickUntilUptimeMs = SystemClock.uptimeMillis() + 300L

                        var dropCommitted = false
                        try {
                            while (draggingUser != null) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    val cancelled = change.isConsumed
                                    event.changes.forEach { it.consume() }
                                    if (!cancelled) {
                                        pointerToRoot(change.position)?.let { upRoot ->
                                            hoveredChannelId = findDropChannelId(
                                                upRoot.x,
                                                upRoot.y,
                                                snapshotChannelDropZones(),
                                            )
                                        }
                                        dropCommitted = true
                                    }
                                    break
                                }
                                event.changes.forEach { it.consume() }
                                dragPointer = change.position
                                hoveredChannelId = pointerToRoot(change.position)?.let { rootPos ->
                                    findDropChannelId(
                                        rootPos.x,
                                        rootPos.y,
                                        snapshotChannelDropZones(),
                                    )
                                }
                            }
                        } finally {
                            suppressClickUntilUptimeMs = SystemClock.uptimeMillis() + 80L
                            val finishedUser = draggingUser
                            val finishedHover = hoveredChannelId
                            draggingUser = null
                            hoveredChannelId = null
                            if (dropCommitted && finishedUser != null) {
                                val latestDragged = latestUsers.firstOrNull { it.id == finishedUser.id }
                                val targetChannel = resolveMoveTarget(
                                    draggedUser = latestDragged,
                                    hoveredChannelId = finishedHover,
                                    channelsById = latestChannelsById,
                                )
                                Log.d(
                                    DRAG_LOG_TAG,
                                    "drop user=${latestDragged?.id} hoverCh=$finishedHover resolvedCh=${targetChannel?.id}",
                                )
                                if (latestDragged != null && targetChannel != null) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    latestOnMoveUser?.invoke(latestDragged, targetChannel)
                                }
                            } else {
                                Log.d(
                                    DRAG_LOG_TAG,
                                    "drag cancelled user=${finishedUser?.id} committed=$dropCommitted",
                                )
                            }
                        }
                    }
                },
        ) {
            if (style == UiStyle.ORIGINAL) {
                LazyColumn(
                    state = originalListState,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(treeItems.size, key = { index ->
                        when (val item = treeItems[index]) {
                            is TreeItem.ChannelNode -> "ch_${item.channel.id}"
                            is TreeItem.UserNode -> "usr_${item.user.id}"
                        }
                    }) { index ->
                        val item = treeItems[index]
                        val channel = (item as? TreeItem.ChannelNode)?.channel
                        val spacer = channel?.let { parseSpacer(it.name) } != null
                        val start = channel != null
                        val end = treeItems.getOrNull(index + 1) !is TreeItem.UserNode
                        val top = if (start) radius else 0.dp
                        val bottom = if (end) radius else 0.dp
                        val card = RoundedCornerShape(top, top, bottom, bottom)
                        val depth = when (item) {
                            is TreeItem.ChannelNode -> item.depth
                            is TreeItem.UserNode -> item.depth - 1
                        }
                        val ownerChannelId = when (item) {
                            is TreeItem.ChannelNode -> item.channel.id
                            is TreeItem.UserNode -> item.user.channelId
                        }
                        val zoneKey = when (item) {
                            is TreeItem.ChannelNode -> "ch_${item.channel.id}"
                            is TreeItem.UserNode -> "usr_${item.user.id}"
                        }
                        val isDropTarget = !spacer &&
                            draggingUser != null &&
                            hoveredChannelId == ownerChannelId &&
                            ownerChannelId != draggingUser?.channelId

                        val zoneToken = remember { Any() }
                        val latestOwnerChannelId = rememberUpdatedState(ownerChannelId)
                        DisposableEffect(zoneKey, dragEnabled, spacer) {
                            onDispose {
                                channelDropZones.unregister(zoneKey, zoneToken)
                                if (item is TreeItem.UserNode) {
                                    userHitTargets.unregister(item.user.id, zoneToken)
                                }
                            }
                        }

                        val placement = if (reduced) Modifier else Modifier.animateItem()
                        val cardBg = when {
                            spacer -> Color.Transparent
                            isDropTarget -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            else -> MaterialTheme.colorScheme.surfaceContainer.copy(alpha = .91f)
                        }
                        Box(
                            placement.fillMaxWidth()
                                .padding(start = (depth.coerceAtMost(5) * 10).dp, bottom = if (end) 8.dp else 0.dp)
                                .then(
                                    if (!spacer && dragEnabled) {
                                        Modifier.onGloballyPositioned { coords ->
                                            channelDropZones.register(
                                                zoneKey,
                                                zoneToken,
                                                ChannelZoneCoordinates(
                                                    channelIdState = latestOwnerChannelId,
                                                    coordinates = coords,
                                                ),
                                            )
                                        }
                                    } else {
                                        Modifier
                                    },
                                )
                                .background(cardBg, card)
                                .then(
                                    if (isDropTarget) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, card)
                                    else Modifier
                                ),
                        ) {
                            when (item) {
                                is TreeItem.ChannelNode -> ChannelRow(
                                    channel = item.channel,
                                    userCount = userCountByChannel[item.channel.id] ?: 0,
                                    expanded = item.channel.id !in folded,
                                    current = item.channel.id == current,
                                    onExpand = {
                                        val id = item.channel.id
                                        folded = if (id in folded) folded - id else folded + id
                                    },
                                    onJoin = { onChannelClick(item.channel.id) },
                                    onLongClick = onChannelLongPress?.let { { it(item.channel) } },
                                    isWhisperTarget = item.channel.id in whisperChannelIds,
                                    isDropTarget = isDropTarget,
                                    icon = channelIcons[item.channel.iconId],
                                )
                                is TreeItem.UserNode -> UserItem(
                                    user = item.user,
                                    avatar = item.user.uid?.let { userAvatars[it] },
                                    modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, bottom = if (end) 5.dp else 0.dp),
                                    onClick = safeUserClick?.let { { it(item.user) } },
                                    onLongClick = if (dragEnabled) null else onUserLongPress?.let { { it(item.user) } },
                                    onToggleMute = onUserLongClick?.let { { it(item.user) } },
                                    onToggleWhisper = onWhisperClick?.let { { it(item.user) } },
                                    isLocallyMuted = item.user.id in mutedUserIds,
                                    isWhisperTarget = PrivateConversations.keyFor(item.user.uid, item.user.id) in whisperTargetKeys,
                                    isWhisperTalking = item.user.id in whisperTalkingUserIds,
                                    isWhisperModeActive = whisperModeActive,
                                    isSelf = item.user.id == selfId,
                                    isBeingDragged = draggingUser?.id == item.user.id,
                                    onDragTargetCoordinatesChanged = if (dragEnabled) {
                                        { coords ->
                                            userHitTargets.register(
                                                item.user.id,
                                                zoneToken,
                                                UserTargetCoordinates(
                                                    userId = item.user.id,
                                                    coordinates = coords,
                                                ),
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                )
                            }
                        }
                    }
                }
            } else {
                // Material 3 & Neumorphism render each channel + its direct users as one unified card block:
                // - Material 3 gets clean continuous outlines/tonal containers with no mid-card border seams.
                // - Neumorphism gets continuous soft dual outer shadows around the whole channel card with zero seams.
                val blocks = remember(treeItems) { groupChannelBlocks(treeItems) }
                val colors = MaterialTheme.colorScheme
                val cardShape = RoundedCornerShape(radius)
                LazyColumn(
                    state = cardListState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        horizontal = if (style == UiStyle.NEUMORPHISM) 10.dp else 4.dp,
                        vertical = if (style == UiStyle.NEUMORPHISM) 8.dp else 4.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(if (style == UiStyle.NEUMORPHISM) 14.dp else 8.dp),
                ) {
                    items(blocks, key = { "blk_${it.channel.id}" }) { block ->
                        val zoneKey = "blk_${block.channel.id}"
                        val isDropTarget = !block.isSpacer &&
                            draggingUser != null &&
                            hoveredChannelId == block.channel.id &&
                            block.channel.id != draggingUser?.channelId

                        val zoneToken = remember { Any() }
                        val latestChannelId = rememberUpdatedState(block.channel.id)
                        DisposableEffect(zoneKey, dragEnabled, block.isSpacer) {
                            onDispose {
                                channelDropZones.unregister(zoneKey, zoneToken)
                            }
                        }

                        val placement = if (reduced) Modifier else Modifier.animateItem()
                        val containerMod = when {
                            block.isSpacer -> Modifier
                            style == UiStyle.NEUMORPHISM && neu != null -> {
                                Modifier
                                    .neuSurface(neu, cardShape, NeuSurfaceStyle.Raised, elevation = 5.dp)
                                    .then(
                                        if (isDropTarget) {
                                            Modifier
                                                .background(colors.primaryContainer.copy(alpha = 0.28f), cardShape)
                                                .border(2.dp, colors.primary, cardShape)
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .clip(cardShape)
                            }
                            else -> {
                                val bg = when {
                                    isDropTarget -> colors.primaryContainer.copy(alpha = 0.42f)
                                    prefs.m3OutlinedCards -> colors.surface
                                    else -> colors.surfaceContainerLow
                                }
                                Modifier
                                    .background(bg, cardShape)
                                    .then(
                                        when {
                                            isDropTarget -> Modifier.border(2.dp, colors.primary, cardShape)
                                            prefs.m3OutlinedCards -> Modifier.border(1.dp, colors.outlineVariant, cardShape)
                                            else -> Modifier
                                        },
                                    )
                                    .clip(cardShape)
                            }
                        }
                        Column(
                            placement
                                .fillMaxWidth()
                                .padding(start = (block.depth.coerceAtMost(5) * 10).dp)
                                .then(
                                    if (!block.isSpacer && dragEnabled) {
                                        Modifier.onGloballyPositioned { coords ->
                                            channelDropZones.register(
                                                zoneKey,
                                                zoneToken,
                                                ChannelZoneCoordinates(
                                                    channelIdState = latestChannelId,
                                                    coordinates = coords,
                                                ),
                                            )
                                        }
                                    } else {
                                        Modifier
                                    },
                                )
                                .then(containerMod),
                        ) {
                            ChannelRow(
                                channel = block.channel,
                                userCount = userCountByChannel[block.channel.id] ?: 0,
                                expanded = block.channel.id !in folded,
                                current = block.channel.id == current,
                                onExpand = {
                                    val id = block.channel.id
                                    folded = if (id in folded) folded - id else folded + id
                                },
                                onJoin = { onChannelClick(block.channel.id) },
                                onLongClick = onChannelLongPress?.let { { it(block.channel) } },
                                isWhisperTarget = block.channel.id in whisperChannelIds,
                                isDropTarget = isDropTarget,
                                icon = channelIcons[block.channel.iconId],
                            )
                            if (block.users.isNotEmpty()) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 14.dp),
                                    color = colors.outlineVariant.copy(alpha = 0.4f),
                                )
                                block.users.forEachIndexed { idx, user ->
                                    key(user.id) {
                                        val userToken = remember { Any() }
                                        DisposableEffect(user.id, dragEnabled) {
                                            onDispose { userHitTargets.unregister(user.id, userToken) }
                                        }
                                        UserItem(
                                            user = user,
                                            avatar = user.uid?.let { userAvatars[it] },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(
                                                    start = 14.dp,
                                                    end = 4.dp,
                                                    bottom = if (idx == block.users.lastIndex) 6.dp else 0.dp,
                                                ),
                                            onClick = safeUserClick?.let { { it(user) } },
                                            onLongClick = if (dragEnabled) null else onUserLongPress?.let { { it(user) } },
                                            onToggleMute = onUserLongClick?.let { { it(user) } },
                                            onToggleWhisper = onWhisperClick?.let { { it(user) } },
                                            isLocallyMuted = user.id in mutedUserIds,
                                            isWhisperTarget = PrivateConversations.keyFor(user.uid, user.id) in whisperTargetKeys,
                                            isWhisperTalking = user.id in whisperTalkingUserIds,
                                            isWhisperModeActive = whisperModeActive,
                                            isSelf = user.id == selfId,
                                            isBeingDragged = draggingUser?.id == user.id,
                                            onDragTargetCoordinatesChanged = if (dragEnabled) {
                                                { coords ->
                                                    userHitTargets.register(
                                                        user.id,
                                                        userToken,
                                                        UserTargetCoordinates(
                                                            userId = user.id,
                                                            coordinates = coords,
                                                        ),
                                                    )
                                                }
                                            } else {
                                                null
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Floating drag preview card following the finger while dragging a user.
            draggingUser?.let { dragged ->
                val targetChannel = resolveMoveTarget(dragged, hoveredChannelId, channelsById)
                val overOwnChannel = hoveredChannelId == dragged.channelId
                DragUserOverlayCard(
                    user = dragged,
                    avatar = dragged.uid?.let { userAvatars[it] },
                    targetChannelName = targetChannel?.name,
                    overOwnChannel = overOwnChannel,
                    isSelf = dragged.id == selfId,
                    isWhisperTalking = dragged.id in whisperTalkingUserIds,
                    isWhisperModeActive = whisperModeActive,
                    pointer = dragPointer,
                    viewportWidthPx = viewportWidthPx,
                    viewportHeightPx = viewportHeightPx,
                )
            }
        }
    }
}

private const val DRAG_LOG_TAG = "ChannelDrag"

private data class UserTargetCoordinates(
    val userId: Int,
    val coordinates: LayoutCoordinates,
)

private data class ChannelZoneCoordinates(
    val channelIdState: State<Long>,
    val coordinates: LayoutCoordinates,
)

private fun LayoutCoordinates.liveDropRect(): DropRect? {
    if (!isAttached) return null
    val rect = boundsInRoot()
    if (rect.width <= 0f || rect.height <= 0f) return null
    return rect.toDropRect()
}

internal class TokenizedRegistry<K, V> {
    private data class Entry<V>(val token: Any, val value: V)

    private val entries = LinkedHashMap<K, Entry<V>>()

    fun register(key: K, token: Any, value: V) {
        entries[key] = Entry(token, value)
    }

    fun unregister(key: K, token: Any): Boolean {
        val current = entries[key] ?: return false
        if (current.token !== token) return false
        entries.remove(key)
        return true
    }

    fun get(key: K): V? = entries[key]?.value

    fun values(): List<V> = entries.values.map { it.value }
}

internal enum class LongPressStepDecision {
    CONTINUE,
    TRIGGER,
    CANCEL,
}

internal fun evaluateLongPressStep(
    downX: Float,
    downY: Float,
    downUptimeMs: Long,
    longPressTimeoutMs: Long,
    touchSlop: Float,
    pressedCount: Int,
    pointerPressed: Boolean?,
    pointerX: Float,
    pointerY: Float,
    pointerUptimeMs: Long,
    changedToDownIgnoreConsumed: Boolean,
    isConsumed: Boolean,
): LongPressStepDecision {
    if (pressedCount > 1) return LongPressStepDecision.CANCEL
    if (pointerPressed != true) return LongPressStepDecision.CANCEL
    if (changedToDownIgnoreConsumed) return LongPressStepDecision.CONTINUE
    if (isConsumed) return LongPressStepDecision.CANCEL
    val dx = pointerX - downX
    val dy = pointerY - downY
    if (dx * dx + dy * dy > touchSlop * touchSlop) return LongPressStepDecision.CANCEL
    if (longPressTimeoutMs > 0L && pointerUptimeMs - downUptimeMs >= longPressTimeoutMs) {
        return LongPressStepDecision.TRIGGER
    }
    return LongPressStepDecision.CONTINUE
}

internal data class DropRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val isEmpty: Boolean get() = right <= left || bottom <= top
    fun contains(x: Float, y: Float): Boolean = !isEmpty && x in left..right && y in top..bottom
    fun containsY(y: Float): Boolean = !isEmpty && y in top..bottom
    val centerY: Float get() = (top + bottom) * 0.5f
    fun horizontalDistanceTo(x: Float): Float = when {
        x < left -> left - x
        x > right -> x - right
        else -> 0f
    }
}

private fun Rect.toDropRect(): DropRect = DropRect(left, top, right, bottom)

internal data class UserHitTarget(
    val userId: Int,
    val rect: DropRect,
)

internal data class ChannelDropZone(
    val channelId: Long,
    val rect: DropRect,
)

internal fun findHitUserId(
    x: Float,
    y: Float,
    targets: Collection<UserHitTarget>,
): Int? = targets
    .filter { it.rect.contains(x, y) }
    .minByOrNull { abs(it.rect.centerY - y) }
    ?.userId

internal fun findDropChannelId(
    x: Float,
    y: Float,
    zones: Collection<ChannelDropZone>,
): Long? {
    val strict = zones
        .filter { it.rect.contains(x, y) }
        .minByOrNull { abs(it.rect.centerY - y) }
    if (strict != null) return strict.channelId

    // Sub-channels are indented horizontally on the left; match vertically even if
    // the finger drags along the indent gutter.
    return zones
        .filter { it.rect.right > it.rect.left && it.rect.containsY(y) }
        .minWithOrNull(
            compareBy<ChannelDropZone> { it.rect.horizontalDistanceTo(x) }
                .thenBy { abs(it.rect.centerY - y) },
        )
        ?.channelId
}

internal fun computeAutoScrollDelta(
    pointerY: Float,
    viewportHeight: Float,
    edgeZonePx: Float,
    maxStepPx: Float,
): Float {
    if (viewportHeight <= 0f || edgeZonePx <= 0f || maxStepPx <= 0f) return 0f
    return when {
        pointerY < edgeZonePx -> {
            val fraction = ((edgeZonePx - pointerY) / edgeZonePx).coerceIn(0f, 1f)
            -maxStepPx * fraction
        }
        pointerY > viewportHeight - edgeZonePx -> {
            val fraction = ((pointerY - (viewportHeight - edgeZonePx)) / edgeZonePx).coerceIn(0f, 1f)
            maxStepPx * fraction
        }
        else -> 0f
    }
}

internal fun resolveMoveTarget(
    draggedUser: User?,
    hoveredChannelId: Long?,
    channelsById: Map<Long, Channel>,
): Channel? {
    if (draggedUser == null || hoveredChannelId == null) return null
    if (hoveredChannelId == draggedUser.channelId) return null
    val target = channelsById[hoveredChannelId] ?: return null
    if (parseSpacer(target.name) != null) return null
    return target
}

@Composable
private fun DragUserOverlayCard(
    user: User,
    avatar: ImageBitmap?,
    targetChannelName: String?,
    overOwnChannel: Boolean,
    isSelf: Boolean,
    isWhisperTalking: Boolean,
    isWhisperModeActive: Boolean,
    pointer: Offset,
    viewportWidthPx: Float,
    viewportHeightPx: Float,
) {
    val density = LocalDensity.current
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(18.dp)
    val liftPx = with(density) { 46.dp.toPx() }
    val marginPx = with(density) { 12.dp.toPx() }
    var cardWidthPx by remember { mutableFloatStateOf(with(density) { 220.dp.toPx() }) }
    var cardHeightPx by remember { mutableFloatStateOf(with(density) { 56.dp.toPx() }) }

    val tx = (pointer.x - cardWidthPx * 0.5f)
        .coerceIn(marginPx, max(marginPx, viewportWidthPx - cardWidthPx - marginPx))
    val ty = (pointer.y - cardHeightPx * 0.5f - liftPx)
        .coerceIn(marginPx, max(marginPx, viewportHeightPx - cardHeightPx - marginPx))

    val subtitle = when {
        targetChannelName != null -> stringResource(R.string.move_user_drop_to, targetChannelName)
        overOwnChannel -> stringResource(R.string.move_user_current_channel)
        else -> stringResource(R.string.move_user_drag_hint)
    }
    val hasValidTarget = targetChannelName != null

    Row(
        modifier = Modifier
            .zIndex(10f)
            .graphicsLayer {
                translationX = tx
                translationY = ty
            }
            .onGloballyPositioned { coords ->
                cardWidthPx = coords.size.width.toFloat()
                cardHeightPx = coords.size.height.toFloat()
            }
            .widthIn(min = 180.dp, max = 280.dp)
            .shadow(12.dp, shape)
            .background(colors.surfaceContainerHigh.copy(alpha = 0.96f), shape)
            .border(
                width = if (hasValidTarget) 2.dp else 1.dp,
                color = if (hasValidTarget) colors.primary else colors.outlineVariant,
                shape = shape,
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AvatarWithRing(
            avatar = avatar,
            nickname = user.nickname,
            isTalking = user.isTalking,
            isWhisperTalking = isWhisperTalking || (isSelf && isWhisperModeActive),
            isRecording = user.isRecording,
            isInputMuted = user.isInputMuted || !user.hasInputHardware,
            isOutputMuted = user.isOutputMuted,
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f, fill = false)) {
            Text(
                text = user.nickname,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = colors.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (hasValidTarget) colors.primary else colors.onSurfaceVariant,
            )
        }
    }
}

internal fun channelPath(current: Long?, parents: Map<Long, Long>): Set<Long> {
    val path = mutableSetOf<Long>()
    var id = current
    while (id != null && id in parents && path.add(id)) id = parents[id]
    return path
}

internal fun visibleTreeItems(rows: List<TreeItem>, folded: Set<Long>): List<TreeItem> {
    if (folded.isEmpty()) return rows
    var hiddenBelow = Int.MAX_VALUE
    return rows.filter { row ->
        when (row) {
            is TreeItem.ChannelNode -> if (row.depth > hiddenBelow) false else {
                hiddenBelow = if (row.channel.id in folded) row.depth else Int.MAX_VALUE
                true
            }
            is TreeItem.UserNode -> row.depth <= hiddenBelow
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChannelRow(
    channel: Channel,
    userCount: Int,
    expanded: Boolean,
    current: Boolean,
    onExpand: () -> Unit,
    onJoin: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    isWhisperTarget: Boolean = false,
    isDropTarget: Boolean = false,
    icon: ImageBitmap? = null,
) {
    val spacer = remember(channel.name) { parseSpacer(channel.name) }

    if (spacer != null) {
        when (spacer.type) {
            SpacerType.REPEAT -> {
                HorizontalDivider(
                    modifier = Modifier.padding(
                        start = 0.dp, top = 4.dp, bottom = 4.dp, end = 8.dp,
                    ),
                    thickness = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
            }
            else -> {
                val align = when (spacer.type) {
                    SpacerType.CENTER -> TextAlign.Center
                    SpacerType.RIGHT -> TextAlign.End
                    else -> TextAlign.Start
                }
                val hasText = spacer.displayText.isNotEmpty()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = 0.dp,
                            top = if (hasText) 4.dp else 2.dp,
                            bottom = if (hasText) 4.dp else 2.dp,
                            end = 8.dp,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = spacer.displayText.ifEmpty { " " },
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = align,
                        maxLines = 1,
                        overflow = TextOverflow.Clip,
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    } else {
        val style = LocalUiStyle.current
        val neu = LocalNeuPalette.current
        val colors = MaterialTheme.colorScheme
        val angle by animateFloatAsState(
            if (expanded) 90f else 0f, tween(if (LocalAppearance.current.reducedMotion) 0 else 180),
            label = "expandChannel",
        )
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                Modifier.weight(1f).heightIn(min = 50.dp)
                    .combinedClickable(
                        onClick = if (channel.hasPassword && !current) onJoin else onExpand,
                        onLongClick = onLongClick,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    AppIcons.Chevron,
                    stringResource(if (expanded) R.string.collapse_room else R.string.expand_room, channel.name),
                    Modifier.size(32.dp).combinedClickable(onClick = onExpand).padding(6.dp).rotate(angle),
                )
                if (icon != null) Image(icon, null, Modifier.size(20.dp), contentScale = ContentScale.Fit)
                Text(
                    channel.name,
                    Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (isWhisperTarget) Icon(
                    AppIcons.Whisper,
                    stringResource(R.string.whisper_channel_target),
                    Modifier.size(16.dp),
                    tint = colors.tertiary,
                )
                if (channel.hasPassword) Icon(
                    AppIcons.Lock,
                    stringResource(R.string.channel_password_required),
                    Modifier.size(14.dp),
                )
                Text("($userCount)", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            }
            if (isDropTarget) {
                Box(
                    modifier = Modifier
                        .background(colors.primary, CircleShape)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(R.string.move_user_drop_here),
                        color = colors.onPrimary,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            } else if (current) {
                Row(
                    modifier = if (style == UiStyle.NEUMORPHISM && neu != null) {
                        Modifier
                            .neuSurface(neu, CircleShape, NeuSurfaceStyle.Inset, elevation = 2.5.dp)
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    } else Modifier,
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(AppIcons.Channel, null, Modifier.size(16.dp), tint = colors.primary)
                    Text(
                        stringResource(R.string.current_room),
                        color = colors.primary,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            } else if (style == UiStyle.NEUMORPHISM && neu != null) {
                Box(
                    modifier = Modifier
                        .neuSurface(neu, CircleShape, NeuSurfaceStyle.Raised, elevation = 3.5.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onJoin)
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(R.string.join_voice),
                        color = colors.primary,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            } else {
                TextButton(
                    onClick = onJoin,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = if (style == UiStyle.MATERIAL3) colors.secondaryContainer else colors.primaryContainer,
                        contentColor = if (style == UiStyle.MATERIAL3) colors.onSecondaryContainer else colors.primary,
                    ),
                ) { Text(stringResource(R.string.join_voice)) }
            }
        }
    }
}

private fun buildTreeItems(channels: List<Channel>, users: List<User>): List<TreeItem> {
    if (channels.isEmpty()) return emptyList()

    // Filter out any null elements that may come from JNI
    @Suppress("USELESS_CAST")
    val safeChannels = channels.filterNotNull()
    @Suppress("USELESS_CAST")
    val safeUsers = users.filterNotNull()

    if (safeChannels.isEmpty()) return emptyList()

    val tree = JChannelTree.fromChannels(safeChannels.toTypedArray())
    val usersByChannel = safeUsers.groupBy { it.channelId }

    val items = mutableListOf<TreeItem>()

    fun addChannel(channel: Channel, depth: Int) {
        items.add(TreeItem.ChannelNode(channel, depth))
        // Add users in this channel
        usersByChannel[channel.id]?.forEach { user ->
            items.add(TreeItem.UserNode(user, depth + 1))
        }
        // Add sub-channels (filter nulls from JNI array)
        tree.getChildren(channel.id)?.filterNotNull()?.forEach { child ->
            addChannel(child, depth + 1)
        }
    }

    try {
        tree.roots?.filterNotNull()?.forEach { root -> addChannel(root, 0) }
    } finally {
        tree.close()
    }
    return items
}
