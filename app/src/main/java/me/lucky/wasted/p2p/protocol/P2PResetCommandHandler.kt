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
        /** Only Initiated/BestEffort count as an executed local attempt for status/ACK purposes. */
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
    }
}
