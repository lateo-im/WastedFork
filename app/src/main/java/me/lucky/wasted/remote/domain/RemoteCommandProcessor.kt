package me.lucky.wasted.remote.domain

import android.util.Log

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

import me.lucky.wasted.admin.ResetResult
import me.lucky.wasted.admin.wipe.WipeOutcome
import me.lucky.wasted.admin.wipe.WipeReport
import me.lucky.wasted.i18n.AppText
import me.lucky.wasted.remote.data.RemoteCommandDao
import me.lucky.wasted.remote.data.RemoteCommandJournalEntity
import me.lucky.wasted.remote.data.RemoteCredentialStore

/**
 * Executes remote commands with the plan's ordering and safety rules.
 *
 * Reset Timer is idempotent and may safely rerun after a crash.
 * Force Reset is authoritative in the local encrypted journal once a row exists: Debug Mode is
 * checked first, the `executing` marker is persisted synchronously before the destructive call,
 * the reset runs immediately without waiting for any server transition, and a terminal
 * non-retryable local state is persisted afterward. Server transitions are queued in the bounded
 * encrypted outbox and drained separately; local events are emitted from the persisted local
 * state. An interrupted `executing` row is failed locally with `interrupted_before_reset` and never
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
    private val queueTransition: suspend (TransitionCommandParams) -> Unit,
    private val lock: () -> Boolean = { true },
    private val events: RemoteEventSink = RemoteEventSink {},
    private val clock: () -> Long = System::currentTimeMillis,
    private val outboxQueueTimeoutMillis: Long = 2_000L,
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

        private val PENDING_STATES = listOf(STATE_QUEUED, STATE_RECEIVED)
    }

    data class ProcessOutcome(val processed: Int, val failed: Int)

    suspend fun processPending(): ProcessOutcome = RemoteJournalLock.mutex.withLock {
        val deviceId = credentials.deviceId
        if (!credentials.enrolled || deviceId == null) return@withLock ProcessOutcome(0, 0)

        recoverInterrupted(deviceId)

        var processed = 0
        var failed = 0
        val pending = dao.commandsInStates(PENDING_STATES)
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
                    val updated = updateStateIfExpected(
                        row.commandId,
                        listOf(STATE_EXECUTING),
                        STATE_FAILED,
                        row.executingAt,
                        clock(),
                    )
                    if (!updated) {
                        Log.w(TAG, "Interrupted Force Reset ${row.commandId} was already resolved")
                        continue
                    }
                    emitInterruptedForceResetFailed(row.commandId)
                    queueRecoveredForceResetNotifications(row.commandId)
                    Log.w(TAG, "Interrupted Force Reset ${row.commandId} failed safely")
                }
                TYPE_LOCK -> {
                    val locked = runCatching { lock() }.getOrDefault(false)
                    val terminal = if (locked) STATE_APPLIED else STATE_FAILED
                    sendTransition(
                        deviceId,
                        row.commandId,
                        STATE_EXECUTING,
                        terminal,
                        if (locked) "locked" else "lock_failed",
                    )
                    val updated = updateStateIfExpected(
                        row.commandId,
                        listOf(STATE_EXECUTING),
                        terminal,
                        row.executingAt,
                        clock(),
                    )
                    if (locked && updated) {
                        events.emit(
                            RemoteEvent(
                                kind = RemoteEvent.Kind.LOCK_APPLIED,
                                key = row.commandId,
                                title = AppText.text("remote_title_device_locked"),
                                message = AppText.text("remote_msg_locked_after_interrupted"),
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
                    val updated = updateStateIfExpected(
                        row.commandId,
                        listOf(STATE_EXECUTING),
                        STATE_APPLIED,
                        row.executingAt,
                        clock(),
                    )
                    if (updated) {
                        events.emit(
                            RemoteEvent(
                                kind = RemoteEvent.Kind.RESET_TIMER_APPLIED,
                                key = row.commandId,
                                title = AppText.text("remote_title_reset_timer"),
                                message = AppText.text("remote_msg_timer_restarted_after_restart"),
                            ),
                        )
                    }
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
        if (!persistAndConfirmDebugMode(enabled)) {
            failDebugModeWrite(deviceId, row)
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
            SendResult.OK -> {
                val updated = updateStateIfExpected(
                    row.commandId,
                    listOf(STATE_EXECUTING),
                    STATE_APPLIED,
                    row.executingAt,
                    clock(),
                )
                if (!updated) {
                    Log.w(TAG, "Interrupted debug mode ${row.commandId} local state changed")
                    failed = true
                }
            }
            SendResult.RETRYABLE -> Unit
            SendResult.FATAL -> {
                val updated = updateStateIfExpected(
                    row.commandId,
                    listOf(STATE_EXECUTING),
                    STATE_FAILED,
                    row.executingAt,
                    clock(),
                )
                if (!updated) {
                    Log.w(TAG, "Interrupted debug mode ${row.commandId} local state changed")
                }
                failed = true
            }
        }
        if (!failed) emitDebugModeChanged(row.commandId, enabled)
        Log.i(TAG, "Interrupted debug mode ${row.commandId} re-applied (enabled=$enabled)")
    }

    /**
     * Reports a verified Debug Mode persistence failure without claiming `applied` or emitting a
     * "Debug Mode changed" event. A retryable server failure leaves the row executing so recovery
     * can retry the idempotent preference write.
     */
    private suspend fun failDebugModeWrite(
        deviceId: String,
        row: RemoteCommandJournalEntity,
    ): Boolean = when (
        sendTransition(
            deviceId,
            row.commandId,
            STATE_EXECUTING,
            STATE_FAILED,
            "debug_mode_write_failed",
        )
    ) {
        SendResult.RETRYABLE -> false
        SendResult.OK, SendResult.FATAL -> {
            val updated = updateStateIfExpected(
                row.commandId,
                listOf(STATE_EXECUTING),
                STATE_FAILED,
                row.executingAt ?: clock(),
                clock(),
            )
            if (!updated) {
                Log.w(TAG, "Debug mode ${row.commandId} local failure state was already resolved")
            }
            events.emit(
                RemoteEvent(
                    kind = RemoteEvent.Kind.COMMAND_FAILED,
                    key = row.commandId,
                    title = AppText.text("remote_title_debug_mode_not_changed"),
                    message = AppText.text("remote_msg_debug_preference_failed"),
                ),
            )
            Log.w(TAG, "Debug mode ${row.commandId} failed to persist the preference")
            false
        }
    }

    /** A Debug Mode write counts as persisted only if it completes and reads back requested. */
    private fun persistAndConfirmDebugMode(enabled: Boolean): Boolean {
        if (!runCatching { setDebugMode(enabled) }.isSuccess) return false
        return runCatching { debugMode() == enabled }.getOrDefault(false)
    }

    private suspend fun processOne(deviceId: String, row: RemoteCommandJournalEntity): Boolean {
        // Force Reset never waits for a server transition (not even queued -> received): once the
        // command is in the local journal, local execution is authoritative.
        if (row.type == TYPE_FORCE_RESET) return executeForceReset(deviceId, row)

        if (row.state == STATE_QUEUED) {
            when (sendTransition(deviceId, row.commandId, STATE_QUEUED, STATE_RECEIVED)) {
                SendResult.OK -> {
                    val updated = updateStateIfExpected(
                        row.commandId,
                        listOf(STATE_QUEUED),
                        STATE_RECEIVED,
                        row.receivedAt,
                        null,
                    )
                    if (!updated) return false
                }
                SendResult.RETRYABLE -> return false
                SendResult.FATAL -> {
                    updateStateIfExpected(
                        row.commandId,
                        listOf(STATE_QUEUED),
                        STATE_FAILED,
                        row.receivedAt,
                        clock(),
                    )
                    return false
                }
            }
        }

        val current = dao.commandById(row.commandId) ?: return false
        if (current.type != TYPE_FORCE_RESET && current.state != STATE_RECEIVED) return false
        return when (current.type) {
            TYPE_RESET_TIMER -> executeResetTimer(deviceId, current)
            TYPE_FORCE_RESET -> executeForceReset(deviceId, current)
            TYPE_LOCK -> executeLock(deviceId, current)
            TYPE_DEBUG_ON -> executeSetDebugMode(deviceId, current, enabled = true)
            TYPE_DEBUG_OFF -> executeSetDebugMode(deviceId, current, enabled = false)
            else -> {
                updateStateIfExpected(
                    current.commandId,
                    listOf(current.state),
                    STATE_FAILED,
                    current.receivedAt,
                    clock(),
                )
                false
            }
        }
    }

    private suspend fun executeLock(deviceId: String, row: RemoteCommandJournalEntity): Boolean {
        when (sendTransition(deviceId, row.commandId, STATE_RECEIVED, STATE_EXECUTING)) {
            SendResult.OK -> Unit
            SendResult.RETRYABLE -> return false
            SendResult.FATAL -> {
                updateStateIfExpected(
                    row.commandId,
                    listOf(STATE_RECEIVED),
                    STATE_FAILED,
                    row.receivedAt,
                    clock(),
                )
                return false
            }
        }
        val executingAt = clock()
        if (!updateStateIfExpected(
                row.commandId,
                listOf(STATE_RECEIVED),
                STATE_EXECUTING,
                executingAt,
                null,
            )
        ) return false

        val locked = runCatching { lock() }.getOrDefault(false)
        val resultCode = if (locked) "locked" else "lock_failed"
        val terminal = if (locked) STATE_APPLIED else STATE_FAILED
        when (sendTransition(deviceId, row.commandId, STATE_EXECUTING, terminal, resultCode)) {
            SendResult.OK -> if (!updateStateIfExpected(
                    row.commandId,
                    listOf(STATE_EXECUTING),
                    terminal,
                    executingAt,
                    clock(),
                )
            ) return false
            SendResult.RETRYABLE -> return false
            SendResult.FATAL -> {
                updateStateIfExpected(
                    row.commandId,
                    listOf(STATE_EXECUTING),
                    STATE_FAILED,
                    executingAt,
                    clock(),
                )
                return false
            }
        }

        if (locked) {
            events.emit(
                RemoteEvent(
                    kind = RemoteEvent.Kind.LOCK_APPLIED,
                    key = row.commandId,
                    title = AppText.text("remote_title_device_locked"),
                    message = AppText.text("remote_msg_screen_locked"),
                ),
            )
            Log.i(TAG, "Lock ${row.commandId} applied")
        } else {
            events.emit(
                RemoteEvent(
                    kind = RemoteEvent.Kind.COMMAND_FAILED,
                    key = row.commandId,
                    title = AppText.text("remote_title_lock_failed"),
                    message = AppText.text("remote_msg_lock_failed"),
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
                updateStateIfExpected(
                    row.commandId,
                    listOf(STATE_RECEIVED),
                    STATE_FAILED,
                    row.receivedAt,
                    clock(),
                )
                return false
            }
        }
        val executingAt = clock()
        if (!updateStateIfExpected(
                row.commandId,
                listOf(STATE_RECEIVED),
                STATE_EXECUTING,
                executingAt,
                null,
            )
        ) return false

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
            SendResult.OK -> if (!updateStateIfExpected(
                    row.commandId,
                    listOf(STATE_EXECUTING),
                    STATE_APPLIED,
                    executingAt,
                    clock(),
                )
            ) return false
            SendResult.RETRYABLE -> return false
            SendResult.FATAL -> {
                updateStateIfExpected(
                    row.commandId,
                    listOf(STATE_EXECUTING),
                    STATE_FAILED,
                    executingAt,
                    clock(),
                )
                return false
            }
        }
        Log.i(TAG, "Reset Timer ${row.commandId} applied (restarted=$restarted)")
        events.emit(
            RemoteEvent(
                kind = RemoteEvent.Kind.RESET_TIMER_APPLIED,
                key = row.commandId,
                title = AppText.text("remote_title_reset_timer"),
                message = AppText.text(
                    if (restarted) "remote_msg_timer_restarted" else "remote_msg_timer_inactive",
                ),
            ),
        )
        return true
    }

    private suspend fun executeForceReset(deviceId: String, row: RemoteCommandJournalEntity): Boolean {
        // 1. Debug Mode is checked first and fails closed (ON or unreadable blocks with zero calls).
        if (readDebugMode()) {
            val updated = updateStateIfExpected(
                row.commandId,
                PENDING_STATES,
                STATE_DEBUG_BLOCKED,
                row.executingAt,
                clock(),
            )
            if (!updated) {
                Log.w(TAG, "Force Reset ${row.commandId} not marked blocked: state changed")
                return false
            }
            emitDebugBlocked(row.commandId)
            queueDebugBlockedNotifications(deviceId, row.commandId, row.state)
            Log.i(TAG, "Force Reset ${row.commandId} blocked by Debug Mode")
            return true
        }

        // 2. Re-read the row and persist the local attempt marker synchronously before the
        // destructive boundary. If the row is no longer pending or the marker fails, never call
        // reset and never resurrect an expired/superseded command.
        val current = runCatching { dao.commandById(row.commandId) }.getOrNull()
        if (current == null || current.state !in PENDING_STATES) {
            Log.w(TAG, "Force Reset ${row.commandId} skipped: no longer pending")
            return false
        }
        val startedAt = clock()
        val markerUpdate = runCatching {
            dao.updateCommandState(
                current.commandId,
                PENDING_STATES,
                STATE_EXECUTING,
                startedAt,
                null,
            )
        }
        if (markerUpdate.getOrDefault(0) <= 0) {
            if (markerUpdate.isFailure) {
                val markedFailed = updateStateIfExpected(
                    current.commandId,
                    PENDING_STATES,
                    STATE_FAILED,
                    current.executingAt,
                    clock(),
                )
                if (markedFailed) {
                    events.emit(
                        RemoteEvent(
                            kind = RemoteEvent.Kind.COMMAND_FAILED,
                            key = row.commandId,
                            title = AppText.text("remote_title_force_reset_not_executed"),
                            message = AppText.text("remote_msg_attempt_marker_failed"),
                        ),
                    )
                }
                Log.e(TAG, "Force Reset ${row.commandId} not executed: marker persistence failed")
            } else {
                Log.w(TAG, "Force Reset ${row.commandId} not executed: row was not pending")
            }
            return false
        }

        // 3. Execute immediately exactly once; ResetExecutor re-reads Debug Mode before every
        // backend. No server transition is awaited before, during, or after this call.
        val result = try {
            reset()
        } catch (exc: Throwable) {
            ResetResult.Failed(
                AppText.text("remote_msg_reset_failed_exception", exc.javaClass.simpleName),
            )
        }

        // 4. Persist a terminal, non-retryable local state before any server notification.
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
            is ResetResult.Partial -> {
                // Destructive best-effort work already ran; never map to debug_blocked/not executed.
                terminalState = STATE_FAILED
                resultCode = "best_effort_partial"
            }
            is ResetResult.DebugBlocked -> {
                if (result.hasPotentiallyDestructiveAttempt()) {
                    terminalState = STATE_FAILED
                    resultCode = "best_effort_partial"
                } else {
                    terminalState = STATE_DEBUG_BLOCKED
                    resultCode = "debug_mode"
                }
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
        val terminalPersisted = updateStateIfExpected(
            current.commandId,
            listOf(STATE_EXECUTING),
            terminalState,
            startedAt,
            finishedAt,
        )
        if (!terminalPersisted) {
            Log.e(TAG, "Force Reset ${current.commandId} terminal local state could not be persisted")
        }

        // 5. Local events and best-effort outbox notifications happen after the local terminal
        // state. Neither can block or alter the local result.
        emitForceResetOutcome(current.commandId, result)
        if (terminalPersisted) {
            queueExecutionNotifications(
                deviceId,
                current.commandId,
                current.state,
                terminalState,
                resultCode,
            )
        }
        Log.i(TAG, "Force Reset ${current.commandId} executed once: ${result::class.simpleName}")
        return true
    }

    private suspend fun queueDebugBlockedNotifications(
        deviceId: String,
        commandId: String,
        sourceState: String,
    ) {
        when (sourceState) {
            STATE_QUEUED -> {
                if (!queueOutboxTransition(deviceId, commandId, STATE_QUEUED, STATE_RECEIVED)) {
                    return
                }
                queueOutboxTransition(
                    deviceId,
                    commandId,
                    STATE_RECEIVED,
                    STATE_DEBUG_BLOCKED,
                    "debug_mode",
                )
            }
            STATE_RECEIVED -> queueOutboxTransition(
                deviceId,
                commandId,
                STATE_RECEIVED,
                STATE_DEBUG_BLOCKED,
                "debug_mode",
            )
            STATE_EXECUTING -> queueOutboxTransition(
                deviceId,
                commandId,
                STATE_EXECUTING,
                STATE_DEBUG_BLOCKED,
                "debug_mode",
            )
        }
    }

    private suspend fun queueExecutionNotifications(
        deviceId: String,
        commandId: String,
        sourceState: String,
        terminalState: String,
        resultCode: String,
    ): Boolean {
        when (sourceState) {
            STATE_QUEUED -> {
                if (!queueOutboxTransition(deviceId, commandId, STATE_QUEUED, STATE_RECEIVED)) {
                    return false
                }
                if (!queueOutboxTransition(deviceId, commandId, STATE_RECEIVED, STATE_EXECUTING)) {
                    return false
                }
            }
            STATE_RECEIVED -> {
                if (!queueOutboxTransition(deviceId, commandId, STATE_RECEIVED, STATE_EXECUTING)) {
                    return false
                }
            }
            STATE_EXECUTING -> Unit
            else -> {
                if (!queueOutboxTransition(deviceId, commandId, STATE_QUEUED, STATE_RECEIVED)) {
                    return false
                }
                if (!queueOutboxTransition(deviceId, commandId, STATE_RECEIVED, STATE_EXECUTING)) {
                    return false
                }
            }
        }
        return queueOutboxTransition(deviceId, commandId, STATE_EXECUTING, terminalState, resultCode)
    }

    private suspend fun queueRecoveredForceResetNotifications(commandId: String) {
        val deviceId = credentials.deviceId ?: return
        // The server may not have received any pre-reset notification before the process died.
        // Enqueue the full chain; state conflicts for already-advanced server rows are dropped by
        // drainOutbox.
        if (!queueOutboxTransition(deviceId, commandId, STATE_QUEUED, STATE_RECEIVED)) return
        if (!queueOutboxTransition(deviceId, commandId, STATE_RECEIVED, STATE_EXECUTING)) return
        queueOutboxTransition(
            deviceId,
            commandId,
            STATE_EXECUTING,
            STATE_FAILED,
            "interrupted_before_reset",
        )
    }

    private suspend fun queueOutboxTransition(
        deviceId: String,
        commandId: String,
        expected: String,
        newState: String,
        resultCode: String? = null,
    ): Boolean {
        val expectedState = stateOf(expected) ?: return false
        val targetState = stateOf(newState) ?: return false
        val params = TransitionCommandParams(
            deviceId = deviceId,
            commandId = commandId,
            expectedState = expectedState,
            newState = targetState,
            resultCode = resultCode,
        )
        return try {
            val queued = withTimeoutOrNull(outboxQueueTimeoutMillis) {
                queueTransition(params)
                true
            }
            queued == true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Log.w(TAG, "Could not queue transition for $commandId ($expected -> $newState)")
            false
        }
    }

    private fun emitDebugBlocked(
        commandId: String,
        report: WipeReport = WipeReport(emptyList()),
    ) {
        val hasAttempts = report.attempts.isNotEmpty()
        val potentiallyDestructive = report.hasPotentiallyDestructiveAttempt()
        events.emit(
            RemoteEvent(
                kind = RemoteEvent.Kind.DEBUG_BLOCKED,
                key = commandId,
                title = AppText.text("remote_title_force_reset_blocked"),
                message = AppText.text(
                    when {
                        potentiallyDestructive -> "remote_msg_debug_blocked_destructive"
                        hasAttempts -> "remote_msg_debug_blocked_attempts"
                        else -> "remote_msg_debug_blocked_logged"
                    },
                ),
            ),
        )
    }

    private fun ResetResult.DebugBlocked.hasPotentiallyDestructiveAttempt(): Boolean =
        report.hasPotentiallyDestructiveAttempt()

    private fun WipeReport.hasPotentiallyDestructiveAttempt(): Boolean =
        attempts.any {
            it.outcome == WipeOutcome.ACCEPTED ||
                it.outcome == WipeOutcome.COMPLETED ||
                it.outcome == WipeOutcome.TIMED_OUT
        }

    private fun partialWipeMessage(message: String, report: WipeReport): String {
        val clean = message.trim()
        val timedOutIds = report.attempts
            .filter { it.outcome == WipeOutcome.TIMED_OUT }
            .map { it.backendId }
        val hasTimedOutAttempt = timedOutIds.isNotEmpty() ||
            containsAny(clean, "timed out", "scadut", "timeout")
        val misleadingNoWorkClaim = isMisleadingNoWorkClaim(clean, hasTimedOutAttempt)
        if (clean.isNotEmpty() && !misleadingNoWorkClaim) {
            return clean
        }
        val detail = if (timedOutIds.isNotEmpty()) {
            AppText.text("remote_msg_timed_out_attempts", timedOutIds.joinToString(", "))
        } else if (report.attempts.isNotEmpty()) {
            AppText.text(
                "remote_msg_earlier_attempts",
                report.attempts.joinToString(", ") { it.backendId },
            )
        } else {
            AppText.text("remote_msg_no_backend_completed")
        }
        return AppText.text("remote_msg_partial_stopped", detail)
    }

    private fun bestEffortWipeMessage(message: String, report: WipeReport): String {
        val clean = message.trim()
        val timedOutIds = report.attempts
            .filter { it.outcome == WipeOutcome.TIMED_OUT }
            .map { it.backendId }
        val hasTimedOutAttempt = timedOutIds.isNotEmpty() ||
            containsAny(clean, "timed out", "scadut", "timeout")
        val misleadingNoWorkClaim = isMisleadingNoWorkClaim(clean, hasTimedOutAttempt)
        if (clean.isNotEmpty() && !misleadingNoWorkClaim) {
            return clean
        }
        val detail = if (timedOutIds.isNotEmpty()) {
            AppText.text(
                "remote_msg_one_or_more_timed_out_with_ids",
                timedOutIds.joinToString(", "),
            )
        } else {
            AppText.text("remote_msg_one_or_more_timed_out")
        }
        return if (hasTimedOutAttempt) {
            AppText.text("remote_msg_best_effort_unconfirmed_detail", detail)
        } else {
            AppText.text("remote_msg_best_effort_unconfirmed")
        }
    }

    private fun containsAny(text: String, vararg needles: String): Boolean =
        needles.any { text.contains(it, ignoreCase = true) }

    private fun isMisleadingNoWorkClaim(text: String, hasTimedOutAttempt: Boolean): Boolean =
        containsAny(
            text,
            "not executed",
            "non è stato eseguito",
            "non è stata eseguita",
            "no destructive work",
            "nessuna operazione distruttiva",
            "alcuna operazione distruttiva",
        ) ||
            (hasTimedOutAttempt && containsAny(
                text,
                "not initiated",
                "non è stato avviato",
                "non è stata avviata",
            ))

    private fun emitInterruptedForceResetFailed(commandId: String) {
        events.emit(
            RemoteEvent(
                kind = RemoteEvent.Kind.COMMAND_FAILED,
                key = commandId,
                title = AppText.text("remote_title_force_reset_not_executed"),
                message = AppText.text("remote_msg_interrupted_reset_failed_safely"),
            ),
        )
    }

    private fun emitForceResetOutcome(commandId: String, result: ResetResult) {
        when (result) {
            is ResetResult.Initiated -> events.emit(
                RemoteEvent(
                    kind = RemoteEvent.Kind.FORCE_RESET_INITIATED,
                    key = commandId,
                    title = AppText.text("remote_title_force_reset_initiated"),
                    message = AppText.text("remote_msg_reset_requested"),
                ),
            )
            is ResetResult.BestEffort -> events.emit(
                RemoteEvent(
                    kind = RemoteEvent.Kind.COMMAND_FAILED,
                    key = commandId,
                    title = AppText.text("remote_title_force_reset_partial"),
                    message = bestEffortWipeMessage(result.message, result.report),
                ),
            )
            is ResetResult.Partial -> events.emit(
                RemoteEvent(
                    kind = RemoteEvent.Kind.COMMAND_FAILED,
                    key = commandId,
                    title = AppText.text("remote_title_force_reset_partial"),
                    message = partialWipeMessage(result.message, result.report),
                ),
            )
            is ResetResult.DebugBlocked -> if (result.hasPotentiallyDestructiveAttempt()) {
                events.emit(
                    RemoteEvent(
                        kind = RemoteEvent.Kind.COMMAND_FAILED,
                        key = commandId,
                        title = AppText.text("remote_title_force_reset_partial"),
                        message = partialWipeMessage(result.message, result.report),
                    ),
                )
            } else {
                emitDebugBlocked(commandId, result.report)
            }
            is ResetResult.Failed -> events.emit(
                RemoteEvent(
                    kind = RemoteEvent.Kind.COMMAND_FAILED,
                    key = commandId,
                    title = AppText.text("remote_title_force_reset_failed"),
                    message = result.message,
                ),
            )
            is ResetResult.NotSupported -> events.emit(
                RemoteEvent(
                    kind = RemoteEvent.Kind.COMMAND_FAILED,
                    key = commandId,
                    title = AppText.text("remote_title_force_reset_not_supported"),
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
                updateStateIfExpected(
                    row.commandId,
                    listOf(STATE_RECEIVED),
                    STATE_FAILED,
                    row.receivedAt,
                    clock(),
                )
                return false
            }
        }
        if (!updateStateIfExpected(
                row.commandId,
                listOf(STATE_RECEIVED),
                STATE_EXECUTING,
                clock(),
                null,
            )
        ) return false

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

        if (!persistAndConfirmDebugMode(enabled)) {
            return failDebugModeWrite(deviceId, row)
        }

        val applied = finishDebugMode(deviceId, row, if (enabled) "enabled" else "disabled")
        if (applied) {
            Log.i(TAG, "Debug mode set to $enabled for ${row.commandId}")
            emitDebugModeChanged(row.commandId, enabled)
        }
        return applied
    }

    private fun emitDebugModeChanged(commandId: String, enabled: Boolean, already: Boolean = false) {
        val message = AppText.text(
            when {
                already && enabled -> "remote_msg_debug_already_on"
                already -> "remote_msg_debug_already_off"
                enabled -> "remote_msg_debug_now_on"
                else -> "remote_msg_debug_now_off"
            },
        )
        events.emit(
            RemoteEvent(
                kind = RemoteEvent.Kind.DEBUG_MODE_CHANGED,
                key = commandId,
                title = AppText.text("remote_title_debug_mode_updated"),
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
        SendResult.OK -> updateStateIfExpected(
            row.commandId,
            listOf(STATE_EXECUTING),
            STATE_APPLIED,
            row.executingAt,
            clock(),
        )
        SendResult.RETRYABLE -> false
        SendResult.FATAL -> {
            updateStateIfExpected(
                row.commandId,
                listOf(STATE_EXECUTING),
                STATE_FAILED,
                clock(),
                clock(),
            )
            false
        }
    }

    private suspend fun updateStateIfExpected(
        commandId: String,
        expectedStates: List<String>,
        state: String,
        executingAt: Long?,
        terminalAt: Long?,
    ): Boolean = runCatching {
        dao.updateCommandState(commandId, expectedStates, state, executingAt, terminalAt) > 0
    }.getOrDefault(false)

    private fun safeRestartTimer(): Boolean =
        runCatching { timer.restartIfActive() }.getOrDefault(false)

    private fun readDebugMode(): Boolean =
        runCatching { debugMode() }.getOrDefault(true)

    private enum class SendResult { OK, RETRYABLE, FATAL }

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
        } catch (e: CancellationException) {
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
