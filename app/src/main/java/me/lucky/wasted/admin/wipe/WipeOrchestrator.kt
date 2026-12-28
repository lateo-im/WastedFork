package me.lucky.wasted.admin.wipe

import me.lucky.wasted.admin.ResetResult

/**
 * Pure sequencing logic for wipe backends.
 *
 * Full-reset backends run first until one returns ACCEPTED. If none accepts, every best-effort
 * backend is attempted in order, continuing after failures and exceptions. Debug Mode is re-read
 * before the entry check and before every backend attempt; an exception reading it fails closed.
 */
class WipeOrchestrator(
    backends: List<WipeBackend>,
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

        for (backend in fullResetBackends) {
            if (readDebugModeFailClosed()) {
                return ResetResult.DebugBlocked(
                    DEBUG_BLOCKED_MESSAGE,
                    WipeReport(attempts.toList()),
                )
            }
            val attempt = attemptSafely(backend)
            attempts += attempt
            if (attempt.outcome == WipeOutcome.ACCEPTED) {
                return ResetResult.Initiated(INITIATED_MESSAGE, WipeReport(attempts.toList()))
            }
        }

        val bestEffortResults = mutableListOf<WipeAttemptResult>()
        for (backend in bestEffortBackends) {
            if (readDebugModeFailClosed()) {
                return ResetResult.DebugBlocked(
                    DEBUG_BLOCKED_MESSAGE,
                    WipeReport(attempts.toList()),
                )
            }
            val attempt = attemptSafely(backend)
            attempts += attempt
            bestEffortResults += attempt
        }

        val report = WipeReport(attempts.toList())
        return when {
            bestEffortResults.any { it.outcome == WipeOutcome.COMPLETED } ->
                ResetResult.BestEffort(BEST_EFFORT_MESSAGE, report)
            attempts.none { it.outcome != WipeOutcome.NOT_APPLICABLE } ->
                ResetResult.NotSupported(NOT_SUPPORTED_MESSAGE, report)
            else -> ResetResult.Failed(failureMessage(attempts), report)
        }
    }

    private fun attemptSafely(backend: WipeBackend): WipeAttemptResult = try {
        backend.attempt()
    } catch (e: Throwable) {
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
        WipeAttemptResult(
            backendId = backendId,
            capability = capability,
            outcome = WipeOutcome.FAILED,
            message = e.message?.trim()?.takeIf { it.isNotEmpty() }
                ?: "Backend threw ${e.javaClass.simpleName}",
        )
    }

    private fun readDebugModeFailClosed(): Boolean = try {
        isDebugModeOn()
    } catch (_: Throwable) {
        true
    }

    private fun failureMessage(attempts: List<WipeAttemptResult>): String {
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
        const val NOT_SUPPORTED_MESSAGE = "No wipe backend is available on this device"
        const val DEFAULT_FAILED_MESSAGE = "Reset failed — no wipe backend completed"
    }
}
