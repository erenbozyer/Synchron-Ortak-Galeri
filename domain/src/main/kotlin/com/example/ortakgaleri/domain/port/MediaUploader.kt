package com.example.ortakgaleri.domain.port

import java.time.Instant

/** Immutable input for one upload through the decorator chain. */
data class UploadRequest(
    val mediaId: String,
    val spaceId: String,
    val name: String,
    val mimeType: String,
    val uploadedBy: String?,
    val uploadedAt: Instant,
    val bytes: ByteArray,
)

/** Result produced by the upload decorator chain for one original file. */
data class MediaUploadResult(
    val mediaId: String,
    val storageKey: String,
    val sizeBytes: Long,
    val sha256: String? = null,
    val exif: Map<String, String> = emptyMap(),
    val thumbnailBytes: ByteArray? = null,
    val thumbnailKey: String? = null,
)

/**
 * Single upload interface (Decorator pattern, core + decorators in `:app/data/upload`):
 * `ThumbnailUploader(ExifExtractingUploader(ChecksumUploader(RawUploader(storage))))`.
 * No retry decorator; retry lives only in WorkManager.
 */
fun interface MediaUploader {
    fun upload(request: UploadRequest): MediaUploadResult
}
