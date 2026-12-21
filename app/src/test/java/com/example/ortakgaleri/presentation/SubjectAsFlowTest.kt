package com.example.ortakgaleri.presentation

import com.example.ortakgaleri.domain.observer.FolderChannel
import com.example.ortakgaleri.domain.observer.FolderEvent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SubjectAsFlowTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `two independent subscribers receive the same folder events`() = runTest(mainDispatcherRule.testDispatcher) {
        val channel = FolderChannel()
        val first = mutableListOf<FolderEvent>()
        val second = mutableListOf<FolderEvent>()

        val firstJob = launch(UnconfinedTestDispatcher(testScheduler)) {
            channel.asFlow().collect { first.add(it) }
        }
        val secondJob = launch(UnconfinedTestDispatcher(testScheduler)) {
            channel.asFlow().collect { second.add(it) }
        }
        runCurrent()
        assertEquals(2, channel.subscriberCount())

        val added = FolderEvent.MediaRemoved(folderId = "folder-1", mediaId = "media-1")
        channel.notifyObservers(added)

        assertEquals(listOf(added), first)
        assertEquals(listOf(added), second)

        firstJob.cancelAndJoin()
        runCurrent()
        assertEquals(1, channel.subscriberCount())

        val secondEvent = FolderEvent.MediaRemoved(folderId = "folder-1", mediaId = "media-2")
        channel.notifyObservers(secondEvent)

        assertEquals("cancelled subscriber must not receive events", 1, first.size)
        assertEquals(listOf(added, secondEvent), second)

        secondJob.cancelAndJoin()
        runCurrent()
        assertEquals(0, channel.subscriberCount())
    }

    @Test
    fun `asFlow is cold until collected`() = runTest(mainDispatcherRule.testDispatcher) {
        val channel = FolderChannel()
        val flow = channel.asFlow()
        assertEquals(0, channel.subscriberCount())

        val received = mutableListOf<FolderEvent>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            flow.collect { received.add(it) }
        }
        runCurrent()
        assertEquals(1, channel.subscriberCount())

        val event = FolderEvent.MediaRemoved(folderId = "f", mediaId = "m")
        channel.notifyObservers(event)
        assertEquals(listOf(event), received)

        job.cancelAndJoin()
        runCurrent()
        assertEquals(0, channel.subscriberCount())
    }
}
