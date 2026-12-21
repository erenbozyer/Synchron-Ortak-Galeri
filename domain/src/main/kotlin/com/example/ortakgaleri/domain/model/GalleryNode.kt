package com.example.ortakgaleri.domain.model

/**
 * Common interface for every node in the gallery tree (Composite pattern).
 *
 * An [Album] is a composite node; a [MediaItem] is a leaf.
 */
interface GalleryNode {
    val id: String
    val name: String

    /** Number of media leaves in this subtree. */
    fun mediaCount(): Int

    /** Total size in bytes of all media leaves in this subtree. */
    fun totalSizeBytes(): Long
}
