package me.lucky.wasted.remote.domain

import android.util.Log

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

import me.lucky.wasted.admin.ResetResult
import me.lucky.wasted.remote.data.RemoteCommandDao
import me.lucky.wasted.remote.data.RemoteCommandJournalEntity
import me.lucky.wasted.remote.data.RemoteCredentialStore

/**
 * Executes remote commands with the plan's ordering and safety rules.
 *
 * Reset Timer is idempotent and may safely rerun after a crash.
 * Force Reset is authoritative in the local encrypted journal once a row exists: Debug Mode is
 * checked first, the `executing` marker is persisted synchronously before the destructive call,
 * the reset runs once without waiting for any server transition, and a terminal non-retryable
 * local state is persisted afterward. Server transitions and events are best-effort only.
 * An interrupted `executing` row is failed locally with `interrupted_before_reset` and never
 * resumed destructively.
 */
class RemoteCommandProcessor(
    private val api: RemoteApi,
    private val dao: RemoteCommandDao,
    private val credentials: RemoteCredentialStore,
    private val timer: RemoteTimerPort,
    private val debugMode: () -> Boolean,
    private val setDebugMode: (Boolean) -> Unit,
    private val reset: () -> ResetResult,
    private val lock: () -> Boolean = { true },
    private val events: RemoteEventSink = RemoteEventSink {},
    private val clock: () -> Long = System::currentTimeMillis,
) {
    companion object {
        private const val TAG = "RemoteCommands"

        private const val STATE_QUEUED = "queued"
        private const val STATE_RECEIVED = "received"
        private const val STATE_EXECUTING = "executing"
        private const val STATE_APPLIED = "applied"
        private const val STATE_RESET_INITIATED = "reset_initiated"
        private const val STATE_DEBUG_BLOCKED = "debug_blocked"
        private const val STATE_REJECTED = "rejected"
        private const val STATE_FAILED = "failed"

        private const val TYPE_RESET_TIMER = "reset_timer"
        private const val TYPE_FORCE_RESET = "force_reset"
        private const val TYPE_LOCK = "lock_now"
        private const val TYPE_DEBUG_ON = "debug_mode_on"
        private const val TYPE_DEBUG_OFF = "debug_mode_off"

        private val processMutex = Mutex()
    }

    data class ProcessOutcome(val processed: Int, val failed: Int)

    suspend fun processPending(): ProcessOutcome = processMutex.withLock {
        val deviceId = credentials.deviceId
        if (!credentials.enrolled || deviceId == null) return@withLock ProcessOutcome(0, 0)

        recoverInterrupted(deviceId)

        var processed = 0
        var failed = 0
        val pending = dao.commandsInStates(listOf(STATE_QUEUED, STATE_RECEIVED))
        for (row in pending.sortedBy { it.receivedAt }) {
            if (processOne(deviceId, row)) processed++ else failed++
        }
        ProcessOutcome(processed, failed)
    }

    /** Force Reset rows interrupted in `executing` are marked terminal locally and never resumed. */
    private suspend fun recoverInterrupted(deviceId: String) {
        for (row in dao.commandsInStates(listOf(STATE_EXECUTING))) {
            when (row.type) {
                TYPE_FORCE_RESET -> {
                    dao.updateCommandState(row.commandId, STATE_FAILED, row.executingAt, clock())
                    sendTransitionBestEffort(
                        deviceId,
                        row.commandId,
                        STATE_EXECUTING,
                        STATE_FAILED,
                        "interrupted_before_reset",
                    )
                    events.emit(
                        RemoteEvent(
                            kind = RemoteEvent.Kind.COMMAND_FAILED,
                            key = row.commandId,
                            title = "Force Reset not executed",
                            message = "The command was interrupted before the reset and was failed safely.",
                        ),
                    )
                    Log.w(TAG, "Interrupted Force Reset ${row.commandId} failed safely")
                }
                TYPE_LOCK -> {
                    val locked = runCatching { lock() }.getOrDefault(false)
                    sendTransition(
                        deviceId,
                        row.commandId,
                        STATE_EXECUTING,
                        if (locked) STATE_APPLIED else STATE_FAILED,
                        if (locked) "locked" else "lock_failed",
                    )
                    dao.updateCommandState(
                        row.commandId,
                        if (locked) STATE_APPLIED else STATE_FAILED,
                        row.executingAt,
                        clock(),
                    )
                    if (locked) {
                        events.emit(
                            RemoteEvent(
                                kind = RemoteEvent.Kind.LOCK_APPLIED,
                                key = row.commandId,
                                title = "Device locked",
                                message = "The screen was locked after the interrupted command.",
                            ),
                        )
                    }
                }
                TYPE_DEBUG_ON, TYPE_DEBUG_OFF -> recoverInterruptedDebugMode(deviceId, row)
                else -> {
                    val restarted = safeRestartTimer()
                    sendTransition(
                        deviceId,
                        row.commandId,
                        STATE_EXECUTING,
                        STATE_APPLIED,
                        if (restarted) "restarted" else "inactive",
                    )
                    dao.updateCommandState(row.commandId, STATE_APPLIED, row.executingAt, clock())
                    events.emit(
                        RemoteEvent(
                            kind = RemoteEvent.Kind.RESET_TIMER_APPLIED,
                            key = row.commandId,
                            title = "Reset Timer",
                            message = "The lock timer was restarted after a restart.",
                        ),
                    )
                    Log.i(TAG, "Interrupted Reset Timer ${row.commandId} completed idempotently")
                }
            }
        }
    }

    /** Re-applies the requested Debug Mode value; the write is idempotent by nature. */
    private suspend fun recoverInterruptedDebugMode(
        deviceId: String,
        row: RemoteCommandJournalEntity,
    ) {
        val enabled = row.type == TYPE_DEBUG_ON
        if (!runCatching { setDebugMode(enabled) }.isSuccess) {
            when (
                sendTransition(deviceId, row.commandId, STATE_EXECUTING, STATE_FAILED, "debug_mode_write_failed")
            ) {
                SendResult.RETRYABLE -> Unit
                SendResult.OK, SendResult.FATAL -> {
                    dao.updateCommandState(row.commandId, STATE_FAILED, row.executingAt, clock())
                    events.emit(
                        RemoteEvent(
                            kind = RemoteEvent.Kind.COMMAND_FAILED,
                            key = row.commandId,
                            title = "Debug Mode not changed",
                            message = "The device could not update its local preference.",
                        ),
                    )
                    Log.w(TAG, "Interrupted debug mode ${row.commandId} failed: preference unavailable")
                }
            }
            return
        }

        var failed = false
        when (
            sendTransition(
                deviceId,
                row.commandId,
                STATE_EXECUTING,
                STATE_APPLIED,
                if (enabled) "enabled" else "disabled",
            )
        ) {
            SendResult.OK -> dao.updateCommandState(row.commandId, STATE_APPLIED, row.executingAt, clock())
            SendResult.RETRYABLE -> Unit
            SendResult.FATAL -> {
                dao.updateCommandState(row.commandId, STATE_FAILED, row.executingAt, clock())
                failed = true
            }
        }
        if (!failed) emitDebugModeChanged(row.commandId, enabled)
        Log.i(TAG, "Interrupted debug mode ${row.commandId} re-applied (enabled=$enabled)")
    }

    private suspend fun processOne(deviceId: String, row: RemoteCommandJournalEntity): Boolean {
        // Force Reset never waits for a server transition (not even queued -> received): once the
        // command is in the local journal, local execution is authoritative.
        if (row.type == TYPE_FORCE_RESET) return executeForceReset(deviceId, row)

        if (row.state == STATE_QUEUED) {
            when (sendTransition(deviceId, row.commandId, STATE_QUEUED, STATE_RECEIVED)) {
                SendResult.OK -> dao.updateCommandState(row.commandId, STATE_RECEIVED, row.receivedAt, null)
                SendResult.RETRYABLE -> return false
                SendResult.FATAL -> {
                    dao.updateCommandState(row.commandId, STATE_FAILED, row.receivedAt, clock())
                    return false
                }
            }
        }

        val current = dao.commandById(row.commandId) ?: return false
        return when (current.type) {
            TYPE_RESET_TIMER -> executeResetTimer(deviceId, current)
            TYPE_FORCE_RESET -> executeForceReset(deviceId, current)
            TYPE_LOCK -> executeLock(deviceId, current)
            TYPE_DEBUG_ON -> executeSetDebugMode(deviceId, current, enabled = true)
            TYPE_DEBUG_OFF -> executeSetDebugMode(deviceId, current, enabled = false)
            else -> {
                dao.updateCommandState(current.commandId, STATE_FAILED, current.receivedAt, clock())
                false
            }
        }
    }

    private suspend fun executeLock(deviceId: String, row: RemoteCommandJournalEntity): Boolean {
        when (sendTransition(deviceId, row.commandId, STATE_RECEIVED, STATE_EXECUTING)) {
            SendResult.OK -> Unit
            SendResult.RETRYABLE -> return false
            SendResult.FATAL -> {
                dao.updateCommandState(row.commandId, STATE_FAILED, row.receivedAt, clock())
                return false
            }
        }
        dao.updateCommandState(row.commandId, STATE_EXECUTING, clock(), null)

        val locked = runCatching { lock() }.getOrDefault(false)
        val resultCode = if (locked) "locked" else "lock_failed"
        val terminal = if (locked) STATE_APPLIED else STATE_FAILED
        when (sendTransition(deviceId, row.commandId, STATE_EXECUTING, terminal, resultCode)) {
            SendResult.OK -> dao.updateCommandState(row.commandId, terminal, row.executingAt, clock())
            SendResult.RETRYABLE -> return false
            SendResult.FATAL -> {
                dao.updateCommandState(row.commandId, STATE_FAILED, row.executingAt, clock())
                return false
            }
        }

        if (locked) {
            events.emit(
                RemoteEvent(
                    kind = RemoteEvent.Kind.LOCK_APPLIED,
                    key = row.commandId,
                    title = "Device locked",
                    message = "The screen was locked.",
                ),
            )
            Log.i(TAG, "Lock ${row.commandId} applied")
        } else {
            events.emit(
                RemoteEvent(
                    kind = RemoteEvent.Kind.COMMAND_FAILED,
                    key = row.commandId,
                    title = "Lock failed",
                    message = "The device could not lock the screen. Check Device Admin.",
                ),
            )
            Log.w(TAG, "Lock ${row.commandId} failed")
        }
        return true
    }

    private suspend fun executeResetTimer(deviceId: String, row: RemoteCommandJournalEntity): Boolean {
        when (sendTransition(deviceId, row.commandId, STATE_RECEIVED, STATE_EXECUTING)) {
            SendResult.OK -> Unit
            SendResult.RETRYABLE -> return false
            SendResult.FATAL -> {
                dao.updateCommandState(row.commandId, STATE_FAILED, row.receivedAt, clock())
                return false
            }
        }
        dao.updateCommandState(row.commandId, STATE_EXECUTING, clock(), null)

        val restarted = safeRestartTimer()

        when (
            sendTransition(
                deviceId,
                row.commandId,
                STATE_EXECUTING,
                STATE_APPLIED,
                if (restarted) "restarted" else "inactive",
            )
        ) {
            SendResult.OK -> dao.updateCommandState(row.commandId, STATE_APPLIED, row.executingAt, clock())
            SendResult.RETRYABLE -> return false
            SendResult.FATAL -> {
                dao.updateCommandState(row.commandId, STATE_FAILED, row.executingAt, clock())
                return false
            }
        }
        Log.i(TAG, "Reset Timer ${row.commandId} applied (restarted=$restarted)")
        events.emit(
            RemoteEvent(
                kind = RemoteEvent.Kind.RESET_TIMER_APPLIED,
                key = row.commandId,
                title = "Reset Timer",
                message = if (restarted) {
                    "The lock timer was restarted."
                } else {
                    "The timer was inactive; nothing needed restarting."
                },
            ),
        )
        return true
    }

    private suspend fun executeForceReset(deviceId: String, row: RemoteCommandJournalEntity): Boolean {
        // 1. Debug Mode is checked first and fails closed (ON or unreadable blocks with zero calls).
        if (readDebugMode()) {
            dao.updateCommandState(row.commandId, STATE_DEBUG_BLOCKED, row.executingAt, clock())
            notifyDebugBlockedBestEffort(deviceId, row)
            events.emit(
                RemoteEvent(
                    kind = RemoteEvent.Kind.DEBUG_BLOCKED,
                    key = row.commandId,
                    title = "Force Reset blocked",
                    message = "Debug Mode is ON. The command was logged and not executed.",
                ),
            )
            Log.i(TAG, "Force Reset ${row.commandId} blocked by Debug Mode")
            return true
        }

        // 2. Persist the local attempt marker synchronously before the destructive boundary.
        // If this fails, do not call reset at all (no unmarked destructive attempt).
        val startedAt = clock()
        val markerPersisted = runCatching {
            dao.updateCommandState(row.commandId, STATE_EXECUTING, startedAt, null) > 0
        }.getOrDefault(false)
        if (!markerPersisted) {
            runCatching {
                dao.updateCommandState(row.commandId, STATE_FAILED, row.executingAt, clock())
            }
            events.emit(
                RemoteEvent(
                    kind = RemoteEvent.Kind.COMMAND_FAILED,
                    key = row.commandId,
                    title = "Force Reset not executed",
                    message = "The local attempt marker could not be saved; the reset was not called.",
                ),
            )
            Log.e(TAG, "Force Reset ${row.commandId} not executed: marker persistence failed")
            return false
        }

        // 3. Best-effort server notification only after the marker is durable locally.
        notifyExecutingBestEffort(deviceId, row)

        // 4. Execute exactly once; ResetExecutor re-reads Debug Mode before every backend.
        val result = try {
            reset()
        } catch (exc: Throwable) {
            ResetResult.Failed("reset failed: ${exc.javaClass.simpleName}")
        }

        // 5. Persist a terminal, non-retryable local state regardless of server availability.
        val finishedAt = clock()
        val terminalState: String
        val resultCode: String
        when (result) {
            is ResetResult.Initiated -> {
                terminalState = STATE_RESET_INITIATED
                resultCode = "accepted"
            }
            is ResetResult.BestEffort -> {
                terminalState = STATE_FAILED
                resultCode = "best_effort"
            }
            is ResetResult.DebugBlocked -> {
                terminalState = STATE_DEBUG_BLOCKED
                resultCode = "debug_mode"
            }
            is ResetResult.Failed -> {
                terminalState = STATE_FAILED
                resultCode = "failed"
            }
            is ResetResult.NotSupported -> {
                terminalState = STATE_FAILED
                resultCode = "not_supported"
            }
        }
        val terminalPersisted = runCatching {
            dao.updateCommandState(row.commandId, terminalState, startedAt, finishedAt) > 0
        }.getOrDefault(false)
        if (!terminalPersisted) {
            Log.e(TAG, "Force Reset ${row.commandId} terminal local state could not be persisted")
        }

        // 6. Server transitions and local events are best-effort notifications from here on.
        sendTransitionBestEffort(
            deviceId,
            row.commandId,
            STATE_EXECUTING,
            terminalState,
            resultCode,
        )
        emitForceResetOutcome(row.commandId, result)
        Log.i(TAG, "Force Reset ${row.commandId} executed once: ${result::class.simpleName}")
        return true
    }

    private suspend fun notifyDebugBlockedBestEffort(
        deviceId: String,
        row: RemoteCommandJournalEntity,
    ) {
        when (row.state) {
            STATE_QUEUED -> {
                sendTransitionBestEffort(deviceId, row.commandId, STATE_QUEUED, STATE_RECEIVED)
                sendTransitionBestEffort(
                    deviceId,
                    row.commandId,
                    STATE_RECEIVED,
                    STATE_DEBUG_BLOCKED,
                    "debug_mode",
                )
            }
            STATE_RECEIVED -> sendTransitionBestEffort(
                deviceId,
                row.commandId,
                STATE_RECEIVED,
                STATE_DEBUG_BLOCKED,
                "debug_mode",
            )
            STATE_EXECUTING -> sendTransitionBestEffort(
                deviceId,
                row.commandId,
                STATE_EXECUTING,
                STATE_DEBUG_BLOCKED,
                "debug_mode",
            )
        }
    }

    private suspend fun notifyExecutingBestEffort(
        deviceId: String,
        row: RemoteCommandJournalEntity,
    ) {
        when (row.state) {
            STATE_QUEUED -> {
                sendTransitionBestEffort(deviceId, row.commandId, STATE_QUEUED, STATE_RECEIVED)
                sendTransitionBestEffort(deviceId, row.commandId, STATE_RECEIVED, STATE_EXECUTING)
            }
            STATE_RECEIVED -> sendTransitionBestEffort(
                deviceId,
                row.commandId,
                STATE_RECEIVED,
                STATE_EXECUTING,
            )
        }
    }

    private fun emitForceResetOutcome(commandId: String, result: ResetResult) {
        when (result) {
            is ResetResult.Initiated -> events.emit(
                RemoteEvent(
                    kind = RemoteEvent.Kind.FORCE_RESET_INITIATED,
                    key = commandId,
                    title = "Force Reset initiated",
                    message = "The device reset was requested.",
                ),
            )
            is ResetResult.BestEffort -> events.emit(
                RemoteEvent(
                    kind = RemoteEvent.Kind.COMMAND_FAILED,
                    key = commandId,
                    title = "Force Reset partial",
                    message = "Best-effort wipe completed; full factory reset was not initiated.",
                ),
            )
            is ResetResult.DebugBlocked -> events.emit(
                RemoteEvent(
                    kind = RemoteEvent.Kind.DEBUG_BLOCKED,
                    key = commandId,
                    title = "Force Reset blocked",
                    message = "Debug Mode is ON. The command was logged and not executed.",
                ),
            )
            is ResetResult.Failed -> events.emit(
                RemoteEvent(
                    kind = RemoteEvent.Kind.COMMAND_FAILED,
                    key = commandId,
                    title = "Force Reset failed",
                    message = result.message,
                ),
            )
            is ResetResult.NotSupported -> events.emit(
                RemoteEvent(
                    kind = RemoteEvent.Kind.COMMAND_FAILED,
                    key = commandId,
                    title = "Force Reset not supported",
                    message = result.message,
                ),
            )
        }
    }

    /**
     * Remote Debug Mode control. This command is the safety toggle itself, so it is never gated
     * by the current Debug Mode value and never touches the destructive boundary.
     */
    private suspend fun executeSetDebugMode(
        deviceId: String,
        row: RemoteCommandJournalEntity,
        enabled: Boolean,
    ): Boolean {
        when (sendTransition(deviceId, row.commandId, STATE_RECEIVED, STATE_EXECUTING)) {
            SendResult.OK -> Unit
            SendResult.RETRYABLE -> return false
            SendResult.FATAL -> {
                dao.updateCommandState(row.commandId, STATE_FAILED, row.receivedAt, clock())
                return false
            }
        }
        dao.updateCommandState(row.commandId, STATE_EXECUTING, clock(), null)

        val previous = runCatching { debugMode() }.getOrNull()
        if (previous == enabled) {
            val applied = finishDebugMode(
                deviceId,
                row,
                if (enabled) "already_enabled" else "already_disabled",
            )
            if (applied) emitDebugModeChanged(row.commandId, enabled, already = true)
            return applied
        }

        if (!runCatching { setDebugMode(enabled) }.isSuccess) {
            return when (
                sendTransition(deviceId, row.commandId, STATE_EXECUTING, STATE_FAILED, "debug_mode_write_failed")
            ) {
                SendResult.RETRYABLE -> false
                SendResult.OK, SendResult.FATAL -> {
                    dao.updateCommandState(row.commandId, STATE_FAILED, clock(), clock())
                    events.emit(
                        RemoteEvent(
                            kind = RemoteEvent.Kind.COMMAND_FAILED,
                            key = row.commandId,
                            title = "Debug Mode not changed",
                            message = "The device could not update its local preference.",
                        ),
                    )
                    Log.w(TAG, "Debug mode ${row.commandId} failed to write the preference")
                    false
                }
            }
        }

        val applied = finishDebugMode(deviceId, row, if (enabled) "enabled" else "disabled")
        if (applied) {
            Log.i(TAG, "Debug mode set to $enabled for ${row.commandId}")
            emitDebugModeChanged(row.commandId, enabled)
        }
        return applied
    }

    private fun emitDebugModeChanged(commandId: String, enabled: Boolean, already: Boolean = false) {
        val message = when {
            already && enabled -> "Debug Mode was already ON."
            already -> "Debug Mode was already OFF."
            enabled -> "Debug Mode is now ON. Destructive remote commands are blocked."
            else -> "Debug Mode is now OFF. Destructive remote commands can execute."
        }
        events.emit(
            RemoteEvent(
                kind = RemoteEvent.Kind.DEBUG_MODE_CHANGED,
                key = commandId,
                title = "Debug Mode updated",
                message = message,
            ),
        )
    }

    private suspend fun finishDebugMode(
        deviceId: String,
        row: RemoteCommandJournalEntity,
        resultCode: String,
    ): Boolean = when (
        sendTransition(deviceId, row.commandId, STATE_EXECUTING, STATE_APPLIED, resultCode)
    ) {
        SendResult.OK -> {
            dao.updateCommandState(row.commandId, STATE_APPLIED, row.executingAt, clock())
            true
        }
        SendResult.RETRYABLE -> false
        SendResult.FATAL -> {
            dao.updateCommandState(row.commandId, STATE_FAILED, clock(), clock())
            false
        }
    }

    private fun safeRestartTimer(): Boolean =
        runCatching { timer.restartIfActive() }.getOrDefault(false)

    private fun readDebugMode(): Boolean =
        runCatching { debugMode() }.getOrDefault(true)

    private enum class SendResult { OK, RETRYABLE, FATAL }

    /** Best-effort server transition: all OK/retryable/fatal outcomes are ignored for gating. */
    private suspend fun sendTransitionBestEffort(
        deviceId: String,
        commandId: String,
        expected: String,
        newState: String,
        resultCode: String? = null,
    ) {
        try {
            sendTransition(deviceId, commandId, expected, newState, resultCode)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            // Best-effort notification only; local journal state is authoritative.
        }
    }

    private suspend fun sendTransition(
        deviceId: String,
        commandId: String,
        expected: String,
        newState: String,
        resultCode: String? = null,
    ): SendResult {
        val expectedState = stateOf(expected) ?: return SendResult.FATAL
        val targetState = stateOf(newState) ?: return SendResult.FATAL
        return try {
            api.transitionCommand(
                TransitionCommandParams(
                    deviceId = deviceId,
                    commandId = commandId,
                    expectedState = expectedState,
                    newState = targetState,
                    resultCode = resultCode,
                ),
            )
            SendResult.OK
        } catch (e: RemoteException) {
            if (retryable(e.error)) SendResult.RETRYABLE else SendResult.FATAL
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            SendResult.RETRYABLE
        }
    }

    private fun retryable(error: RemoteError): Boolean = when (error) {
        is RemoteError.Network, is RemoteError.RateLimited, is RemoteError.Server -> true
        else -> false
    }

    private fun stateOf(wire: String): RemoteCommandState? =
        RemoteCommandState.entries.firstOrNull { it.name.lowercase() == wire }
}
