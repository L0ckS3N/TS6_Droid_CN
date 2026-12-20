package dev.tsdroid.service

import dev.tsdroid.data.IncomingPoke
import dev.tslib.Event

internal enum class OverlayMessageKind {
    Channel,
    Private,
    Poke,
}

internal data class OverlayMessage(
    val sender: String,
    val text: String,
    val kind: OverlayMessageKind,
) {
    val privateChat: Boolean get() = kind != OverlayMessageKind.Channel
}

/** Short-lived previews for one visible overlay. Full history belongs to the main chat. */
internal data class OverlayChat(
    val messages: List<OverlayMessage> = emptyList(),
    val unread: Int = 0,
) {
    fun receive(event: Event, myId: Int?, reading: Boolean): OverlayChat {
        if (event.type != "text_message") return this
        val id = (event.data["sender_id"] as? Number)?.toInt() ?: return this
        if (id <= 0 || id == myId) return this
        val kind = when (event.data["target"]) {
            "private" -> OverlayMessageKind.Private
            "channel" -> OverlayMessageKind.Channel
            else -> return this
        }
        val sender = event.data["sender_name"] as? String ?: return this
        val text = event.data["message"] as? String ?: return this
        if (sender.isBlank() || text.isBlank()) return this
        return append(sender, text, kind, reading)
    }

    fun receivePoke(
        poke: IncomingPoke,
        myId: Int?,
        senderFallback: String,
        emptyTextFallback: String,
        reading: Boolean,
    ): OverlayChat {
        if (poke.pokerId > 0 && poke.pokerId == myId) return this
        val sender = poke.pokerName.trim().ifEmpty { senderFallback.trim() }
        val text = poke.message.trim().ifEmpty { emptyTextFallback.trim() }
        if (sender.isEmpty() || text.isEmpty()) return this
        return append(sender, text, OverlayMessageKind.Poke, reading)
    }

    private fun append(
        sender: String,
        text: String,
        kind: OverlayMessageKind,
        reading: Boolean,
    ): OverlayChat {
        val preview = if (text.length > 512) text.take(511) + "…" else text
        val message = OverlayMessage(sender.take(64), preview, kind)
        return OverlayChat(listOf(message) + messages.take(49), if (reading) 0 else unread + 1)
    }
}
