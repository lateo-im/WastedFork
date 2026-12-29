package me.lucky.wasted.trigger.shared

import java.util.concurrent.atomic.AtomicBoolean

import me.lucky.wasted.Preferences
import me.lucky.wasted.Trigger
import me.lucky.wasted.admin.ResetResult

/**
 * Pure decision/execution seam shared by every local trigger via `Utils.fire`.
 *
 * It intentionally depends only on the trigger bit, preference snapshot, and injected callbacks:
 * no Android framework, P2P, remote, or UI object is constructed or consulted on this path.
 * Locking is isolated so a lock failure can never skip the wipe attempt or recast.
 */
object TriggerAction {
    data class Parameters(
        val isEnabled: Boolean,
        val triggerMask: Int,
        val isWipeData: Boolean,
        val isRecastEnabled: Boolean,
        val safe: Boolean,
    )

    data class Outcome(
        val ignored: Boolean = false,
        val lockAttempted: Boolean = false,
        val lockFailed: Boolean = false,
        val resetResult: ResetResult? = null,
        val resetFailed: Boolean = false,
        val recastAttempted: Boolean = false,
    )

    /**
     * Reads trigger parameters fail-closed: if the preference provider throws, force a full
     * trigger attempt through [ResetExecutor]'s fail-closed Debug Mode gate (which reads ON)
     * without recast, instead of propagating an unhandled exception or silently ignoring it.
     */
    fun parametersFromPreferences(
        preferences: () -> Preferences,
        trigger: Trigger,
        safe: Boolean,
        onError: (Throwable) -> Unit = {},
    ): Parameters = try {
        val current = preferences()
        Parameters(
            isEnabled = current.isEnabled,
            triggerMask = current.triggers,
            isWipeData = current.isWipeData,
            isRecastEnabled = current.isRecastEnabled,
            safe = safe,
        )
    } catch (t: Throwable) {
        onError(t)
        Parameters(
            isEnabled = true,
            triggerMask = trigger.value,
            isWipeData = true,
            isRecastEnabled = false,
            safe = safe,
        )
    }

    fun execute(
        trigger: Trigger,
        parameters: Parameters,
        lock: () -> Unit,
        reset: () -> ResetResult,
        recast: () -> Unit,
        onResetResult: (ResetResult) -> Unit = {},
        onError: (String, Throwable) -> Unit = { _, _ -> },
    ): Outcome {
        if (!parameters.isEnabled || parameters.triggerMask.and(trigger.value) == 0) {
            return Outcome(ignored = true)
        }

        var lockFailed = false
        try {
            lock()
        } catch (exc: Throwable) {
            lockFailed = true
            onError("lock", exc)
        }

        var resetResult: ResetResult? = null
        var resetFailed = false
        if (parameters.isWipeData && parameters.safe) {
            try {
                resetResult = reset()
            } catch (exc: Throwable) {
                resetFailed = true
                onError("reset", exc)
            }
            resetResult?.let(onResetResult)
        }

        var recastAttempted = false
        if (parameters.isRecastEnabled && parameters.safe) {
            recastAttempted = true
            try {
                recast()
            } catch (exc: Throwable) {
                onError("recast", exc)
            }
        }

        return Outcome(
            lockAttempted = true,
            lockFailed = lockFailed,
            resetResult = resetResult,
            resetFailed = resetFailed,
            recastAttempted = recastAttempted,
        )
    }

    /**
     * Runs [execute] on a background [dispatcher] so local triggers never run the wipe sequence on
     * the caller/main thread. Lock failure isolation, recast, and trigger gates are identical to
     * the synchronous seam. [onComplete] is invoked exactly once on the dispatcher thread (or once
     * synchronously if dispatching itself fails).
     */
    fun executeAsync(
        trigger: Trigger,
        parameters: Parameters,
        lock: () -> Unit,
        reset: () -> ResetResult,
        recast: () -> Unit,
        dispatcher: TriggerDispatcher = BackgroundTriggerDispatcher,
        onResetResult: (ResetResult) -> Unit = {},
        onError: (String, Throwable) -> Unit = { _, _ -> },
        onComplete: (Outcome?) -> Unit = {},
    ) {
        val completed = AtomicBoolean(false)
        val complete = { outcome: Outcome? ->
            if (completed.compareAndSet(false, true)) {
                try {
                    onComplete(outcome)
                } catch (exc: Throwable) {
                    onError("complete", exc)
                }
            }
        }
        try {
            dispatcher.dispatch {
                var outcome: Outcome? = null
                try {
                    outcome = execute(
                        trigger = trigger,
                        parameters = parameters,
                        lock = lock,
                        reset = reset,
                        recast = recast,
                        onResetResult = onResetResult,
                        onError = onError,
                    )
                } catch (exc: Throwable) {
                    onError("dispatch", exc)
                } finally {
                    complete(outcome)
                }
            }
        } catch (exc: Throwable) {
            onError("dispatch", exc)
            complete(null)
        }
    }
}
