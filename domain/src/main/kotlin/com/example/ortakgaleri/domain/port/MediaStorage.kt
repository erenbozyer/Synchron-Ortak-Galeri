package com.example.ortakgaleri.domain.port

/**
 * Binary object store port. Implemented by the backend families
 * (`InMemoryBackendFactory`, `LocalDiskBackendFactory`, optional Supabase).
 */
interface MediaStorage {
    /** Stores [bytes] under [key] (upsert) and returns the stored key. */
    fun upload(key: String, bytes: ByteArray): String

    /** Returns the stored bytes for [key]; throws when the key does not exist. */
    fun download(key: String): ByteArray

    /** Deletes the object stored at [key] (no-op if missing). */
    fun delete(key: String)

    fun exists(key: String): Boolean
}
