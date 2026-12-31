package me.lucky.wasted.admin

import android.content.Context
import android.util.Log

import java.util.concurrent.locks.ReentrantLock

import me.lucky.wasted.Preferences
import me.lucky.wasted.admin.wipe.WipeBackend
import me.lucky.wasted.admin.wipe.WipeBackends
import me.lucky.wasted.admin.wipe.WipeOrchestrator
import me.lucky.wasted.admin.wipe.WipeReport
import me.lucky.wasted.i18n.AppText

sealed class ResetResult {
    data class Initiated(
        val message: String,
        val report: WipeReport = WipeReport(emptyList()),
    ) : ResetResult()

    data class BestEffort(
        val message: String,
        val report: WipeReport = WipeReport(emptyList()),
    ) : ResetResult()

    /**
     * Best-effort work completed or a prior attempt timed out (possibly destructive) before a
     * mid-sequence Debug Mode transition blocked the remaining backends. The report preserves the
     * earlier attempts and the message names the blocked remainder; this must never be reported
     * as "not executed"/"no destructive work".
     */
    data class Partial(
        val message: String,
        val report: WipeReport = WipeReport(emptyList()),
        val blockedBackendIds: List<String> = emptyList(),
    ) : ResetResult()

    data class DebugBlocked(
        val message: String,
        val report: WipeReport = WipeReport(emptyList()),
    ) : ResetResult()

    data class Failed(
        val message: String,
        val report: WipeReport = WipeReport(emptyList()),
    ) : ResetResult()

    data class NotSupported(
        val message: String,
        val report: WipeReport = WipeReport(emptyList()),
    ) : ResetResult()
}

/**
 * Single production entry point for all wipe triggers.
 *
 * Adds the process-wide single-flight lock and delegates to the attempt-based orchestrator.
 * Debug Mode is re-read fail-closed by the orchestrator at entry and before every backend.
 */
class ResetExecutor(
    isDebugModeOn: () -> Boolean,
    backends: List<WipeBackend>,
) {
    private val orchestrator = WipeOrchestrator(
        backends = backends,
        isDebugModeOn = isDebugModeOn,
    )

    companion object {
        private const val TAG = "ResetExecutor"
        private val IN_PROGRESS_MESSAGE: String
            get() = AppText.text("reset_in_progress")
        private val executionLock = ReentrantLock()

        fun create(ctx: Context): ResetExecutor =
            create(ctx) { Preferences.new(ctx).isDebugMode }

        fun create(ctx: Context, isDebugModeOn: () -> Boolean): ResetExecutor =
            ResetExecutor(
                isDebugModeOn = isDebugModeOn,
                backends = WipeBackends.create(ctx),
            )
    }

    fun execute(): ResetResult {
        if (!executionLock.tryLock()) {
            Log.w(TAG, "Another reset request is already executing; ignoring duplicate")
            return ResetResult.Failed(IN_PROGRESS_MESSAGE, WipeReport(emptyList()))
        }
        try {
            val result = orchestrator.execute()
            logResult(result)
            return result
        } finally {
            executionLock.unlock()
        }
    }

    private fun logResult(result: ResetResult) = when (result) {
        is ResetResult.Initiated -> Log.i(TAG, "Device reset initiated")
        is ResetResult.BestEffort -> Log.i(TAG, "Best-effort wipe completed: ${result.message}")
        is ResetResult.Partial -> Log.i(TAG, "Partial wipe outcome: ${result.message}")
        is ResetResult.DebugBlocked ->
            Log.i(TAG, "Debug Mode ON — reset blocked: ${result.message}")
        is ResetResult.NotSupported -> Log.e(TAG, "Reset not supported: ${result.message}")
        is ResetResult.Failed -> Log.e(TAG, "Reset failed: ${result.message}")
    }
}
