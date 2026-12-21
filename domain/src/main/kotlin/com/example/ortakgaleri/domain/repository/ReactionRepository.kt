package com.example.ortakgaleri.domain.repository

import com.example.ortakgaleri.domain.model.Reaction

/** Persistence port for emoji reactions on media (F10). */
interface ReactionRepository {
    /** Upsert by [Reaction.id]. */
    fun save(reaction: Reaction)

    /** All reactions currently attached to [mediaId]; ranking counts them. */
    fun findByMedia(mediaId: String): List<Reaction>

    fun delete(reactionId: String)
}
