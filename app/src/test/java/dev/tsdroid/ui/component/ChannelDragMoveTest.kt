package dev.tsdroid.ui.component

import dev.tslib.Channel
import dev.tslib.User
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelDragMoveTest {
    private fun channel(id: Long, name: String, parentId: Long = 0L) = Channel(
        id, parentId, name, "", "", 0, true, false, false, false, 0, 0, 0, 0, 0, 0L,
    )

    private fun user(id: Int, channelId: Long, nickname: String = "User$id") = User(
        id, "uid-$id", id.toLong(), channelId, nickname, 0, false,
        false, false, true, true, false, false, false, false, false,
        0, null, LongArray(0), 0L, null, null, null, null, null,
    )

    @Test
    fun hitTestFindsExactUserAndReturnsNullOutsideBounds() {
        val targets = listOf(
            UserHitTarget(userId = 1, rect = DropRect(20f, 100f, 300f, 150f)),
            UserHitTarget(userId = 2, rect = DropRect(20f, 152f, 300f, 202f)),
        )
        assertEquals(1, findHitUserId(120f, 125f, targets))
        assertEquals(2, findHitUserId(250f, 180f, targets))
        // Right action-button area outside the tracked draggable info bounds must not hit.
        assertNull(findHitUserId(330f, 125f, targets))
        assertNull(findHitUserId(120f, 50f, targets))
    }

    @Test
    fun dropChannelMatchesDirectHitAndIndentedSubchannelGutter() {
        val zones = listOf(
            ChannelDropZone(channelId = 10L, rect = DropRect(0f, 0f, 400f, 100f)),
            ChannelDropZone(channelId = 20L, rect = DropRect(60f, 110f, 400f, 210f)),
        )
        // Direct hit on root channel
        assertEquals(10L, findDropChannelId(150f, 50f, zones))
        // Direct hit on indented subchannel
        assertEquals(20L, findDropChannelId(150f, 160f, zones))
        // Dragging vertically inside the left indent gutter of a subchannel still resolves to it
        assertEquals(20L, findDropChannelId(15f, 160f, zones))
        // Vertical gap between channel cards yields null
        assertNull(findDropChannelId(150f, 105f, zones))
        assertNull(findDropChannelId(150f, 250f, zones))
    }

    @Test
    fun resolveMoveTargetRejectsSameChannelSpacersAndMissingChannels() {
        val lobby = channel(1L, "Lobby")
        val gaming = channel(2L, "Gaming")
        val spacer = channel(3L, "[cspacer]---")
        val channelsById = listOf(lobby, gaming, spacer).associateBy { it.id }
        val alice = user(id = 7, channelId = 1L, nickname = "Alice")

        assertEquals(gaming, resolveMoveTarget(alice, 2L, channelsById))
        assertNull(resolveMoveTarget(alice, 1L, channelsById))
        assertNull(resolveMoveTarget(alice, 3L, channelsById))
        assertNull(resolveMoveTarget(alice, 999L, channelsById))
        assertNull(resolveMoveTarget(null, 2L, channelsById))
        assertNull(resolveMoveTarget(alice, null, channelsById))
    }

    @Test
    fun autoScrollComputesSignedVelocityNearTopAndBottomEdges() {
        val upFast = computeAutoScrollDelta(pointerY = 0f, viewportHeight = 800f, edgeZonePx = 80f, maxStepPx = 400f)
        val upHalf = computeAutoScrollDelta(pointerY = 40f, viewportHeight = 800f, edgeZonePx = 80f, maxStepPx = 400f)
        val middle = computeAutoScrollDelta(pointerY = 400f, viewportHeight = 800f, edgeZonePx = 80f, maxStepPx = 400f)
        val downHalf = computeAutoScrollDelta(pointerY = 760f, viewportHeight = 800f, edgeZonePx = 80f, maxStepPx = 400f)
        val downFast = computeAutoScrollDelta(pointerY = 800f, viewportHeight = 800f, edgeZonePx = 80f, maxStepPx = 400f)

        assertEquals(-400f, upFast, 0.01f)
        assertEquals(-200f, upHalf, 0.01f)
        assertEquals(0f, middle, 0.01f)
        assertEquals(200f, downHalf, 0.01f)
        assertEquals(400f, downFast, 0.01f)
        assertTrue(computeAutoScrollDelta(-50f, 800f, 80f, 400f) == -400f)
        assertEquals(0f, computeAutoScrollDelta(10f, 0f, 80f, 400f), 0.01f)
    }

    @Test
    fun longPressContinuesOnConsumedInitialDownFrameFromClickableChild() {
        // Reproduces real-device bug: UserItem's Modifier.clickable consumes the initial
        // DOWN on Main pass before ChannelTree observes it on Final pass at t = 0ms.
        val decision = evaluateLongPressStep(
            downX = 120f,
            downY = 240f,
            downUptimeMs = 1000L,
            longPressTimeoutMs = 400L,
            touchSlop = 24f,
            pressedCount = 1,
            pointerPressed = true,
            pointerX = 120f,
            pointerY = 240f,
            pointerUptimeMs = 1000L,
            changedToDownIgnoreConsumed = true,
            isConsumed = true,
        )
        assertEquals(LongPressStepDecision.CONTINUE, decision)
    }

    @Test
    fun longPressSurvivesMicroJitterAndTriggersAtTimeout() {
        val midHold = evaluateLongPressStep(
            downX = 120f,
            downY = 240f,
            downUptimeMs = 1000L,
            longPressTimeoutMs = 400L,
            touchSlop = 24f,
            pressedCount = 1,
            pointerPressed = true,
            pointerX = 125f,
            pointerY = 244f,
            pointerUptimeMs = 1250L,
            changedToDownIgnoreConsumed = false,
            isConsumed = false,
        )
        assertEquals(LongPressStepDecision.CONTINUE, midHold)

        val reachedTimeout = evaluateLongPressStep(
            downX = 120f,
            downY = 240f,
            downUptimeMs = 1000L,
            longPressTimeoutMs = 400L,
            touchSlop = 24f,
            pressedCount = 1,
            pointerPressed = true,
            pointerX = 125f,
            pointerY = 244f,
            pointerUptimeMs = 1400L,
            changedToDownIgnoreConsumed = false,
            isConsumed = false,
        )
        assertEquals(LongPressStepDecision.TRIGGER, reachedTimeout)
    }

    @Test
    fun longPressCancelsOnReleaseScrollConsumedMoveSlopOrMultiTouch() {
        // Early tap release -> cancel drag so clickable opens UserPanelSheet
        assertEquals(
            LongPressStepDecision.CANCEL,
            evaluateLongPressStep(
                downX = 100f,
                downY = 200f,
                downUptimeMs = 1000L,
                longPressTimeoutMs = 400L,
                touchSlop = 24f,
                pressedCount = 0,
                pointerPressed = false,
                pointerX = 100f,
                pointerY = 200f,
                pointerUptimeMs = 1080L,
                changedToDownIgnoreConsumed = false,
                isConsumed = true,
            ),
        )

        // LazyColumn took over scroll and consumed a MOVE event
        assertEquals(
            LongPressStepDecision.CANCEL,
            evaluateLongPressStep(
                downX = 100f,
                downY = 200f,
                downUptimeMs = 1000L,
                longPressTimeoutMs = 400L,
                touchSlop = 24f,
                pressedCount = 1,
                pointerPressed = true,
                pointerX = 100f,
                pointerY = 210f,
                pointerUptimeMs = 1120L,
                changedToDownIgnoreConsumed = false,
                isConsumed = true,
            ),
        )

        // Finger moved past touch slop even if unconsumed (e.g. horizontal drag)
        assertEquals(
            LongPressStepDecision.CANCEL,
            evaluateLongPressStep(
                downX = 100f,
                downY = 200f,
                downUptimeMs = 1000L,
                longPressTimeoutMs = 400L,
                touchSlop = 24f,
                pressedCount = 1,
                pointerPressed = true,
                pointerX = 130f,
                pointerY = 200f,
                pointerUptimeMs = 1120L,
                changedToDownIgnoreConsumed = false,
                isConsumed = false,
            ),
        )

        // Multi-touch cancels even on initial DOWN frame
        assertEquals(
            LongPressStepDecision.CANCEL,
            evaluateLongPressStep(
                downX = 100f,
                downY = 200f,
                downUptimeMs = 1000L,
                longPressTimeoutMs = 400L,
                touchSlop = 24f,
                pressedCount = 2,
                pointerPressed = true,
                pointerX = 100f,
                pointerY = 200f,
                pointerUptimeMs = 1000L,
                changedToDownIgnoreConsumed = true,
                isConsumed = true,
            ),
        )
    }

    @Test
    fun tokenizedRegistryPreventsStaleDisposeFromRemovingReboundEntry() {
        val registry = TokenizedRegistry<Int, String>()
        val oldToken = Any()
        val newToken = Any()

        registry.register(7, oldToken, "channel-A")
        // User moved to channel-B: new composition registers before old DisposableEffect disposes
        registry.register(7, newToken, "channel-B")
        assertFalse(registry.unregister(7, oldToken))
        assertEquals("channel-B", registry.get(7))

        assertTrue(registry.unregister(7, newToken))
        assertNull(registry.get(7))
    }

    @Test
    fun emptyOrZeroSizeClippedRectsNeverMatchHitOrDropTests() {
        val emptyUserTargets = listOf(
            UserHitTarget(userId = 1, rect = DropRect(0f, 0f, 0f, 0f)),
            UserHitTarget(userId = 2, rect = DropRect(20f, 200f, 300f, 200f)),
        )
        assertNull(findHitUserId(0f, 0f, emptyUserTargets))
        assertNull(findHitUserId(100f, 200f, emptyUserTargets))

        val emptyChannelZones = listOf(
            ChannelDropZone(channelId = 10L, rect = DropRect(0f, 0f, 0f, 0f)),
            ChannelDropZone(channelId = 20L, rect = DropRect(20f, 200f, 300f, 200f)),
        )
        assertNull(findDropChannelId(0f, 0f, emptyChannelZones))
        assertNull(findDropChannelId(100f, 200f, emptyChannelZones))
    }
}
