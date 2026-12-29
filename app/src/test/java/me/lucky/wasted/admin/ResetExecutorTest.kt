package me.lucky.wasted.admin

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

import kotlin.concurrent.thread

import me.lucky.wasted.admin.wipe.FakeWipeBackend
import me.lucky.wasted.admin.wipe.WipeCapability
import me.lucky.wasted.admin.wipe.WipeOutcome

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResetExecutorTest {

    private fun executor(
        debugMode: () -> Boolean,
        backends: List<FakeWipeBackend>,
    ) = ResetExecutor(isDebugModeOn = debugMode, backends = backends)

    @Test
    fun `debug mode on blocks with zero destructive calls`() {
        val backend = FakeWipeBackend(
            "do",
            WipeCapability.FULL_RESET,
            outcome = WipeOutcome.ACCEPTED,
        )
        val result = executor({ true }, listOf(backend)).execute()

        assertTrue(result is ResetResult.DebugBlocked)
        assertTrue((result as ResetResult.DebugBlocked).report.attempts.isEmpty())
        assertEquals(0, backend.attemptCalls)
    }

    @Test
    fun `unreadable debug mode fails closed`() {
        val backend = FakeWipeBackend(
            "do",
            WipeCapability.FULL_RESET,
            outcome = WipeOutcome.ACCEPTED,
        )
        val result = executor({ throw IllegalStateException("corrupt preference") }, listOf(backend))
            .execute()

        assertTrue(result is ResetResult.DebugBlocked)
        assertEquals(0, backend.attemptCalls)
    }

    @Test
    fun `debug mode off executes full reset exactly once`() {
        val backend = FakeWipeBackend(
            "do",
            WipeCapability.FULL_RESET,
            outcome = WipeOutcome.ACCEPTED,
            message = "accepted",
        )
        val result = executor({ false }, listOf(backend)).execute()

        assertTrue(result is ResetResult.Initiated)
        assertEquals(1, backend.attemptCalls)
        val report = (result as ResetResult.Initiated).report
        assertEquals(1, report.attempts.size)
        assertEquals("do", report.attempts.single().backendId)
        assertEquals(WipeOutcome.ACCEPTED, report.attempts.single().outcome)
    }

    @Test
    fun `no applicable backend returns not supported`() {
        val full = FakeWipeBackend(
            "do",
            WipeCapability.FULL_RESET,
            outcome = WipeOutcome.NOT_APPLICABLE,
        )
        val best = FakeWipeBackend(
            "manual",
            WipeCapability.BEST_EFFORT,
            outcome = WipeOutcome.NOT_APPLICABLE,
        )
        val result = executor({ false }, listOf(full, best)).execute()

        assertTrue(result is ResetResult.NotSupported)
        val report = (result as ResetResult.NotSupported).report
        assertEquals(2, report.attempts.size)
        assertEquals(1, full.attemptCalls)
        assertEquals(1, best.attemptCalls)
    }

    @Test
    fun `debug mode enabled before boundary blocks with zero attempts`() {
        val backend = FakeWipeBackend(
            "do",
            WipeCapability.FULL_RESET,
            outcome = WipeOutcome.ACCEPTED,
        )
        var reads = 0
        val result = executor({ reads++ > 0 }, listOf(backend)).execute()

        assertTrue(result is ResetResult.DebugBlocked)
        assertTrue((result as ResetResult.DebugBlocked).report.attempts.isEmpty())
        assertEquals(0, backend.attemptCalls)
    }

    @Test
    fun `failure is reported with backend message and report`() {
        val backend = FakeWipeBackend(
            "do",
            WipeCapability.FULL_RESET,
            failure = IllegalStateException("system user cannot wipe"),
        )
        val result = executor({ false }, listOf(backend)).execute()

        assertTrue(result is ResetResult.Failed)
        val failed = result as ResetResult.Failed
        assertTrue(failed.message.contains("system user"))
        assertEquals(1, failed.report.attempts.size)
        assertEquals(WipeOutcome.FAILED, failed.report.attempts.single().outcome)
        assertEquals(1, backend.attemptCalls)
    }

    @Test
    fun `best effort completion is distinct from initiated`() {
        val full = FakeWipeBackend(
            "do",
            WipeCapability.FULL_RESET,
            outcome = WipeOutcome.NOT_APPLICABLE,
        )
        val shizuku = FakeWipeBackend(
            "shizuku",
            WipeCapability.BEST_EFFORT,
            outcome = WipeOutcome.FAILED,
            message = "trim failed",
        )
        val manual = FakeWipeBackend(
            "manual",
            WipeCapability.BEST_EFFORT,
            outcome = WipeOutcome.COMPLETED,
            message = "manual cleanup completed",
        )
        val result = executor({ false }, listOf(full, shizuku, manual)).execute()

        assertTrue(result is ResetResult.BestEffort)
        assertFalse(result is ResetResult.Initiated)
        val bestEffort = result as ResetResult.BestEffort
        assertTrue(bestEffort.message.contains("Best-effort", ignoreCase = true))
        assertTrue(bestEffort.message.contains("full factory reset", ignoreCase = true))
        assertEquals(3, bestEffort.report.attempts.size)
        assertEquals(1, full.attemptCalls)
        assertEquals(1, shizuku.attemptCalls)
        assertEquals(1, manual.attemptCalls)
    }

    @Test
    fun `full reset acceptance returns initiated without running best effort`() {
        val full = FakeWipeBackend(
            "do",
            WipeCapability.FULL_RESET,
            outcome = WipeOutcome.ACCEPTED,
        )
        val manual = FakeWipeBackend(
            "manual",
            WipeCapability.BEST_EFFORT,
            outcome = WipeOutcome.COMPLETED,
        )
        val result = executor({ false }, listOf(full, manual)).execute()

        assertTrue(result is ResetResult.Initiated)
        assertEquals(1, full.attemptCalls)
        assertEquals(0, manual.attemptCalls)
        assertEquals(1, (result as ResetResult.Initiated).report.attempts.size)
    }

    @Test
    fun `debug mode toggled mid sequence blocks remaining backends and keeps earlier report`() {
        var debug = false
        val full = FakeWipeBackend(
            "do",
            WipeCapability.FULL_RESET,
            outcome = WipeOutcome.FAILED,
            message = "denied",
            onAttempt = { debug = true },
        )
        val manual = FakeWipeBackend(
            "manual",
            WipeCapability.BEST_EFFORT,
            outcome = WipeOutcome.COMPLETED,
        )
        val result = executor({ debug }, listOf(full, manual)).execute()

        assertTrue(result is ResetResult.DebugBlocked)
        val report = (result as ResetResult.DebugBlocked).report
        assertEquals(listOf("do"), report.attempts.map { it.backendId })
        assertEquals(0, manual.attemptCalls)
    }

    @Test
    fun `best effort completed then debug mode on returns partial instead of debug blocked`() {
        var debug = false
        val root = FakeWipeBackend(
            "root",
            WipeCapability.BEST_EFFORT,
            outcome = WipeOutcome.COMPLETED,
            message = "root cleared",
            onAttempt = { debug = true },
        )
        val manual = FakeWipeBackend(
            "manual",
            WipeCapability.BEST_EFFORT,
            outcome = WipeOutcome.COMPLETED,
        )
        val result = executor({ debug }, listOf(root, manual)).execute()

        assertTrue(result is ResetResult.Partial)
        val partial = result as ResetResult.Partial
        assertEquals(1, root.attemptCalls)
        assertEquals(0, manual.attemptCalls)
        assertEquals(WipeOutcome.COMPLETED, partial.report.attempts.single().outcome)
        assertTrue(partial.message.contains("partial", ignoreCase = true))
        assertFalse(partial.message.contains("not executed", ignoreCase = true))
    }

    @Test
    fun `timed out best effort then debug mode on returns honest partial`() {
        var debug = false
        val root = FakeWipeBackend(
            "root",
            WipeCapability.BEST_EFFORT,
            outcome = WipeOutcome.TIMED_OUT,
            message = "Backend timed out after 100 ms; result not accepted or confirmed",
            onAttempt = { debug = true },
        )
        val manual = FakeWipeBackend(
            "manual",
            WipeCapability.BEST_EFFORT,
            outcome = WipeOutcome.COMPLETED,
        )
        val result = executor({ debug }, listOf(root, manual)).execute()

        assertTrue(result is ResetResult.Partial)
        val partial = result as ResetResult.Partial
        assertEquals(WipeOutcome.TIMED_OUT, partial.report.attempts.single().outcome)
        assertEquals(listOf("manual"), partial.blockedBackendIds)
        assertEquals(0, manual.attemptCalls)
        assertTrue(partial.message.contains("timed out", ignoreCase = true))
        assertFalse(partial.message.contains("not executed", ignoreCase = true))
        assertFalse(partial.message.contains("no destructive work", ignoreCase = true))
    }

    @Test
    fun `concurrent reset is rejected without a second wipe`() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val slowBackend = FakeWipeBackend(
            "slow",
            WipeCapability.FULL_RESET,
            outcome = WipeOutcome.ACCEPTED,
            onAttempt = {
                started.countDown()
                release.await()
            },
        )
        val first = thread { executor({ false }, listOf(slowBackend)).execute() }
        try {
            assertTrue(started.await(2, TimeUnit.SECONDS))
            val secondBackend = FakeWipeBackend(
                "second",
                WipeCapability.FULL_RESET,
                outcome = WipeOutcome.ACCEPTED,
            )
            val result = executor({ false }, listOf(secondBackend)).execute()

            assertTrue(result is ResetResult.Failed)
            val failed = result as ResetResult.Failed
            assertTrue(failed.message.contains("already in progress"))
            assertTrue(failed.report.attempts.isEmpty())
            assertEquals(0, secondBackend.attemptCalls)
        } finally {
            release.countDown()
            first.join(2_000)
        }
    }
}
