package com.example.ortakgaleri.data.repository

import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Base64

/**
 * Small, dependency-free codec used by the file-backed repository adapters.
 * Fields are base64url encoded so tabs/newlines in names never corrupt a record.
 */
internal object RepositoryCodec {
    private val encoder: Base64.Encoder = Base64.getUrlEncoder().withoutPadding()
    private val decoder: Base64.Decoder = Base64.getUrlDecoder()

    fun encode(value: String): String =
        encoder.encodeToString(value.toByteArray(Charsets.UTF_8))

    fun decode(value: String): String =
        String(decoder.decode(value), Charsets.UTF_8)

    fun encodeNullable(value: String?): String = value?.let(::encode) ?: ""

    fun decodeNullable(value: String): String? =
        if (value.isEmpty()) null else decode(value)

    fun encodeFields(vararg fields: String): String = fields.joinToString("\t")

    fun decodeFields(line: String, expected: Int): List<String>? {
        val parts = line.split('\t')
        return parts.takeIf { it.size == expected }
    }

    fun encodeInt(value: Int): String = encode(value.toString())

    fun decodeInt(value: String): Int = decode(value).toInt()

    fun encodeLong(value: Long): String = encode(value.toString())

    fun decodeLong(value: String): Long = decode(value).toLong()
}

/** Writes via `<name>.part` + atomic rename so a crash never leaves a half-written file. */
internal fun writeRepositoryFileAtomically(target: File, bytes: ByteArray) {
    val parent = target.parentFile ?: throw IOException("No parent directory for $target")
    if (!parent.exists() && !parent.mkdirs() && !parent.exists()) {
        throw IOException("Cannot create directory $parent")
    }
    val part = File(parent, "${target.name}.part")
    part.writeBytes(bytes)
    try {
        Files.move(
            part.toPath(),
            target.toPath(),
            StandardCopyOption.REPLACE_EXISTING,
            StandardCopyOption.ATOMIC_MOVE,
        )
    } catch (_: AtomicMoveNotSupportedException) {
        Files.move(part.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }
}

internal fun readRepositoryLines(file: File): List<String> =
    if (!file.isFile) emptyList() else file.readLines(Charsets.UTF_8).filter { it.isNotBlank() }
