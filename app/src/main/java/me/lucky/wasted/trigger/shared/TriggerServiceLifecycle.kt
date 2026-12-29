package me.lucky.wasted.trigger.shared

import java.util.concurrent.Executor

/**
 * Framework-free start/submit/idle-stop coordinator for the foreground trigger service (R-2).
 *
 * Start-id registration, task submission, and the idle `stopSelf` callback share one lock with
 * [TriggerServiceRunner], so the service can never stop itself with the newest start id while a
 * queued/running task (for example a second duplicate local trigger accepted under D15) is about
 * to start or is still active. If task submission fails, the failure is reported and the service
 * stops only when no other task remains active.
 */
class TriggerServiceLifecycle(
    registry: TriggerTaskRegistry,
    executor: Executor,
    private val stopSelf: (Int) -> Unit,
    private val onError: (Throwable) -> Unit = {},
) {
    private val lock = Any()
    private var lastStartId = 0
    private val runner = TriggerServiceRunner(registry, executor, lock) {
        stopSelf(lastStartId)
    }

    fun hasActiveTasks(): Boolean = runner.hasActiveTasks()

    /**
     * Records [startId] and submits [token]. Call after the service has promoted itself to
     * foreground. Returns true only when a registered task was submitted.
     */
    fun onStart(startId: Int, token: Long): Boolean = synchronized(lock) {
        lastStartId = startId
        val submitted = if (token < 0L) {
            false
        } else {
            try {
                runner.submit(token)
            } catch (exc: Throwable) {
                runCatching { onError(exc) }
                false
            }
        }
        if (!submitted) stopIfIdleLocked(startId)
        submitted
    }

    /** Handles a start command that carries no executable trigger action. */
    fun onUnknownStart(startId: Int) {
        synchronized(lock) {
            lastStartId = startId
            stopIfIdleLocked(startId)
        }
    }

    private fun stopIfIdleLocked(startId: Int) {
        if (!runner.hasActiveTasks()) stopSelf(startId)
    }
}
