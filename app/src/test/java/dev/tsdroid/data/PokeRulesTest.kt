package dev.tsdroid.data

import dev.tslib.Event
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PokeRulesTest {

    @Test
    fun `empty and exact 100 byte ascii messages are valid`() {
        assertTrue(PokeRules.isValidMessage(""))
        assertEquals(0, PokeRules.utf8ByteLength(""))
        assertTrue(PokeRules.isValidMessage("a".repeat(100)))
        assertFalse(PokeRules.isValidMessage("a".repeat(101)))
    }

    @Test
    fun `chinese characters count 3 utf-8 bytes each`() {
        val thirtyThree = "戳".repeat(33) // 99 bytes
        val thirtyFour = "戳".repeat(34)  // 102 bytes
        assertEquals(99, PokeRules.utf8ByteLength(thirtyThree))
        assertTrue(PokeRules.isValidMessage(thirtyThree))
        assertEquals(102, PokeRules.utf8ByteLength(thirtyFour))
        assertFalse(PokeRules.isValidMessage(thirtyFour))
    }

    @Test
    fun `mixed ascii chinese and emoji obey 100 byte boundary`() {
        // 30 Chinese chars (90 bytes) + 2 emoji (8 bytes) + "ok" (2 bytes) = 100 bytes
        val exact = "中".repeat(30) + "👋🎮" + "ok"
        assertEquals(100, PokeRules.utf8ByteLength(exact))
        assertTrue(PokeRules.isValidMessage(exact))
        assertFalse(PokeRules.isValidMessage(exact + "!"))
    }

    @Test
    fun `truncateToMaxBytes never splits multi-byte characters or emoji surrogates`() {
        val overChinese = "你".repeat(35)
        val truncatedChinese = PokeRules.truncateToMaxBytes(overChinese)
        assertEquals("你".repeat(33), truncatedChinese)
        assertEquals(99, PokeRules.utf8ByteLength(truncatedChinese))

        // 97 ASCII bytes + 1 four-byte emoji (101 bytes) -> emoji must be dropped whole
        val boundaryEmoji = "a".repeat(97) + "🎉"
        val truncatedEmoji = PokeRules.truncateToMaxBytes(boundaryEmoji)
        assertEquals("a".repeat(97), truncatedEmoji)
        assertFalse(truncatedEmoji.any { Character.isSurrogate(it) })

        // 96 ASCII bytes + 1 four-byte emoji (100 bytes) -> kept intact
        val exactEmoji = "a".repeat(96) + "🎉"
        assertEquals(exactEmoji, PokeRules.truncateToMaxBytes(exactEmoji))
    }

    @Test
    fun `normalizeMessage collapses line breaks and trims whitespace`() {
        assertEquals("快进频道 一起开黑", PokeRules.normalizeMessage("  快进频道\r\n一起开黑 \n "))
        assertEquals("", PokeRules.normalizeMessage("   \n\r  "))
    }

    @Test
    fun `parseIncomingPoke ignores non-poked events`() {
        val event = Event("text_message", mapOf("message" to "hello"))
        assertNull(PokeRules.parseIncomingPoke(event, nextId = 1L))
    }

    @Test
    fun `parseIncomingPoke parses full payload including numeric Long poker_id`() {
        val event = Event(
            "poked",
            mapOf(
                "poker_id" to 42L,
                "poker_name" to "Alice",
                "message" to "  上号了\u0000  ",
            ),
        )
        val poke = PokeRules.parseIncomingPoke(event, nextId = 7L, timestamp = 123456L)
        assertEquals(
            IncomingPoke(
                id = 7L,
                pokerId = 42,
                pokerName = "Alice",
                message = "上号了",
                timestamp = 123456L,
            ),
            poke,
        )
    }

    @Test
    fun `parseIncomingPoke handles empty message and missing poker_name fallback`() {
        val eventFromOnlineUser = Event("poked", mapOf("poker_id" to 9))
        val resolved = PokeRules.parseIncomingPoke(
            event = eventFromOnlineUser,
            nextId = 1L,
            resolveNickname = { id -> if (id == 9) "Bob" else null },
            fallbackName = { id -> "User #$id" },
            timestamp = 100L,
        )
        assertEquals("Bob", resolved?.pokerName)
        assertEquals("", resolved?.message)

        val eventFromUnknownUser = Event("poked", mapOf("poker_id" to 15, "poker_name" to "   ", "message" to ""))
        val fallback = PokeRules.parseIncomingPoke(
            event = eventFromUnknownUser,
            nextId = 2L,
            resolveNickname = { null },
            fallbackName = { id -> "User #$id" },
            timestamp = 200L,
        )
        assertEquals("User #15", fallback?.pokerName)
        assertEquals("", fallback?.message)
    }

    @Test
    fun `poke queue preserves fifo order sequential dismiss and bounded size`() {
        val p1 = IncomingPoke(1L, 10, "Alice", "first", 1L)
        val p2 = IncomingPoke(2L, 11, "Bob", "second", 2L)
        val p3 = IncomingPoke(3L, 12, "Carol", "third", 3L)

        var queue = PokeQueue(maxSize = 2)
        assertTrue(queue.isEmpty)
        assertNull(queue.current)

        queue = queue.enqueue(p1).enqueue(p2)
        assertEquals(2, queue.size)
        assertEquals(p1, queue.current)

        // Enqueuing beyond maxSize drops oldest
        queue = queue.enqueue(p3)
        assertEquals(listOf(p2, p3), queue.items)
        assertEquals(p2, queue.current)

        queue = queue.dismissCurrent()
        assertEquals(listOf(p3), queue.items)

        queue = queue.dismissById(p3.id)
        assertTrue(queue.isEmpty)

        // Dismissing on empty queue is a safe no-op
        assertTrue(queue.dismissCurrent().isEmpty)
        assertTrue(queue.enqueue(p1).clear().isEmpty)
    }
}
