package com.example.ortakgaleri.domain.strategy

import com.example.ortakgaleri.domain.model.Space
import java.time.Instant

/**
 * Permanent storage (F3): files never expire and event rooms never become
 * [com.example.ortakgaleri.domain.state.Expired] (K-1).
 */
class PermanentArchive : StoragePolicy {

    override val bucket: String = BUCKET

    override fun expiresAt(uploadedAt: Instant, space: Space): Instant? = null

    override fun eventExpiresAt(end: Instant): Instant? = null

    companion object {
        const val BUCKET: String = "permanent"
    }
}
