package com.example.ortakgaleri.domain.port

import com.example.ortakgaleri.domain.model.MediaItem

/** Result of writing one original file into the device gallery. */
data class GalleryWriteResult(
    /** Platform content URI (`content://media/...`) of the newly created gallery item. */
    val uri: String,
    /** Number of bytes actually written; must equal `bytes.size`. */
    val sizeBytes: Long,
    /** SHA-256 of the written bytes when the platform implementation can compute it. */
    val sha256: String? = null,
)

/**
 * Writes original (unmodified) bytes into the device gallery.
 *
 * Implemented in `:app/platform` by `MediaStoreGalleryWriter`. The contract is
 * byte-preserving: the implementation must not re-encode, resize or strip EXIF.
 * [exif] is supplied separately so the platform can restore metadata that
 * MediaStore cannot infer from the stream.
 */
fun interface GalleryWriter {
    fun write(
        media: MediaItem,
        bytes: ByteArray,
        exif: Map<String, String>,
    ): GalleryWriteResult
}
