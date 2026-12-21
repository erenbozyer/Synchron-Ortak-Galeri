package com.example.ortakgaleri.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Test

class AlbumTest {

    @Test
    fun mediaItemIsLeafWithCountOneAndOwnSize() {
        val item = MediaItem(id = "m1", name = "beach.jpg", sizeBytes = 1234L)

        assertEquals(1, item.mediaCount())
        assertEquals(1234L, item.totalSizeBytes())
    }

    @Test
    fun emptyAlbumHasZeroCountAndSize() {
        val album = Album(id = "a0", name = "Empty")

        assertEquals(0, album.mediaCount())
        assertEquals(0L, album.totalSizeBytes())
    }

    @Test
    fun albumRecursivelyAggregatesMediaCountAndTotalSize() {
        val m1 = MediaItem("m1", "one.jpg", 100L)
        val m2 = MediaItem("m2", "two.jpg", 250L)
        val m3 = MediaItem("m3", "three.jpg", 50L)

        val leaf = Album("leaf", "Leaf", listOf(m1, m2))
        val middle = Album("middle", "Middle", listOf(leaf, m3))
        val root = Album("root", "Root", listOf(middle, m1))

        assertEquals(4, root.mediaCount())
        assertEquals(500L, root.totalSizeBytes())
        assertEquals(2, leaf.mediaCount())
        assertEquals(350L, leaf.totalSizeBytes())
        assertEquals(3, middle.mediaCount())
        assertEquals(400L, middle.totalSizeBytes())
    }

    @Test
    fun withChildReturnsNewCopyAndLeavesOriginalUnchanged() {
        val m1 = MediaItem("m1", "one.jpg", 100L)
        val m2 = MediaItem("m2", "two.jpg", 250L)
        val original = Album("album", "Holiday", listOf(m1))

        val updated = original.withChild(m2)

        assertNotSame(original, updated)
        assertEquals(1, original.mediaCount())
        assertEquals(100L, original.totalSizeBytes())
        assertEquals(listOf<GalleryNode>(m1), original.children)

        assertEquals(2, updated.mediaCount())
        assertEquals(350L, updated.totalSizeBytes())
        assertEquals(listOf<GalleryNode>(m1, m2), updated.children)
    }

    @Test
    fun withChildSupportsNestedAlbums() {
        val root = Album("root", "Root")
        val child = Album("child", "Child").withChild(MediaItem("m1", "a.jpg", 10L))

        val updated = root.withChild(child)

        assertEquals(0, root.mediaCount())
        assertEquals(1, updated.mediaCount())
        assertEquals(10L, updated.totalSizeBytes())
    }

    @Test
    fun albumIsImmutableSnapshotOfPassedList() {
        val m1 = MediaItem("m1", "one.jpg", 100L)
        val m2 = MediaItem("m2", "two.jpg", 200L)
        val mutableChildren = mutableListOf<GalleryNode>(m1)

        val album = Album("album", "Snapshot", mutableChildren)
        mutableChildren.add(m2)

        assertEquals(1, album.mediaCount())
        assertEquals(100L, album.totalSizeBytes())
    }

    @Test
    fun withChildrenAndChildByIdWorkOnCopies() {
        val m1 = MediaItem("m1", "one.jpg", 100L)
        val m2 = MediaItem("m2", "two.jpg", 200L)
        val album = Album("album", "Album", listOf(m1))

        val replaced = album.withChildren(listOf(m2))

        assertEquals(1, album.mediaCount())
        assertEquals(m1, album.childById("m1"))
        assertNull(album.childById("m2"))
        assertEquals(m2, replaced.childById("m2"))
        assertNull(replaced.childById("m1"))
    }

    @Test
    fun albumsWithSameContentAreEqual() {
        val a = Album("a", "A", listOf(MediaItem("m1", "one.jpg", 10L)))
        val b = Album.of("a", "A", MediaItem("m1", "one.jpg", 10L))

        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
    }
}
