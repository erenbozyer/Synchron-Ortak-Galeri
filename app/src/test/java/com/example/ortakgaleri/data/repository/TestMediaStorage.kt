package com.example.ortakgaleri.data.repository

import com.example.ortakgaleri.domain.port.MediaStorage

/**
 * In-memory [MediaStorage] used by repository/presentation tests.
 *
 * Packaged locally under `data/repository` so these tests do not depend on
 * helpers declared inside unrelated test suites.
 */
class TestMediaStorage : MediaStorage {
    val objects = LinkedHashMap<String, ByteArray>()
    val uploadCalls = mutableListOf<String>()
    val downloadCalls = mutableListOf<String>()
    var failUploadsForKey: (String) -> Boolean = { false }
    var failDownloads: Boolean = false

    override fun upload(key: String, bytes: ByteArray): String {
        uploadCalls += key
        if (failUploadsForKey(key)) throw IllegalStateException("upload failed: $key")
        objects[key] = bytes.copyOf()
        return key
    }

    override fun download(key: String): ByteArray {
        downloadCalls += key
        if (failDownloads) throw IllegalStateException("download failed: $key")
        return objects[key]?.copyOf() ?: throw NoSuchElementException("missing: $key")
    }

    override fun delete(key: String) {
        objects.remove(key)
    }

    override fun exists(key: String): Boolean = objects.containsKey(key)
}
