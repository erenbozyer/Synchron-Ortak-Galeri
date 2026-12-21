package com.example.ortakgaleri.data.upload

import com.example.ortakgaleri.domain.port.ExifReader
import com.example.ortakgaleri.domain.port.MediaUploadResult
import com.example.ortakgaleri.domain.port.MediaUploader
import com.example.ortakgaleri.domain.port.UploadRequest

/**
 * Dekoratör: yükleme anında [ExifReader] ile orijinal baytlardan EXIF okur ve sonuca ekler.
 *
 * Orijinal dosya baytlarına dokunulmaz; EXIF zaten dosyanın içindedir. Okuma başarısız olursa
 * yükleme engellenmez, EXIF boş map olarak kalır.
 */
class ExifExtractingUploader(
    private val inner: MediaUploader,
    private val exifReader: ExifReader,
) : MediaUploader {

    override fun upload(request: UploadRequest): MediaUploadResult {
        val exif: Map<String, String> = try {
            exifReader.read(request.bytes)
        } catch (_: Throwable) {
            emptyMap()
        }
        val result = inner.upload(request)
        return result.copy(exif = exif)
    }
}
