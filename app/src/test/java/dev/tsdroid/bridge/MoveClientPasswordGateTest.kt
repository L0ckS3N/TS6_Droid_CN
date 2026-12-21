package dev.tsdroid.bridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MoveClientPasswordGateTest {

    @Test
    fun passwordErrorWithoutPasswordPromptsAndSuppressesRawToast() {
        val gate = MoveClientPasswordGate()
        gate.moving(userId = 9, channelId = 42L, withPassword = false, now = 1_000L)

        val result = gate.onCommandError(
            errorId = MoveClientPasswordGate.ERROR_CHANNEL_INVALID_PASSWORD,
            message = "invalid channel password",
            now = 1_500L,
        )
        assertEquals(PendingMoveClient(9, 42L), result?.first)
        assertTrue(result?.second == true)
        // Consumed once
        assertNull(gate.onCommandError(781, "invalid channel password", 1_600L))
    }

    @Test
    fun wrongPasswordPromptsAgainWithoutSuppressingToast() {
        val gate = MoveClientPasswordGate()
        gate.moving(userId = 9, channelId = 42L, withPassword = true, now = 1_000L)

        val result = gate.onCommandError(
            errorId = null,
            message = "Invalid Channel Password",
            now = 2_000L,
        )
        assertEquals(PendingMoveClient(9, 42L), result?.first)
        assertFalse(result?.second == true)
    }

    @Test
    fun insufficientPermissionsDoesNotOpenPasswordDialog() {
        val gate = MoveClientPasswordGate()
        gate.moving(userId = 9, channelId = 42L, withPassword = false, now = 1_000L)

        assertNull(
            gate.onCommandError(
                errorId = 2568,
                message = "insufficient client permissions",
                now = 1_200L,
            ),
        )
        // Pending request was cleared by the refusal
        assertNull(gate.onCommandError(781, "invalid channel password", 1_300L))
    }

    @Test
    fun expiredWindowAndSuccessfulArrivalClearPendingMove() {
        val gate = MoveClientPasswordGate()
        gate.moving(userId = 9, channelId = 42L, withPassword = false, now = 1_000L)
        assertNull(gate.onCommandError(781, "invalid channel password", 12_000L))

        gate.moving(userId = 9, channelId = 42L, withPassword = false, now = 20_000L)
        gate.clearIfArrived { id -> if (id == 9) 42L else null }
        assertNull(gate.onCommandError(781, "invalid channel password", 20_500L))
    }
}
