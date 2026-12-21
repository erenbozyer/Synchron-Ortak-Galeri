package com.example.ortakgaleri.domain.strategy

import com.example.ortakgaleri.domain.model.EventSpace
import com.example.ortakgaleri.domain.model.FolderSpace
import com.example.ortakgaleri.domain.model.Space
import java.time.Duration
import java.time.Instant

/**
 * Time-limited storage (F3).
 *
 * - Folder media: `uploadedAt + 72 hours`.
 * - Event room media: `event end + 24 hours`.
 */
class TemporaryPolicy : StoragePolicy {

    override val bucket: String = BUCKET

    override fun expiresAt(uploadedAt: Instant, space: Space): Instant? = when (space) {
        is FolderSpace -> uploadedAt.plus(FOLDER_TTL)
        is EventSpace -> eventExpiresAt(space.schedule.end)
    }

    override fun eventExpiresAt(end: Instant): Instant? = end.plus(EVENT_GRACE)

    companion object {
        const val BUCKET: String = "temporary"
        val FOLDER_TTL: Duration = Duration.ofHours(72)
        val EVENT_GRACE: Duration = Duration.ofHours(24)
    }
}
