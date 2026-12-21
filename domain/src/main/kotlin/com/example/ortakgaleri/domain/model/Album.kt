package com.example.ortakgaleri.domain.model

/**
 * Immutable composite node (Composite pattern).
 *
 * Holds an immutable snapshot of its children. [withChild] returns a new [Album]
 * and never mutates this instance.
 */
class Album(
    override val id: String,
    override val name: String,
    children: List<GalleryNode> = emptyList(),
) : GalleryNode {

    /** Defensive copy: mutating the list passed to the constructor cannot change this album. */
    val children: List<GalleryNode> = children.toList()

    override fun mediaCount(): Int = children.sumOf { it.mediaCount() }

    override fun totalSizeBytes(): Long = children.sumOf { it.totalSizeBytes() }

    /** Returns a new album with [child] appended; this album is unchanged. */
    fun withChild(child: GalleryNode): Album = Album(id, name, children + child)

    /** Returns a new album with the given children; this album is unchanged. */
    fun withChildren(children: List<GalleryNode>): Album = Album(id, name, children)

    fun childById(childId: String): GalleryNode? = children.firstOrNull { it.id == childId }

    override fun equals(other: Any?): Boolean =
        other is Album && id == other.id && name == other.name && children == other.children

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + name.hashCode()
        result = 31 * result + children.hashCode()
        return result
    }

    override fun toString(): String = "Album(id=$id, name=$name, children=$children)"

    companion object {
        fun of(id: String, name: String, vararg children: GalleryNode): Album =
            Album(id, name, children.toList())
    }
}
