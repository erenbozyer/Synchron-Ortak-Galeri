package com.example.ortakgaleri.data.repository

import com.example.ortakgaleri.data.backend.localdisk.LocalDiskBackendFactory
import com.example.ortakgaleri.domain.model.MediaItem
import com.example.ortakgaleri.domain.observer.FolderChannel
import com.example.ortakgaleri.domain.observer.FolderEvent
import java.time.Instant
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RealtimeAdaptersTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val now = Instant.parse("2026-12-20T10:00:00Z")

    private fun media(id: String = "m1") = MediaItem(
        id = id,
        name = "photo.jpg",
        sizeBytes = 5,
        mimeType = "image/jpeg",
        storageKey = "spaces/s1/originals/$id",
        thumbnailKey = "spaces/s1/originals/$id.thumb.webp",
        uploadedAt = now,
        uploadedBy = "u1",
        spaceId = "s1",
        width = 10,
        height = 20,
        sha256 = "sha-$id",
    )

    @Test
    fun `folder event codec round-trips media added`() {
        val event = FolderEvent.MediaAdded("s1", media())
        val decoded = FolderEventCodec.decode(FolderEventCodec.encode(event))
        assertEquals(event, decoded)
    }

    @Test
    fun `folder event codec round-trips removed and reaction events`() {
        val removed = FolderEvent.MediaRemoved("s1", "m1")
        val reaction = FolderEvent.ReactionAdded("s1", "m1", "heart", "u1")

        assertEquals(removed, FolderEventCodec.decode(FolderEventCodec.encode(removed)))
        assertEquals(reaction, FolderEventCodec.decode(FolderEventCodec.encode(reaction)))
        assertNull(FolderEventCodec.decode("not-a-folder-event"))
    }

    @Test
    fun `late subscriber sees journaled realtime upload from a second session`() = runBlocking {
        val backendDir = tempFolder.newFolder("backend")
        val publisherFactory = LocalDiskBackendFactory(backendDir)
        val event = FolderEvent.MediaAdded("s1", media())

        publisherFactory.realtime().publish("s1", FolderEventCodec.encode(event))

        // A new factory over the same directory simulates a second app session/process.
        val secondSessionFactory = LocalDiskBackendFactory(backendDir)
        val stream = FolderEventStream(FolderChannel(), secondSessionFactory.realtime())
        val received = withTimeout(5_000) { stream.observe("s1").first() }

        assertEquals(event, received)
    }

    @Test
    fun `local subject notifications are exposed through the combined stream`() = runBlocking {
        val channel = FolderChannel()
        val factory = LocalDiskBackendFactory(tempFolder.newFolder("backend-local"))
        val stream = FolderEventStream(channel, factory.realtime())
        val event = FolderEvent.MediaRemoved("s1", "m1")

        // UNDISPATCHED registers the local Subject subscription before the event is fired.
        val deferred = async(start = CoroutineStart.UNDISPATCHED) {
            stream.observe("s1").first()
        }
        channel.notifyObservers(event)

        assertEquals(event, withTimeout(5_000) { deferred.await() })
    }
}
