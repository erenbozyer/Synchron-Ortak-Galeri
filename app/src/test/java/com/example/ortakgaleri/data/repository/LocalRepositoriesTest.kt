package com.example.ortakgaleri.data.repository

import com.example.ortakgaleri.data.backend.MediaKey
import com.example.ortakgaleri.data.backend.inmemory.InMemoryBackendFactory
import com.example.ortakgaleri.domain.model.Album
import com.example.ortakgaleri.domain.model.Event
import com.example.ortakgaleri.domain.model.EventSchedule
import com.example.ortakgaleri.domain.model.InviteCode
import com.example.ortakgaleri.domain.model.MediaItem
import com.example.ortakgaleri.domain.model.Member
import com.example.ortakgaleri.domain.model.Role
import com.example.ortakgaleri.domain.model.StorageMode
import com.example.ortakgaleri.domain.state.Active
import java.time.Instant
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalRepositoriesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val now = Instant.parse("2026-12-20T10:00:00Z")

    @Test
    fun `gallery persists albums and excludes child albums from roots`() {
        val dir = tempFolder.newFolder("repo")
        val repo = LocalGalleryRepository(dir)
        repo.saveAlbum(Album("parent", "Parent"))
        repo.saveAlbum(Album("child", "Child"))
        repo.saveAlbum(repo.findAlbum("parent")!!.withChild(Album("child", "Child")))

        assertEquals(listOf("parent"), repo.rootAlbums().map { it.id })
        assertEquals("Child", repo.findAlbum("child")?.name)

        val reloaded = LocalGalleryRepository(dir)
        val parent = reloaded.findAlbum("parent")
        assertNotNull(parent)
        assertEquals("child", parent!!.childById("child")?.id)
        assertEquals(listOf("parent"), reloaded.rootAlbums().map { it.id })
        assertEquals("child", reloaded.findAlbum("child")?.id)

        reloaded.deleteAlbum("child")
        assertEquals(null, reloaded.findAlbum("child"))
        assertNull(reloaded.findAlbum("parent")!!.childById("child"))
    }

    @Test
    fun `members persist roles and are keyed per space`() {
        val dir = tempFolder.newFolder("members")
        val repo = LocalMemberRepository(dir)
        repo.add("space-1", Member("u1", "Ada", Role.UPLOADER))
        repo.add("space-1", Member("u2", "Bob", Role.VIEWER, isGuest = true))
        repo.add("space-2", Member("u1", "Ada", Role.ADMIN))

        val reloaded = LocalMemberRepository(dir)
        assertEquals(2, reloaded.findBySpace("space-1").size)
        assertEquals(Role.UPLOADER, reloaded.findById("space-1", "u1")?.role)
        assertTrue(reloaded.findById("space-1", "u2")!!.isGuest)

        reloaded.updateRole("space-1", "u1", Role.ADMIN)
        assertEquals(Role.ADMIN, LocalMemberRepository(dir).findById("space-1", "u1")?.role)
        reloaded.remove("space-1", "u2")
        assertNull(LocalMemberRepository(dir).findById("space-1", "u2"))
    }

    @Test
    fun `events and invite codes round-trip through disk`() {
        val dir = tempFolder.newFolder("events")
        val event = Event(
            id = "event-1",
            name = "Wedding",
            schedule = EventSchedule(
                start = now,
                end = now.plusSeconds(3600),
                expiresAt = now.plusSeconds(3600 + 86400),
            ),
            state = Active,
            ownerId = "owner-1",
            inviteCode = "123456",
            storageMode = StorageMode.TEMPORARY,
        )
        val events = LocalEventRepository(dir)
        events.save(event)

        val reloaded = LocalEventRepository(dir)
        val stored = reloaded.findById("event-1")
        assertNotNull(stored)
        assertEquals(event, stored)

        val invites = LocalInviteCodeRepository(dir)
        val invite = InviteCode(
            code = "123456",
            eventId = "event-1",
            role = Role.UPLOADER,
            createdAt = now,
            expiresAt = now.plusSeconds(86_400),
            maxUses = 3,
            usedCount = 1,
        )
        invites.save(invite)
        assertEquals(invite, LocalInviteCodeRepository(dir).findByCode("123456"))
        assertEquals(listOf(invite), LocalInviteCodeRepository(dir).findByEvent("event-1"))
    }

    @Test
    fun `media repository maps backend records to domain items and back`() = runBlocking {
        val backend = InMemoryBackendFactory { now }
        val indexDir = tempFolder.newFolder("index")
        val repo = BackendMediaRepository(backend.remote(), backend.storage(), indexDir)

        val thumbKey = MediaKey("space-1", "media-1.thumb.webp")
        backend.storage().put(thumbKey, "thumb".toByteArray(), "image/webp")
        val media = MediaItem(
            id = "media-1",
            name = "photo.jpg",
            sizeBytes = 5,
            mimeType = "image/jpeg",
            storageKey = BackendMediaRepository.originalStorageKey("space-1", "media-1"),
            uploadedAt = now,
            spaceId = "space-1",
            sha256 = "abc",
        )
        repo.save(media, "space-1")

        val record = backend.remote().find(MediaKey("space-1", "media-1"))
        assertNotNull(record)
        assertEquals("photo.jpg", record!!.displayName)
        assertEquals("image/jpeg", record.contentType)
        assertEquals(5L, record.sizeBytes)
        assertEquals(now, record.uploadedAt)

        val found = repo.findById("media-1")
        assertNotNull(found)
        assertEquals(media.storageKey, found!!.storageKey)
        assertEquals("spaces/space-1/originals/media-1.thumb.webp", found.thumbnailKey)
        assertEquals("space-1", found.spaceId)
        assertEquals(listOf("media-1"), repo.findBySpace("space-1").map { it.id })

        // A new adapter over the same backend + index directory (second session) sees the item.
        val secondSession = BackendMediaRepository(backend.remote(), backend.storage(), indexDir)
        assertEquals("photo.jpg", secondSession.findById("media-1")?.name)

        repo.delete("media-1")
        assertNull(repo.findById("media-1"))
        assertNull(backend.remote().find(MediaKey("space-1", "media-1")))
    }
}
