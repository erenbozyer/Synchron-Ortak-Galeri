package com.example.ortakgaleri.domain.port

/**
 * Reads EXIF tags from the original file bytes without modifying them.
 * Implemented by `ExifInterfaceReader` in `:app/platform`.
 * Returns tag name -> value; missing metadata yields an empty map.
 */
fun interface ExifReader {
    fun read(bytes: ByteArray): Map<String, String>
}
