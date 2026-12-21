package com.example.ortakgaleri.data.upload

import java.security.MessageDigest

/** İçerik hash yardımcıları (yükleme idempotency/doğrulama ve önbellek için tek yer). */
object Hashing {
    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }
}
