package com.example.ortakgaleri.data.local

import com.example.ortakgaleri.domain.command.CommandRecord
import com.example.ortakgaleri.domain.command.CommandStore
import com.example.ortakgaleri.domain.port.Clock
import java.time.Instant
import kotlinx.coroutines.runBlocking

/**
 * Domain [CommandStore] portunun Room uygulaması.
 *
 * Port senkron olduğu için Room'un suspend DAO çağrıları `runBlocking` ile köprülenir.
 * Kayıtlar süreç ölse de kalıcıdır; `CommandFactory` bunlardan komutu yeniden üretir.
 * Alan eşlemesi: `CommandRecord.payload` ↔ `CommandRecordEntity.payloadJson`,
 * `attempts` ↔ `attemptCount`.
 */
class RoomCommandStore(
    private val dao: CommandDao,
    private val clock: Clock,
) : CommandStore {

    override fun save(record: CommandRecord) = runBlocking {
        val nowMs = clock.now().toEpochMilli()
        val existing = dao.byId(record.id)
        if (existing == null) {
            dao.insertIfAbsent(
                CommandRecordEntity(
                    id = record.id,
                    type = record.type,
                    payloadJson = record.payload,
                    state = CommandRecordEntity.STATE_PENDING,
                    attemptCount = record.attempts,
                    createdAtEpochMs = record.createdAt.toEpochMilli(),
                    updatedAtEpochMs = nowMs,
                ),
            )
            // Yarış durumunda satır başka çağrıda eklenmiş olabilir; içerik güncelle.
            val stored = dao.byId(record.id)
            if (stored != null && (stored.payloadJson != record.payload || stored.type != record.type)) {
                dao.upsert(
                    stored.copy(
                        type = record.type,
                        payloadJson = record.payload,
                        attemptCount = record.attempts,
                        updatedAtEpochMs = nowMs,
                    ),
                )
            }
        } else {
            dao.upsert(
                existing.copy(
                    type = record.type,
                    payloadJson = record.payload,
                    attemptCount = record.attempts,
                    updatedAtEpochMs = nowMs,
                ),
            )
        }
    }

    override fun pending(): List<CommandRecord> = runBlocking {
        dao.pending().map { it.toDomain() }
    }

    override fun remove(commandId: String) = runBlocking {
        dao.delete(commandId)
        Unit
    }
}

/** Entity → domain eşlemesi (RoomCommandStore ve testler aynı dönüşümü kullanır). */
internal fun CommandRecordEntity.toDomain(): CommandRecord = CommandRecord(
    id = id,
    type = type,
    payload = payloadJson,
    createdAt = Instant.ofEpochMilli(createdAtEpochMs),
    attempts = attemptCount,
)
