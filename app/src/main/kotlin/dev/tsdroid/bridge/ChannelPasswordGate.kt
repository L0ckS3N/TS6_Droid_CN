package dev.tsdroid.bridge

/** Accessed on the native dispatcher. A generic permission error can also
 * produce channel_password_required, even after a successful move. */
internal class ChannelPasswordGate {
    private var pending: Long? = null
    private var startedAt = 0L
    private var refusedAt: Long? = null

    fun movingTo(channelId: Long?, now: Long) {
        pending = channelId
        startedAt = now
        refusedAt = null
    }

    fun refused(channelId: Long, now: Long) {
        if (pending == channelId && refusedAt == null) refusedAt = now
    }

    // Evaluate only after refreshing the member list. The native move command
    // updates the client's channel optimistically before the server replies.
    fun promptAfterRefresh(current: Long?, now: Long, locked: (Long) -> Boolean?): Long? {
        val id = pending ?: return null
        if (current == id || now - startedAt >= 10_000L) {
            pending = null
            return null
        }
        val protected = locked(id) ?: return null
        val refused = refusedAt
        // Missing password metadata is exposed as false by JNI. In that case
        // require a rejection and allow an in-flight successful move to settle.
        if (protected) {
            if (refused == null && now - startedAt < 1_000L) return null
        } else if (refused == null || now - refused < 750L || current == null) {
            return null
        }
        pending = null
        return id
    }
}

data class PendingMoveClient(
    val userId: Int,
    val channelId: Long,
)

/**
 * Matches a server-side `invalid channel password` command error (TS3 error 781)
 * back to the most recent request to move another user into a channel, so the UI
 * can prompt for that channel's password only when the mover actually needs one.
 */
internal class MoveClientPasswordGate {
    companion object {
        const val ERROR_CHANNEL_INVALID_PASSWORD = 781
        private const val ERROR_WINDOW_MS = 10_000L
    }

    private var pending: PendingMoveClient? = null
    private var startedAt = 0L
    private var suppliedPassword = false

    fun moving(userId: Int, channelId: Long, withPassword: Boolean, now: Long) {
        pending = PendingMoveClient(userId, channelId)
        startedAt = now
        suppliedPassword = withPassword
    }

    fun clear() {
        pending = null
        startedAt = 0L
        suppliedPassword = false
    }

    fun clearIfArrived(userChannelLookup: (Int) -> Long?) {
        val current = pending ?: return
        if (userChannelLookup(current.userId) == current.channelId) {
            clear()
        }
    }

    /**
     * Returns `(request, suppressToast)` when [errorId]/[message] indicates the target
     * channel requires a password for the pending move-client request.
     */
    fun onCommandError(errorId: Int?, message: String, now: Long): Pair<PendingMoveClient, Boolean>? {
        val current = pending ?: return null
        if (now - startedAt >= ERROR_WINDOW_MS) {
            clear()
            return null
        }
        val isPasswordError = errorId == ERROR_CHANNEL_INVALID_PASSWORD ||
            message.contains("invalid channel password", ignoreCase = true)
        if (!isPasswordError) {
            clear()
            return null
        }
        val suppressToast = !suppliedPassword
        clear()
        return current to suppressToast
    }
}
