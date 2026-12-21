package com.example.ortakgaleri.data.backend

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

/**
 * Shared contract for every backend family's [MediaStorage] ("sözleşme testi", §7).
 *
 * The exact same suite runs against both real families:
 *  - `InMemoryMediaStorageContractTest`
 *  - `LocalDiskMediaStorageContractTest`
 * A new family (e.g. Supabase) only counts as a real family once it passes this suite too.
 *
 * Covered: upload -> download returns identical bytes, missing keys error, expired objects are
 * deleted, plus upsert idempotency, per-space listing, isolation and defensive copies.
 */
abstract class MediaStorageContractTest {

    /** Controllable clock handed to the concrete factory so expiry is tested without sleeping. */
    protected var currentTime: Instant = Instant.parse("2026-01-01T10:00:00Z")
    protected val clock: () -> Instant = { currentTime }

    protected abstract fun createStorage(): MediaStorage

    private val space = "space-alpha"

    private fun key(mediaId: String, spaceId: String = space) = MediaKey(spaceId, mediaId)

    private fun sampleBytes(): ByteArray =
        ByteArray(1024) { index -> (index % 256).toByte() }

    private fun Throwable?.isMediaNotFound(expectedKey: MediaKey): Boolean =
        this is MediaNotFoundException && this.key == expectedKey

    // --- upload -> download ------------------------------------------------------------------

    @Test
    fun `upload then download returns the exact same bytes`() = runTest {
        val storage = createStorage()
        val bytes = sampleBytes()
        val uploadedAt = currentTime
        val expiresAt = uploadedAt.plus(Duration.ofHours(72))

        val stored = storage.put(key("m1"), bytes, "image/jpeg", expiresAt)

        assertEquals(key("m1"), stored.key)
        assertEquals("image/jpeg", stored.contentType)
        assertEquals(bytes.size.toLong(), stored.sizeBytes)
        assertEquals(uploadedAt, stored.uploadedAt)
        assertEquals(expiresAt, stored.expiresAt)
        assertArrayEquals(bytes, storage.get(key("m1")))
        assertTrue(storage.exists(key("m1")))
    }

    @Test
    fun `metadata reports what was stored`() = runTest {
        val storage = createStorage()
        val bytes = sampleBytes()
        val expiresAt = currentTime.plus(Duration.ofHours(1))

        val stored = storage.put(key("m1"), bytes, "image/heic", expiresAt)

        val meta = storage.metadata(key("m1"))
        assertEquals(stored, meta)
        assertEquals("image/heic", meta.contentType)
        assertEquals(bytes.size.toLong(), meta.sizeBytes)
        assertEquals(expiresAt, meta.expiresAt)
    }

    @Test
    fun `empty payload and default content type are supported`() = runTest {
        val storage = createStorage()
        storage.put(key("empty"), ByteArray(0))

        val got = storage.get(key("empty"))
        assertEquals(0, got.size)
        val meta = storage.metadata(key("empty"))
        assertEquals("application/octet-stream", meta.contentType)
        assertEquals(0L, meta.sizeBytes)
        assertEquals(null, meta.expiresAt)
    }

    @Test
    fun `stored bytes are isolated from caller-side mutation`() = runTest {
        val storage = createStorage()
        val original = "orijinal-baytlar".toByteArray()
        val uploaded = original.copyOf()

        storage.put(key("m1"), uploaded, "image/jpeg")
        uploaded[0] = 'X'.code.toByte()

        val firstRead = storage.get(key("m1"))
        assertArrayEquals(original, firstRead)

        firstRead[0] = 'Y'.code.toByte()
        assertArrayEquals(original, storage.get(key("m1")))
    }

    // --- missing keys ------------------------------------------------------------------------

    @Test
    fun `missing key errors on read and reports absent on checks`() = runTest {
        val storage = createStorage()
        val missing = key("does-not-exist")

        assertFalse(storage.exists(missing))
        assertFalse(storage.delete(missing))
        assertTrue(runCatching { storage.get(missing) }.exceptionOrNull().isMediaNotFound(missing))
        assertTrue(runCatching { storage.metadata(missing) }.exceptionOrNull().isMediaNotFound(missing))
    }

    @Test
    fun `delete of a missing key does not remove other objects`() = runTest {
        val storage = createStorage()
        storage.put(key("m1"), sampleBytes(), "image/jpeg")

        assertFalse(storage.delete(key("other")))

        assertTrue(storage.exists(key("m1")))
        assertEquals(1, storage.list(space).size)
    }

    // --- idempotent upsert -------------------------------------------------------------------

    @Test
    fun `put with the same key is an idempotent upsert (no duplicate record)`() = runTest {
        val storage = createStorage()
        val k = key("m1")
        storage.put(k, "first".toByteArray(), "image/jpeg")

        currentTime = currentTime.plus(Duration.ofSeconds(5))
        val expiresAt = currentTime.plus(Duration.ofHours(1))
        val second = storage.put(k, "second-longer-payload".toByteArray(), "image/png", expiresAt)

        assertEquals(1, storage.list(space).size)
        assertArrayEquals("second-longer-payload".toByteArray(), storage.get(k))
        val meta = storage.metadata(k)
        assertEquals("image/png", meta.contentType)
        assertEquals(second.sizeBytes, meta.sizeBytes)
        assertEquals(currentTime, meta.uploadedAt)
        assertEquals(expiresAt, meta.expiresAt)
    }

    // --- delete ------------------------------------------------------------------------------

