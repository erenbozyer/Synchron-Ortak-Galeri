package com.example.ortakgaleri.data.repository

import com.example.ortakgaleri.domain.model.Album
import com.example.ortakgaleri.domain.model.GalleryNode
import com.example.ortakgaleri.domain.model.MediaItem
import com.example.ortakgaleri.domain.repository.GalleryRepository
import java.io.File
import java.time.Instant

/**
 * File-backed [GalleryRepository] adapter.
 *
 * Albums are persisted as a token-per-album TSV file (`repository/gallery.tsv`).
 * Only the persistence adapter knows about the file format; the domain keeps
 * working with immutable [Album] snapshots. A new adapter pointing at the same
 * directory sees every saved album (survives process death / second session).
 */
class LocalGalleryRepository(
    private val rootDir: File,
) : GalleryRepository {

    private val lock = Any()
    private val file: File get() = File(rootDir, FILE_NAME)
    private val albums = LinkedHashMap<String, Album>()

    init {
        load()
    }

    override fun findAlbum(albumId: String): Album? = synchronized(lock) { albums[albumId] }

    override fun rootAlbums(): List<Album> = synchronized(lock) {
        val childIds = HashSet<String>()
        fun collectChildren(node: GalleryNode) {
            if (node is Album) {
                for (child in node.children) {
                    if (child is Album) childIds.add(child.id)
                    collectChildren(child)
                }
            }
        }
        albums.values.forEach(::collectChildren)
        albums.values
            .filter { it.id !in childIds }
            .sortedBy { it.id }
    }

    override fun saveAlbum(album: Album) = synchronized(lock) {
        albums[album.id] = album
        persist()
    }

    override fun deleteAlbum(albumId: String) = synchronized(lock) {
        albums.remove(albumId)
        val ids = albums.keys.toList()
        for (id in ids) {
            val album = albums[id] ?: continue
            val filtered = album.children.filterNot { it is Album && it.id == albumId }
            if (filtered.size != album.children.size) {
                albums[id] = album.withChildren(filtered)
            }
        }
        persist()
    }

    private fun load() = synchronized(lock) {
        albums.clear()
        for (line in readRepositoryLines(file)) {
            val tokens = line.trim().split(' ').filter { it.isNotEmpty() }
            if (tokens.isEmpty()) continue
            val parsed = runCatching { GalleryNodeTokenizer.decode(tokens) }.getOrNull()
            if (parsed is Album) albums[parsed.id] = parsed
        }
    }

    private fun persist() = synchronized(lock) {
        val text = albums.values.joinToString(separator = "\n") { album ->
            GalleryNodeTokenizer.encode(album).joinToString(" ")
        }
        writeRepositoryFileAtomically(file, text.toByteArray(Charsets.UTF_8))
    }

    private companion object {
        const val FILE_NAME = "gallery.tsv"
    }
}

/** Prefix token codec for album trees; handles both album and media leaves. */
internal object GalleryNodeTokenizer {

    fun encode(node: GalleryNode): List<String> = when (node) {
        is Album -> buildList {
            add("A")
            add(RepositoryCodec.encode(node.id))
            add(RepositoryCodec.encode(node.name))
            add(node.children.size.toString())
            node.children.forEach { child -> addAll(encode(child)) }
        }
        is MediaItem -> buildList {
            add("M")
            add(RepositoryCodec.encode(node.id))
            add(RepositoryCodec.encode(node.name))
            add(node.sizeBytes.toString())
            add(RepositoryCodec.encode(node.mimeType))
            add(RepositoryCodec.encode(node.storageKey))
            add(RepositoryCodec.encodeNullable(node.thumbnailKey))
            add(RepositoryCodec.encode(node.uploadedAt.toString()))
            add(RepositoryCodec.encodeNullable(node.uploadedBy))
            add(RepositoryCodec.encodeNullable(node.spaceId))
            add(node.width.toString())
            add(node.height.toString())
            add(RepositoryCodec.encodeNullable(node.sha256))
            add(node.exif.size.toString())
            node.exif.forEach { (key, value) ->
                add(RepositoryCodec.encode(key))
                add(RepositoryCodec.encode(value))
            }
        }
        else -> error("Unsupported GalleryNode type: ${node::class.java.name}")
    }

    fun decode(tokens: List<String>): GalleryNode {
        var cursor = 0
        fun next(): String = tokens[cursor++]
        fun node(): GalleryNode = when (val type = next()) {
            "A" -> {
                val id = RepositoryCodec.decode(next())
                val name = RepositoryCodec.decode(next())
                val count = next().toInt()
                val children = List(count) { node() }
                Album(id, name, children)
            }
            "M" -> {
                val id = RepositoryCodec.decode(next())
                val name = RepositoryCodec.decode(next())
                val size = next().toLong()
                val mime = RepositoryCodec.decode(next())
                val storageKey = RepositoryCodec.decode(next())
                val thumbnailKey = RepositoryCodec.decodeNullable(next())
                val uploadedAt = Instant.parse(RepositoryCodec.decode(next()))
                val uploadedBy = RepositoryCodec.decodeNullable(next())
                val spaceId = RepositoryCodec.decodeNullable(next())
                val width = next().toInt()
                val height = next().toInt()
                val sha256 = RepositoryCodec.decodeNullable(next())
                val exifCount = next().toInt()
                val exif = LinkedHashMap<String, String>(exifCount)
                repeat(exifCount) {
                    exif[RepositoryCodec.decode(next())] = RepositoryCodec.decode(next())
                }
                MediaItem(
                    id = id,
                    name = name,
                    sizeBytes = size,
                    mimeType = mime,
                    storageKey = storageKey,
                    thumbnailKey = thumbnailKey,
                    uploadedAt = uploadedAt,
                    uploadedBy = uploadedBy,
                    spaceId = spaceId,
                    width = width,
                    height = height,
                    sha256 = sha256,
                    exif = exif,
                )
            }
            else -> error("Unknown gallery token: $type")
        }
        val result = node()
        require(cursor == tokens.size) { "Trailing gallery tokens" }
        return result
    }
}
