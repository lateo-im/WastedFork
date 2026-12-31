package me.lucky.wasted.remote.domain

import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json

import me.lucky.wasted.remote.data.RemoteCommandDao
import me.lucky.wasted.remote.data.RemoteCommandJournalEntity
import me.lucky.wasted.remote.data.RemoteCredentialStore
import me.lucky.wasted.remote.data.RemoteOutboxEntity
import me.lucky.wasted.i18n.AppText

sealed class SyncOutcome {
    data object NotConfigured : SyncOutcome()
    data object NotEnrolled : SyncOutcome()
    data object Coalesced : SyncOutcome()
    data class Success(val commands: Int) : SyncOutcome()
    data class Failed(val reason: String, val retryable: Boolean = false) : SyncOutcome()
}

/**
 * Single-flight reconciliation. Duplicate signals coalesce into at most one follow-up run.
 * Returned commands are committed to the encrypted journal before any execution (execution is
 * orchestrated separately); server transitions retry through the encrypted outbox.
 */
class RemoteSyncCoordinator(
    private val api: RemoteApi,
    private val dao: RemoteCommandDao,
    private val credentials: RemoteCredentialStore,
    private val statusProvider: RemoteStatusProvider,
    private val settingsApplier: RemoteSettingsApplierPort,
    private val isRemoteAvailable: () -> Boolean,
    private val events: RemoteEventSink = RemoteEventSink {},
    private val retryPolicy: RemoteRetryPolicy = RemoteRetryPolicy(),
    private val clock: () -> Long = System::currentTimeMillis,
    private val sleep: suspend (Long) -> Unit = { delay(it) },
    private val transitionTimeoutMillis: Long = 10_000L,
) {
    companion object {
        private const val KIND_TRANSITION = "transition"
        private const val SYNC_RESTORED_GAP_MS = 5 * 60_000L
        private val json = Json { encodeDefaults = true }
        private val lastOutboxCreatedAt = AtomicLong(0L)
    }

    private val mutex = Mutex()

    @Volatile
    private var pendingSignal = false

    suspend fun syncNow(): SyncOutcome {
        if (!isRemoteAvailable()) return SyncOutcome.NotConfigured
        val deviceId = credentials.deviceId
        if (!credentials.enrolled || deviceId == null) return SyncOutcome.NotEnrolled

        if (!mutex.tryLock()) {
            pendingSignal = true
            return SyncOutcome.Coalesced
        }
        try {
            var outcome: SyncOutcome = SyncOutcome.Success(0)
            do {
                pendingSignal = false
                outcome = runReconcile(deviceId)
            } while (pendingSignal && outcome is SyncOutcome.Success)
            return outcome
        } finally {
            mutex.unlock()
        }
    }

    suspend fun pendingCommands(): List<RemoteCommandJournalEntity> =
        dao.commandsInStates(listOf("queued", "received", "executing"))

    /**
     * Queue a server transition for best-effort delivery through the encrypted outbox.
     * Ordering within a command is preserved by a strictly increasing local `created_at`.
     */
    suspend fun queueTransition(params: TransitionCommandParams) {
        val now = clock()
        dao.insertOutbox(
            RemoteOutboxEntity(
                id = UUID.randomUUID().toString(),
                kind = KIND_TRANSITION,
                commandId = params.commandId,
                payload = json.encodeToString(TransitionCommandParams.serializer(), params),
                createdAt = nextOutboxCreatedAt(now),
                attemptCount = 0,
                nextAttemptAt = now,
            ),
        )
    }

    private fun nextOutboxCreatedAt(now: Long): Long {
        while (true) {
            val previous = lastOutboxCreatedAt.get()
            val next = maxOf(now, previous + 1)
            if (lastOutboxCreatedAt.compareAndSet(previous, next)) return next
        }
    }

    /**
     * Retries due outbox entries with bounded attempts and a per-call timeout. Fatal failures are
     * dropped instead of looping forever; a retryable failure defers later transitions for the
     * same command so chained state changes stay ordered. Once a command's transition is dropped
     * (fatal failure, malformed entry, or exhausted maxAttempts), the rest of that command's
     * transition chain is cancelled and blocked instead of being sent out of order.
     */
    suspend fun drainOutbox(limit: Int = 10): Int {
        val due = dao.dueOutbox(clock(), limit)
        var sent = 0
        val blockedCommands = mutableSetOf<String>()
        for (entry in due) {
            val commandId = entry.commandId
            if (commandId != null && commandId in blockedCommands) continue
            if (entry.kind != KIND_TRANSITION) {
                dao.deleteOutbox(entry.id)
                continue
            }
            val params = runCatching {
                json.decodeFromString(TransitionCommandParams.serializer(), entry.payload)
            }.getOrNull()
            if (params == null) {
                dropCommandChain(entry.id, commandId)
                commandId?.let { blockedCommands.add(it) }
                continue
            }
            when (val attempt = trySendOutbox(params)) {
                OutboxAttempt.Sent -> {
                    dao.deleteOutbox(entry.id)
                    sent++
                }
                OutboxAttempt.Drop -> {
                    dropCommandChain(entry.id, commandId)
                    commandId?.let { blockedCommands.add(it) }
                }
                is OutboxAttempt.Retry -> {
                    val nextAttempt = entry.attemptCount + 1
                    if (nextAttempt >= retryPolicy.maxAttempts) {
                        dropCommandChain(entry.id, commandId)
                        commandId?.let { blockedCommands.add(it) }
                    } else {
                        val nextAttemptAt = clock() +
                            retryPolicy.delayMillis(entry.attemptCount, attempt.error)
                        dao.updateOutboxAttempt(entry.id, nextAttempt, nextAttemptAt)
                        commandId?.let {
                            dao.deferOutboxForCommand(it, nextAttemptAt)
                            blockedCommands.add(it)
                        }
                    }
                }
            }
        }
        return sent
    }

    private suspend fun dropCommandChain(entryId: String, commandId: String?) {
        dao.deleteOutbox(entryId)
        if (commandId != null) dao.deleteOutboxForCommand(commandId)
    }

    private sealed interface OutboxAttempt {
        data object Sent : OutboxAttempt
        data object Drop : OutboxAttempt
        data class Retry(val error: RemoteError) : OutboxAttempt
    }

    private suspend fun trySendOutbox(params: TransitionCommandParams): OutboxAttempt =
        try {
            val completed = withTimeoutOrNull(transitionTimeoutMillis) {
                api.transitionCommand(params)
                true
            }
            if (completed == true) OutboxAttempt.Sent else OutboxAttempt.Retry(RemoteError.Network)
        } catch (e: RemoteException) {
            if (retryPolicy.shouldRetry(e.error)) {
                OutboxAttempt.Retry(e.error)
            } else {
                OutboxAttempt.Drop
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            OutboxAttempt.Retry(RemoteError.Network)
        }

    /** Applies the server-resolved effective settings when either revision is newer. */
    private fun applyAccountSettings(settings: RemoteSettingsDto) {
        if (!settings.initialized) return
        if (settings.globalRevision <= credentials.appliedGlobalSettingsRevision &&
            settings.deviceRevision <= credentials.appliedDeviceSettingsRevision
        ) return

        runCatching {
            settingsApplier.applyLockTimerMinutes(settings.lockTimerMinutes)
            settingsApplier.applyUsbTrigger(settings.usbTriggerEnabled)
            settingsApplier.applyLockTrigger(settings.lockTriggerEnabled)
            credentials.appliedGlobalSettingsRevision = settings.globalRevision
            credentials.appliedDeviceSettingsRevision = settings.deviceRevision
            events.emit(
                RemoteEvent(
                    kind = RemoteEvent.Kind.SETTINGS_CHANGED,
                    key = "settings-${settings.globalRevision}-${settings.deviceRevision}",
                    title = AppText.text("remote_settings_applied_title"),
                    message = AppText.text(
                        "remote_settings_applied_message",
                        AppText.text(
                            if (settings.lockTriggerEnabled) {
                                "remote_setting_state_on"
                            } else {
                                "remote_setting_state_off"
                            },
                        ),
                        settings.lockTimerMinutes,
                        AppText.text(
                            if (settings.usbTriggerEnabled) {
                                "remote_setting_state_on"
                            } else {
                                "remote_setting_state_off"
                            },
                        ),
                    ),
                ),
            )
        }
    }

    private suspend fun runReconcile(deviceId: String): SyncOutcome =
        RemoteJournalLock.mutex.withLock { runReconcileLocked(deviceId) }

    private suspend fun runReconcileLocked(deviceId: String): SyncOutcome {
        drainOutbox()

        val previousLastSync = credentials.lastSyncAt
        val status = statusProvider.snapshot()
        val params = ReconcileParams(
            deviceId = deviceId,
            appliedGlobalSettingsRevision = status.appliedGlobalSettingsRevision,
            appliedDeviceSettingsRevision = status.appliedDeviceSettingsRevision,
            actualLockTimerMinutes = status.lockTimerMinutes,
            actualUsbTriggerEnabled = status.usbTriggerEnabled,
            actualLockTriggerEnabled = status.lockTriggerEnabled,
            timerRemainingSeconds = status.timerRemainingSeconds,
            timerRunning = status.timerRunning,
            debugMode = status.debugMode,
            resetSupported = status.resetSupported,
            remoteEnabled = status.remoteEnabled,
            batteryPercent = status.batteryPercent,
            batteryCharging = status.batteryCharging,
            appVersion = status.appVersion,
            androidSdk = status.androidSdk,
            androidRelease = status.androidRelease,
            lastErrorCode = null,
            lastErrorMessage = null,
        )

        var attempt = 0
        while (true) {
            try {
                api.ensureAnonymousSession()
                val response = api.reconcile(params)
                response.commands.forEach { command ->
                    dao.insertCommand(
                        RemoteCommandJournalEntity(
                            commandId = command.id,
                            type = command.commandType.name.lowercase(),
                            state = command.state.name.lowercase(),
                            receivedAt = clock(),
                            executingAt = null,
                            terminalAt = null,
                        ),
                    )
                }
                val syncedAt = clock()
                credentials.lastSyncAt = syncedAt
                RemoteSyncStatus.publish(syncedAt)
                // The server is the durable source of pending commands. Anything already
                // superseded/expired there must not remain executable in the local journal.
                dao.expireMissingPending(
                    response.commands.map { it.id }.ifEmpty { listOf("") },
                    syncedAt,
                )
                applyAccountSettings(response.settings)
                if (previousLastSync == 0L || syncedAt - previousLastSync >= SYNC_RESTORED_GAP_MS) {
                    events.emit(
                        RemoteEvent(
                            kind = RemoteEvent.Kind.SYNC_SUCCEEDED,
                            key = "sync-restored",
                            title = AppText.text("remote_sync_complete_title"),
                            message = AppText.text("remote_sync_complete_message"),
                        ),
                    )
                }
                return SyncOutcome.Success(response.commands.size)
            } catch (e: RemoteException) {
                Log.w("RemoteSync", "reconcile failed: ${e.message} / ${e.cause?.message}")
                if (!retryPolicy.shouldRetry(e.error) || attempt + 1 >= retryPolicy.maxAttempts) {
                    return SyncOutcome.Failed(
                        e.error.sanitizedReason,
                        retryPolicy.shouldRetry(e.error),
                    )
                }
                sleep(retryPolicy.delayMillis(attempt, e.error))
                attempt++
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                return SyncOutcome.Failed("unexpected error", true)
            }
        }
    }
}
