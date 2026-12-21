package com.example.ortakgaleri.data.repository

import com.example.ortakgaleri.domain.model.Album

/**
 * Demo-level folder join codes.
 *
 * No extra persistence: the six-digit code is derived deterministically from the
 * album id, so the same folder shows and accepts the same code across sessions
 * (and after a process restart). At demo scale a hash collision between two ids
 * is possible; the first matching folder wins.
 */
class FolderCodeStore {

    /** Six ASCII digits, stable for a given [folderId]. */
    fun codeFor(folderId: String): String =
        ((folderId.hashCode().toLong() and 0xFFFFFFFFL) % MODULUS).toString().padStart(LENGTH, '0')

    /** Returns the folder whose code equals [code], or `null` for an unknown code. */
    fun resolve(code: String, albums: List<Album>): Album? =
        albums.firstOrNull { codeFor(it.id) == code }

    private companion object {
        const val MODULUS = 1_000_000L
        const val LENGTH = 6
    }
}