    @Test
    fun `delete removes the object and a second delete returns false`() = runTest {
        val storage = createStorage()
        storage.put(key("m1"), sampleBytes(), "image/jpeg")

        assertTrue(storage.delete(key("m1")))
        assertFalse(storage.exists(key("m1")))
        assertTrue(runCatching { storage.get(key("m1")) }.exceptionOrNull().isMediaNotFound(key("m1")))
        assertFalse(storage.delete(key("m1")))
        assertTrue(storage.list(space).isEmpty())
    }

    // --- listing / isolation -----------------------------------------------------------------

    @Test
    fun `list returns only the requested space ordered by media id`() = runTest {
        val storage = createStorage()
        storage.put(key("b", "space-alpha"), "b".toByteArray(), "image/jpeg")
        storage.put(key("a", "space-alpha"), "a".toByteArray(), "image/jpeg")
        storage.put(key("c", "space-beta"), "c".toByteArray(), "image/jpeg")

        assertEquals(listOf("a", "b"), storage.list("space-alpha").map { it.key.mediaId })
        assertEquals(listOf("c"), storage.list("space-beta").map { it.key.mediaId })
        assertTrue(storage.list("space-unknown").isEmpty())
    }

    @Test
    fun `same media id in different spaces does not collide`() = runTest {
        val storage = createStorage()
        storage.put(key("m1", "space-alpha"), "alpha".toByteArray(), "image/jpeg")
        storage.put(key("m1", "space-beta"), "beta".toByteArray(), "image/jpeg")

        assertArrayEquals("alpha".toByteArray(), storage.get(key("m1", "space-alpha")))
        assertArrayEquals("beta".toByteArray(), storage.get(key("m1", "space-beta")))

        storage.delete(key("m1", "space-alpha"))
        assertFalse(storage.exists(key("m1", "space-alpha")))
        assertTrue(storage.exists(key("m1", "space-beta")))
    }

    // --- expiry ------------------------------------------------------------------------------

    @Test
    fun `expired objects are deleted while fresh and permanent ones survive`() = runTest {
        val storage = createStorage()
        val t0 = currentTime
        storage.put(key("expiring"), "a".toByteArray(), "image/jpeg", expiresAt = t0.plus(Duration.ofSeconds(10)))
        storage.put(key("fresh"), "b".toByteArray(), "image/jpeg", expiresAt = t0.plus(Duration.ofHours(1)))
        storage.put(key("permanent"), "c".toByteArray(), "image/jpeg", expiresAt = null)

        assertEquals(0, storage.deleteExpired())

        currentTime = t0.plus(Duration.ofSeconds(9))
        assertEquals(0, storage.deleteExpired())
        assertTrue(storage.exists(key("expiring")))

        currentTime = t0.plus(Duration.ofSeconds(10))
        assertEquals(1, storage.deleteExpired())

        assertFalse(storage.exists(key("expiring")))
        assertTrue(runCatching { storage.get(key("expiring")) }.exceptionOrNull().isMediaNotFound(key("expiring")))
        assertTrue(runCatching { storage.metadata(key("expiring")) }.exceptionOrNull().isMediaNotFound(key("expiring")))
        assertArrayEquals("b".toByteArray(), storage.get(key("fresh")))
        assertArrayEquals("c".toByteArray(), storage.get(key("permanent")))
        assertEquals(listOf("fresh", "permanent"), storage.list(space).map { it.key.mediaId })

        // Sweeping again is a no-op.
        assertEquals(0, storage.deleteExpired())
    }

    @Test
    fun `expiry is inclusive at the exact expiresAt instant`() = runTest {
        val storage = createStorage()
        val expiresAt = currentTime.plus(Duration.ofMinutes(5))
        storage.put(key("edge"), "x".toByteArray(), "image/jpeg", expiresAt = expiresAt)

        currentTime = expiresAt.minusMillis(1)
        assertEquals(0, storage.deleteExpired())
        assertTrue(storage.exists(key("edge")))

        currentTime = expiresAt
        assertEquals(1, storage.deleteExpired())
        assertFalse(storage.exists(key("edge")))
    }

    @Test
    fun `expired object stays readable until the sweep deletes it`() = runTest {
        val storage = createStorage()
        val t0 = currentTime
        storage.put(key("expiring"), "a".toByteArray(), "image/jpeg", expiresAt = t0.plus(Duration.ofSeconds(10)))

        currentTime = t0.plus(Duration.ofHours(5))

        // Expiry alone does not delete: deletion happens only through delete/deleteExpired.
        assertTrue(storage.exists(key("expiring")))
        assertArrayEquals("a".toByteArray(), storage.get(key("expiring")))
        assertEquals(1, storage.deleteExpired())
        assertFalse(storage.exists(key("expiring")))
    }

    @Test
    fun `deleteExpired sweeps objects across all spaces`() = runTest {
        val storage = createStorage()
        val t0 = currentTime
        storage.put(key("a", "space-alpha"), "a".toByteArray(), "image/jpeg", expiresAt = t0.plusSeconds(1))
        storage.put(key("b", "space-beta"), "b".toByteArray(), "image/jpeg", expiresAt = t0.plusSeconds(1))
        storage.put(key("c", "space-beta"), "c".toByteArray(), "image/jpeg", expiresAt = t0.plusSeconds(100))

        currentTime = t0.plusSeconds(1)

        assertEquals(2, storage.deleteExpired())
        assertTrue(storage.list("space-alpha").isEmpty())
        assertEquals(listOf("c"), storage.list("space-beta").map { it.key.mediaId })
        assertNotNull(storage.metadata(key("c", "space-beta")).expiresAt)
    }
}
