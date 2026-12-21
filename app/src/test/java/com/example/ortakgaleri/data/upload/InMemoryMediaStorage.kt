package com.example.ortakgaleri.data.upload

import com.example.ortakgaleri.domain.port.MediaStorage

/**
 * JVM birim testleri için bellek içi [MediaStorage].
 *
 * Ayrı bir dosyada tutulur: `OriginalMediaProxyTest` gibi başka paketlerdeki testler de bu
 * yardımcıyı doğrudan kullanabilir; test sınıfının bulunduğu dosyaya bağımlı değildir.
 * `upload` aynı anahtara upsert yapar ve baytların savunmacı kopyasını saklar.
 */
class InMemoryMediaStorage : MediaStorage {
    val objects: MutableMap<String, ByteArray> = LinkedHashMap()
    val uploadCalls: MutableList<String> = mutableListOf()
    val downloadCalls: MutableList<String> = mutableListOf()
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
