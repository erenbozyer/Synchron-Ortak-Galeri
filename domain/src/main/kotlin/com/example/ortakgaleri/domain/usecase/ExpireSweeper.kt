package com.example.ortakgaleri.domain.usecase

import com.example.ortakgaleri.domain.model.Event
import com.example.ortakgaleri.domain.model.MediaItem
import com.example.ortakgaleri.domain.model.Space
import com.example.ortakgaleri.domain.port.Clock
import com.example.ortakgaleri.domain.port.MediaStorage
import com.example.ortakgaleri.domain.repository.MediaRepository
import com.example.ortakgaleri.domain.strategy.StoragePolicy

/**
 * Deletes files whose expiry instant, as decided solely by [StoragePolicy.expiresAt],
 * has been reached (K-1).
 *
 * The sweeper never looks at event state itself: a [PermanentArchive] policy
 * returns `null` for every file, so nothing is ever deleted and permanent-archive
 * events never become `Expired`.
 */
class ExpireSweeper(
    private val clock: Clock,
    private val mediaRepository: MediaRepository,
    private val storage: MediaStorage,
    private val policy: StoragePolicy,
) {

    /** Sweeps all media belonging to [space]. Returns the number of deleted items. */
    fun sweep(space: Space): Int {
        val now = clock.now()
        var deleted = 0
        for (media in mediaRepository.findBySpace(space.id)) {
            val expiresAt = policy.expiresAt(media.uploadedAt, space) ?: continue
            if (!now.isBefore(expiresAt)) {
                deleteMedia(media)
                deleted++
            }
        }
        return deleted
    }

    /** Sweeps every given space. Returns the total number of deleted items. */
    fun sweepAll(spaces: List<Space>): Int = spaces.sumOf { sweep(it) }

    private fun deleteMedia(media: MediaItem) {
        if (media.storageKey.isNotEmpty()) {
            storage.delete(media.storageKey)
        }
        if (media.thumbnailKey != null) {
            storage.delete(media.thumbnailKey)
        }
        mediaRepository.delete(media.id)
    }
}
