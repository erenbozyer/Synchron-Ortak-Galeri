package com.example.ortakgaleri.data.repository

import com.example.ortakgaleri.data.proxy.OriginalMediaProxy
import com.example.ortakgaleri.domain.model.MediaItem
import com.example.ortakgaleri.domain.port.GalleryWriter
import java.io.File

/** Where one original download ended up. */
data class DownloadedOriginal(
    /** Platform URI when written through MediaStore, or absolute path of the fallback file. */
    val location: String,
    /** True when the device gallery ([GalleryWriter]) accepted the write. */
    val viaGallery: Boolean,
    val sizeBytes: Long,
)

/**
 * Downloads the original bytes of [MediaItem] through [OriginalMediaProxy]
 * (cache + SHA-256 verification) and exports them:
 *  1. Preferred: [GalleryWriter] (MediaStore, unmodified original bytes).
 *  2. Fallback (roadmap G2.2): write into the app's own download folder using
 *     `.part` + atomic rename when MediaStore is unavailable or fails.
 */
class OriginalMediaDownloader(
    private val proxy: OriginalMediaProxy,
    private val galleryWriter: GalleryWriter?,
    private val fallbackDir: File,
) {
    suspend fun download(media: MediaItem): DownloadedOriginal {
        val bytes = proxy.original(media)

        val writer = galleryWriter
        if (writer != null) {
            val galleryResult = runCatching { writer.write(media, bytes, media.exif) }.getOrNull()
            if (galleryResult != null) {
                return DownloadedOriginal(
                    location = galleryResult.uri,
                    viaGallery = true,
                    sizeBytes = galleryResult.sizeBytes,
                )
            }
        }

        val target = File(fallbackDir, safeFileName(media))
        writeRepositoryFileAtomically(target, bytes)
        return DownloadedOriginal(
            location = target.absolutePath,
            viaGallery = false,
            sizeBytes = bytes.size.toLong(),
        )
    }

    private fun safeFileName(media: MediaItem): String {
        val base = media.name
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .trim('.')
            .ifEmpty { "media" }
            .take(80)
        val prefix = media.id
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .trim('.')
            .take(24)
            .ifEmpty { "item" }
        val hasExtension = base.contains('.')
        val withExt = if (hasExtension) base else "$base.bin"
        return "${prefix}_$withExt"
    }
}
