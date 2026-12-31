package me.lucky.wasted.p2p.protocol

import me.lucky.wasted.admin.ResetResult
import me.lucky.wasted.admin.wipe.WipeOutcome
import me.lucky.wasted.admin.wipe.WipeReport
import me.lucky.wasted.i18n.AppText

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
            ResetResult.Failed(
                AppText.text("p2p_reset_execute_failed", exc.javaClass.simpleName),
            )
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
                userMessage = AppText.text("p2p_reset_requested"),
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
            return AppText.text("p2p_debug_blocked_after_destructive", attempts)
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
                cleanReason?.let { containsAny(it, "timed out", "scadut", "timeout") } == true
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
                ?.let { AppText.text("p2p_ack_reason_suffix", it) }
                .orEmpty()
            return when (status) {
                "confirmed" -> AppText.text("p2p_ack_confirmed", deviceName)
                "best_effort" -> if (hasTimedOutAttempt) {
                    AppText.text("p2p_ack_best_effort_timeout", deviceName)
                } else {
                    AppText.text("p2p_ack_best_effort", deviceName)
                }
                "partial" -> {
                    val base = if (hasTimedOutAttempt) {
                        AppText.text("p2p_ack_partial_timeout", deviceName)
                    } else {
                        AppText.text("p2p_ack_partial", deviceName)
                    }
                    base + reasonSuffix
                }
                "debug_blocked" -> {
                    when {
                        possiblyDestructiveAttempt -> {
                            val attemptsSuffix = if (attempts.isEmpty()) {
                                ""
                            } else {
                                AppText.text(
                                    "p2p_ack_attempts_suffix",
                                    attempts.joinToString(", "),
                                )
                            }
                            AppText.text(
                                "p2p_ack_debug_blocked_destructive",
                                deviceName,
                            ) + attemptsSuffix + reasonSuffix
                        }
                        attempts.isNotEmpty() ->
                            AppText.text(
                                "p2p_ack_debug_blocked_attempts",
                                deviceName,
                                attempts.joinToString(", "),
                            ) + reasonSuffix
                        else -> AppText.text(
                            "p2p_ack_debug_blocked_none",
                            deviceName,
                        ) + reasonSuffix
                    }
                }
                "declined" -> AppText.text("p2p_ack_declined", deviceName)
                "failed" -> cleanReason ?: AppText.text("p2p_ack_failed", deviceName)
                else -> null
            }
        }

        private fun containsAny(text: String, vararg needles: String): Boolean =
            needles.any { text.contains(it, ignoreCase = true) }

        private fun isMisleadingNoWorkClaim(text: String, hasTimedOutAttempt: Boolean): Boolean =
            containsAny(
                text,
                "not executed",
                "non è stato eseguito",
                "non è stata eseguita",
                "no destructive work",
                "nessuna operazione distruttiva",
                "alcuna operazione distruttiva",
            ) ||
                (hasTimedOutAttempt && containsAny(
                    text,
                    "not initiated",
                    "non è stato avviato",
                    "non è stata avviata",
                ))
    }
}
