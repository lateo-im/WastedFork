package me.lucky.wasted.p2p.protocol

import me.lucky.wasted.admin.ResetResult

/**
 * Pure P2P reset-command execution seam used after the paired-peer/auth ingress gate.
 *
 * Executes the local reset exactly once, maps every [ResetResult] variant, and invokes the ACK
 * callback best-effort after the local attempt. ACK failures never change the local result.
 * The legacy `remoteResetConfirmationEnabled` preference is intentionally accepted only as an
 * inert compatibility flag and can never block execution.
 */
class P2PResetCommandHandler(
    private val execute: () -> ResetResult,
    private val ack: (ExecutionResult) -> Unit,
    private val onAckError: (Throwable) -> Unit = {},
) {
    data class ExecutionResult(
        val success: Boolean,
        val userMessage: String,
        val ackStatus: String,
        val ackReason: String? = null,
    ) {
        /**
         * Initiated, BestEffort, and Partial count as an executed local attempt for status/ACK
         * purposes. Partial means destructive best-effort work already completed before Debug Mode
         * blocked the remaining backends.
         */
        val executed: Boolean get() = success
    }

    fun handle(legacyConfirmationEnabled: Boolean = false): ExecutionResult {
        @Suppress("UNUSED_VARIABLE")
        val inertLegacyPreference = legacyConfirmationEnabled
        val result = try {
            execute()
        } catch (exc: Throwable) {
            ResetResult.Failed("Reset failed: ${exc.javaClass.simpleName}")
        }
        val execution = mapResult(result)
        try {
            ack(execution)
        } catch (exc: Throwable) {
            onAckError(exc)
        }
        return execution
    }

    companion object {
        /** Existing P2P paired-peer ingress gate: only peers with a positive pairing timestamp. */
        fun isPairedPeer(pairedAt: Long?): Boolean = (pairedAt ?: 0L) > 0L

        fun mapResult(result: ResetResult): ExecutionResult = when (result) {
            is ResetResult.Initiated -> ExecutionResult(
                success = true,
                userMessage = "Device reset requested",
                ackStatus = "confirmed",
            )
            is ResetResult.BestEffort -> ExecutionResult(
                success = true,
                userMessage = result.message,
                ackStatus = "best_effort",
            )
            is ResetResult.Partial -> ExecutionResult(
                success = true,
                userMessage = result.message,
                ackStatus = "partial",
                ackReason = result.message,
            )
            is ResetResult.DebugBlocked -> ExecutionResult(
                success = false,
                userMessage = result.message,
                ackStatus = "debug_blocked",
                ackReason = result.message,
            )
            is ResetResult.NotSupported -> ExecutionResult(
                success = false,
                userMessage = result.message,
                ackStatus = "failed",
                ackReason = result.message,
            )
            is ResetResult.Failed -> ExecutionResult(
                success = false,
                userMessage = result.message,
                ackStatus = "failed",
                ackReason = result.message,
            )
        }

        /** Maps every RESET_ACK status to user-visible feedback; null means ignore unknown status. */
        fun resetAckMessage(status: String, deviceName: String, reason: String? = null): String? {
            val cleanReason = reason?.trim()?.takeIf { it.isNotEmpty() }
            return when (status) {
                "confirmed" -> "$deviceName confirmed the reset request"
                "best_effort" -> "$deviceName completed a best-effort wipe; " +
                    "full factory reset was not initiated"
                "partial" -> "$deviceName partially wiped data before Debug Mode blocked " +
                    "the remaining backends; full factory reset was not initiated" +
                    cleanReason?.let { " ($it)" }.orEmpty()
                "debug_blocked" -> "$deviceName blocked the reset with Debug Mode ON; " +
                    "no destructive work was executed" +
                    cleanReason?.let { " ($it)" }.orEmpty()
                "declined" -> "$deviceName declined the reset request"
                "failed" -> cleanReason ?: "$deviceName could not start the reset"
                else -> null
            }
        }
    }
}
