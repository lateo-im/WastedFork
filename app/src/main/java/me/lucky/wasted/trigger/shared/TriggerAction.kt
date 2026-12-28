package me.lucky.wasted.trigger.shared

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
}
