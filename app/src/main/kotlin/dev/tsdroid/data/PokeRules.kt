package dev.tsdroid.data

import dev.tslib.Event

/**
 * A single poke received from another client (or server query).
 */
data class IncomingPoke(
    val id: Long,
    val pokerId: Int,
    val pokerName: String,
    val message: String,
    val timestamp: Long = System.currentTimeMillis(),
)

/**
 * TeamSpeak 3 `clientpoke` message validation and event parsing helpers.
 *
 * Kept pure Kotlin (no Android framework dependencies) so unit tests can cover
 * UTF-8 byte limits, event decoding, and queue behavior directly.
 */
object PokeRules {
    /** TeamSpeak 3 server enforces a 100-byte UTF-8 limit on poke messages. */
    const val MAX_MESSAGE_BYTES = 100

    fun utf8ByteLength(message: String): Int = message.toByteArray(Charsets.UTF_8).size

    fun isValidMessage(message: String): Boolean = utf8ByteLength(message) <= MAX_MESSAGE_BYTES

    /**
     * Collapse line breaks (TS3 pokes are single-line alerts) and trim outer whitespace.
     */
    fun normalizeMessage(raw: String): String =
        raw.replace("\r\n", " ")
            .replace('\r', ' ')
            .replace('\n', ' ')
            .trim()

    /**
     * Truncate [message] so its UTF-8 encoding does not exceed [maxBytes],
     * cutting only on Unicode code point boundaries so multi-byte CJK or
     * emoji surrogate pairs are never split.
     */
    fun truncateToMaxBytes(message: String, maxBytes: Int = MAX_MESSAGE_BYTES): String {
        if (maxBytes <= 0 || message.isEmpty()) return ""
        if (utf8ByteLength(message) <= maxBytes) return message

        val out = StringBuilder(message.length)
        var usedBytes = 0
        var index = 0
        while (index < message.length) {
            val codePoint = Character.codePointAt(message, index)
            val charCount = Character.charCount(codePoint)
            val chunk = message.substring(index, index + charCount)
            val chunkBytes = chunk.toByteArray(Charsets.UTF_8).size
            if (usedBytes + chunkBytes > maxBytes) break
            out.append(chunk)
            usedBytes += chunkBytes
            index += charCount
        }
        return out.toString()
    }

    /**
     * Parse a native `"poked"` [Event] into an [IncomingPoke].
     *
     * When `poker_name` is missing or blank, [resolveNickname] is queried using
     * `poker_id`, falling back to [fallbackName] (defaulting to empty string so
     * UI/service layers can apply a localized placeholder).
     */
    fun parseIncomingPoke(
        event: Event,
        nextId: Long,
        resolveNickname: (Int) -> String? = { null },
        fallbackName: (Int) -> String = { "" },
        timestamp: Long = System.currentTimeMillis(),
    ): IncomingPoke? {
        if (event.type != "poked") return null
        val data = event.data ?: emptyMap()
        val pokerId = (data["poker_id"] as? Number)?.toInt() ?: 0
        val rawName = (data["poker_name"] as? String)?.trim().orEmpty()
        val resolvedName = rawName.ifEmpty {
            resolveNickname(pokerId)?.trim().orEmpty().ifEmpty { fallbackName(pokerId) }
        }
        val message = (data["message"] as? String)
            ?.replace("\u0000", "")
            ?.trim()
            .orEmpty()
        return IncomingPoke(
            id = nextId,
            pokerId = pokerId,
            pokerName = resolvedName,
            message = message,
            timestamp = timestamp,
        )
    }
}

/**
 * Immutable FIFO queue of pending incoming pokes, bounded so rapid poke bursts
 * cannot grow memory unboundedly while preserving sequential dismissal.
 */
data class PokeQueue(
    val items: List<IncomingPoke> = emptyList(),
    val maxSize: Int = DEFAULT_MAX_SIZE,
) {
    companion object {
        const val DEFAULT_MAX_SIZE = 32
    }

    val current: IncomingPoke? get() = items.firstOrNull()
    val size: Int get() = items.size
    val isEmpty: Boolean get() = items.isEmpty()

    fun enqueue(poke: IncomingPoke): PokeQueue {
        val next = items + poke
        val bounded = if (next.size > maxSize) next.takeLast(maxSize) else next
        return copy(items = bounded)
    }

    fun dismissCurrent(): PokeQueue =
        if (items.isEmpty()) this else copy(items = items.drop(1))

    fun dismissById(id: Long): PokeQueue {
        val filtered = items.filterNot { it.id == id }
        return if (filtered.size == items.size) this else copy(items = filtered)
    }

    fun clear(): PokeQueue = if (items.isEmpty()) this else copy(items = emptyList())
}
