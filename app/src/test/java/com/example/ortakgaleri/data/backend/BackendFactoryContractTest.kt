package com.example.ortakgaleri.data.backend

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

/**
 * Shared contract for every [BackendFactory] family: each family must provide the four
 * coherent services (`auth`, `storage`, `realtime`, `remote`) and they must work together.
 *
 * Applied to both real families: `InMemoryBackendFamilyContractTest` and
 * `LocalDiskBackendFamilyContractTest`.
 */
abstract class BackendFactoryContractTest {

    protected var currentTime: Instant = Instant.parse("2026-01-01T10:00:00Z")
    protected val clock: () -> Instant = { currentTime }

    protected abstract fun createFactory(): BackendFactory

    private val space = "space-alpha"

    // --- factory shape -----------------------------------------------------------------------

    @Test
    fun `factory reports a non-blank family name`() {
        assertTrue(createFactory().familyName.isNotBlank())
    }

    @Test
    fun `factory returns the same service instance on repeated calls`() {
        val factory = createFactory()
        assertSame(factory.auth(), factory.auth())
        assertSame(factory.storage(), factory.storage())
        assertSame(factory.realtime(), factory.realtime())
        assertSame(factory.remote(), factory.remote())
    }

    // --- auth --------------------------------------------------------------------------------

    @Test
    fun `guest sign in creates an anonymous session and sign out clears it`() = runTest {
        val auth = createFactory().auth()
        assertNull(auth.currentSession())

        val session = auth.signInAsGuest("Misafir")

        assertTrue(session.anonymous)
        assertTrue(session.userId.isNotBlank())
        assertEquals("Misafir", session.displayName)
        assertEquals(currentTime, session.issuedAt)
        assertEquals(currentTime.plus(Duration.ofHours(24)), session.expiresAt)
        assertEquals(session, auth.currentSession())

        auth.signOut()
        assertNull(auth.currentSession())
    }

    @Test
    fun `guest session expires after its ttl and expiry is inclusive`() = runTest {
        val auth = createFactory().auth()
        val session = auth.signInAsGuest("Misafir", Duration.ofMinutes(30))

        currentTime = session.expiresAt.minusMillis(1)
        assertNotNull(auth.currentSession())

        currentTime = session.expiresAt
        assertNull(auth.currentSession())
        assertNull(auth.currentSession())
    }

    // --- realtime ----------------------------------------------------------------------------

    private fun TestScope.collectEvents(
        channel: RealtimeChannel,
        topic: String,
        count: Int,
    ): Pair<Job, MutableList<RealtimeEvent>> {
        val received = mutableListOf<RealtimeEvent>()
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            channel.subscribe(topic).take(count).toList(received)
        }
        runCurrent()
        return job to received
    }

    @Test
    fun `subscriber receives events published to its topic in order`() = runTest {
        val channel = createFactory().realtime()
        val (job, received) = collectEvents(channel, space, count = 2)

        channel.publish(space, "first")
        channel.publish(space, "second")
        runCurrent()
        job.join()

        assertEquals(listOf("first", "second"), received.map { it.payload })
        assertTrue(received.all { it.topic == space })
        assertTrue(received.all { it.publishedAt == currentTime })
    }

    @Test
    fun `events are delivered only to subscribers of the same topic`() = runTest {
        val channel = createFactory().realtime()
        val (alphaJob, alphaEvents) = collectEvents(channel, "space-alpha", count = 1)
        val (betaJob, betaEvents) = collectEvents(channel, "space-beta", count = 1)

        channel.publish("space-alpha", "hello-alpha")
        runCurrent()
        alphaJob.join()

        assertEquals(listOf("hello-alpha"), alphaEvents.map { it.payload })
        assertTrue(betaEvents.isEmpty())

        channel.publish("space-beta", "hello-beta")
        runCurrent()
        betaJob.join()

        assertEquals(listOf("hello-beta"), betaEvents.map { it.payload })
    }

    @Test
    fun `cancelled subscriber no longer receives events`() = runTest {
        val channel = createFactory().realtime()
        val received = mutableListOf<RealtimeEvent>()
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            channel.subscribe(space).collect { event -> received.add(event) }
        }
        runCurrent()

        channel.publish(space, "one")
        runCurrent()
        assertEquals(listOf("one"), received.map { it.payload })

        job.cancel()
        job.join()

        channel.publish(space, "two")
        runCurrent()
        assertEquals(listOf("one"), received.map { it.payload })
    }

    // --- remote ------------------------------------------------------------------------------

    @Test
    fun `remote upsert is idempotent and records are listed per space`() = runTest {
        val remote = createFactory().remote()
        val base = RemoteMediaRecord(
            key = MediaKey(space, "m2"),
            displayName = "Tatil 1.jpg",
            contentType = "image/jpeg",
            sizeBytes = 1234,
            uploadedAt = currentTime,
            expiresAt = currentTime.plus(Duration.ofHours(72)),
        )

        remote.upsert(base)
        remote.upsert(base.copy(sizeBytes = 4321))
        remote.upsert(base.copy(key = MediaKey(space, "m1"), displayName = "Tatil 2.jpg"))
        remote.upsert(base.copy(key = MediaKey("space-beta", "m1"), displayName = "Beta.jpg"))

        val alpha = remote.listBySpace(space)
        assertEquals(listOf("m1", "m2"), alpha.map { it.key.mediaId })
        assertEquals("Tatil 1.jpg", remote.find(base.key)?.displayName)
        assertEquals(4321L, remote.find(base.key)?.sizeBytes)
        assertEquals(listOf("m1"), remote.listBySpace("space-beta").map { it.key.mediaId })

        assertTrue(remote.remove(base.key))
        assertFalse(remote.remove(base.key))
        assertNull(remote.find(base.key))
        assertEquals(listOf("m1"), remote.listBySpace(space).map { it.key.mediaId })
    }

    // --- services of one family working together ---------------------------------------------

    @Test
    fun `services of one family work together end to end`() = runTest {
        val factory = createFactory()
        val session = factory.auth().signInAsGuest("Ayse")
        val key = MediaKey(space, "media-1")
        val originalBytes = ByteArray(512) { index -> (index % 251).toByte() }
        val expiresAt = currentTime.plus(Duration.ofHours(72))
        val (subscription, received) = collectEvents(factory.realtime(), space, count = 1)

        val stored = factory.storage().put(key, originalBytes, "image/jpeg", expiresAt)
        factory.remote().upsert(
            RemoteMediaRecord(
                key = key,
                displayName = "foto.jpg",
                contentType = stored.contentType,
                sizeBytes = stored.sizeBytes,
                uploadedAt = stored.uploadedAt,
                expiresAt = stored.expiresAt,
            ),
        )
        factory.realtime().publish(space, "media-uploaded:${key.mediaId}")
        runCurrent()
        subscription.join()

        assertEquals("Ayse", session.displayName)
        assertArrayEquals(originalBytes, factory.storage().get(key))

        val record = factory.remote().listBySpace(space).single()
        assertEquals(key, record.key)
        assertEquals(stored.sizeBytes, record.sizeBytes)
        assertEquals(expiresAt, record.expiresAt)

        assertEquals(listOf("media-uploaded:${key.mediaId}"), received.map { it.payload })

        // Expire and sweep: storage removes the payload, the index record keeps its own expiry.
        currentTime = expiresAt
        assertEquals(1, factory.storage().deleteExpired())
        assertFalse(factory.storage().exists(key))
    }
}
