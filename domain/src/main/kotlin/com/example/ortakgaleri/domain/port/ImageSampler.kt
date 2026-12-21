package com.example.ortakgaleri.domain.port

import com.example.ortakgaleri.domain.model.LumaMatrix
import com.example.ortakgaleri.domain.model.MediaItem

/**
 * Samples an image into a pure [LumaMatrix] (flexible phase, F9).
 * Implemented by `BitmapImageSampler` in `:app/platform`; no Bitmap leaks here.
 */
fun interface ImageSampler {
    fun luma(media: MediaItem, targetSize: Int): LumaMatrix
}
