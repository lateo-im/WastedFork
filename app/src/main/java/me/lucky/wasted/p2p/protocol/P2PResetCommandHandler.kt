package me.lucky.wasted.p2p.protocol

import me.lucky.wasted.admin.ResetResult
import me.lucky.wasted.admin.wipe.WipeOutcome
import me.lucky.wasted.admin.wipe.WipeReport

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
        val report: WipeReport = WipeReport(emptyList()),
    ) {
        /**
         * Initiated, BestEffort, and Partial count as an executed local attempt for status/ACK
         * purposes. Partial covers destructive best-effort work or a timed-out (possibly
         * destructive) attempt before Debug Mode blocked the remaining backends.
         */
        val executed: Boolean get() = success
        val attemptedBackendIds: List<String>
            get() = report.attempts.map { it.backendId }
        val attemptSummaries: List<String>
            get() = report.attempts.map { "${it.backendId}:${it.outcome.name.lowercase()}" }
        val possiblyDestructiveAttempt: Boolean
            get() = report.hasPossiblyDestructiveAttempt()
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
                report = result.report,
            )
            is ResetResult.BestEffort -> ExecutionResult(
                success = true,
                userMessage = result.message,
                ackStatus = "best_effort",
                report = result.report,
            )
            is ResetResult.Partial -> ExecutionResult(
                success = true,
                userMessage = result.message,
                ackStatus = "partial",
                ackReason = result.message,
                report = result.report,
            )
            is ResetResult.DebugBlocked -> {
                if (result.report.hasPossiblyDestructiveAttempt()) {
                    val message = debugBlockedAfterPotentiallyDestructiveAttempts(result.report)
                    ExecutionResult(
                        success = true,
                        userMessage = message,
                        ackStatus = "partial",
                        ackReason = message,
                        report = result.report,
                    )
                } else {
                    ExecutionResult(
                        success = false,
                        userMessage = result.message,
                        ackStatus = "debug_blocked",
                        ackReason = result.message,
                        report = result.report,
                    )
                }
            }
            is ResetResult.NotSupported -> ExecutionResult(
                success = false,
                userMessage = result.message,
                ackStatus = "failed",
                ackReason = result.message,
                report = result.report,
            )
            is ResetResult.Failed -> ExecutionResult(
                success = false,
                userMessage = result.message,
                ackStatus = "failed",
                ackReason = result.message,
                report = result.report,
            )
        }

        private fun WipeReport.hasPossiblyDestructiveAttempt(): Boolean =
            attempts.any {
                it.outcome == WipeOutcome.ACCEPTED ||
                    it.outcome == WipeOutcome.COMPLETED ||
                    it.outcome == WipeOutcome.TIMED_OUT
            }

        private fun debugBlockedAfterPotentiallyDestructiveAttempts(report: WipeReport): String {
            val attempts = report.attempts.joinToString(", ") {
                "${it.backendId} (${it.outcome.name.lowercase()})"
            }
            return "Debug Mode blocked remaining backends after earlier attempts that may have " +
                "performed destructive work: $attempts"
        }

        /** Maps every RESET_ACK status to user-visible feedback; null means ignore unknown status. */
        fun resetAckMessage(
            status: String,
            deviceName: String,
            reason: String? = null,
            attempts: List<String> = emptyList(),
            possiblyDestructiveAttempt: Boolean = false,
        ): String? {
            val cleanReason = reason?.trim()?.takeIf { it.isNotEmpty() }
            val reasonMentionsTimeout =
                cleanReason?.contains("timed out", ignoreCase = true) == true
            val hasTimedOutAttempt = attempts.any {
                it.substringAfterLast(':').trim().equals("timed_out", ignoreCase = true)
            } || reasonMentionsTimeout
            val hasPossiblyDestructiveContext =
                hasTimedOutAttempt || possiblyDestructiveAttempt || attempts.isNotEmpty()
            val reasonHasMisleadingNoWorkClaim = cleanReason != null &&
                hasPossiblyDestructiveContext &&
                isMisleadingNoWorkClaim(cleanReason, hasTimedOutAttempt)
            val reasonSuffix = cleanReason
                ?.takeUnless { reasonHasMisleadingNoWorkClaim }
                ?.let { " ($it)" }
                .orEmpty()
            return when (status) {
                "confirmed" -> "$deviceName confirmed the reset request"
                "best_effort" -> if (hasTimedOutAttempt) {
                    "$deviceName completed a best-effort wipe; full factory reset was not confirmed " +
                        "(one or more attempts timed out)"
                } else {
                    "$deviceName completed a best-effort wipe; " +
                        "full factory reset was not initiated"
                }
                "partial" -> {
                    val base = if (hasTimedOutAttempt) {
                        "$deviceName partially wiped data or an attempt timed out " +
                            "(possibly destructive) before Debug Mode blocked the remaining " +
                            "backends; full factory reset was not confirmed"
                    } else {
                        "$deviceName partially wiped data before Debug Mode blocked the " +
                            "remaining backends; full factory reset was not confirmed"
                    }
                    base + reasonSuffix
                }
                "debug_blocked" -> {
                    when {
                        possiblyDestructiveAttempt -> {
                            val attemptsSuffix = if (attempts.isEmpty()) {
                                ""
                            } else {
                                " (attempts: ${attempts.joinToString(", ")})"
                            }
                            "$deviceName blocked the reset with Debug Mode ON before completing; " +
                                "one or more earlier attempts timed out or ran and may have " +
                                "performed destructive work" + attemptsSuffix + reasonSuffix
                        }
                        attempts.isNotEmpty() ->
                            "$deviceName blocked the reset with Debug Mode ON before completing; " +
                                "earlier attempts: ${attempts.joinToString(", ")}" + reasonSuffix
                        else -> "$deviceName blocked the reset with Debug Mode ON; " +
                            "no destructive work was executed" + reasonSuffix
                    }
                }
                "declined" -> "$deviceName declined the reset request"
                "failed" -> cleanReason ?: "$deviceName could not start the reset"
                else -> null
            }
        }

        private fun isMisleadingNoWorkClaim(text: String, hasTimedOutAttempt: Boolean): Boolean =
            text.contains("not executed", ignoreCase = true) ||
                text.contains("no destructive work", ignoreCase = true) ||
                (hasTimedOutAttempt && text.contains("not initiated", ignoreCase = true))
    }
}
