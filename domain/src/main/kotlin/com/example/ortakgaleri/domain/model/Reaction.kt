package com.example.ortakgaleri.domain.model

import java.time.Instant

/**
 * Supported emoji reactions (F10).
 *
 * Shared enum instances already give Flyweight-style intrinsic sharing; no
 * hand-written `ReactionTypeFactory` is needed.
 */
enum class ReactionType(val emoji: String) {
    HEART("❤️"),
    THUMB_UP("👍"),
    LAUGH("😂"),
    WOW("😮"),
    FIRE("🔥"),
    ;

    companion object {
        /** Maps a wire/UI emoji string back to its [ReactionType], or `null` if unknown. */
        fun fromEmoji(emoji: String): ReactionType? = entries.firstOrNull { it.emoji == emoji }
    }
}

/** One emoji reaction left by a member on a media item (F10). */
data class Reaction(
    val id: String,
    val mediaId: String,
    val memberId: String,
    val type: ReactionType,
    val createdAt: Instant,
)
