package com.example.ortakgaleri.data.local

import com.example.ortakgaleri.data.local.RoomCommandStore
import com.example.ortakgaleri.data.local.toDomain
import com.example.ortakgaleri.domain.command.CommandRecord
import com.example.ortakgaleri.domain.port.Clock
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** "abc" baytlarının SHA-256'sı; aynı dosyadaki iki test sınıfı da kullanır. */
private const val SHA_ABC = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"

private class FixedClock(var now: Instant = Instant.parse("2024-05-17T11:23:45Z")) : Clock {
    override fun now(): Instant = now
}

class FakeUploadRecordDao : UploadRecordDao {
    val rows = LinkedHashMap<String, UploadRecordEntity>()

    override suspend fun insertIfAbsent(record: UploadRecordEntity): Long =
        if (rows.containsKey(record.mediaId)) -1L else {
            rows[record.mediaId] = record
            1L
        }

    override suspend fun update(record: UploadRecordEntity) {
        rows[record.mediaId] = record
    }

    override suspend fun byMediaId(mediaId: String): UploadRecordEntity? = rows[mediaId]

    override suspend fun findUploadedByFolderAndSha256(
        folderId: String,
        sha256: String,
    ): List<UploadRecordEntity> = rows.values
        .filter {
            it.folderId == folderId && it.sha256 == sha256 &&
                it.state == UploadRecordEntity.STATE_UPLOADED
        }
        .sortedBy { it.createdAtEpochMs }

    override suspend fun pending(): List<UploadRecordEntity> =
        rows.values.filter { it.state == UploadRecordEntity.STATE_PENDING }
            .sortedBy { it.createdAtEpochMs }

    override suspend fun attachChecksum(mediaId: String, sha256: String, updatedAtEpochMs: Long): Int {
        val row = rows[mediaId] ?: return 0
        if (row.sha256 != null && row.sha256 != sha256) return 0
        rows[mediaId] = row.copy(sha256 = sha256, updatedAtEpochMs = updatedAtEpochMs)
        return 1
    }

    override suspend fun markResult(
        mediaId: String,
        state: String,
        remoteKey: String?,
        storedSha256: String?,
        lastError: String?,
        updatedAtEpochMs: Long,
    ) {
        val row = rows[mediaId] ?: return
        rows[mediaId] = row.copy(
            state = state,
            remoteKey = remoteKey,
            storedSha256 = storedSha256,
            lastError = lastError,
            updatedAtEpochMs = updatedAtEpochMs,
        )
    }

    override suspend fun delete(mediaId: String) {
        rows.remove(mediaId)
    }
}

class UploadLedgerTest {

    private val clock = FixedClock()
    private val dao = FakeUploadRecordDao()
    private val ledger = UploadLedger(dao, clock)

    @Test
    fun reserve_createsPendingRecord_andIsIdempotentByMediaId() {
        val first = ledger.reserve("media-1", "folder-1", "a.jpg", "image/jpeg", 123L)
        assertTrue(first.created)
        assertEquals(UploadRecordEntity.STATE_PENDING, first.record.state)
        assertNull(first.record.sha256)
        assertEquals(123L, first.record.sizeBytes)

        clock.now = Instant.parse("2024-05-17T11:24:45Z")
        val second = ledger.reserve("media-1", "folder-1", "a.jpg", "image/jpeg", 123L)
        assertEquals(false, second.created)
        assertEquals(first.record.createdAtEpochMs, second.record.createdAtEpochMs)
        assertEquals(1, dao.rows.size)
    }

    @Test
    fun attachChecksum_setsSha_andRejectsDifferentShaForSameMediaId() {
        ledger.reserve("media-1", "folder-1", "a.jpg", "image/jpeg", 3L)
        val updated = ledger.attachChecksum("media-1", SHA_ABC)
        assertEquals(SHA_ABC, updated.sha256)

        // Aynı hash tekrar: idempotent.
        assertEquals(SHA_ABC, ledger.attachChecksum("media-1", SHA_ABC).sha256)

        // Farklı hash aynı mediaId: sessizce ezilmez.
        val conflict = assertThrows(UploadLedger.UploadIdempotencyConflictException::class.java) {
            ledger.attachChecksum("media-1", "deadbeef")
        }
        assertEquals("media-1", conflict.mediaId)
        assertEquals(SHA_ABC, conflict.existingSha256)
        assertEquals("deadbeef", conflict.incomingSha256)
        assertEquals(SHA_ABC, dao.rows["media-1"]!!.sha256)
    }

