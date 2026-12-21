package com.example.ortakgaleri.domain.testing

import com.example.ortakgaleri.domain.model.Album
import com.example.ortakgaleri.domain.model.Event
import com.example.ortakgaleri.domain.model.GuestSession
import com.example.ortakgaleri.domain.model.InviteCode
import com.example.ortakgaleri.domain.model.MediaItem
import com.example.ortakgaleri.domain.model.Member
import com.example.ortakgaleri.domain.model.Reaction
import com.example.ortakgaleri.domain.model.Role
import com.example.ortakgaleri.domain.observer.FolderEvent
import com.example.ortakgaleri.domain.port.Clock
import com.example.ortakgaleri.domain.port.DownloadLedger
import com.example.ortakgaleri.domain.port.DownloadRecord
import com.example.ortakgaleri.domain.port.EventNotifier
import com.example.ortakgaleri.domain.port.IdGenerator
import com.example.ortakgaleri.domain.port.InviteCodeGenerator
import com.example.ortakgaleri.domain.port.MediaStorage
import com.example.ortakgaleri.domain.port.RealtimePublisher
import com.example.ortakgaleri.domain.repository.EventRepository
import com.example.ortakgaleri.domain.repository.GalleryRepository
import com.example.ortakgaleri.domain.repository.GuestSessionRepository
import com.example.ortakgaleri.domain.repository.InviteCodeRepository
import com.example.ortakgaleri.domain.repository.MediaRepository
import com.example.ortakgaleri.domain.repository.MemberRepository
import com.example.ortakgaleri.domain.repository.ReactionRepository
import com.example.ortakgaleri.domain.state.EventState
import java.time.Duration
import java.time.Instant

/** Deterministic clock for tests. */
class FixedClock(var current: Instant) : Clock {
    override fun now(): Instant = current

    fun advanceBy(duration: Duration) {
        current = current.plus(duration)
    }
}

/** Deterministic id generator returning ids in order, then `id-<n>` fallbacks. */
class SequenceIdGenerator(private val ids: List<String>) : IdGenerator {
    private var index = 0

    override fun newId(): String = ids.getOrElse(index++) { "id-$index" }
}

/** Deterministic constant id generator. */
class ConstantIdGenerator(private val id: String) : IdGenerator {
    override fun newId(): String = id
}

data class Notification(
    val event: Event,
    val previous: EventState,
    val current: EventState,
)

class RecordingEventNotifier : EventNotifier {
    val notifications = mutableListOf<Notification>()

    override fun onStateChanged(event: Event, previous: EventState, current: EventState) {
        notifications.add(Notification(event, previous, current))
    }
}

class FakeEventRepository(initial: List<Event> = emptyList()) : EventRepository {
    val events = LinkedHashMap<String, Event>()
    var saveCount = 0

    init {
        initial.forEach { events[it.id] = it }
    }

    override fun save(event: Event) {
        saveCount++
        events[event.id] = event
    }

    override fun findById(eventId: String): Event? = events[eventId]

    override fun findAll(): List<Event> = events.values.toList()
}

/** In-memory media repository with upsert semantics keyed by media id. */
class FakeMediaRepository : MediaRepository {
    private val entries = LinkedHashMap<String, Pair<String, MediaItem>>()
    var saveCalls = 0

    override fun save(media: MediaItem, spaceId: String) {
        saveCalls++
        entries[media.id] = spaceId to media
    }

    override fun findById(mediaId: String): MediaItem? = entries[mediaId]?.second

    override fun findBySpace(spaceId: String): List<MediaItem> =
        entries.values.filter { it.first == spaceId }.map { it.second }

    override fun delete(mediaId: String) {
        entries.remove(mediaId)
    }

    fun spaceOf(mediaId: String): String? = entries[mediaId]?.first

    fun size(): Int = entries.size
}

class FakeMediaStorage : MediaStorage {
    val objects = LinkedHashMap<String, ByteArray>()
    val deletedKeys = mutableListOf<String>()

    override fun upload(key: String, bytes: ByteArray): String {
        objects[key] = bytes.copyOf()
        return key
    }

    override fun download(key: String): ByteArray =
        objects[key]?.copyOf() ?: throw NoSuchElementException("No object for key $key")

    override fun delete(key: String) {
        objects.remove(key)
        deletedKeys.add(key)
    }

    override fun exists(key: String): Boolean = objects.containsKey(key)
}

