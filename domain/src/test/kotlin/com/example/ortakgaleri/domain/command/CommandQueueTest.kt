package com.example.ortakgaleri.domain.command

import com.example.ortakgaleri.domain.port.CommandScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandQueueTest {

    private class FakeCommandStore : CommandStore {
        val records = LinkedHashMap<String, CommandRecord>()
        override fun save(record: CommandRecord) {
            records[record.id] = record
        }

        override fun pending(): List<CommandRecord> = records.values.toList()

        override fun remove(commandId: String) {
            records.remove(commandId)
        }
    }

    private class FakeScheduler : CommandScheduler {
        val scheduled = mutableListOf<String>()
        val cancelled = mutableListOf<String>()
        override fun schedule(commandId: String) {
            scheduled.add(commandId)
        }

        override fun cancel(commandId: String) {
            cancelled.add(commandId)
        }
    }

    @Test
    fun enqueuePersistsBeforeSchedulingAndCancelRemoves() {
        val store = FakeCommandStore()
        val scheduler = FakeScheduler()
        val queue = CommandQueue(store, scheduler)
        val record = CommandRecord(id = "cmd-1", type = "download", payload = "{\"mediaId\":\"m1\"}")

        queue.enqueue(record)

        assertEquals(listOf(record), queue.pending())
        assertEquals(listOf("cmd-1"), scheduler.scheduled)

        queue.cancel("cmd-1")

        assertTrue(queue.pending().isEmpty())
        assertEquals(listOf("cmd-1"), scheduler.cancelled)
    }
}