    @Test
    fun attachChecksum_withoutReservation_throws() {
        assertThrows(IllegalStateException::class.java) {
            ledger.attachChecksum("yok", SHA_ABC)
        }
    }

    @Test
    fun markUploaded_recordsResult_andDuplicateContentIsFindable() {
        ledger.reserve("media-1", "folder-1", "a.jpg", "image/jpeg", 3L)
        ledger.attachChecksum("media-1", SHA_ABC)
        clock.now = Instant.parse("2024-05-17T11:30:00Z")
        val uploaded = ledger.markUploaded("media-1", "spaces/folder-1/originals/media-1", SHA_ABC)

        assertEquals(UploadRecordEntity.STATE_UPLOADED, uploaded.state)
        assertEquals("spaces/folder-1/originals/media-1", uploaded.remoteKey)
        assertEquals(SHA_ABC, uploaded.storedSha256)
        assertNull(uploaded.lastError)

        val sameContent = ledger.findUploadedSameContent("folder-1", SHA_ABC)
        assertEquals(listOf("media-1"), sameContent.map { it.mediaId })
        assertTrue(ledger.findUploadedSameContent("other-folder", SHA_ABC).isEmpty())
    }

    @Test
    fun markFailed_storesErrorAndState() {
        ledger.reserve("media-1", "folder-1", "a.jpg", "image/jpeg", 3L)
        val failed = ledger.markFailed("media-1", "network down")
        assertEquals(UploadRecordEntity.STATE_FAILED, failed.state)
        assertEquals("network down", failed.lastError)
        assertTrue(kotlinx.coroutines.runBlocking { dao.pending().isEmpty() })
    }
}

class FakeCommandDao : CommandDao {
    val rows = LinkedHashMap<String, CommandRecordEntity>()

    override suspend fun upsert(record: CommandRecordEntity) {
        rows[record.id] = record
    }

    override suspend fun insertIfAbsent(record: CommandRecordEntity): Long =
        if (rows.containsKey(record.id)) -1L else {
            rows[record.id] = record
            1L
        }

    override suspend fun byId(id: String): CommandRecordEntity? = rows[id]

    override fun observeById(id: String): Flow<CommandRecordEntity?> = MutableStateFlow(rows[id])

    override suspend fun pending(): List<CommandRecordEntity> = rows.values
        .filter { it.state == CommandRecordEntity.STATE_PENDING || it.state == CommandRecordEntity.STATE_RUNNING }
        .sortedBy { it.scheduledAtEpochMs ?: it.createdAtEpochMs }

    override fun observePending(): Flow<List<CommandRecordEntity>> =
        MutableStateFlow(rows.values.toList())

    override suspend fun pendingCount(): Int = rows.values.count {
        it.state == CommandRecordEntity.STATE_PENDING || it.state == CommandRecordEntity.STATE_RUNNING
    }

    override suspend fun markRunning(id: String, attemptCount: Int, workId: String?, updatedAtEpochMs: Long): Int {
        val row = rows[id] ?: return 0
        rows[id] = row.copy(
            state = CommandRecordEntity.STATE_RUNNING,
            attemptCount = attemptCount,
            workId = workId ?: row.workId,
            updatedAtEpochMs = updatedAtEpochMs,
        )
        return 1
    }

    override suspend fun markFinished(
        id: String,
        state: String,
        attemptCount: Int,
        lastError: String?,
        updatedAtEpochMs: Long,
    ): Int {
        val row = rows[id] ?: return 0
        rows[id] = row.copy(
            state = state,
            attemptCount = attemptCount,
            lastError = lastError,
            updatedAtEpochMs = updatedAtEpochMs,
        )
        return 1
    }

    override suspend fun markCancelled(id: String, updatedAtEpochMs: Long): Int {
        val row = rows[id] ?: return 0
        rows[id] = row.copy(state = CommandRecordEntity.STATE_CANCELLED, updatedAtEpochMs = updatedAtEpochMs)
        return 1
    }

    override suspend fun updateAttempt(id: String, attemptCount: Int, updatedAtEpochMs: Long): Int {
        val row = rows[id] ?: return 0
        rows[id] = row.copy(attemptCount = attemptCount, updatedAtEpochMs = updatedAtEpochMs)
        return 1
    }

