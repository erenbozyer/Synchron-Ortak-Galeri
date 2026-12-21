package com.example.ortakgaleri.data.backend.localdisk

import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Base64

/**
 * Encodes arbitrary strings (space ids, media ids, topics, payloads) into safe file names
 * so that LocalDisk storage never depends on characters being valid in a path.
 */
internal object DiskCodec {
    private val encoder: Base64.Encoder = Base64.getUrlEncoder().withoutPadding()
    private val decoder: Base64.Decoder = Base64.getUrlDecoder()

    fun encode(value: String): String = encoder.encodeToString(value.toByteArray(Charsets.UTF_8))

    fun decode(value: String): String = String(decoder.decode(value), Charsets.UTF_8)
}

/**
 * Writes via a `*.part` sibling and renames it into place, so a crash mid-write never
 * leaves a half-written object under the final name (§5: `.part` + rename).
 */
internal fun writeAtomically(target: File, bytes: ByteArray) {
    val parent = target.parentFile ?: throw IOException("No parent directory for $target")
    if (!parent.exists() && !parent.mkdirs() && !parent.exists()) {
        throw IOException("Cannot create directory $parent")
    }
    val part = File(parent, "${target.name}.part")
    part.writeBytes(bytes)
    val source = part.toPath()
    val destination = target.toPath()
    try {
        Files.move(source, destination, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    } catch (_: AtomicMoveNotSupportedException) {
        Files.move(source, destination, StandardCopyOption.REPLACE_EXISTING)
    }
}

/** Parses `key=value` lines into a map; malformed lines are ignored. */
internal fun parseKeyValueLines(text: String): Map<String, String> =
    text.lineSequence()
        .filter { it.isNotBlank() }
        .mapNotNull { line ->
            val separator = line.indexOf('=')
            if (separator <= 0) null else line.substring(0, separator) to line.substring(separator + 1)
        }
        .toMap()