/** Deterministic invite-code generator returning the supplied candidates in order. */
class SequenceInviteCodeGenerator(private val codes: List<String>) : InviteCodeGenerator {
    private var index = 0

    override fun generate(): String {
        val value = codes.getOrElse(index) { codes.lastOrNull() ?: "000000" }
        index++
        return value
    }
}

/** In-memory member repository keyed by space id then member id (add is upsert). */
class FakeMemberRepository : MemberRepository {
    private val bySpace = LinkedHashMap<String, LinkedHashMap<String, Member>>()

    override fun add(spaceId: String, member: Member) {
        bySpace.getOrPut(spaceId) { LinkedHashMap() }[member.id] = member
    }

    override fun findBySpace(spaceId: String): List<Member> =
        bySpace[spaceId]?.values?.toList() ?: emptyList()

    override fun findById(spaceId: String, memberId: String): Member? =
        bySpace[spaceId]?.get(memberId)

    override fun updateRole(spaceId: String, memberId: String, role: Role) {
        val space = bySpace[spaceId] ?: return
        val member = space[memberId] ?: return
        space[memberId] = member.copy(role = role)
    }

    override fun remove(spaceId: String, memberId: String) {
        bySpace[spaceId]?.remove(memberId)
    }
}

/** In-memory invite-code repository with upsert by code. */
class FakeInviteCodeRepository : InviteCodeRepository {
    val codes = LinkedHashMap<String, InviteCode>()

    override fun save(invite: InviteCode) {
        codes[invite.code] = invite
    }

    override fun findByCode(code: String): InviteCode? = codes[code]

    override fun findByEvent(eventId: String): List<InviteCode> =
        codes.values.filter { it.eventId == eventId }

    override fun delete(code: String) {
        codes.remove(code)
    }
}

/** In-memory guest-session repository with upsert by session id. */
class FakeGuestSessionRepository : GuestSessionRepository {
    val sessions = LinkedHashMap<String, GuestSession>()

    override fun save(session: GuestSession) {
        sessions[session.sessionId] = session
    }

    override fun findById(sessionId: String): GuestSession? = sessions[sessionId]

    override fun findByEvent(eventId: String): List<GuestSession> =
        sessions.values.filter { it.eventId == eventId }

    override fun delete(sessionId: String) {
        sessions.remove(sessionId)
    }
}

/** Minimal in-memory gallery repository for creation tests. */
class FakeGalleryRepository : GalleryRepository {
    val albums = LinkedHashMap<String, Album>()

    override fun findAlbum(albumId: String): Album? = albums[albumId]

    override fun rootAlbums(): List<Album> = albums.values.toList()

    override fun saveAlbum(album: Album) {
        albums[album.id] = album
    }

    override fun deleteAlbum(albumId: String) {
        albums.remove(albumId)
    }
}

/** Records realtime publishes as `(spaceId, event)` pairs. */
class RecordingRealtimePublisher : RealtimePublisher {
    val published = mutableListOf<Pair<String, FolderEvent>>()

    override fun publish(spaceId: String, event: FolderEvent) {
        published.add(spaceId to event)
    }
}

/** In-memory reaction repository keyed by reaction id. */
class FakeReactionRepository : ReactionRepository {
    val reactions = LinkedHashMap<String, Reaction>()

    override fun save(reaction: Reaction) {
        reactions[reaction.id] = reaction
    }

    override fun findByMedia(mediaId: String): List<Reaction> =
        reactions.values.filter { it.mediaId == mediaId }

    override fun delete(reactionId: String) {
        reactions.remove(reactionId)
    }
}

/**
 * In-memory download ledger that appends every record verbatim, including
 * duplicate `(mediaId, memberId)` rows; the ranking use case must deduplicate.
 */
class FakeDownloadLedger : DownloadLedger {
    private val byMedia = LinkedHashMap<String, MutableList<DownloadRecord>>()

    override fun record(record: DownloadRecord) {
        byMedia.getOrPut(record.mediaId) { mutableListOf() }.add(record)
    }

    override fun findByMedia(mediaId: String): List<DownloadRecord> =
        byMedia[mediaId]?.toList() ?: emptyList()
}

inline fun <reified T : Throwable> expectThrows(block: () -> Unit): T {
    try {
        block()
    } catch (e: Throwable) {
        if (e is T) return e
        throw AssertionError(
            "Expected ${T::class.java.simpleName} but got ${e::class.java.simpleName}",
            e,
        )
    }
    throw AssertionError("Expected ${T::class.java.simpleName} to be thrown")
}
