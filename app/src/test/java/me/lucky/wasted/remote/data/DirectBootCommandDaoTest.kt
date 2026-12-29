package me.lucky.wasted.remote.data

import kotlinx.coroutines.runBlocking

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DirectBootCommandDaoTest {

    private fun command(state: String) = RemoteCommandJournalEntity(
        commandId = "c1",
        type = "force_reset",
        state = state,
        receivedAt = 1L,
        executingAt = null,
        terminalAt = null,
    )

    private fun outboxEntry(
        id: String,
        commandId: String,
        createdAt: Long,
    ) = RemoteOutboxEntity(
        id = id,
        kind = "transition",
        commandId = commandId,
        payload = "{}",
        createdAt = createdAt,
        attemptCount = 0,
        nextAttemptAt = 100L,
    )

    @Test
    fun `conditional state update cannot resurrect an expired row`() = runBlocking {
        val dao = DirectBootCommandDao()
        dao.insertCommand(command("queued"))
        assertEquals(1, dao.expireMissingPending(emptyList(), 10L))

        val updated = dao.updateCommandState(
            "c1",
            listOf("queued", "received"),
            "executing",
            20L,
            null,
        )

        assertEquals(0, updated)
        assertEquals("expired", dao.commandById("c1")?.state)
    }

    @Test
    fun `terminal update requires the expected executing state`() = runBlocking {
        val dao = DirectBootCommandDao()
        dao.insertCommand(command("queued"))
        assertEquals(
            1,
            dao.updateCommandState("c1", listOf("queued", "received"), "executing", 20L, null),
        )

        assertEquals(
            0,
            dao.updateCommandState("c1", listOf("queued", "received"), "failed", 20L, 30L),
        )
        assertEquals(
            1,
            dao.updateCommandState("c1", listOf("executing"), "reset_initiated", 20L, 30L),
        )

        val row = dao.commandById("c1")
        assertEquals("reset_initiated", row?.state)
        assertEquals(20L, row?.executingAt)
        assertEquals(30L, row?.terminalAt)
    }

    @Test
    fun `deleting outbox for a command removes only its chain`() = runBlocking {
        val dao = DirectBootCommandDao()
        dao.insertOutbox(outboxEntry("e1", "c1", 1L))
        dao.insertOutbox(outboxEntry("e2", "c1", 2L))
        dao.insertOutbox(outboxEntry("e3", "c2", 3L))

        assertEquals(2, dao.deleteOutboxForCommand("c1"))

        assertEquals(listOf("e3"), dao.dueOutbox(100L, 10).map { it.id })
    }

    @Test
    fun `deferring outbox entries delays a whole command chain`() = runBlocking {
        val dao = DirectBootCommandDao()
        dao.insertOutbox(outboxEntry("e1", "c1", 1L))
        dao.insertOutbox(outboxEntry("e2", "c1", 2L))
        dao.insertOutbox(outboxEntry("e3", "c2", 3L))

        dao.deferOutboxForCommand("c1", 1_000L)

        val dueNow = dao.dueOutbox(100L, 10)
        assertEquals(listOf("e3"), dueNow.map { it.id })
        val dueLater = dao.dueOutbox(1_000L, 10)
        assertEquals(listOf("e1", "e2", "e3"), dueLater.map { it.id })
        assertTrue(dueLater.all { it.nextAttemptAt <= 1_000L })
    }
}
