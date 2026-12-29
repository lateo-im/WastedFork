package me.lucky.wasted.admin.wipe

enum class WipeCapability {
    FULL_RESET,
    BEST_EFFORT,
}

enum class WipeAvailability {
    READY,
    UNAVAILABLE,
}

enum class WipeOutcome {
    /** Full-reset only: the platform accepted the reset request. */
    ACCEPTED,

    /** Best-effort only: the attempt ran; the message may record partial errors. */
    COMPLETED,

    /** Precondition or privilege absent; nothing destructive was attempted. */
    NOT_APPLICABLE,

    /** Applicable/attempted, but the platform rejected it or nothing could be done. */
    FAILED,

    /**
     * Attempt exceeded its watchdog timeout or overall budget and was abandoned. The worker may
     * still finish later (for example a full-reset binder call), but the attempt is never reported
     * as accepted/confirmed.
     */
    TIMED_OUT,
}

data class WipeAttemptResult(
    val backendId: String,
    val capability: WipeCapability,
    val outcome: WipeOutcome,
    val message: String? = null,
)

data class WipeReport(val attempts: List<WipeAttemptResult>)

interface WipeBackend {
    val id: String
    val capability: WipeCapability

    /** Read-only status for support/tier UI. Must never prompt or perform destructive work. */
    fun readiness(): WipeAvailability

    /** Self-checks and attempts the wipe. Never rely on readiness() having been called. */
    fun attempt(): WipeAttemptResult
}

internal fun wipeFailureMessage(error: Throwable, fallback: String): String {
    val raw = error.message?.trim().orEmpty()
    if (raw.contains("system user", ignoreCase = true)) {
        return "This Android user does not allow factory reset through Device Admin. " +
            "Emulator system users commonly reject wipe requests."
    }
    return raw.ifBlank { fallback }
}
