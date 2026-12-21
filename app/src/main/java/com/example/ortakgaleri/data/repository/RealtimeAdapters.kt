package com.example.ortakgaleri.data.repository

import com.example.ortakgaleri.data.backend.RealtimeChannel
import com.example.ortakgaleri.domain.model.MediaItem
import com.example.ortakgaleri.domain.observer.FolderEvent
import com.example.ortakgaleri.domain.observer.Subject
import com.example.ortakgaleri.domain.port.RealtimePublisher
import com.example.ortakgaleri.presentation.asFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.runBlocking
import java.time.Instant

/**
 * Maps backend realtime payload strings to/from domain [FolderEvent]s.
 * The payload is a compact TSV of base64url fields, so any name/id survives.
 */
object FolderEventCodec {

    fun encode(event: FolderEvent): String = when (event) {
        is FolderEvent.MediaAdded -> encodeMediaAdded(event)
        is FolderEvent.MediaRemoved -> RepositoryCodec.encodeFields(
            TYPE_MEDIA_REMOVED,
            RepositoryCodec.encode(event.folderId),
            RepositoryCodec.encode(event.mediaId),
        )
        is FolderEvent.ReactionAdded -> RepositoryCodec.encodeFields(
            TYPE_REACTION_ADDED,
            RepositoryCodec.encode(event.folderId),
            RepositoryCodec.encode(event.mediaId),
            RepositoryCodec.encode(event.reaction),
            RepositoryCodec.encodeNullable(event.memberId),
        )
    }

    fun decode(payload: String): FolderEvent? = runCatching {
        val rawType = payload.substringBefore('\t')
        when (rawType) {
            TYPE_MEDIA_ADDED -> decodeMediaAdded(payload)
            TYPE_MEDIA_REMOVED -> {
                val fields = RepositoryCodec.decodeFields(payload, 3) ?: return null
                FolderEvent.MediaRemoved(
                    folderId = RepositoryCodec.decode(fields[1]),
                    mediaId = RepositoryCodec.decode(fields[2]),
                )
            }
            TYPE_REACTION_ADDED -> {
                val fields = RepositoryCodec.decodeFields(payload, 5) ?: return null
                FolderEvent.ReactionAdded(
                    folderId = RepositoryCodec.decode(fields[1]),
                    mediaId = RepositoryCodec.decode(fields[2]),
                    reaction = RepositoryCodec.decode(fields[3]),
                    memberId = RepositoryCodec.decodeNullable(fields[4]),
                )
            }
            else -> null
        }
    }.getOrNull()

    private fun encodeMediaAdded(event: FolderEvent.MediaAdded): String {
        val m = event.media
        return RepositoryCodec.encodeFields(
            TYPE_MEDIA_ADDED,
            RepositoryCodec.encode(event.folderId),
            RepositoryCodec.encode(m.id),
            RepositoryCodec.encode(m.name),
            RepositoryCodec.encodeLong(m.sizeBytes),
            RepositoryCodec.encode(m.mimeType),
            RepositoryCodec.encode(m.storageKey),
            RepositoryCodec.encodeNullable(m.thumbnailKey),
            RepositoryCodec.encodeLong(m.uploadedAt.epochSecond),
            RepositoryCodec.encodeLong(m.uploadedAt.nano.toLong()),
            RepositoryCodec.encodeNullable(m.uploadedBy),
            RepositoryCodec.encodeNullable(m.spaceId),
            RepositoryCodec.encodeInt(m.width),
            RepositoryCodec.encodeInt(m.height),
            RepositoryCodec.encodeNullable(m.sha256),
        )
    }

    private fun decodeMediaAdded(payload: String): FolderEvent.MediaAdded? {
        val fields = RepositoryCodec.decodeFields(payload, MEDIA_ADDED_FIELD_COUNT) ?: return null
        val media = MediaItem(
            id = RepositoryCodec.decode(fields[2]),
            name = RepositoryCodec.decode(fields[3]),
            sizeBytes = RepositoryCodec.decodeLong(fields[4]),
            mimeType = RepositoryCodec.decode(fields[5]),
            storageKey = RepositoryCodec.decode(fields[6]),
            thumbnailKey = RepositoryCodec.decodeNullable(fields[7]),
            uploadedAt = Instant.ofEpochSecond(
                RepositoryCodec.decodeLong(fields[8]),
                RepositoryCodec.decodeLong(fields[9]),
            ),
            uploadedBy = RepositoryCodec.decodeNullable(fields[10]),
            spaceId = RepositoryCodec.decodeNullable(fields[11]),
            width = RepositoryCodec.decodeInt(fields[12]),
            height = RepositoryCodec.decodeInt(fields[13]),
            sha256 = RepositoryCodec.decodeNullable(fields[14]),
        )
        return FolderEvent.MediaAdded(
            folderId = RepositoryCodec.decode(fields[1]),
            media = media,
        )
    }

    private const val TYPE_MEDIA_ADDED = "media_added"
    private const val TYPE_MEDIA_REMOVED = "media_removed"
    private const val TYPE_REACTION_ADDED = "reaction_added"
    private const val MEDIA_ADDED_FIELD_COUNT = 15
}

/** Domain [RealtimePublisher] adapter over the backend family's [RealtimeChannel]. */
class BackendRealtimePublisher(
    private val realtime: RealtimeChannel,
) : RealtimePublisher {
    override fun publish(spaceId: String, event: FolderEvent) {
        val payload = FolderEventCodec.encode(event)
        runBlocking { realtime.publish(spaceId, payload) }
    }
}

/**
 * Combined folder event stream for a UI session:
 *  - local [Subject] notifications (via `Subject.asFlow()`) for this process, and
 *  - backend realtime topic events, which replay the journal to late subscribers
 *    (LocalDisk family) so a second session sees uploads it missed live.
 */
class FolderEventStream(
    private val localChannel: Subject<FolderEvent>,
    private val realtime: RealtimeChannel,
) {
    fun observe(spaceId: String): Flow<FolderEvent> = merge(
        localChannel.asFlow().filter { it.folderId == spaceId },
        realtime.subscribe(spaceId).mapNotNull { event ->
            FolderEventCodec.decode(event.payload)?.takeIf { it.folderId == spaceId }
        },
    )
}
