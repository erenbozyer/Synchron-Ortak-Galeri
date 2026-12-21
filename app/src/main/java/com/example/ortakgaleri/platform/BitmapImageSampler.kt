package com.example.ortakgaleri.platform

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.example.ortakgaleri.domain.model.LumaMatrix
import com.example.ortakgaleri.domain.model.MediaItem
import com.example.ortakgaleri.domain.port.ImageSampler
import com.example.ortakgaleri.domain.port.MediaStorage

/**
 * [ImageSampler] portunun Android/Bitmap uygulaması (F9 esnek faz kalite kontrolleri için).
 *
 * Orijinal baytları [MediaStorage] üzerinden `media.storageKey` ile indirir, `BitmapFactory` ile
 * çözer (API 29+ HEIC desteği cihaza bağlı), kare ortadan kırpar ve `targetSize × targetSize`
 * gri tonlamalı [LumaMatrix] üretir. `Bitmap` domain'e sızmaz.
 *
 * Not: Bu sınıf JVM birim testinde doğrudan çalışmaz (Android Bitmap gerekir); saf luma
 * dönüşümü [lumaFromArgb] fonksiyonuyla test edilebilir.
 */
class BitmapImageSampler(
    private val storage: MediaStorage,
) : ImageSampler {

    override fun luma(media: MediaItem, targetSize: Int): LumaMatrix {
        require(targetSize > 0) { "targetSize must be > 0" }
        val bytes = storage.download(media.storageKey)

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IllegalStateException("Görsel çözülemedi: key=${media.storageKey}")
        }

        val sample = calculateInSampleSize(bounds.outWidth, bounds.outHeight, targetSize)
        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOptions)
            ?: throw IllegalStateException("Görsel decode edilemedi: key=${media.storageKey}")

        val cropped: Bitmap
        val square = minOf(decoded.width, decoded.height)
        val x = (decoded.width - square) / 2
        val y = (decoded.height - square) / 2
        cropped = if (decoded.width == decoded.height) {
            decoded
        } else {
            Bitmap.createBitmap(decoded, x, y, square, square)
        }

        val scaled: Bitmap = if (cropped.width == targetSize && cropped.height == targetSize) {
            cropped
        } else {
            Bitmap.createScaledBitmap(cropped, targetSize, targetSize, true)
        }

        try {
            val pixels = IntArray(targetSize * targetSize)
            scaled.getPixels(pixels, 0, targetSize, 0, 0, targetSize, targetSize)
            return LumaMatrix(targetSize, targetSize, lumaFromArgb(pixels))
        } finally {
            if (scaled !== cropped && !scaled.isRecycled) scaled.recycle()
            if (cropped !== decoded && !cropped.isRecycled) cropped.recycle()
            if (!decoded.isRecycled) decoded.recycle()
        }
    }

    companion object {
        /**
         * `inSampleSize` (2'nin kuvveti): çözülen görselin kısa kenarı en az [targetSize]
         * olacak şekilde küçültür (kalite kaybını sınırlar).
         */
        fun calculateInSampleSize(width: Int, height: Int, targetSize: Int): Int {
            if (width <= 0 || height <= 0 || targetSize <= 0) return 1
            var sample = 1
            var w = width
            var h = height
            while ((w / 2) >= targetSize && (h / 2) >= targetSize) {
                w /= 2
                h /= 2
                sample *= 2
            }
            return sample
        }

        /** ARGB piksellerinden BT.601 luma (0..255) üretir. */
        fun lumaFromArgb(pixels: IntArray): DoubleArray = DoubleArray(pixels.size) { i ->
            val p = pixels[i]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            0.299 * r + 0.587 * g + 0.114 * b
        }
    }
}
