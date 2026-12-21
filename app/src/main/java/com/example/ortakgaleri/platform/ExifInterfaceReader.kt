package com.example.ortakgaleri.platform

import android.content.ContentResolver
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.example.ortakgaleri.domain.port.ExifReader

/**
 * AndroidX ExifInterface tabanlı [ExifReader] uygulaması.
 *
 * Orijinal baytları DEĞİŞTİRMEZ; yalnızca okur. Domain'e `androidx.*` sızmaz.
 * `read(bytes)` portu sözleşmesini uygular; `readFromUri` ek olarak API 29+
 * MediaStore URI'lerinde `ACCESS_MEDIA_LOCATION` + `MediaStore.setRequireOriginal()`
 * yolunu dener ve başarısız olursa (izin yok / MediaStore olmayan Photo Picker URI'si)
 * düz URI'ye düşer.
 *
 * Spike S1 (T1b.1) cihazda doğrulanmadı: `setRequireOriginal` + `ACCESS_MEDIA_LOCATION`
 * kombinasyonunun GPS/DateTimeOriginal sonuçları `docs/spikes/mediastore.md` §3'te bekliyor.
 */
class ExifInterfaceReader : ExifReader {

    override fun read(bytes: ByteArray): Map<String, String> = try {
        readStream(bytes.inputStream())
    } catch (_: Throwable) {
        emptyMap()
    }

    /** Ham EXIF etiketlerini [bytes] üzerinden okur; hata durumunda boş map. */
    fun readWithDiagnostics(bytes: ByteArray): ExifReadOutcome = try {
        ExifReadOutcome(metadata = readStream(bytes.inputStream()), error = null)
    } catch (t: Throwable) {
        ExifReadOutcome(metadata = emptyMap(), error = t.message ?: t.javaClass.simpleName)
    }

    /**
     * Bir `content://` URI'sinden EXIF okur. [preferOriginal] true ve API 29+ ise önce
     * `MediaStore.setRequireOriginal(uri)` denenir; SecurityException/IllegalArgumentException
     * veya okuma hatasında düz URI denenir.
     */
    fun readFromUri(
        contentResolver: ContentResolver,
        uri: Uri,
        preferOriginal: Boolean = true,
    ): ExifUriReadResult {
        var requireOriginalError: String? = null
        if (preferOriginal && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val originalUri: Uri? = try {
                MediaStore.setRequireOriginal(uri)
            } catch (t: Throwable) {
                requireOriginalError = "${t.javaClass.simpleName}: ${t.message}"
                null
            }
            if (originalUri != null) {
                val attempt = readUriStream(contentResolver, originalUri)
                if (attempt.error == null) {
                    return ExifUriReadResult(
                        metadata = attempt.metadata,
                        usedRequireOriginal = true,
                        error = null,
                    )
                }
                requireOriginalError = attempt.error
            }
        }
        val plain = readUriStream(contentResolver, uri)
        return ExifUriReadResult(
            metadata = plain.metadata,
            usedRequireOriginal = false,
            error = plain.error ?: requireOriginalError,
        )
    }

    private fun readUriStream(contentResolver: ContentResolver, uri: Uri): ExifReadOutcome = try {
        val stream = contentResolver.openInputStream(uri)
            ?: return ExifReadOutcome(emptyMap(), "openInputStream null: $uri")
        val metadata = stream.use { readStream(it) }
        ExifReadOutcome(metadata, null)
    } catch (t: Throwable) {
        ExifReadOutcome(emptyMap(), "${t.javaClass.simpleName}: ${t.message}")
    }

    private fun readStream(stream: java.io.InputStream): Map<String, String> {
        val exif = ExifInterface(stream)
        val out = LinkedHashMap<String, String>()

        fun put(tag: String, value: String? = exif.getAttribute(tag)) {
            if (!value.isNullOrBlank()) out[tag] = value
        }

        val tags = listOf(
            ExifInterface.TAG_DATETIME_ORIGINAL,
            ExifInterface.TAG_DATETIME_DIGITIZED,
            ExifInterface.TAG_DATETIME,
            ExifInterface.TAG_OFFSET_TIME_ORIGINAL,
            ExifInterface.TAG_GPS_LATITUDE,
            ExifInterface.TAG_GPS_LATITUDE_REF,
            ExifInterface.TAG_GPS_LONGITUDE,
            ExifInterface.TAG_GPS_LONGITUDE_REF,
            ExifInterface.TAG_GPS_ALTITUDE,
            ExifInterface.TAG_GPS_ALTITUDE_REF,
            ExifInterface.TAG_MAKE,
            ExifInterface.TAG_MODEL,
            ExifInterface.TAG_LENS_MODEL,
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.TAG_IMAGE_WIDTH,
            ExifInterface.TAG_IMAGE_LENGTH,
            ExifInterface.TAG_F_NUMBER,
            ExifInterface.TAG_EXPOSURE_TIME,
            ExifInterface.TAG_FOCAL_LENGTH,
            ExifInterface.TAG_WHITE_BALANCE,
            ExifInterface.TAG_FLASH,
            // ISO sabiti sürümler arasında değiştiği için literal etiket adı kullanılır.
            "ISOSpeedRatings",
        )
        for (tag in tags) {
            put(tag)
        }

        // GPS'i ayrıca ondalık derece olarak ekle (harita/sıralama için kolay tüketim).
        val latLong: DoubleArray? = try {
            exif.latLong
        } catch (_: Throwable) {
            null
        }
        if (latLong != null && latLong.size == 2) {
            out[KEY_GPS_LATITUDE_DEGREES] = String.format(java.util.Locale.US, "%.6f", latLong[0])
            out[KEY_GPS_LONGITUDE_DEGREES] = String.format(java.util.Locale.US, "%.6f", latLong[1])
        }
        return out
    }

    data class ExifReadOutcome(
        val metadata: Map<String, String>,
        val error: String?,
    )

    data class ExifUriReadResult(
        val metadata: Map<String, String>,
        val usedRequireOriginal: Boolean,
        val error: String?,
    )

    companion object {
        const val KEY_GPS_LATITUDE_DEGREES = "GPSLatitudeDegrees"
        const val KEY_GPS_LONGITUDE_DEGREES = "GPSLongitudeDegrees"
    }
}
