package com.example.ortakgaleri.domain.repository

import com.example.ortakgaleri.domain.model.Album

/**
 * Persistence port for the album tree (F1). The app layer exposes the single
 * source of truth to the UI via `StateFlow`.
 */
interface GalleryRepository {
    fun findAlbum(albumId: String): Album?
    fun rootAlbums(): List<Album>
    fun saveAlbum(album: Album)
    fun deleteAlbum(albumId: String)
}