    override suspend fun delete(id: String) {
        rows.remove(id)
    }

    override suspend fun deleteFinishedBefore(beforeEpochMs: Long): Int {
        val toDelete = rows.values.filter {
            it.state in setOf(
                CommandRecordEntity.STATE_COMPLETED,
                CommandRecordEntity.STATE_FAILED,
                CommandRecordEntity.STATE_CANCELLED,
            ) && it.updatedAtEpochMs < beforeEpochMs
        }.map { it.id }
        toDelete.forEach { rows.remove(it) }
        return toDelete.size
    }
}

class RoomCommandStoreTest {

    private val clock = FixedClock()
    private val dao = FakeCommandDao()
    private val store = RoomCommandStore(dao, clock)

    @Test
    fun save_thenPending_roundTripsCommandRecord() {
        val record = CommandRecord(
            id = "cmd-1",
            type = "UPLOAD",
            payload = """{"mediaId":"m-1"}""",
            createdAt = Instant.parse("2024-05-17T10:00:00Z"),
            attempts = 2,
        )
        store.save(record)

        val pending = store.pending()
        assertEquals(1, pending.size)
        val mapped = pending.single()
        assertEquals("cmd-1", mapped.id)
        assertEquals("UPLOAD", mapped.type)
        assertEquals("""{"mediaId":"m-1"}""", mapped.payload)
        assertEquals(Instant.parse("2024-05-17T10:00:00Z"), mapped.createdAt)
        assertEquals(2, mapped.attempts)
        assertEquals(CommandRecordEntity.STATE_PENDING, dao.rows["cmd-1"]!!.state)
        assertNotNull(dao.rows["cmd-1"]!!.updatedAtEpochMs)
    }

    @Test
    fun save_sameId_updatesPayloadWithoutDuplicatingAndPreservesState() {
        val created = Instant.parse("2024-05-17T10:00:00Z")
        store.save(CommandRecord("cmd-1", "UPLOAD", "v1", created, 0))
        kotlinx.coroutines.runBlocking { dao.markRunning("cmd-1", 1, "work-1", 123L) }

        store.save(CommandRecord("cmd-1", "UPLOAD", "v2", created, 3))

        assertEquals(1, dao.rows.size)
        val row = dao.rows["cmd-1"]!!
        assertEquals("v2", row.payloadJson)
        assertEquals(3, row.attemptCount)
        assertEquals(CommandRecordEntity.STATE_RUNNING, row.state)
        assertEquals("work-1", row.workId)
        assertEquals(created.toEpochMilli(), row.createdAtEpochMs)
    }

    @Test
    fun pending_excludesFinishedRecords_andRemoveDeletes() {
        store.save(CommandRecord("p", "UPLOAD", "{}", Instant.EPOCH, 0))
        kotlinx.coroutines.runBlocking {
            dao.upsert(
                CommandRecordEntity(
                    id = "done",
                    type = "UPLOAD",
                    payloadJson = "{}",
                    state = CommandRecordEntity.STATE_COMPLETED,
                    createdAtEpochMs = 1L,
                    updatedAtEpochMs = 2L,
                ),
            )
        }
        assertEquals(listOf("p"), store.pending().map { it.id })

        store.remove("p")
        assertNull(dao.rows["p"])
        assertTrue(store.pending().isEmpty())
    }

    @Test
    fun entityToDomain_mapsFields() {
        val entity = CommandRecordEntity(
            id = "x",
            type = "DOWNLOAD",
            payloadJson = "{}",
            state = CommandRecordEntity.STATE_PENDING,
            attemptCount = 4,
            createdAtEpochMs = 500L,
            updatedAtEpochMs = 600L,
        )
        val domain = entity.toDomain()
        assertEquals("x", domain.id)
        assertEquals("DOWNLOAD", domain.type)
        assertEquals("{}", domain.payload)
        assertEquals(Instant.ofEpochMilli(500L), domain.createdAt)
        assertEquals(4, domain.attempts)
    }

    @Test
    fun shaConstantMatchesKnownVector() {
        val abc = "abc".toByteArray()
        val bytes = java.security.MessageDigest.getInstance("SHA-256").digest(abc)
        val hex = bytes.joinToString("") { "%02x".format(it) }
        assertEquals(SHA_ABC, hex)
        assertArrayEquals(abc, "abc".toByteArray())
    }
}
