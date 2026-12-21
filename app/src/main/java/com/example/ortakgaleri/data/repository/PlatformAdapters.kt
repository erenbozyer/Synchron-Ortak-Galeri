package com.example.ortakgaleri.data.repository

import android.content.ContentResolver
import com.example.ortakgaleri.domain.model.MediaItem
import com.example.ortakgaleri.domain.model.Space
import com.example.ortakgaleri.domain.model.StorageMode
import com.example.ortakgaleri.domain.port.Clock
import com.example.ortakgaleri.domain.port.GalleryWriteResult
import com.example.ortakgaleri.domain.port.GalleryWriter
import com.example.ortakgaleri.domain.port.InviteCodeGenerator
import com.example.ortakgaleri.domain.strategy.StoragePolicy
import com.example.ortakgaleri.domain.strategy.StoragePolicyProvider
import com.example.ortakgaleri.platform.MediaStoreGalleryWriter
import java.security.SecureRandom
import java.time.Instant

/**
 * Adapts the platform [MediaStoreGalleryWriter] to the domain [GalleryWriter] port.
 * Used by [OriginalMediaDownloader]; any platform failure is caught there so the
 * app-folder fallback still delivers the original bytes.
 */
class MediaStoreGalleryWriterAdapter(
    contentResolver: ContentResolver,
    clock: Clock,
) : GalleryWriter {

    private val writer = MediaStoreGalleryWriter(contentResolver = contentResolver, clock = clock)

    override fun write(
        media: MediaItem,
        bytes: ByteArray,
        exif: Map<String, String>,
    ): GalleryWriteResult {
        val result = writer.writeOriginal(
            MediaStoreGalleryWriter.GalleryWriteRequest(
                displayName = media.name,
                mimeType = media.mimeType,
                bytes = bytes,
                dateTaken = media.uploadedAt.takeIf { it != Instant.EPOCH },
            ),
        )
        return GalleryWriteResult(
            uri = result.uri.toString(),
            sizeBytes = result.sizeBytes,
            sha256 = result.sha256,
        )
    }
}

/** Delegates expiry decisions to the policy matching the space's persisted [StorageMode]. */
class ModeAwareStoragePolicy(
    private val provider: StoragePolicyProvider,
) : StoragePolicy {

    override val bucket: String
        get() = provider.policyFor(StorageMode.TEMPORARY).bucket

    override fun expiresAt(uploadedAt: Instant, space: Space): Instant? =
        provider.policyFor(space).expiresAt(uploadedAt, space)

    override fun eventExpiresAt(end: Instant): Instant? =
        provider.policyFor(StorageMode.TEMPORARY).eventExpiresAt(end)
}

/** Cryptographically secure six-digit invite code generator (§10). */
class SecureInviteCodeGenerator(
    private val random: SecureRandom = SecureRandom(),
) : InviteCodeGenerator {
    override fun generate(): String = random.nextInt(1_000_000).toString().padStart(6, '0')
}
