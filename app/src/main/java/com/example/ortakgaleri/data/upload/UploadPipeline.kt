package com.example.ortakgaleri.data.upload

import com.example.ortakgaleri.domain.port.ExifReader
import com.example.ortakgaleri.domain.port.MediaStorage
import com.example.ortakgaleri.domain.port.MediaUploader

/**
 * Decorator zincirini yol haritasındaki sırayla kurar:
 *
 * `ThumbnailUploader(ExifExtractingUploader(ChecksumUploader(RawUploader(storage))))`
 *
 * Bilinçli olarak `RetryUploader` YOKTUR; retry yalnızca WorkManager (`Result.retry()` +
 * deneme sınırı) tarafından yapılır.
 */
object UploadPipeline {

    const val MAX_THUMBNAIL_BYTES: Int = ThumbnailUploader.DEFAULT_MAX_THUMBNAIL_BYTES

    fun build(
        storage: MediaStorage,
        exifReader: ExifReader,
        thumbnailEncoder: ThumbnailEncoder,
        maxThumbnailBytes: Int = MAX_THUMBNAIL_BYTES,
    ): MediaUploader {
        val raw: MediaUploader = RawUploader(storage)
        val checksum: MediaUploader = ChecksumUploader(raw)
        val exif: MediaUploader = ExifExtractingUploader(checksum, exifReader)
        return ThumbnailUploader(
            inner = exif,
            encoder = thumbnailEncoder,
            storage = storage,
            maxThumbnailBytes = maxThumbnailBytes,
        )
    }
}
