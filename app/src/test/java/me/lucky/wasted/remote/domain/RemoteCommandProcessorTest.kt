package me.lucky.wasted.remote.domain

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

import me.lucky.wasted.Preferences
import me.lucky.wasted.admin.ResetResult
import me.lucky.wasted.admin.wipe.FakeWipeBackend
import me.lucky.wasted.admin.wipe.WipeAttemptResult
import me.lucky.wasted.admin.wipe.WipeCapability
import me.lucky.wasted.admin.wipe.WipeOrchestrator
import me.lucky.wasted.admin.wipe.WipeOutcome
import me.lucky.wasted.admin.wipe.WipeReport
import me.lucky.wasted.remote.data.RemoteBootPolicy
import me.lucky.wasted.remote.data.RemoteCommandJournalEntity
import me.lucky.wasted.remote.data.RemoteCredentialStore
import me.lucky.wasted.remote.testing.FakeRemoteCommandDao
import me.lucky.wasted.testing.InMemorySharedPreferences

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteCommandProcessorTest {

    private class FakeApi : RemoteApi {
        val transitions = mutableListOf<TransitionCommandParams>()
        val attemptedTransitions = mutableListOf<TransitionCommandParams>()
        val failures = ArrayDeque<Throwable>()
        var failAll = false
        var transitionGate: CompletableDeferred<Unit>? = null
        var reconcileCalls = 0
        var reconcileResponse: RemoteReconcileResponse? = null

        override suspend fun ensureAnonymousSession(forceNew: Boolean) = Unit

        override suspend fun claimEnrollment(params: ClaimEnrollmentParams): RemoteDeviceDto =
            error("not used")

        override suspend fun reconcile(params: ReconcileParams): RemoteReconcileResponse {
            reconcileCalls++
            return reconcileResponse ?: error("not used")
        }

        override suspend fun transitionCommand(params: TransitionCommandParams): RemoteCommandDto {
            transitionGate?.await()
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
    private val queuedTransitions = mutableListOf<TransitionCommandParams>()
    private var queueFailure: Throwable? = null
    private var queueGate: CompletableDeferred<Unit>? = null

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

    private fun coordinator(
        backingApi: RemoteApi = api,
        timeoutMillis: Long = 10_000L,
    ) = RemoteSyncCoordinator(
        api = backingApi,
        dao = dao,
        credentials = credentials,
        statusProvider = {
            LocalRemoteStatus(
                appliedGlobalSettingsRevision = 0L,
                appliedDeviceSettingsRevision = 0L,
                lockTimerMinutes = 1440,
                usbTriggerEnabled = true,
                lockTriggerEnabled = true,
                timerRemainingSeconds = 0L,
                timerRunning = false,
                debugMode = debug,
                resetSupported = true,
                remoteEnabled = true,
                batteryPercent = 73,
                batteryCharging = false,
                appVersion = "4.0.0",
                androidSdk = 34,
                androidRelease = "14",
            )
        },
        settingsApplier = object : RemoteSettingsApplierPort {
            override fun applyLockTimerMinutes(minutes: Int) = Unit
            override fun applyUsbTrigger(enabled: Boolean) = Unit
            override fun applyLockTrigger(enabled: Boolean) = Unit
        },
        isRemoteAvailable = { true },
        events = RemoteEventSink { emitted.add(it) },
        clock = { now },
        transitionTimeoutMillis = timeoutMillis,
    )

    private fun processor(
        debugProvider: () -> Boolean = { debug },
        bootDebugProvider: (() -> Boolean)? = null,
        setDebugModeProvider: ((Boolean) -> Unit)? = null,
        queueProvider: (suspend (TransitionCommandParams) -> Unit)? = null,
        resetProvider: (() -> ResetResult)? = null,
        outboxQueueTimeoutMillis: Long = 2_000L,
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
        reset = resetProvider ?: {
            resetResult.also { resetCalls.add(it) }
        },
        queueTransition = queueProvider ?: { params ->
            queueFailure?.let { throw it }
            queueGate?.await()
            queuedTransitions.add(params)
            Unit
        },
        lock = { lockCalls++; true },
        events = RemoteEventSink { emitted.add(it) },
        clock = { now },
        outboxQueueTimeoutMillis = outboxQueueTimeoutMillis,
    )

    private fun sent() = api.transitions.map {
        "${it.expectedState.name.lowercase()}->${it.newState.name.lowercase()}"
    }

    private fun queued() = queuedTransitions.map {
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

        assertEquals(listOf("queued->received", "received->debug_blocked"), queued())
        assertEquals("debug_mode", queuedTransitions.last().resultCode)
        assertEquals("debug_blocked", dao.commands.getValue("c1").state)
        assertTrue(resetCalls.isEmpty())
        assertTrue(api.attemptedTransitions.isEmpty())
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
            assertTrue(api.attemptedTransitions.isEmpty())
            assertEquals(listOf("queued->received", "received->debug_blocked"), queued())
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
        assertEquals(
            listOf("queued->received", "received->executing", "executing->debug_blocked"),
            queued(),
        )
        assertEquals("debug_mode", queuedTransitions.last().resultCode)
        assertTrue(api.attemptedTransitions.isEmpty())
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
        assertTrue(api.attemptedTransitions.isEmpty())
        assertEquals(
            listOf("queued->received", "received->executing", "executing->reset_initiated"),
            queued(),
        )
        assertEquals(listOf(RemoteEvent.Kind.FORCE_RESET_INITIATED), emitted.map { it.kind })
    }

    @Test
    fun `force reset executes once without a support precheck`() = runBlocking {
        seed("c1", type = "force_reset")

        processor().processPending()

        assertEquals(
            listOf("queued->received", "received->executing", "executing->reset_initiated"),
            queued(),
        )
        assertEquals("accepted", queuedTransitions.last().resultCode)
        assertTrue(sent().isEmpty())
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
        assertEquals("executing->failed", queued().last())
        assertEquals("best_effort", queuedTransitions.last().resultCode)
        assertEquals(listOf(RemoteEvent.Kind.COMMAND_FAILED), emitted.map { it.kind })
        assertFalse(emitted.single().kind == RemoteEvent.Kind.FORCE_RESET_INITIATED)
        assertTrue(emitted.single().message.contains("Best-effort", ignoreCase = true))

        val second = processor().processPending()
        assertEquals(0, second.processed)
        assertEquals(1, resetCalls.size)
        assertEquals("failed", dao.commands.getValue("c1").state)
    }

    @Test
    fun `best effort result without timeout preserves not initiated wording`() = runBlocking {
        resetResult = ResetResult.BestEffort(
            "Best-effort wipe completed; full factory reset was not initiated.",
        )
        seed("c1", type = "force_reset")

        processor().processPending()

        assertEquals("failed", dao.commands.getValue("c1").state)
        assertEquals("best_effort", queuedTransitions.last().resultCode)
        val event = emitted.single()
        assertEquals(RemoteEvent.Kind.COMMAND_FAILED, event.kind)
        assertTrue(event.message.contains("Best-effort", ignoreCase = true))
        assertTrue(event.message.contains("full factory reset was not initiated", ignoreCase = true))
        assertFalse(event.message.contains("not confirmed", ignoreCase = true))
    }

    @Test
    fun `best effort result with timed out full reset reports unconfirmed factory reset`() =
        runBlocking {
            resetResult = ResetResult.BestEffort(
                "Best-effort wipe completed; full factory reset was not confirmed " +
                    "(one or more attempts timed out)",
                report = WipeReport(
                    listOf(
                        WipeAttemptResult(
                            backendId = "device_owner",
                            capability = WipeCapability.FULL_RESET,
                            outcome = WipeOutcome.TIMED_OUT,
                            message = "Backend timed out after 100 ms; result not accepted or confirmed",
                        ),
                        WipeAttemptResult(
                            backendId = "manual",
                            capability = WipeCapability.BEST_EFFORT,
                            outcome = WipeOutcome.COMPLETED,
                        ),
                    ),
                ),
            )
            seed("c1", type = "force_reset")

            val first = processor().processPending()

            assertEquals(1, first.processed)
            assertEquals("failed", dao.commands.getValue("c1").state)
            assertEquals("best_effort", queuedTransitions.last().resultCode)
            val event = emitted.single()
            assertEquals(RemoteEvent.Kind.COMMAND_FAILED, event.kind)
            assertTrue(event.message.contains("timed out", ignoreCase = true))
            assertTrue(event.message.contains("not confirmed", ignoreCase = true))
            assertFalse(event.message.contains("not initiated", ignoreCase = true))
            assertFalse(event.message.contains("not executed", ignoreCase = true))
            assertFalse(event.message.contains("no destructive work", ignoreCase = true))

            val second = processor().processPending()
            assertEquals(0, second.processed)
            assertEquals(1, resetCalls.size)
        }

    @Test
    fun `best effort event never claims not initiated when report has timed out attempt`() =
        runBlocking {
            resetResult = ResetResult.BestEffort(
                "Best-effort wipe completed; full factory reset was not initiated.",
                report = WipeReport(
                    listOf(
                        WipeAttemptResult(
                            backendId = "device_owner",
                            capability = WipeCapability.FULL_RESET,
                            outcome = WipeOutcome.TIMED_OUT,
                            message = "timed out",
                        ),
                    ),
                ),
            )
            seed("c1", type = "force_reset")

            processor().processPending()

            assertEquals("failed", dao.commands.getValue("c1").state)
            assertEquals("best_effort", queuedTransitions.last().resultCode)
            val event = emitted.single()
            assertEquals(RemoteEvent.Kind.COMMAND_FAILED, event.kind)
            assertTrue(event.message.contains("timed out", ignoreCase = true))
            assertTrue(event.message.contains("not confirmed", ignoreCase = true))
            assertTrue(event.message.contains("device_owner", ignoreCase = true))
            assertFalse(event.message.contains("not initiated", ignoreCase = true))
            assertFalse(event.message.contains("not executed", ignoreCase = true))
            assertFalse(event.message.contains("no destructive work", ignoreCase = true))
        }

    @Test
    fun `partial best effort result maps honestly and is never retried`() = runBlocking {
        resetResult = ResetResult.Partial(
            "Partial best-effort wipe completed before Debug Mode turned ON; " +
                "remaining backends were blocked",
        )
        seed("c1", type = "force_reset")

        val first = processor().processPending()

        assertEquals(1, first.processed)
        assertEquals(1, resetCalls.size)
        assertEquals("failed", dao.commands.getValue("c1").state)
        assertEquals("executing->failed", queued().last())
        assertEquals("best_effort_partial", queuedTransitions.last().resultCode)
        val event = emitted.single()
        assertEquals(RemoteEvent.Kind.COMMAND_FAILED, event.kind)
        assertTrue(event.title.contains("partial", ignoreCase = true))
        assertTrue(event.message.contains("Partial best-effort", ignoreCase = true))
        assertFalse(event.message.contains("not executed", ignoreCase = true))

        val second = processor().processPending()
        assertEquals(0, second.processed)
        assertEquals(1, resetCalls.size)
        assertEquals("failed", dao.commands.getValue("c1").state)
    }

    @Test
    fun `timeout partial result maps honestly and is never retried`() = runBlocking {
        val report = WipeReport(
            listOf(
                WipeAttemptResult(
                    backendId = "root",
                    capability = WipeCapability.BEST_EFFORT,
                    outcome = WipeOutcome.TIMED_OUT,
                    message = "Backend timed out after 100 ms; result not accepted or confirmed",
                ),
            ),
        )
        resetResult = ResetResult.Partial(
            "Partial wipe attempt: one or more backends timed out and may have performed " +
                "destructive work before Debug Mode turned ON; remaining backends were blocked " +
                "and full factory reset was not confirmed.",
            report = report,
        )
        seed("c1", type = "force_reset")

        val first = processor().processPending()

        assertEquals(1, first.processed)
        assertEquals(1, resetCalls.size)
        assertEquals("failed", dao.commands.getValue("c1").state)
        assertEquals("executing->failed", queued().last())
        assertEquals("best_effort_partial", queuedTransitions.last().resultCode)
        val event = emitted.single()
        assertEquals(RemoteEvent.Kind.COMMAND_FAILED, event.kind)
        assertTrue(event.title.contains("partial", ignoreCase = true))
        assertTrue(event.message.contains("timed out", ignoreCase = true))
        assertTrue(event.message.contains("destructive work", ignoreCase = true))
        assertFalse(event.message.contains("not executed", ignoreCase = true))
        assertFalse(event.message.contains("no destructive work", ignoreCase = true))

        val second = processor().processPending()
        assertEquals(0, second.processed)
        assertEquals(1, resetCalls.size)
    }

    @Test
    fun `mixed full reset timeout and best effort partial maps honestly and is never retried`() =
        runBlocking {
            var debug = false
            val full = FakeWipeBackend(
                id = "device_owner_mixed",
                capability = WipeCapability.FULL_RESET,
                outcome = WipeOutcome.TIMED_OUT,
                message = "Backend timed out after 100 ms; result not accepted or confirmed",
            )
            val root = FakeWipeBackend(
                id = "root_mixed",
                capability = WipeCapability.BEST_EFFORT,
                outcome = WipeOutcome.COMPLETED,
                onAttempt = { debug = true },
            )
            val manual = FakeWipeBackend(
                id = "manual_mixed",
                capability = WipeCapability.BEST_EFFORT,
                outcome = WipeOutcome.COMPLETED,
            )
            resetResult = WipeOrchestrator(listOf(full, root, manual)) { debug }.execute()
            assertTrue(resetResult is ResetResult.Partial)
            seed("c1", type = "force_reset")

            val first = processor().processPending()

            assertEquals(1, first.processed)
            assertEquals("failed", dao.commands.getValue("c1").state)
            assertEquals("best_effort_partial", queuedTransitions.last().resultCode)
            val event = emitted.single()
            assertEquals(RemoteEvent.Kind.COMMAND_FAILED, event.kind)
            assertTrue(event.message.contains("timed out", ignoreCase = true))
            assertTrue(event.message.contains("not confirmed", ignoreCase = true))
            assertFalse(event.message.contains("not initiated", ignoreCase = true))
            assertFalse(event.message.contains("not executed", ignoreCase = true))
            assertFalse(event.message.contains("no destructive work", ignoreCase = true))

            val second = processor().processPending()
            assertEquals(0, second.processed)
            assertEquals(1, resetCalls.size)
        }

    @Test
    fun `partial event filters misleading reason when report has timed out attempt`() =
        runBlocking {
            resetResult = ResetResult.Partial(
                "Partial best-effort wipe completed before Debug Mode turned ON; " +
                    "remaining backends were blocked and full factory reset was not initiated.",
                report = WipeReport(
                    listOf(
                        WipeAttemptResult(
                            backendId = "device_owner",
                            capability = WipeCapability.FULL_RESET,
                            outcome = WipeOutcome.TIMED_OUT,
                            message = "timed out",
                        ),
                    ),
                ),
            )
            seed("c1", type = "force_reset")

            processor().processPending()

            assertEquals("failed", dao.commands.getValue("c1").state)
            assertEquals("best_effort_partial", queuedTransitions.last().resultCode)
            val event = emitted.single()
            assertEquals(RemoteEvent.Kind.COMMAND_FAILED, event.kind)
            assertTrue(event.message.contains("timed-out attempts: device_owner", ignoreCase = true))
            assertTrue(event.message.contains("not confirmed", ignoreCase = true))
            assertFalse(event.message.contains("not initiated", ignoreCase = true))
            assertFalse(event.message.contains("not executed", ignoreCase = true))
            assertFalse(event.message.contains("no destructive work", ignoreCase = true))
        }

    @Test
    fun `timed out report under debug blocked is never reported as not executed`() = runBlocking {
        resetResult = ResetResult.DebugBlocked(
            "Debug Mode is ON — device reset was not executed",
            report = WipeReport(
                listOf(
                    WipeAttemptResult(
                        backendId = "root",
                        capability = WipeCapability.BEST_EFFORT,
                        outcome = WipeOutcome.TIMED_OUT,
                        message = "timed out",
                    ),
                ),
            ),
        )
        seed("c1", type = "force_reset")

        processor().processPending()

        assertEquals("failed", dao.commands.getValue("c1").state)
        assertEquals("executing->failed", queued().last())
        assertEquals("best_effort_partial", queuedTransitions.last().resultCode)
        val event = emitted.single()
        assertEquals(RemoteEvent.Kind.COMMAND_FAILED, event.kind)
        assertTrue(event.title.contains("partial", ignoreCase = true))
        assertTrue(event.message.contains("timed-out attempts: root", ignoreCase = true))
        assertFalse(event.message.contains("not executed", ignoreCase = true))
        assertFalse(event.message.contains("no destructive work", ignoreCase = true))
    }

    @Test
    fun `debug blocked after an attempted sequence reports blocked without claiming execution`() =
        runBlocking {
            resetResult = ResetResult.DebugBlocked(
                "Debug Mode ON",
                report = me.lucky.wasted.admin.wipe.WipeReport(
                    listOf(
                        me.lucky.wasted.admin.wipe.WipeAttemptResult(
                            backendId = "legacy_admin",
                            capability = me.lucky.wasted.admin.wipe.WipeCapability.FULL_RESET,
                            outcome = me.lucky.wasted.admin.wipe.WipeOutcome.FAILED,
                            message = "denied",
                        ),
                    ),
                ),
            )
            seed("c1", type = "force_reset")

            processor().processPending()

            assertEquals("debug_blocked", dao.commands.getValue("c1").state)
            val event = emitted.single()
            assertEquals(RemoteEvent.Kind.DEBUG_BLOCKED, event.kind)
            assertTrue(event.message.contains("stopped before completing", ignoreCase = true))
            assertFalse(event.message.contains("not executed", ignoreCase = true))
        }

    @Test
    fun `failed result is terminal and never retried`() = runBlocking {
        resetResult = ResetResult.Failed("all backends failed")
        seed("c1", type = "force_reset")

        processor().processPending()
        processor().processPending()

        assertEquals(1, resetCalls.size)
        assertEquals("failed", dao.commands.getValue("c1").state)
        assertEquals("executing->failed", queued().last())
        assertEquals("failed", queuedTransitions.last().resultCode)
        assertTrue(api.attemptedTransitions.isEmpty())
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
            assertTrue(api.attemptedTransitions.isEmpty())
            assertEquals(
                listOf("queued->received", "received->executing", "executing->failed"),
                queued(),
            )
            assertEquals("interrupted_before_reset", queuedTransitions.last().resultCode)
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

    @Test
    fun `force reset invokes reset immediately after marker and persists terminal state first`() =
        runBlocking {
            val resetObservedStates = mutableListOf<String>()
            var queuedDuringReset = -1
            val queueStates = mutableListOf<String>()
            seed("c1", type = "force_reset")

            val outcome = withTimeout(2_000) {
                processor(
                    resetProvider = {
                        resetObservedStates.add(dao.commands.getValue("c1").state)
                        queuedDuringReset = queuedTransitions.size
                        ResetResult.Initiated("Device reset initiated").also { resetCalls.add(it) }
                    },
                    queueProvider = { params ->
                        queueStates.add(dao.commands.getValue(params.commandId).state)
                        queuedTransitions.add(params)
                    },
                ).processPending()
            }

            assertEquals(1, outcome.processed)
            assertEquals(1, resetCalls.size)
            assertEquals(listOf("executing"), resetObservedStates)
            assertEquals(0, queuedDuringReset)
            assertTrue(queueStates.isNotEmpty())
            assertTrue(queueStates.all { it == "reset_initiated" })
            assertEquals(
                listOf("queued->received", "received->executing", "executing->reset_initiated"),
                queued(),
            )
            assertEquals("reset_initiated", dao.commands.getValue("c1").state)
        }

    @Test
    fun `force reset does not wait for a suspending server transition`() = runBlocking {
        api.transitionGate = CompletableDeferred()
        seed("c1", type = "force_reset")
        val coordinator = coordinator()

        val outcome = withTimeout(1_000) {
            processor(queueProvider = coordinator::queueTransition).processPending()
        }

        assertEquals(1, outcome.processed)
        assertEquals(1, resetCalls.size)
        assertEquals("reset_initiated", dao.commands.getValue("c1").state)
        assertEquals(3, dao.outbox.size)
        assertTrue(api.attemptedTransitions.isEmpty())
    }

    @Test
    fun `outbox queue error never blocks or alters force reset result`() = runBlocking {
        queueFailure = IllegalStateException("outbox unavailable")
        seed("c1", type = "force_reset")

        val outcome = withTimeout(1_000) { processor().processPending() }

        assertEquals(1, outcome.processed)
        assertEquals(1, resetCalls.size)
        assertEquals("reset_initiated", dao.commands.getValue("c1").state)
        assertEquals(listOf(RemoteEvent.Kind.FORCE_RESET_INITIATED), emitted.map { it.kind })
    }

    @Test
    fun `outbox queue timeout never blocks or alters force reset result`() = runBlocking {
        queueGate = CompletableDeferred()
        seed("c1", type = "force_reset")

        val outcome = withTimeout(1_000) {
            processor(outboxQueueTimeoutMillis = 50L).processPending()
        }

        assertEquals(1, outcome.processed)
        assertEquals(1, resetCalls.size)
        assertEquals("reset_initiated", dao.commands.getValue("c1").state)
        assertEquals(listOf(RemoteEvent.Kind.FORCE_RESET_INITIATED), emitted.map { it.kind })
        assertTrue(queuedTransitions.isEmpty())
    }

    @Test
    fun `debug blocked force reset queues notifications after local terminal state`() =
        runBlocking {
            debug = true
            val queueStates = mutableListOf<String>()
            seed("c1", type = "force_reset")

            processor(
                queueProvider = { params ->
                    queueStates.add(dao.commands.getValue(params.commandId).state)
                    queuedTransitions.add(params)
                },
            ).processPending()

            assertEquals(listOf("debug_blocked"), queueStates.distinct())
            assertEquals(listOf("queued->received", "received->debug_blocked"), queued())
            assertEquals("debug_blocked", dao.commands.getValue("c1").state)
        }

    @Test
    fun `expire missing pending between marker re-read and update keeps row expired`() =
        runBlocking {
            seed("c1", type = "force_reset")
            dao.beforeUpdate = { _, _, state ->
                if (state == "executing") dao.expireMissingPending(listOf("other"), now)
            }

            val outcome = processor().processPending()

            assertEquals(1, outcome.failed)
            assertEquals("expired", dao.commands.getValue("c1").state)
            assertTrue(resetCalls.isEmpty())
            assertTrue(queuedTransitions.isEmpty())
            assertTrue(emitted.isEmpty())
        }

    @Test
    fun `row expired before marker re-read leaves row expired and reset uncalled`() = runBlocking {
        seed("c1", type = "force_reset")
        dao.beforeCommandRead = { id ->
            if (id == "c1") dao.expireMissingPending(emptyList(), now)
        }

        val outcome = processor().processPending()

        assertEquals(1, outcome.failed)
        assertEquals("expired", dao.commands.getValue("c1").state)
        assertTrue(resetCalls.isEmpty())
        assertTrue(queuedTransitions.isEmpty())
        assertTrue(emitted.isEmpty())
    }

    @Test
    fun `debug blocked path does not resurrect an expired force reset`() = runBlocking {
        debug = true
        seed("c1", type = "force_reset")
        dao.beforeUpdate = { _, _, state ->
            if (state == "debug_blocked") dao.expireMissingPending(emptyList(), now)
        }

        val outcome = processor().processPending()

        assertEquals(1, outcome.failed)
        assertEquals("expired", dao.commands.getValue("c1").state)
        assertTrue(resetCalls.isEmpty())
        assertTrue(queuedTransitions.isEmpty())
        assertTrue(emitted.isEmpty())
    }

    @Test
    fun `concurrent terminal update and redelivery while executing are not overwritten`() =
        runBlocking {
            val started = CountDownLatch(1)
            val release = CountDownLatch(1)
            seed("c1", type = "force_reset")
            val proc = processor(
                resetProvider = {
                    started.countDown()
                    check(release.await(5, TimeUnit.SECONDS)) { "reset release timeout" }
                    ResetResult.Initiated("Device reset initiated").also { resetCalls.add(it) }
                },
            )

            val job = async(Dispatchers.Default) { proc.processPending() }
            try {
                assertTrue(started.await(5, TimeUnit.SECONDS))
                assertEquals("executing", dao.commands.getValue("c1").state)
                val redelivered = dao.insertCommand(
                    RemoteCommandJournalEntity(
                        commandId = "c1",
                        type = "force_reset",
                        state = "queued",
                        receivedAt = now,
                        executingAt = null,
                        terminalAt = null,
                    ),
                )
                assertEquals(-1L, redelivered)
                assertEquals(0, dao.expireMissingPending(emptyList(), now + 1))
                assertEquals(
                    1,
                    dao.updateCommandState(
                        "c1",
                        listOf("executing"),
                        "failed",
                        now,
                        now + 1,
                    ),
                )
                assertEquals("failed", dao.commands.getValue("c1").state)
            } finally {
                release.countDown()
            }

            val outcome = withTimeout(5_000) { job.await() }
            assertEquals(1, outcome.processed)
            assertEquals(1, resetCalls.size)
            assertEquals("failed", dao.commands.getValue("c1").state)
            assertTrue(queuedTransitions.isEmpty())
        }

    @Test
    fun `multi engine concurrent force reset executes once`() = runBlocking {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        seed("c1", type = "force_reset")
        val first = processor(
            resetProvider = {
                started.countDown()
                check(release.await(5, TimeUnit.SECONDS)) { "reset release timeout" }
                ResetResult.Initiated("Device reset initiated").also { resetCalls.add(it) }
            },
        )
        val second = processor()

        val firstJob = async(Dispatchers.Default) { first.processPending() }
        try {
            assertTrue(started.await(5, TimeUnit.SECONDS))
        } catch (failure: Throwable) {
            release.countDown()
            throw failure
        }
        val secondJob = async(Dispatchers.Default) { second.processPending() }
        try {
            delay(100)
            assertTrue(resetCalls.isEmpty())
        } finally {
            release.countDown()
        }

        val firstOutcome = withTimeout(5_000) { firstJob.await() }
        val secondOutcome = withTimeout(5_000) { secondJob.await() }

        assertEquals(1, firstOutcome.processed)
        assertEquals(0, secondOutcome.processed)
        assertEquals(1, resetCalls.size)
        assertEquals("reset_initiated", dao.commands.getValue("c1").state)
        assertEquals(
            listOf("queued->received", "received->executing", "executing->reset_initiated"),
            queued(),
        )
    }

    @Test
    fun `reconcile waits for the processor journal lock`() = runBlocking {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        seed("c1", type = "force_reset")
        api.reconcileResponse = RemoteReconcileResponse(
            serverTime = "t",
            device = RemoteDeviceDto(
                id = "device-1",
                accountId = "account-1",
                installationId = "installation-1",
                name = "Phone",
                enrolledAt = "t",
            ),
            settings = RemoteSettingsDto(
                globalRevision = 0L,
                deviceRevision = 0L,
                lockTimerMinutes = 1440,
                usbTriggerEnabled = true,
                lockTriggerEnabled = true,
                initialized = true,
            ),
            commands = emptyList(),
        )
        val coordinator = coordinator()
        val proc = processor(
            queueProvider = coordinator::queueTransition,
            resetProvider = {
                started.countDown()
                check(release.await(5, TimeUnit.SECONDS)) { "reset release timeout" }
                ResetResult.Initiated("Device reset initiated").also { resetCalls.add(it) }
            },
        )

        val processorJob = async(Dispatchers.Default) { proc.processPending() }
        try {
            assertTrue(started.await(5, TimeUnit.SECONDS))
        } catch (failure: Throwable) {
            release.countDown()
            throw failure
        }
        val reconcileJob = async(Dispatchers.Default) { coordinator.syncNow() }
        try {
            val enteredWhileProcessorHeldLock = withTimeoutOrNull(200) {
                while (api.reconcileCalls == 0) delay(10)
                true
            }
            assertNull(enteredWhileProcessorHeldLock)
        } finally {
            release.countDown()
        }

        val syncOutcome = withTimeout(5_000) { reconcileJob.await() }
        val processorOutcome = withTimeout(5_000) { processorJob.await() }

        assertTrue(syncOutcome is SyncOutcome.Success)
        assertEquals(1, api.reconcileCalls)
        assertEquals(1, processorOutcome.processed)
        assertEquals(1, resetCalls.size)
        assertEquals("reset_initiated", dao.commands.getValue("c1").state)
    }
}
