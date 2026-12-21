package com.example.ortakgaleri.domain.repository

import com.example.ortakgaleri.domain.model.MediaItem

/**
 * Persistence port for media metadata. Saving an existing id must upsert
 * (idempotent upload: the same client-generated mediaId never creates duplicates).
 */
interface MediaRepository {
    fun save(media: MediaItem, spaceId: String)
    fun findById(mediaId: String): MediaItem?
    fun findBySpace(spaceId: String): List<MediaItem>
    fun delete(mediaId: String)
}
