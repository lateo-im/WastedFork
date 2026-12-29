package me.lucky.wasted.admin.wipe

import java.util.concurrent.ConcurrentHashMap

/**
 * Bounds applied by [WipeOrchestrator] to every backend attempt and to the best-effort phase.
 *
 * Full-reset binder calls normally return quickly; best-effort backends may run bounded shell/file
 * operations. A hung attempt is abandoned by the watchdog and reported honestly as
 * [WipeOutcome.TIMED_OUT]; the process-wide in-flight registry prevents a duplicate attempt of the
 * same backend while an abandoned worker is still alive.
 */
data class WipeTimeoutPolicy(
    val fullResetAttemptTimeoutMs: Long = DEFAULT_FULL_RESET_TIMEOUT_MS,
    val bestEffortAttemptTimeoutMs: Long = DEFAULT_BEST_EFFORT_TIMEOUT_MS,
    val bestEffortOverallBudgetMs: Long = DEFAULT_BEST_EFFORT_BUDGET_MS,
) {
    companion object {
        const val DEFAULT_FULL_RESET_TIMEOUT_MS: Long = 20_000L
        const val DEFAULT_BEST_EFFORT_TIMEOUT_MS: Long = 60_000L
        const val DEFAULT_BEST_EFFORT_BUDGET_MS: Long = 150_000L
    }
}

/**
 * Process-wide guard against overlapping destructive calls for the same backend id. An abandoned
 * (timed-out) worker keeps its slot until it actually finishes, so a later trigger cannot start a
 * duplicate attempt of that backend while the previous invocation is still running.
 */
internal object WipeAttemptRegistry {
    private val inFlight = ConcurrentHashMap.newKeySet<String>()

    fun tryAcquire(backendId: String): Boolean = inFlight.add(backendId)

    fun release(backendId: String) {
        inFlight.remove(backendId)
    }

    fun isInFlight(backendId: String): Boolean = backendId in inFlight
}
