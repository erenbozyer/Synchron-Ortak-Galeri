package com.example.ortakgaleri.domain.observer

import com.example.ortakgaleri.domain.model.MediaItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderChannelTest {

    private val media = MediaItem(id = "m1", name = "photo.jpg", sizeBytes = 2048L)
    private val added = FolderEvent.MediaAdded(folderId = "folder-1", media = media)

    @Test
    fun notifiesAllSubscribersWithSameEvent() {
        val channel = FolderChannel()
        val galleryList = mutableListOf<FolderEvent>()
        val badgeCounter = mutableListOf<FolderEvent>()

        val gallerySubscription = channel.subscribe { galleryList.add(it) }
        val badgeSubscription = channel.subscribe { badgeCounter.add(it) }

        channel.notifyObservers(added)

        assertEquals(2, channel.subscriberCount())
        assertEquals(listOf<FolderEvent>(added), galleryList)
        assertEquals(listOf<FolderEvent>(added), badgeCounter)
        assertTrue(galleryList.single() === badgeCounter.single())

        gallerySubscription.unsubscribe()
        badgeSubscription.unsubscribe()
        assertEquals(0, channel.subscriberCount())
    }

    @Test
    fun unsubscribeStopsThatSubscriberOnly() {
        val channel = FolderChannel()
        val first = mutableListOf<FolderEvent>()
        val second = mutableListOf<FolderEvent>()
        val firstSubscription = channel.subscribe { first.add(it) }
        channel.subscribe { second.add(it) }

        firstSubscription.unsubscribe()

        val reaction = FolderEvent.ReactionAdded(
            folderId = "folder-1",
            mediaId = "m1",
            reaction = "heart",
            memberId = "member-2",
        )
        channel.notifyObservers(reaction)

        assertTrue(first.isEmpty())
        assertEquals(listOf<FolderEvent>(reaction), second)
        assertEquals(1, channel.subscriberCount())
    }

    @Test
    fun unsubscribeIsIdempotentAndDoesNotRemoveOtherSubscriptions() {
        val channel = FolderChannel()
        val events = mutableListOf<FolderEvent>()
        val subscriptionA = channel.subscribe { events.add(it) }
        val subscriptionB = channel.subscribe { events.add(it) }

        subscriptionA.unsubscribe()
        subscriptionA.unsubscribe()

        channel.notifyObservers(added)

        assertEquals(1, channel.subscriberCount())
        assertEquals(1, events.size)

        subscriptionB.unsubscribe()
        channel.notifyObservers(added)
        assertEquals(1, events.size)
        assertEquals(0, channel.subscriberCount())
    }

    @Test
    fun subscribingOrUnsubscribingDuringNotificationIsSafe() {
        val channel = FolderChannel()
        val receivedByA = mutableListOf<FolderEvent>()
        val receivedByLate = mutableListOf<FolderEvent>()
        lateinit var subscriptionB: Subscription

        channel.subscribe { event ->
            receivedByA.add(event)
            // Unsubscribe B and subscribe a new observer while notifying.
            if (receivedByA.size == 1) {
                subscriptionB.unsubscribe()
                channel.subscribe { receivedByLate.add(it) }
            }
        }
        subscriptionB = channel.subscribe { }.also { /* B is a no-op observer */ }

        val c = mutableListOf<FolderEvent>()
        channel.subscribe { c.add(it) }

        channel.notifyObservers(added)

        // A and C got this event; the observer added during notification did not.
        assertEquals(1, receivedByA.size)
        assertEquals(1, c.size)
        assertTrue(receivedByLate.isEmpty())

        channel.notifyObservers(added)
        assertEquals(2, receivedByA.size)
        assertEquals(1, receivedByLate.size)
    }

    @Test
    fun folderEventsCarryTheirPayload() {
        val removed = FolderEvent.MediaRemoved("folder-1", "m1")
        val reaction = FolderEvent.ReactionAdded("folder-1", "m1", "fire", "member-9")

        assertEquals("folder-1", added.folderId)
        assertEquals(media, added.media)
        assertEquals("m1", removed.mediaId)
        assertEquals("fire", reaction.reaction)
        assertEquals("member-9", reaction.memberId)
    }
}
