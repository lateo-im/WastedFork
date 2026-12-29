package me.lucky.wasted.p2p.protocol

import me.lucky.wasted.admin.ResetExecutor
import me.lucky.wasted.admin.ResetResult
import me.lucky.wasted.admin.wipe.FakeWipeBackend
import me.lucky.wasted.admin.wipe.WipeAttemptResult
import me.lucky.wasted.admin.wipe.WipeCapability
import me.lucky.wasted.admin.wipe.WipeOrchestrator
import me.lucky.wasted.admin.wipe.WipeOutcome
import me.lucky.wasted.admin.wipe.WipeReport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class P2PResetCommandHandlerTest {

    @Test
    fun `paired reset executes once and acks even with legacy confirmation preference on`() {
        val calls = mutableListOf<String>()
        val acked = mutableListOf<P2PResetCommandHandler.ExecutionResult>()
        val handler = P2PResetCommandHandler(
            execute = {
                calls += "execute"
                ResetResult.Initiated("Device reset initiated")
            },
            ack = {
                calls += "ack"
                acked += it
            },
        )

        // Legacy remoteResetConfirmationEnabled wire/settings field remains but is inert.
        val result = handler.handle(legacyConfirmationEnabled = true)

        assertEquals(listOf("execute", "ack"), calls)
        assertTrue(result.success)
        assertTrue(result.executed)
        assertEquals("confirmed", result.ackStatus)
        assertEquals(listOf(result), acked)
    }

    @Test
    fun `ack failure never changes the local result or execution count`() {
        var executeCalls = 0
        val errors = mutableListOf<Throwable>()
        val handler = P2PResetCommandHandler(
            execute = {
                executeCalls++
                ResetResult.BestEffort("cleanup completed")
            },
            ack = { throw IllegalStateException("network down") },
            onAckError = { errors += it },
        )

        val result = handler.handle()

        assertEquals(1, executeCalls)
        assertTrue(result.success)
        assertEquals("best_effort", result.ackStatus)
        assertEquals(1, errors.size)
    }

    @Test
    fun `debug blocked reports blocked and never claims a successful reset ack`() {
        val backend = FakeWipeBackend(
            "do",
            WipeCapability.FULL_RESET,
            outcome = WipeOutcome.ACCEPTED,
        )
        val acked = mutableListOf<P2PResetCommandHandler.ExecutionResult>()
        val handler = P2PResetCommandHandler(
            execute = { ResetExecutor(isDebugModeOn = { true }, backends = listOf(backend)).execute() },
            ack = { acked += it },
        )

        val result = handler.handle()

        assertEquals(0, backend.attemptCalls)
        assertFalse(result.success)
        assertFalse(result.executed)
        assertEquals("debug_blocked", result.ackStatus)
        assertNotEquals("confirmed", result.ackStatus)
        assertNotEquals("best_effort", result.ackStatus)
        assertEquals(listOf(result), acked)
    }

    @Test
    fun `every reset result variant maps honestly`() {
        assertEquals(
            P2PResetCommandHandler.ExecutionResult(true, "Device reset requested", "confirmed"),
            P2PResetCommandHandler.mapResult(ResetResult.Initiated("accepted")),
        )
        assertEquals(
            P2PResetCommandHandler.ExecutionResult(
                success = true,
                userMessage = "Best-effort cleanup completed",
                ackStatus = "best_effort",
            ),
            P2PResetCommandHandler.mapResult(ResetResult.BestEffort("Best-effort cleanup completed")),
        )
        assertEquals(
            P2PResetCommandHandler.ExecutionResult(
                success = true,
                userMessage = "Partial best-effort wipe completed before Debug Mode blocked remaining backends",
                ackStatus = "partial",
                ackReason = "Partial best-effort wipe completed before Debug Mode blocked remaining backends",
            ),
            P2PResetCommandHandler.mapResult(
                ResetResult.Partial(
                    "Partial best-effort wipe completed before Debug Mode blocked remaining backends",
                ),
            ),
        )
        assertEquals(
            P2PResetCommandHandler.ExecutionResult(
                success = false,
                userMessage = "Debug Mode ON",
                ackStatus = "debug_blocked",
                ackReason = "Debug Mode ON",
            ),
            P2PResetCommandHandler.mapResult(ResetResult.DebugBlocked("Debug Mode ON")),
        )
        assertEquals(
            P2PResetCommandHandler.ExecutionResult(
                success = false,
                userMessage = "failed",
                ackStatus = "failed",
                ackReason = "failed",
            ),
            P2PResetCommandHandler.mapResult(ResetResult.Failed("failed")),
        )
        assertEquals(
            P2PResetCommandHandler.ExecutionResult(
                success = false,
                userMessage = "unsupported",
                ackStatus = "failed",
                ackReason = "unsupported",
            ),
            P2PResetCommandHandler.mapResult(ResetResult.NotSupported("unsupported")),
        )
    }

    @Test
    fun `execute exception is mapped to failed and acked best effort`() {
        val acked = mutableListOf<P2PResetCommandHandler.ExecutionResult>()
        val handler = P2PResetCommandHandler(
            execute = { throw IllegalStateException("boom") },
            ack = { acked += it },
        )

        val result = handler.handle()

        assertFalse(result.success)
        assertEquals("failed", result.ackStatus)
        assertTrue(result.ackReason?.contains("Reset failed") == true)
        assertEquals(listOf(result), acked)
    }

    @Test
    fun `ack receiver maps every status to user-visible feedback`() {
        val statuses = listOf(
            "confirmed",
            "best_effort",
            "partial",
            "debug_blocked",
            "declined",
            "failed",
        )
        for (status in statuses) {
            val message = P2PResetCommandHandler.resetAckMessage(
                status = status,
                deviceName = "Phone B",
                reason = "detail for $status",
            )
            assertTrue("No UI message for $status", !message.isNullOrBlank())
            if (status != "failed") {
                assertTrue("$status should name the peer: $message", message!!.contains("Phone B"))
            }
        }
        val debugBlocked = P2PResetCommandHandler.resetAckMessage(
            status = "debug_blocked",
            deviceName = "Phone B",
        )
        assertTrue(debugBlocked!!.contains("Debug Mode ON"))
        assertTrue(debugBlocked.contains("no destructive", ignoreCase = true))
        val partial = P2PResetCommandHandler.resetAckMessage(
            status = "partial",
            deviceName = "Phone B",
            reason = "remaining backends blocked",
        )
        assertTrue(partial!!.contains("partially wiped", ignoreCase = true))
        assertFalse(partial.contains("not executed", ignoreCase = true))
        val failedWithReason = P2PResetCommandHandler.resetAckMessage(
            status = "failed",
            deviceName = "Phone B",
            reason = "backend failed",
        )
        assertEquals("backend failed", failedWithReason)
        assertEquals(null, P2PResetCommandHandler.resetAckMessage("unknown", "Phone B"))
    }

    @Test
    fun `partial outcome acks as executed partial not debug blocked`() {
        val acked = mutableListOf<P2PResetCommandHandler.ExecutionResult>()
        val handler = P2PResetCommandHandler(
            execute = {
                ResetResult.Partial(
                    "Partial best-effort wipe completed before Debug Mode turned ON; " +
                        "remaining backends were blocked",
                )
            },
            ack = { acked += it },
        )

        val result = handler.handle()

        assertTrue(result.success)
        assertTrue(result.executed)
        assertEquals("partial", result.ackStatus)
        assertNotEquals("debug_blocked", result.ackStatus)
        assertEquals(listOf(result), acked)
    }

    @Test
    fun `partial after timed out backend carries report and maps honestly`() {
        val report = WipeReport(
            listOf(
                WipeAttemptResult(
                    backendId = "root",
                    capability = WipeCapability.BEST_EFFORT,
                    outcome = WipeOutcome.TIMED_OUT,
                    message = "Backend timed out after 100 ms; result not accepted or confirmed",
                ),
            ),
        )
        val result = P2PResetCommandHandler.mapResult(
            ResetResult.Partial(
                message = "Partial wipe attempt: one or more backends timed out and may have " +
                    "performed destructive work before Debug Mode turned ON; remaining backends " +
                    "were blocked and full factory reset was not confirmed.",
                report = report,
            ),
        )

        assertTrue(result.success)
        assertTrue(result.executed)
        assertEquals("partial", result.ackStatus)
        assertEquals(report, result.report)
        assertEquals(listOf("root"), result.attemptedBackendIds)
        assertEquals(listOf("root:timed_out"), result.attemptSummaries)
        assertTrue(result.possiblyDestructiveAttempt)
        val ackMessage = P2PResetCommandHandler.resetAckMessage(
            status = result.ackStatus,
            deviceName = "Phone B",
            reason = result.ackReason,
            attempts = result.attemptSummaries,
            possiblyDestructiveAttempt = result.possiblyDestructiveAttempt,
        )!!
        assertTrue(ackMessage.contains("timed out", ignoreCase = true))
        assertFalse(ackMessage.contains("not executed", ignoreCase = true))
        assertFalse(ackMessage.contains("no destructive work", ignoreCase = true))
    }

    @Test
    fun `partial after timed out full reset never claims full reset was not initiated`() {
        val report = WipeReport(
            listOf(
                WipeAttemptResult(
                    backendId = "device_owner",
                    capability = WipeCapability.FULL_RESET,
                    outcome = WipeOutcome.TIMED_OUT,
                    message = "Backend timed out after 100 ms; result not accepted or confirmed",
                ),
            ),
        )
        val message = "Partial wipe attempt: one or more backends timed out and may have " +
            "performed destructive work before Debug Mode turned ON; remaining backends " +
            "were blocked and full factory reset was not confirmed."
        val mapped = P2PResetCommandHandler.mapResult(
            ResetResult.Partial(message = message, report = report),
        )

        assertTrue(mapped.success)
        assertEquals("partial", mapped.ackStatus)
        assertTrue(mapped.possiblyDestructiveAttempt)
        val ackMessage = P2PResetCommandHandler.resetAckMessage(
            status = mapped.ackStatus,
            deviceName = "Phone B",
            reason = mapped.ackReason,
            attempts = mapped.attemptSummaries,
            possiblyDestructiveAttempt = mapped.possiblyDestructiveAttempt,
        )!!
        assertFalse(ackMessage.contains("not initiated", ignoreCase = true))
        assertFalse(ackMessage.contains("not executed", ignoreCase = true))
        assertFalse(ackMessage.contains("no destructive work", ignoreCase = true))
        assertTrue(ackMessage.contains("timed out", ignoreCase = true))
        assertTrue(ackMessage.contains("not confirmed", ignoreCase = true))
    }

    @Test
    fun `mixed full reset timeout and best effort partial ack omits misleading no work claims`() {
        var debug = false
        val full = FakeWipeBackend(
            id = "device_owner_mixed",
            capability = WipeCapability.FULL_RESET,
            outcome = WipeOutcome.TIMED_OUT,
            message = "Backend timed out after 100 ms; result not accepted or confirmed",
        )
        val root = FakeWipeBackend(
            id = "root_mixed",
            capability = WipeCapability.BEST_EFFORT,
            outcome = WipeOutcome.COMPLETED,
            onAttempt = { debug = true },
        )
        val manual = FakeWipeBackend(
            id = "manual_mixed",
            capability = WipeCapability.BEST_EFFORT,
            outcome = WipeOutcome.COMPLETED,
        )
        val reset = WipeOrchestrator(listOf(full, root, manual)) { debug }.execute()

        assertTrue(reset is ResetResult.Partial)
        val mapped = P2PResetCommandHandler.mapResult(reset)
        assertTrue(mapped.success)
        assertTrue(mapped.possiblyDestructiveAttempt)
        assertEquals("partial", mapped.ackStatus)

        val ackMessage = P2PResetCommandHandler.resetAckMessage(
            status = mapped.ackStatus,
            deviceName = "Phone B",
            reason = mapped.ackReason,
            attempts = mapped.attemptSummaries,
            possiblyDestructiveAttempt = mapped.possiblyDestructiveAttempt,
        )!!
        assertTrue(ackMessage.contains("timed out", ignoreCase = true))
        assertTrue(ackMessage.contains("not confirmed", ignoreCase = true))
        assertFalse(ackMessage.contains("not initiated", ignoreCase = true))
        assertFalse(ackMessage.contains("not executed", ignoreCase = true))
        assertFalse(ackMessage.contains("no destructive work", ignoreCase = true))
    }

    @Test
    fun `partial ack filters misleading reason when report is timeout or possibly destructive`() {
        val ackMessage = P2PResetCommandHandler.resetAckMessage(
            status = "partial",
            deviceName = "Phone B",
            reason = "Partial best-effort wipe completed before Debug Mode turned ON; " +
                "remaining backends were blocked and full factory reset was not initiated.",
            attempts = listOf("device_owner:timed_out", "root:completed"),
            possiblyDestructiveAttempt = true,
        )!!
        assertTrue(ackMessage.contains("not confirmed", ignoreCase = true))
        assertTrue(ackMessage.contains("timed out", ignoreCase = true))
        assertFalse(ackMessage.contains("not initiated", ignoreCase = true))
        assertFalse(ackMessage.contains("not executed", ignoreCase = true))
        assertFalse(ackMessage.contains("no destructive work", ignoreCase = true))
    }

    @Test
    fun `debug blocked carrying timed out attempt never claims no destructive work`() {
        val report = WipeReport(
            listOf(
                WipeAttemptResult(
                    backendId = "root",
                    capability = WipeCapability.BEST_EFFORT,
                    outcome = WipeOutcome.TIMED_OUT,
                    message = "timed out",
                ),
            ),
        )
        val mapped = P2PResetCommandHandler.mapResult(
            ResetResult.DebugBlocked(
                "Debug Mode is ON — device reset was not executed",
                report = report,
            ),
        )

        assertTrue(mapped.executed)
        assertEquals("partial", mapped.ackStatus)
        assertEquals(report, mapped.report)
        assertTrue(mapped.possiblyDestructiveAttempt)
        assertFalse(mapped.userMessage.contains("not executed", ignoreCase = true))
        assertTrue(
            mapped.userMessage.contains("may have performed destructive work", ignoreCase = true),
        )

        val ackMessage = P2PResetCommandHandler.resetAckMessage(
            status = "debug_blocked",
            deviceName = "Phone B",
            reason = "Debug Mode is ON — device reset was not executed",
            attempts = mapped.attemptSummaries,
            possiblyDestructiveAttempt = true,
        )!!
        assertTrue(ackMessage.contains("may have performed destructive work", ignoreCase = true))
        assertFalse(ackMessage.contains("not executed", ignoreCase = true))
        assertFalse(ackMessage.contains("no destructive work", ignoreCase = true))
    }

    @Test
    fun `existing paired peer gate still rejects unpaired and revoked identities`() {
        assertFalse(P2PResetCommandHandler.isPairedPeer(null))
        assertFalse(P2PResetCommandHandler.isPairedPeer(0L))
        assertFalse(P2PResetCommandHandler.isPairedPeer(-1L))
        assertTrue(P2PResetCommandHandler.isPairedPeer(1L))
    }
}
