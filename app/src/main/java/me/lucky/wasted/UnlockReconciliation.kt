package me.lucky.wasted

import android.util.Log

import me.lucky.wasted.remote.data.RemoteBootPolicy

data class UnlockReconciliationResult(
    val debugModeReconciled: Boolean,
    val debugMode: Boolean,
    val directBootSnapshotApplied: Boolean,
    val mirrorSynced: Boolean,
    val errors: List<String> = emptyList(),
) {
    val success: Boolean
        get() = debugModeReconciled &&
            directBootSnapshotApplied &&
            mirrorSynced &&
            errors.isEmpty()
}

/**
 * Pure UI text helper for the unlock reconciliation warning shown by MainFragment (R-4).
 * It only claims Debug Mode stays ON when reconciliation actually left it fail-closed ON; other
 * partial failures (for example only a non-Debug DPS mirror sync failure) use a neutral prompt.
 */
object UnlockReconciliationWarning {
    fun message(result: UnlockReconciliationResult): String? {
        if (result.success) return null
        return when {
            !result.debugModeReconciled && result.debugMode ->
                "Storage warning: settings were not fully reconciled. Debug Mode stays ON " +
                    "(fail-closed)."
            result.debugMode ->
                "Storage warning: settings were not fully reconciled. Debug Mode is ON; " +
                    "verify settings."
            else ->
                "Storage warning: settings were not fully reconciled. Verify Debug Mode and " +
                    "settings."
        }
    }
}

/**
 * Single startup/unlock sequence shared by Application, RestartReceiver, and ForegroundService:
 * reconcile Debug Mode, apply any direct-boot snapshot through the fail-closed authority rules,
 * then refresh the DPS mirror. Every failure is returned and logged; Debug Mode stays fail-closed
 * (ON) whenever reconciliation cannot prove a valid value.
 */
object UnlockReconciliation {
    private const val TAG = "UnlockReconciliation"

    fun reconcile(
        preferences: Preferences,
        policy: RemoteBootPolicy,
        onError: (String) -> Unit = { message -> Log.e(TAG, message) },
    ): UnlockReconciliationResult {
        val errors = mutableListOf<String>()
        val debugMode = try {
            preferences.reconcileDebugMode()
        } catch (t: Throwable) {
            DebugModeReconciliationResult(
                success = false,
                debugMode = true,
                reason = "exception:${t.javaClass.simpleName}",
            )
        }
        if (!debugMode.success) {
            val message = "Debug Mode reconciliation failed: " +
                "${debugMode.reason ?: "unknown"} (fail-closed ON)"
            errors += message
            onError(message)
        } else if (!debugMode.debugMode) {
            Log.i(TAG, "Debug Mode reconciled to OFF from authoritative state")
        }
        val applied = try {
            policy.applyTo(preferences)
        } catch (t: Throwable) {
            val message = "Direct-boot snapshot apply failed: ${t.javaClass.simpleName}"
            errors += message
            onError(message)
            false
        }
        if (!applied) {
            val message = "Direct-boot snapshot apply reported failure"
            if (errors.none { it.contains("Direct-boot snapshot apply") }) {
                errors += message
                onError(message)
            }
        }
        val synced = try {
            policy.syncFrom(preferences)
        } catch (t: Throwable) {
            val message = "DPS mirror sync failed: ${t.javaClass.simpleName}"
            errors += message
            onError(message)
            false
        }
        if (!synced) {
            val message = "DPS mirror sync reported failure"
            if (errors.none { it.contains("DPS mirror sync") }) {
                errors += message
                onError(message)
            }
        }
        val effectiveDebugMode = try {
            preferences.isDebugMode
        } catch (_: Throwable) {
            true
        }
        return UnlockReconciliationResult(
            debugModeReconciled = debugMode.success,
            debugMode = effectiveDebugMode,
            directBootSnapshotApplied = applied,
            mirrorSynced = synced,
            errors = errors.toList(),
        )
    }
}
