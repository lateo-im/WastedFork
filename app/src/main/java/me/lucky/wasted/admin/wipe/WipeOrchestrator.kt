package me.lucky.wasted.admin.wipe

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

import me.lucky.wasted.admin.ResetResult

/**
 * Pure sequencing logic for wipe backends.
 *
 * Full-reset backends run first until one returns ACCEPTED. If none accepts, every best-effort
 * backend is attempted in order, continuing after failures, exceptions, and watchdog timeouts.
 * Debug Mode is re-read before the entry check and before every backend attempt; an exception
 * reading it fails closed.
 *
 * Each attempt runs on its own bounded worker. A hung backend cannot block later applicable
 * backends: its attempt is reported as [WipeOutcome.TIMED_OUT] and the sequence continues within
 * the best-effort overall budget. A full-reset call that completes later may still reset the
 * device, but it is never reported as accepted/confirmed after its timeout. Timed-out workers
 * remain registered in [WipeAttemptRegistry] until they finish, preventing duplicate overlapping
 * destructive calls to the same backend.
 */
class WipeOrchestrator(
    backends: List<WipeBackend>,
    private val timeoutPolicy: WipeTimeoutPolicy = WipeTimeoutPolicy(),
    private val clockNs: () -> Long = System::nanoTime,
    private val isDebugModeOn: () -> Boolean,
) {
    private val fullResetBackends: List<WipeBackend>
    private val bestEffortBackends: List<WipeBackend>

    init {
        val snapshot = backends.toList()
        fullResetBackends = snapshot.filter { it.capability == WipeCapability.FULL_RESET }
        bestEffortBackends = snapshot.filter { it.capability == WipeCapability.BEST_EFFORT }
    }

    fun execute(): ResetResult {
        if (readDebugModeFailClosed()) {
            return ResetResult.DebugBlocked(DEBUG_BLOCKED_MESSAGE)
        }

        val attempts = mutableListOf<WipeAttemptResult>()

        for ((index, backend) in fullResetBackends.withIndex()) {
            if (readDebugModeFailClosed()) {
                return debugBlockedMidSequence(
                    attempts = attempts,
                    remainingBackends = fullResetBackends.subList(
                        index,
                        fullResetBackends.size,
                    ) + bestEffortBackends,
                )
            }
            val attempt = attemptWithWatchdog(
                backend = backend,
                timeoutMs = timeoutPolicy.fullResetAttemptTimeoutMs,
            )
            attempts += attempt
            if (attempt.outcome == WipeOutcome.ACCEPTED) {
                return ResetResult.Initiated(INITIATED_MESSAGE, WipeReport(attempts.toList()))
            }
        }

        val bestEffortResults = mutableListOf<WipeAttemptResult>()
        val bestEffortStartNs = clockNs()
        for ((index, backend) in bestEffortBackends.withIndex()) {
            if (readDebugModeFailClosed()) {
                return debugBlockedMidSequence(
                    attempts = attempts,
                    remainingBackends = bestEffortBackends.subList(
                        index,
                        bestEffortBackends.size,
                    ),
                )
            }
            val elapsedMs = TimeUnit.NANOSECONDS.toMillis(
                (clockNs() - bestEffortStartNs).coerceAtLeast(0L),
            )
            val remainingBudgetMs = timeoutPolicy.bestEffortOverallBudgetMs - elapsedMs
            val attempt = if (remainingBudgetMs <= 0L) {
                timedOutResult(
                    backend = backend,
                    message = "Best-effort budget of " +
                        "${timeoutPolicy.bestEffortOverallBudgetMs} ms exhausted before attempt",
                )
            } else {
                attemptWithWatchdog(
                    backend = backend,
                    timeoutMs = minOf(
                        timeoutPolicy.bestEffortAttemptTimeoutMs,
                        remainingBudgetMs,
                    ),
                )
            }
            attempts += attempt
            bestEffortResults += attempt
        }

        val report = WipeReport(attempts.toList())
        return when {
            bestEffortResults.any { it.outcome == WipeOutcome.COMPLETED } ->
                ResetResult.BestEffort(bestEffortMessage(attempts), report)
            attempts.none { it.outcome != WipeOutcome.NOT_APPLICABLE } ->
                ResetResult.NotSupported(NOT_SUPPORTED_MESSAGE, report)
            else -> ResetResult.Failed(failureMessage(attempts), report)
        }
    }

    private fun attemptWithWatchdog(
        backend: WipeBackend,
        timeoutMs: Long,
    ): WipeAttemptResult {
        val (backendId, capability) = backendMetadata(backend)
        val effectiveTimeoutMs = timeoutMs.coerceAtLeast(1L)
        if (!WipeAttemptRegistry.tryAcquire(backendId)) {
            return WipeAttemptResult(
                backendId = backendId,
                capability = capability,
                outcome = WipeOutcome.FAILED,
                message = "A previous $backendId attempt is still running; " +
                    "duplicate destructive call skipped",
            )
        }

        val resultRef = AtomicReference<WipeAttemptResult?>(null)
        val failureRef = AtomicReference<Throwable?>(null)
        val done = CountDownLatch(1)
        val worker = Thread({
            try {
                resultRef.set(backend.attempt())
            } catch (e: Throwable) {
                failureRef.set(e)
            } finally {
                WipeAttemptRegistry.release(backendId)
                done.countDown()
            }
        }, "wasted-wipe-$backendId")
        worker.isDaemon = true
        try {
            worker.start()
        } catch (e: Throwable) {
            WipeAttemptRegistry.release(backendId)
            return WipeAttemptResult(
                backendId = backendId,
                capability = capability,
                outcome = WipeOutcome.FAILED,
                message = e.message?.trim()?.takeIf { it.isNotEmpty() }
                    ?: "Could not start watchdog worker (${e.javaClass.simpleName})",
            )
        }

        val finished = try {
            done.await(effectiveTimeoutMs, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }
        if (!finished) {
            return WipeAttemptResult(
                backendId = backendId,
                capability = capability,
                outcome = WipeOutcome.TIMED_OUT,
                message = "Backend timed out after $effectiveTimeoutMs ms; " +
                    "result not accepted or confirmed",
            )
        }

        failureRef.get()?.let { e ->
            return WipeAttemptResult(
                backendId = backendId,
                capability = capability,
                outcome = WipeOutcome.FAILED,
                message = e.message?.trim()?.takeIf { it.isNotEmpty() }
                    ?: "Backend threw ${e.javaClass.simpleName}",
            )
        }
        return resultRef.get() ?: WipeAttemptResult(
            backendId = backendId,
            capability = capability,
            outcome = WipeOutcome.FAILED,
            message = "Backend returned no result",
        )
    }

    private fun timedOutResult(backend: WipeBackend, message: String): WipeAttemptResult {
        val (backendId, capability) = backendMetadata(backend)
        return WipeAttemptResult(
            backendId = backendId,
            capability = capability,
            outcome = WipeOutcome.TIMED_OUT,
            message = message,
        )
    }

    private fun backendMetadata(backend: WipeBackend): Pair<String, WipeCapability> {
        val backendId = try {
            backend.id
        } catch (_: Throwable) {
            "unknown"
        }
        val capability = try {
            backend.capability
        } catch (_: Throwable) {
            WipeCapability.BEST_EFFORT
        }
        return backendId to capability
    }

    private fun debugBlockedMidSequence(
        attempts: List<WipeAttemptResult>,
        remainingBackends: List<WipeBackend>,
    ): ResetResult {
        val report = WipeReport(attempts.toList())
        val possiblyDestructive = attempts.any {
            it.outcome == WipeOutcome.COMPLETED || it.outcome == WipeOutcome.TIMED_OUT
        }
        if (!possiblyDestructive) {
            return ResetResult.DebugBlocked(DEBUG_BLOCKED_MESSAGE, report)
        }
        val blockedIds = remainingBackends.map { backendMetadata(it).first }
        val blocked = blockedIds.joinToString(", ")
        val suffix = if (blocked.isEmpty()) "" else " Remaining blocked: $blocked."
        val hasCompletedAttempt = attempts.any { it.outcome == WipeOutcome.COMPLETED }
        val hasTimedOutAttempt = attempts.any { it.outcome == WipeOutcome.TIMED_OUT }
        val baseMessage = when {
            hasTimedOutAttempt && hasCompletedAttempt ->
                PARTIAL_COMPLETED_TIMEOUT_DEBUG_BLOCKED_MESSAGE
            hasTimedOutAttempt -> PARTIAL_TIMEOUT_DEBUG_BLOCKED_MESSAGE
            else -> PARTIAL_DEBUG_BLOCKED_MESSAGE
        }
        return ResetResult.Partial(
            message = baseMessage + suffix,
            report = report,
            blockedBackendIds = blockedIds,
        )
    }

    private fun readDebugModeFailClosed(): Boolean = try {
        isDebugModeOn()
    } catch (_: Throwable) {
        true
    }

    private fun bestEffortMessage(attempts: List<WipeAttemptResult>): String =
        if (attempts.any { it.outcome == WipeOutcome.TIMED_OUT }) {
            BEST_EFFORT_TIMEOUT_MESSAGE
        } else {
            BEST_EFFORT_MESSAGE
        }

    private fun failureMessage(attempts: List<WipeAttemptResult>): String {
        val timedOutMessage = attempts.asSequence()
            .filter { it.outcome == WipeOutcome.TIMED_OUT }
            .mapNotNull { it.message?.trim()?.takeIf { message -> message.isNotEmpty() } }
            .firstOrNull()
        if (timedOutMessage != null) return timedOutMessage
        val failedMessage = attempts.asSequence()
            .filter { it.outcome == WipeOutcome.FAILED }
            .mapNotNull { it.message?.trim()?.takeIf { message -> message.isNotEmpty() } }
            .firstOrNull()
        return failedMessage ?: DEFAULT_FAILED_MESSAGE
    }

    companion object {
        const val DEBUG_BLOCKED_MESSAGE =
            "Debug Mode is ON — device reset was not executed"
        const val INITIATED_MESSAGE = "Device reset initiated"
        const val BEST_EFFORT_MESSAGE =
            "Best-effort wipe completed; full factory reset was not initiated"
        const val BEST_EFFORT_TIMEOUT_MESSAGE =
            "Best-effort wipe completed; full factory reset was not confirmed " +
                "(one or more attempts timed out)"
        const val PARTIAL_DEBUG_BLOCKED_MESSAGE =
            "Partial best-effort wipe completed before Debug Mode turned ON; " +
                "remaining backends were blocked and full factory reset was not initiated."
        const val PARTIAL_TIMEOUT_DEBUG_BLOCKED_MESSAGE =
            "Partial wipe attempt: one or more backends timed out and may have performed " +
                "destructive work before Debug Mode turned ON; remaining backends were blocked " +
                "and full factory reset was not confirmed."
        const val PARTIAL_COMPLETED_TIMEOUT_DEBUG_BLOCKED_MESSAGE =
            "Partial best-effort wipe completed and one or more backends timed out and may have " +
                "performed destructive work before Debug Mode turned ON; remaining backends " +
                "were blocked and full factory reset was not confirmed."
        const val NOT_SUPPORTED_MESSAGE = "No wipe backend is available on this device"
        const val DEFAULT_FAILED_MESSAGE = "Reset failed — no wipe backend completed"
    }
}
