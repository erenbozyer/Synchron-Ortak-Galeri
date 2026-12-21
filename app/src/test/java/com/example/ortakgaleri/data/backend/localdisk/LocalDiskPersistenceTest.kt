package com.example.ortakgaleri.data.backend.localdisk

import com.example.ortakgaleri.data.backend.MediaKey
import com.example.ortakgaleri.data.backend.RemoteMediaRecord
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Duration
import java.time.Instant

/**
 * Local-disk-only behaviour: state written by one factory instance survives a "process restart"
 * (a brand-new factory over the same directory), and no temporary `.part` files leak.
 */
class LocalDiskPersistenceTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private var currentTime: Instant = Instant.parse("2026-01-01T10:00:00Z")
    private val clock: () -> Instant = { currentTime }

    private val space = "space-alpha"
    private val key = MediaKey(space, "media-1")
    private val bytes = ByteArray(300) { index -> (index % 256).toByte() }
    private val expiresAt: Instant = currentTime.plus(Duration.ofHours(72))

    @Test
    fun `stored object survives a new factory instance on the same directory`() = runTest {
        val dir = tempFolder.newFolder("backend")
        val first = LocalDiskBackendFactory(dir, clock)
        first.storage().put(key, bytes, "image/jpeg", expiresAt)

        val second = LocalDiskBackendFactory(dir, clock)

        assertArrayEquals(bytes, second.storage().get(key))
        val meta = second.storage().metadata(key)
        assertEquals("image/jpeg", meta.contentType)
        assertEquals(bytes.size.toLong(), meta.sizeBytes)
        assertEquals(currentTime, meta.uploadedAt)
        assertEquals(expiresAt, meta.expiresAt)
        assertEquals(listOf(key), second.storage().list(space).map { it.key })
    }

    @Test
    fun `expiry metadata survives restart and the sweep still works`() = runTest {
        val dir = tempFolder.newFolder("backend")
        LocalDiskBackendFactory(dir, clock).storage().put(key, bytes, "image/jpeg", expiresAt)

        currentTime = expiresAt
        val second = LocalDiskBackendFactory(dir, clock)

        assertEquals(1, second.storage().deleteExpired())
        assertFalse(second.storage().exists(key))
    }

    @Test
    fun `guest session survives restart`() = runTest {
        val dir = tempFolder.newFolder("backend")
        val session = LocalDiskBackendFactory(dir, clock).auth().signInAsGuest("Ayse")

        val second = LocalDiskBackendFactory(dir, clock)

        assertEquals(session, second.auth().currentSession())
    }

    @Test
    fun `remote records survive restart`() = runTest {
        val dir = tempFolder.newFolder("backend")
        val record = RemoteMediaRecord(key, "Tatil 1.jpg", "image/jpeg", bytes.size.toLong(), currentTime, expiresAt = expiresAt)
        LocalDiskBackendFactory(dir, clock).remote().upsert(record)

        val second = LocalDiskBackendFactory(dir, clock)

        assertEquals(record, second.remote().find(key))
        assertEquals(listOf(record), second.remote().listBySpace(space))
    }

    @Test
    fun `realtime journal replays past events to a later subscriber`() = runTest {
        val dir = tempFolder.newFolder("backend")
        val first = LocalDiskBackendFactory(dir, clock)
        first.realtime().publish(space, "media-uploaded:m1")
        currentTime = currentTime.plusSeconds(30)
        first.realtime().publish("space-beta", "other-topic")

        val second = LocalDiskBackendFactory(dir, clock)
        val events = second.realtime().subscribe(space).take(1).toList()

        assertEquals(listOf("media-uploaded:m1"), events.map { it.payload })
        assertEquals(space, events.single().topic)
        assertEquals(Instant.parse("2026-01-01T10:00:00Z"), events.single().publishedAt)
    }

    @Test
    fun `writes leave no temporary part files behind`() = runTest {
        val dir = tempFolder.newFolder("backend")
        val factory = LocalDiskBackendFactory(dir, clock)
        factory.storage().put(key, bytes, "image/jpeg", expiresAt)
        factory.storage().put(MediaKey("space-beta", "m9"), bytes, "image/jpeg")
        factory.remote().upsert(RemoteMediaRecord(key, "Tatil 1.jpg", "image/jpeg", bytes.size.toLong(), currentTime, expiresAt = expiresAt))
        factory.auth().signInAsGuest("Ayse")

        val leftovers = dir.walkTopDown().filter { it.isFile && it.name.endsWith(".part") }.toList()

        assertTrue(leftovers.isEmpty())
        assertTrue(File(dir, "media").isDirectory)
    }
}
