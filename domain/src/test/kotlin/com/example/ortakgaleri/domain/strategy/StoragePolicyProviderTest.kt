package com.example.ortakgaleri.domain.strategy

import com.example.ortakgaleri.domain.model.EventSpace
import com.example.ortakgaleri.domain.model.EventSchedule
import com.example.ortakgaleri.domain.model.FolderSpace
import com.example.ortakgaleri.domain.model.StorageMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

class StoragePolicyProviderTest {

    private val start: Instant = Instant.parse("2026-08-01T12:00:00Z")
    private val end: Instant = start.plus(Duration.ofHours(1))
    private val uploadedAt: Instant = start.plus(Duration.ofMinutes(10))
    private val provider: StoragePolicyProvider = DefaultStoragePolicyProvider()

    @Test
    fun temporaryModeProvidesTemporaryPolicyWithPolicyDerivedExpiry() {
        val policy = provider.policyFor(StorageMode.TEMPORARY)
        val folder = FolderSpace("f1", "Trip", storageMode = StorageMode.TEMPORARY)
        val event = EventSpace(
            id = "e1",
            name = "Party",
            schedule = EventSchedule(start, end, expiresAt = end.plus(Duration.ofHours(24))),
            storageMode = StorageMode.TEMPORARY,
        )

        assertTrue(policy is TemporaryPolicy)
        assertEquals("temporary", policy.bucket)
        assertEquals(uploadedAt.plus(Duration.ofHours(72)), policy.expiresAt(uploadedAt, folder))
        assertEquals(end.plus(Duration.ofHours(24)), policy.expiresAt(uploadedAt, event))
        assertSame(
            TemporaryPolicy::class.java,
            provider.policyFor(folder).javaClass,
        )
    }

    @Test
    fun permanentModeProvidesPermanentPolicyThatNeverExpires() {
        val policy = provider.policyFor(StorageMode.PERMANENT)
        val folder = FolderSpace("f1", "Archive", storageMode = StorageMode.PERMANENT)
        val event = EventSpace(
            id = "e1",
            name = "Wedding",
            schedule = EventSchedule(start, end, expiresAt = null),
            storageMode = StorageMode.PERMANENT,
        )

        assertTrue(policy is PermanentArchive)
        assertEquals("permanent", policy.bucket)
        assertNull(policy.expiresAt(uploadedAt, folder))
        assertNull(policy.expiresAt(uploadedAt, event))
        assertNull(policy.eventExpiresAt(end))
        assertNull(policy.newEventSchedule(start, end).expiresAt)
        assertTrue(provider.policyFor(folder) is PermanentArchive)
    }

    @Test
    fun legacySpaceDefaultsToTemporaryMode() {
        val folder = FolderSpace("f1", "Legacy")

        assertEquals(StorageMode.TEMPORARY, folder.storageMode)
        assertTrue(provider.policyFor(folder) is TemporaryPolicy)
    }
}
