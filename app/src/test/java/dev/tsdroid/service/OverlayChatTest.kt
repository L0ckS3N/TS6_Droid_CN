package dev.tsdroid.service

import dev.tsdroid.data.IncomingPoke
import dev.tslib.Event
import org.junit.Assert.*
import org.junit.Test

class OverlayChatTest {
    private fun message(target: String, text: String = "hi") = Event(
        "text_message",
        mapOf("sender_id" to 7L, "sender_name" to "Alice", "message" to text, "target" to target),
    )

    @Test fun showsPrivateAndChannelMessagesNewestFirst() {
        val chat = OverlayChat().receive(message("channel"), 1, false)
            .receive(message("private"), 1, false)
        assertEquals(listOf(true, false), chat.messages.map { it.privateChat })
        assertEquals(listOf(OverlayMessageKind.Private, OverlayMessageKind.Channel), chat.messages.map { it.kind })
        assertEquals(2, chat.unread)
        assertEquals(0, chat.receive(message("private"), 1, true).unread)
    }

    @Test fun ignoresEchoesAndMalformedEvents() {
        val chat = OverlayChat()
        assertSame(chat, chat.receive(message("private"), 7, false))
        assertSame(chat, chat.receive(message("server"), 1, false))
        assertSame(chat, chat.receive(message("channel", " "), 1, false))
        assertSame(chat, chat.receive(Event("text_message", emptyMap()), 1, false))
    }

    @Test fun limitsPreviewMemoryIndependentlyOfBadge() {
        var chat = OverlayChat()
        repeat(60) { chat = chat.receive(message("channel", "$it" + "x".repeat(1000)), 1, false) }
        assertEquals(60, chat.unread)
        assertEquals(50, chat.messages.size)
        assertTrue(chat.messages.last().text.startsWith("10"))
        assertEquals(512, chat.messages.first().text.length)
    }

    @Test fun receivesPokesIntoOverlayChatWithUnreadAndReadingSemantics() {
        val poke = IncomingPoke(id = 1L, pokerId = 9, pokerName = "Bob", message = "上号了", timestamp = 100L)
        val chat = OverlayChat()
            .receive(message("channel", "hello"), myId = 1, reading = false)
            .receivePoke(poke, myId = 1, senderFallback = "User #9", emptyTextFallback = "Poked you", reading = false)

        assertEquals(2, chat.unread)
        assertEquals(2, chat.messages.size)
        assertEquals(OverlayMessage("Bob", "上号了", OverlayMessageKind.Poke), chat.messages.first())
        assertTrue(chat.messages.first().privateChat)

        val readChat = chat.receivePoke(
            poke.copy(id = 2L, message = ""),
            myId = 1,
            senderFallback = "User #9",
            emptyTextFallback = "Poked you",
            reading = true,
        )
        assertEquals(0, readChat.unread)
        assertEquals("Poked you", readChat.messages.first().text)
    }

    @Test fun pokeFallsBackForMissingNameAndAllowsServerQueryWhileIgnoringSelf() {
        val base = OverlayChat()
        val selfPoke = IncomingPoke(id = 1L, pokerId = 1, pokerName = "Me", message = "hi", timestamp = 10L)
        assertSame(
            base,
            base.receivePoke(selfPoke, myId = 1, senderFallback = "Unknown", emptyTextFallback = "Poked", reading = false),
        )

        val serverQueryPoke = IncomingPoke(id = 2L, pokerId = 0, pokerName = "", message = "   ", timestamp = 20L)
        val next = base.receivePoke(
            serverQueryPoke,
            myId = 1,
            senderFallback = "Unknown",
            emptyTextFallback = "Poked you",
            reading = false,
        )
        assertEquals(1, next.unread)
        assertEquals(OverlayMessage("Unknown", "Poked you", OverlayMessageKind.Poke), next.messages.single())
    }
}
