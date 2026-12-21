package com.example.ortakgaleri.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class ReactionTest {

    @Test
    fun reactionTypesExposeDistinctNonBlankEmojis() {
        val types = ReactionType.entries
        assertTrue(types.isNotEmpty())
        assertTrue(types.all { it.emoji.isNotBlank() })
        assertEquals(types.size, types.map { it.emoji }.toSet().size)
    }

    @Test
    fun fromEmojiResolvesKnownTypeAndRejectsUnknown() {
        for (type in ReactionType.entries) {
            assertEquals(type, ReactionType.fromEmoji(type.emoji))
        }
        assertNull(ReactionType.fromEmoji("not-an-emoji"))
    }

    @Test
    fun reactionCarriesMediaMemberTypeAndTimestamp() {
        val at = Instant.parse("2026-10-05T14:30:00Z")
        val reaction = Reaction(
            id = "r1",
            mediaId = "m1",
            memberId = "u1",
            type = ReactionType.HEART,
            createdAt = at,
        )

        assertEquals("r1", reaction.id)
        assertEquals("m1", reaction.mediaId)
        assertEquals("u1", reaction.memberId)
        assertEquals(ReactionType.HEART, reaction.type)
        assertEquals("❤️", reaction.type.emoji)
        assertEquals(at, reaction.createdAt)
    }
}
