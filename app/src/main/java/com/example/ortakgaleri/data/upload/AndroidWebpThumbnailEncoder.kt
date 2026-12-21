package com.example.ortakgaleri.data.upload

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

/**
 * Orijinal baytlardan küçük bir önizleme (thumbnail) üreten saf arayüz.
 * Android'e bağımlı varsayılan uygulama [AndroidWebpThumbnailEncoder]'dır; birim testleri sahte
 * (fake) bir encoder ile [ThumbnailUploader]'ı cihazsız test edebilir.
 */
fun interface ThumbnailEncoder {
    /**
     * [originalBytes]'tan en fazla [maxBytes] bayt boyutunda WebP thumbnail üretir.
     * Görsel çözülemiyorsa/üretilemiyorsa `null` döner.
     */
    fun encode(originalBytes: ByteArray, maxBytes: Int): ByteArray?
}

/**
 * Android `BitmapFactory` + WebP sıkıştırma ile ~50 KB hedefleyen thumbnail üretici.
 *
 * - Uzun kenar en fazla [maxDimension] piksele küçültülür.
 * - WebP kalitesi 80'den 30'a 10'ar düşürülür; hâlâ [maxBytes] üstündeyse boyut %70
 *   küçültülüp tekrar denenir (en fazla 4 ölçek turu).
 * - API 30+ `WEBP_LOSSY`; API 29'da (minSdk) eski `WEBP` sabiti kullanılır.
 * - HEIC decode cihaz desteğine bağlıdır (API 29+ genelde destekler); çözülemezse `null`
 *   döner ve [ThumbnailUploader] orijinali yine de yükler.
 */
class AndroidWebpThumbnailEncoder(
    private val maxDimension: Int = 512,
) : ThumbnailEncoder {

    override fun encode(originalBytes: ByteArray, maxBytes: Int): ByteArray? {
        if (maxBytes <= 0 || originalBytes.isEmpty()) return null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(originalBytes, 0, originalBytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            val sample = sampleSize(bounds.outWidth, bounds.outHeight, maxDimension)
            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeByteArray(originalBytes, 0, originalBytes.size, decodeOptions)
                ?: return null

            try {
                var scale = minOf(1f, maxDimension.toFloat() / maxOf(decoded.width, decoded.height))
                repeat(MAX_SCALE_ROUNDS) {
                    val w = maxOf(1, (decoded.width * scale).roundToInt())
                    val h = maxOf(1, (decoded.height * scale).roundToInt())
                    val scaled = if (w == decoded.width && h == decoded.height) {
                        decoded
                    } else {
                        Bitmap.createScaledBitmap(decoded, w, h, true)
                    }
                    try {
                        var quality = START_QUALITY
                        while (quality >= MIN_QUALITY) {
                            val out = ByteArrayOutputStream()
                            val compressed = scaled.compress(webpFormat(), quality, out)
                            if (compressed) {
                                val bytes = out.toByteArray()
                                if (bytes.isNotEmpty() && bytes.size <= maxBytes) {
                                    return bytes
                                }
                            }
                            quality -= QUALITY_STEP
                        }
                    } finally {
                        if (scaled !== decoded && !scaled.isRecycled) scaled.recycle()
                    }
                    scale *= 0.7f
                }
                null
            } finally {
                if (!decoded.isRecycled) decoded.recycle()
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun webpFormat(): Bitmap.CompressFormat =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            @Suppress("DEPRECATION")
            Bitmap.CompressFormat.WEBP
        }

    companion object {
        private const val START_QUALITY = 80
        private const val MIN_QUALITY = 30
        private const val QUALITY_STEP = 10
        private const val MAX_SCALE_ROUNDS = 4

        fun sampleSize(width: Int, height: Int, maxDimension: Int): Int {
            if (width <= 0 || height <= 0 || maxDimension <= 0) return 1
            var sample = 1
            var w = width
            var h = height
            while (maxOf(w, h) / 2 >= maxDimension) {
                w /= 2
                h /= 2
                sample *= 2
            }
            return sample
        }
    }
}
