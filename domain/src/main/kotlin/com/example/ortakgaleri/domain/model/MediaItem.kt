package com.example.ortakgaleri.domain.model

import java.time.Instant

/**
 * Leaf node of the gallery tree (Composite pattern). Immutable value object.
 *
 * The metadata fields mirror what the upload pipeline (Decorator) produces;
 * defaults keep construction convenient in tests.
 */
data class MediaItem(
    override val id: String,
    override val name: String,
    val sizeBytes: Long,
    val mimeType: String = "image/jpeg",
    val storageKey: String = "",
    val thumbnailKey: String? = null,
    val uploadedAt: Instant = Instant.EPOCH,
    val uploadedBy: String? = null,
    val spaceId: String? = null,
    val width: Int = 0,
    val height: Int = 0,
    val sha256: String? = null,
    /** EXIF metadata extracted at upload time. The original file bytes are never modified. */
    val exif: Map<String, String> = emptyMap(),
) : GalleryNode {

    init {
        require(sizeBytes >= 0) { "sizeBytes must not be negative" }
    }

    override fun mediaCount(): Int = 1

    override fun totalSizeBytes(): Long = sizeBytes
}
