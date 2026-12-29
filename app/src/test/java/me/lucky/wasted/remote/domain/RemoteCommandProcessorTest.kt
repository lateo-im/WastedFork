package me.lucky.wasted.remote.domain

import kotlinx.coroutines.runBlocking

import me.lucky.wasted.Preferences
import me.lucky.wasted.admin.ResetResult
import me.lucky.wasted.remote.data.RemoteBootPolicy
import me.lucky.wasted.remote.data.RemoteCommandJournalEntity
import me.lucky.wasted.remote.data.RemoteCredentialStore
import me.lucky.wasted.remote.testing.FakeRemoteCommandDao
import me.lucky.wasted.testing.InMemorySharedPreferences

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteCommandProcessorTest {

    private class FakeApi : RemoteApi {
        val transitions = mutableListOf<TransitionCommandParams>()
        val attemptedTransitions = mutableListOf<TransitionCommandParams>()
        val failures = ArrayDeque<Throwable>()
        var failAll = false

        override suspend fun ensureAnonymousSession(forceNew: Boolean) = Unit

        override suspend fun claimEnrollment(params: ClaimEnrollmentParams): RemoteDeviceDto =
            error("not used")

        override suspend fun reconcile(params: ReconcileParams): RemoteReconcileResponse =
            error("not used")

        override suspend fun transitionCommand(params: TransitionCommandParams): RemoteCommandDto {
            attemptedTransitions.add(params)
            if (failAll) throw RemoteException(RemoteError.Network)
            failures.removeFirstOrNull()?.let { throw it }
            transitions.add(params)
            return RemoteCommandDto(
                id = params.commandId,
                actionId = "action",
                commandType = RemoteCommandType.RESET_TIMER,
                state = params.newState,
                createdAt = "t",
                expiresAt = "t",
            )
        }
    }

    private var now = 5_000L
    private val dao = FakeRemoteCommandDao()
    private val api = FakeApi()
    private val credentials = RemoteCredentialStore(InMemorySharedPreferences()).apply {
        enrolled = true
        deviceId = "device-1"
    }
    private var debug = false
    private var restartResult = true
    private var restartCalls = 0
    private var lockCalls = 0
    private var resetResult: ResetResult = ResetResult.Initiated("Device reset initiated")
    private val resetCalls = mutableListOf<ResetResult>()
    private val debugWrites = mutableListOf<Boolean>()
    private var debugWriteFails = false
    private val emitted = mutableListOf<RemoteEvent>()

    private fun seed(commandId: String, type: String = "reset_timer", state: String = "queued") {
        dao.commands[commandId] = RemoteCommandJournalEntity(
            commandId = commandId,
            type = type,
            state = state,
            receivedAt = now,
            executingAt = null,
            terminalAt = null,
        )
    }

    private fun processor(
        debugProvider: () -> Boolean = { debug },
        bootDebugProvider: (() -> Boolean)? = null,
        setDebugModeProvider: ((Boolean) -> Unit)? = null,
    ) = RemoteCommandProcessor(
        api = api,
        dao = dao,
        credentials = credentials,
        timer = object : RemoteTimerPort {
            override fun restartIfActive(): Boolean {
                restartCalls++
                return restartResult
            }
        },
        debugMode = bootDebugProvider ?: debugProvider,
        setDebugMode = setDebugModeProvider ?: { enabled ->
            if (debugWriteFails) {
                error("preference unavailable")
            } else {
                debug = enabled
                debugWrites.add(enabled)
            }
            Unit
        },
        reset = {
            resetResult.also { resetCalls.add(it) }
        },
        lock = { lockCalls++; true },
        events = RemoteEventSink { emitted.add(it) },
        clock = { now },
    )

    private fun sent() = api.transitions.map {
        "${it.expectedState.name.lowercase()}->${it.newState.name.lowercase()}"
    }

    @Test
    fun `reset timer follows the documented order and reports restarted`() = runBlocking {
        seed("c1")

        val outcome = processor().processPending()

        assertEquals(1, outcome.processed)
        assertEquals(
            listOf("queued->received", "received->executing", "executing->applied"),
            sent(),
        )
        assertEquals("restarted", api.transitions.last().resultCode)
        assertEquals("applied", dao.commands.getValue("c1").state)
        assertEquals(1, restartCalls)
        assertEquals(listOf(RemoteEvent.Kind.RESET_TIMER_APPLIED), emitted.map { it.kind })
    }

    @Test
    fun `lock now locks once and applies without touching the reset path`() = runBlocking {
        seed("c1", type = "lock_now")

        val outcome = processor().processPending()

        assertEquals(1, outcome.processed)
        assertEquals(
            listOf("queued->received", "received->executing", "executing->applied"),
            sent(),
        )
        assertEquals("locked", api.transitions.last().resultCode)
        assertEquals("applied", dao.commands.getValue("c1").state)
        assertEquals(1, lockCalls)
        assertTrue(resetCalls.isEmpty())
        assertEquals(listOf(RemoteEvent.Kind.LOCK_APPLIED), emitted.map { it.kind })
    }

    @Test
    fun `reset timer records inactive truthfully`() = runBlocking {
        restartResult = false
        seed("c1")

        processor().processPending()

        assertEquals("inactive", api.transitions.last().resultCode)
        assertEquals("applied", dao.commands.getValue("c1").state)
    }

    @Test
    fun `force reset is blocked by debug mode without touching the reset gate`() = runBlocking {
        debug = true
        seed("c1", type = "force_reset")

        processor().processPending()

        assertEquals(listOf("queued->received", "received->debug_blocked"), sent())
        assertEquals("debug_blocked", dao.commands.getValue("c1").state)
        assertTrue(resetCalls.isEmpty())
        assertEquals(listOf(RemoteEvent.Kind.DEBUG_BLOCKED), emitted.map { it.kind })
    }

    @Test
    fun `debug mode on blocks force reset with zero calls and terminal state when server fails`() =
        runBlocking {
            debug = true
            api.failAll = true
            seed("c1", type = "force_reset")

            val outcome = processor().processPending()

            assertEquals(1, outcome.processed)
            assertEquals("debug_blocked", dao.commands.getValue("c1").state)
            assertTrue(resetCalls.isEmpty())
            assertTrue(api.transitions.isEmpty())
            assertTrue(api.attemptedTransitions.isNotEmpty())
            assertEquals(listOf(RemoteEvent.Kind.DEBUG_BLOCKED), emitted.map { it.kind })
        }

    @Test
    fun `unreadable debug mode fails closed and blocks with zero calls`() = runBlocking {
        seed("c1", type = "force_reset")

        processor(debugProvider = { throw IllegalStateException("corrupt") }).processPending()

        assertEquals("debug_blocked", dao.commands.getValue("c1").state)
        assertTrue(resetCalls.isEmpty())
    }

    @Test
    fun `debug blocked result after marker persists terminal debug state`() = runBlocking {
        resetResult = ResetResult.DebugBlocked("Debug Mode ON")
        seed("c1", type = "force_reset")

        processor().processPending()

        assertEquals(1, resetCalls.size)
        val row = dao.commands.getValue("c1")
        assertEquals("debug_blocked", row.state)
        assertEquals(now, row.executingAt)
        assertEquals(now, row.terminalAt)
        assertEquals("executing->debug_blocked", sent().last())
        assertEquals(listOf(RemoteEvent.Kind.DEBUG_BLOCKED), emitted.map { it.kind })
    }

    @Test
    fun `force reset executes once when every server transition fails`() = runBlocking {
        api.failAll = true
        seed("c1", type = "force_reset")

        val outcome = processor().processPending()

        assertEquals(1, outcome.processed)
        assertEquals(1, resetCalls.size)
        assertEquals("reset_initiated", dao.commands.getValue("c1").state)
        assertTrue(api.transitions.isEmpty())
        assertTrue(api.attemptedTransitions.isNotEmpty())
        assertEquals(listOf(RemoteEvent.Kind.FORCE_RESET_INITIATED), emitted.map { it.kind })
    }

    @Test
    fun `force reset executes once without a support precheck`() = runBlocking {
        seed("c1", type = "force_reset")

        processor().processPending()

        assertEquals(
            listOf("queued->received", "received->executing", "executing->reset_initiated"),
            sent(),
        )
        assertEquals("reset_initiated", dao.commands.getValue("c1").state)
        assertEquals(1, resetCalls.size)
        assertEquals(listOf(RemoteEvent.Kind.FORCE_RESET_INITIATED), emitted.map { it.kind })
    }

    @Test
    fun `marker persistence failure prevents the reset call`() = runBlocking {
        dao.updateFailure = { _, state ->
            if (state == "executing") IllegalStateException("disk full") else null
        }
        seed("c1", type = "force_reset")

        val outcome = processor().processPending()

        assertEquals(1, outcome.failed)
        assertTrue(resetCalls.isEmpty())
        assertEquals("failed", dao.commands.getValue("c1").state)
        assertEquals(listOf(RemoteEvent.Kind.COMMAND_FAILED), emitted.map { it.kind })
    }

    @Test
    fun `best effort result persists terminal local state and is never retried`() = runBlocking {
        resetResult = ResetResult.BestEffort("Best-effort cleanup completed")
        seed("c1", type = "force_reset")

        val first = processor().processPending()

        assertEquals(1, first.processed)
        assertEquals(1, resetCalls.size)
        assertEquals("failed", dao.commands.getValue("c1").state)
        assertEquals("executing->failed", sent().last())
        assertEquals("best_effort", api.transitions.last().resultCode)
        assertEquals(listOf(RemoteEvent.Kind.COMMAND_FAILED), emitted.map { it.kind })
        assertFalse(emitted.single().kind == RemoteEvent.Kind.FORCE_RESET_INITIATED)
        assertTrue(emitted.single().message.contains("Best-effort", ignoreCase = true))

        val second = processor().processPending()
        assertEquals(0, second.processed)
        assertEquals(1, resetCalls.size)
        assertEquals("failed", dao.commands.getValue("c1").state)
    }

    @Test
    fun `failed result is terminal and never retried`() = runBlocking {
        resetResult = ResetResult.Failed("all backends failed")
        seed("c1", type = "force_reset")

        processor().processPending()
        processor().processPending()

        assertEquals(1, resetCalls.size)
        assertEquals("failed", dao.commands.getValue("c1").state)
        assertEquals("executing->failed", sent().last())
        assertEquals("failed", api.transitions.last().resultCode)
    }

    @Test
    fun `interrupted force reset is marked terminal despite server failure and never executed`() =
        runBlocking {
            api.failAll = true
            seed("c1", type = "force_reset", state = "executing")
            dao.commands["c1"] = dao.commands.getValue("c1").copy(executingAt = now - 1_000)

            processor().processPending()

            assertEquals("failed", dao.commands.getValue("c1").state)
            assertTrue(resetCalls.isEmpty())
            val attempted = api.attemptedTransitions.single()
            assertEquals(RemoteCommandState.EXECUTING, attempted.expectedState)
            assertEquals(RemoteCommandState.FAILED, attempted.newState)
            assertEquals("interrupted_before_reset", attempted.resultCode)
            assertEquals(listOf(RemoteEvent.Kind.COMMAND_FAILED), emitted.map { it.kind })
        }

    @Test
    fun `redelivered terminal force reset is ignored and never re-executed`() = runBlocking {
        seed("c1", type = "force_reset", state = "reset_initiated")
        val inserted = dao.insertCommand(
            RemoteCommandJournalEntity(
                commandId = "c1",
                type = "force_reset",
                state = "queued",
                receivedAt = now,
                executingAt = null,
                terminalAt = null,
            ),
        )

        val outcome = processor().processPending()

        assertEquals(-1L, inserted)
        assertEquals(0, outcome.processed)
        assertEquals(0, outcome.failed)
        assertEquals("reset_initiated", dao.commands.getValue("c1").state)
        assertTrue(resetCalls.isEmpty())
        assertTrue(api.attemptedTransitions.isEmpty())
    }

    @Test
    fun `direct boot uses boot policy debug gate and has no server or support pre-gate`() =
        runBlocking {
            val policy = RemoteBootPolicy(InMemorySharedPreferences(), defaultDebugMode = true)
            api.failAll = true
            seed("c1", type = "force_reset")

            processor(bootDebugProvider = { policy.debugMode }).processPending()

            assertEquals("debug_blocked", dao.commands.getValue("c1").state)
            assertTrue(resetCalls.isEmpty())

            policy.debugMode = false
            seed("c2", type = "force_reset")
            processor(bootDebugProvider = { policy.debugMode }).processPending()

            assertEquals("reset_initiated", dao.commands.getValue("c2").state)
            assertEquals(1, resetCalls.size)
        }

    @Test
    fun `interrupted reset timer finishes idempotently`() = runBlocking {
        seed("c1", type = "reset_timer", state = "executing")

        processor().processPending()

        assertEquals(listOf("executing->applied"), sent())
        assertEquals("applied", dao.commands.getValue("c1").state)
        assertEquals(1, restartCalls)
    }

    @Test
    fun `retryable send failures leave the command pending`() = runBlocking {
        api.failures.add(RemoteException(RemoteError.Network))
        seed("c1")

        val outcome = processor().processPending()

        assertEquals(1, outcome.failed)
        assertTrue(api.transitions.isEmpty())
        assertEquals("queued", dao.commands.getValue("c1").state)
    }

    @Test
    fun `fatal send conflicts mark the command failed`() = runBlocking {
        api.failures.add(RemoteException(RemoteError.Conflict))
        seed("c1")

        processor().processPending()

        assertEquals("failed", dao.commands.getValue("c1").state)
    }

    @Test
    fun `terminal commands are never re-executed`() = runBlocking {
        seed("c1", state = "applied")

        val outcome = processor().processPending()

        assertEquals(0, outcome.processed)
        assertEquals(0, outcome.failed)
        assertTrue(api.transitions.isEmpty())
    }

    @Test
    fun `unenrolled device processes nothing`() = runBlocking {
        credentials.enrolled = false
        credentials.deviceId = null
        seed("c1")

        val outcome = processor().processPending()

        assertEquals(0, outcome.processed)
        assertTrue(api.transitions.isEmpty())
    }

    @Test
    fun `debug mode enable applies without consulting the reset gate`() = runBlocking {
        debug = false
        seed("c1", type = "debug_mode_on")

        processor().processPending()

        assertEquals(
            listOf("queued->received", "received->executing", "executing->applied"),
            sent(),
        )
        assertEquals("enabled", api.transitions.last().resultCode)
        assertEquals(listOf(true), debugWrites)
        assertEquals("applied", dao.commands.getValue("c1").state)
        assertEquals(0, restartCalls)
        assertTrue(resetCalls.isEmpty())
        assertEquals(listOf(RemoteEvent.Kind.DEBUG_MODE_CHANGED), emitted.map { it.kind })
        assertTrue(emitted.single().message.contains("now ON"))
    }

    @Test
    fun `debug mode disable writes the preference exactly once`() = runBlocking {
        debug = true
        seed("c1", type = "debug_mode_off")

        processor().processPending()

        assertEquals("disabled", api.transitions.last().resultCode)
        assertEquals(listOf(false), debugWrites)
        assertEquals("applied", dao.commands.getValue("c1").state)
        assertTrue(resetCalls.isEmpty())
    }

    @Test
    fun `debug mode already enabled skips the write`() = runBlocking {
        debug = true
        seed("c1", type = "debug_mode_on")

        processor().processPending()

        assertEquals("already_enabled", api.transitions.last().resultCode)
        assertTrue(debugWrites.isEmpty())
        assertEquals("applied", dao.commands.getValue("c1").state)
    }

    @Test
    fun `debug mode already disabled skips the write`() = runBlocking {
        debug = false
        seed("c1", type = "debug_mode_off")

        processor().processPending()

        assertEquals("already_disabled", api.transitions.last().resultCode)
        assertTrue(debugWrites.isEmpty())
        assertEquals("applied", dao.commands.getValue("c1").state)
    }

    @Test
    fun `debug mode preference failure fails the command without touching reset`() = runBlocking {
        debugWriteFails = true
        debug = false
        seed("c1", type = "debug_mode_on")

        processor().processPending()

        assertEquals(
            listOf("queued->received", "received->executing", "executing->failed"),
            sent(),
        )
        assertEquals("debug_mode_write_failed", api.transitions.last().resultCode)
        assertEquals("failed", dao.commands.getValue("c1").state)
        assertTrue(resetCalls.isEmpty())
        assertEquals(listOf(RemoteEvent.Kind.COMMAND_FAILED), emitted.map { it.kind })
    }

    @Test
    fun `interrupted debug mode enable is re-applied idempotently`() = runBlocking {
        debug = false
        seed("c1", type = "debug_mode_on", state = "executing")

        processor().processPending()

        assertEquals(listOf("executing->applied"), sent())
        assertEquals(listOf(true), debugWrites)
        assertEquals("applied", dao.commands.getValue("c1").state)
        assertEquals(0, restartCalls)
    }

    @Test
    fun `interrupted debug mode disable is re-applied`() = runBlocking {
        debug = true
        seed("c1", type = "debug_mode_off", state = "executing")

        processor().processPending()

        assertEquals(listOf("executing->applied"), sent())
        assertEquals("disabled", api.transitions.single().resultCode)
        assertEquals(listOf(false), debugWrites)
        assertEquals("applied", dao.commands.getValue("c1").state)
    }

    @Test
    fun `debug mode on commit failure is not applied and reports write failure`() = runBlocking {
        val credential = InMemorySharedPreferences()
        val mirror = InMemorySharedPreferences()
        val prefs = Preferences.create(true, false, mirror, { credential })
        prefs.initializeDebugModeIfMissing()
        assertFalse(prefs.isDebugMode)
        credential.commitResult = false
        seed("c1", type = "debug_mode_on")

        processor(
            debugProvider = { prefs.isDebugMode },
            setDebugModeProvider = { prefs.isDebugMode = it },
        ).processPending()

        assertEquals(
            listOf("queued->received", "received->executing", "executing->failed"),
            sent(),
        )
        assertEquals("debug_mode_write_failed", api.transitions.last().resultCode)
        assertEquals("failed", dao.commands.getValue("c1").state)
        assertFalse(prefs.isDebugMode)
        assertEquals(listOf(RemoteEvent.Kind.COMMAND_FAILED), emitted.map { it.kind })
        assertFalse(emitted.any { it.kind == RemoteEvent.Kind.DEBUG_MODE_CHANGED })
    }

    @Test
    fun `debug mode on commit exception is not applied and reports write failure`() = runBlocking {
        val credential = InMemorySharedPreferences()
        val mirror = InMemorySharedPreferences()
        val prefs = Preferences.create(true, false, mirror, { credential })
        prefs.initializeDebugModeIfMissing()
        credential.commitThrows = IllegalStateException("disk full")
        seed("c1", type = "debug_mode_on")

        processor(
            debugProvider = { prefs.isDebugMode },
            setDebugModeProvider = { prefs.isDebugMode = it },
        ).processPending()

        assertEquals("debug_mode_write_failed", api.transitions.last().resultCode)
        assertEquals("failed", dao.commands.getValue("c1").state)
        assertFalse(prefs.isDebugMode)
        assertEquals(listOf(RemoteEvent.Kind.COMMAND_FAILED), emitted.map { it.kind })
    }

    @Test
    fun `debug mode on read-back mismatch is not applied and reports write failure`() = runBlocking {
        val credential = InMemorySharedPreferences()
        val mirror = InMemorySharedPreferences()
        val prefs = Preferences.create(true, false, mirror, { credential })
        prefs.initializeDebugModeIfMissing()
        credential.dropWrites = true
        seed("c1", type = "debug_mode_on")

        processor(
            debugProvider = { prefs.isDebugMode },
            setDebugModeProvider = { prefs.isDebugMode = it },
        ).processPending()

        assertEquals("debug_mode_write_failed", api.transitions.last().resultCode)
        assertEquals("failed", dao.commands.getValue("c1").state)
        assertFalse(prefs.isDebugMode)
        assertEquals(listOf(RemoteEvent.Kind.COMMAND_FAILED), emitted.map { it.kind })
    }

    @Test
    fun `no-op debug mode writer fails read-back verification`() = runBlocking {
        debug = false
        seed("c1", type = "debug_mode_on")

        processor(
            setDebugModeProvider = { debugWrites.add(it) },
        ).processPending()

        assertEquals("debug_mode_write_failed", api.transitions.last().resultCode)
        assertEquals("failed", dao.commands.getValue("c1").state)
        assertFalse(debug)
        assertEquals(listOf(RemoteEvent.Kind.COMMAND_FAILED), emitted.map { it.kind })
    }

    @Test
    fun `debug mode off failure keeps debug mode on and force reset blocked`() = runBlocking {
        val credential = InMemorySharedPreferences()
        val mirror = InMemorySharedPreferences()
        val prefs = Preferences.create(true, false, mirror, { credential })
        prefs.isDebugMode = true
        credential.commitResult = false
        seed("c1", type = "debug_mode_off")

        processor(
            debugProvider = { prefs.isDebugMode },
            setDebugModeProvider = { prefs.isDebugMode = it },
        ).processPending()

        assertEquals("debug_mode_write_failed", api.transitions.last().resultCode)
        assertEquals("failed", dao.commands.getValue("c1").state)
        assertTrue(prefs.isDebugMode)
        assertEquals(listOf(RemoteEvent.Kind.COMMAND_FAILED), emitted.map { it.kind })

        seed("c2", type = "force_reset")
        processor(
            debugProvider = { prefs.isDebugMode },
            setDebugModeProvider = { prefs.isDebugMode = it },
        ).processPending()

        assertEquals("debug_blocked", dao.commands.getValue("c2").state)
        assertTrue(resetCalls.isEmpty())
    }

    @Test
    fun `interrupted debug mode write failure is reported as failed not applied`() = runBlocking {
        debug = false
        debugWriteFails = true
        seed("c1", type = "debug_mode_on", state = "executing")

        processor().processPending()

        assertEquals(listOf("executing->failed"), sent())
        assertEquals("debug_mode_write_failed", api.transitions.single().resultCode)
        assertEquals("failed", dao.commands.getValue("c1").state)
        assertEquals(listOf(RemoteEvent.Kind.COMMAND_FAILED), emitted.map { it.kind })
        assertTrue(debugWrites.isEmpty())
    }
}
