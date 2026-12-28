package me.lucky.wasted.admin.wipe

class FakeWipeBackend(
    override val id: String,
    override val capability: WipeCapability,
    var availability: WipeAvailability = WipeAvailability.READY,
    var outcome: WipeOutcome = WipeOutcome.NOT_APPLICABLE,
    var message: String? = null,
    var failure: Throwable? = null,
    var onAttempt: (() -> Unit)? = null,
    private val attemptLog: MutableList<String>? = null,
) : WipeBackend {
    var readinessCalls = 0
        private set
    var attemptCalls = 0
        private set

    override fun readiness(): WipeAvailability {
        readinessCalls++
        return availability
    }

    override fun attempt(): WipeAttemptResult {
        attemptCalls++
        attemptLog?.add(id)
        onAttempt?.invoke()
        failure?.let { throw it }
        return WipeAttemptResult(
            backendId = id,
            capability = capability,
            outcome = outcome,
            message = message,
        )
    }
}
