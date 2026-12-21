package com.example.ortakgaleri.data.local

import java.io.File
import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PartFileStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun begin_write_commit_producesFinalFileAndRemovesPart() {
        val store = PartFileStore(tmp.root)
        val finalFile = File(tmp.root, "originals/media-1.jpg")

        val part = store.begin(finalFile)
        assertEquals("media-1.jpg.part", part.name)
        store.openPartOutput(part).use { it.write("abc".toByteArray()) }
        assertTrue(part.isFile)
        assertFalse(finalFile.exists())

        val committed = store.commit(part, finalFile)

        assertEquals(finalFile, committed)
        assertArrayEquals("abc".toByteArray(), finalFile.readBytes())
        assertFalse(part.exists())
    }

    @Test
    fun begin_removesPreexistingPartFile() {
        val store = PartFileStore(tmp.root)
        val finalFile = File(tmp.root, "media-1.jpg")
        val part = store.partFileFor(finalFile)
        part.writeBytes("stale".toByteArray())

        val fresh = store.begin(finalFile)

        assertEquals(part, fresh)
        assertFalse(part.exists())
    }

    @Test
    fun abort_deletesPartAndLeavesNoFinalFile() {
        val store = PartFileStore(tmp.root)
        val finalFile = File(tmp.root, "media-1.jpg")
        val part = store.begin(finalFile)
        store.openPartOutput(part).use { it.write(byteArrayOf(1, 2, 3)) }

        store.abort(part)

        assertFalse(part.exists())
        assertFalse(finalFile.exists())
    }

    @Test
    fun commit_missingPart_throwsIOException() {
        val store = PartFileStore(tmp.root)
        val finalFile = File(tmp.root, "media-1.jpg")
        assertThrows(IOException::class.java) { store.commit(store.partFileFor(finalFile), finalFile) }
    }

    @Test
    fun commit_targetOutsideRoot_isRejectedAndPartKept() {
        val store = PartFileStore(tmp.root)
        val part = store.begin(File(tmp.root, "inside.bin"))
        store.openPartOutput(part).use { it.write(byteArrayOf(1)) }
        val outside = File(tmp.root.parentFile, "outside-escape.bin")

        assertThrows(IllegalArgumentException::class.java) { store.commit(part, outside) }

        assertFalse(outside.exists())
        assertTrue(part.exists())
    }

    @Test
    fun resolve_blocksPathTraversal() {
        val store = PartFileStore(tmp.root)
        val inside = store.resolve("originals/media-1.jpg")
        assertTrue(inside.path.startsWith(tmp.root.canonicalPath))
        assertThrows(IllegalArgumentException::class.java) { store.resolve("../escape.jpg") }
    }

    @Test
    fun cleanupStale_deletesOnlyPartFiles_andHonoursAgeThreshold() {
        val store = PartFileStore(tmp.root)
        val dir = File(tmp.root, "originals").apply { mkdirs() }
        val complete = File(dir, "done.jpg").apply { writeBytes(byteArrayOf(9)) }
        val oldPart = File(dir, "old.jpg.part").apply {
            writeBytes(byteArrayOf(1))
            setLastModified(1_000L)
        }
        val newPart = File(dir, "new.jpg.part").apply {
            writeBytes(byteArrayOf(2))
            setLastModified(50_000L)
        }

        assertEquals(1, store.cleanupStale(olderThanEpochMs = 10_000L))
        assertFalse(oldPart.exists())
        assertTrue(newPart.exists())
        assertTrue(complete.exists())

        assertEquals(1, store.cleanupStale())
        assertFalse(newPart.exists())
        assertTrue(complete.exists())
    }

    @Test
    fun commit_replacesExistingFinalFileAtomically() {
        val store = PartFileStore(tmp.root)
        val finalFile = File(tmp.root, "media.jpg").apply { writeBytes("old".toByteArray()) }
        val part = store.begin(finalFile)
        store.openPartOutput(part).use { it.write("new".toByteArray()) }

        store.commit(part, finalFile)

        assertArrayEquals("new".toByteArray(), finalFile.readBytes())
        assertFalse(part.exists())
        assertNotNull(finalFile.parentFile)
    }
}
