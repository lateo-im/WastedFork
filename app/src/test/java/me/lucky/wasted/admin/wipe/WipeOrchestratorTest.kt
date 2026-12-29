package me.lucky.wasted.admin.wipe

import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

import me.lucky.wasted.admin.ResetResult

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WipeOrchestratorTest {

    private fun backend(
        id: String,
        capability: WipeCapability,
        outcome: WipeOutcome = WipeOutcome.NOT_APPLICABLE,
        message: String? = null,
        failure: Throwable? = null,
        attemptLog: MutableList<String>? = null,
        onAttempt: (() -> Unit)? = null,
    ) = FakeWipeBackend(
        id = id,
        capability = capability,
        outcome = outcome,
        message = message,
        failure = failure,
        attemptLog = attemptLog,
        onAttempt = onAttempt,
    )

    @Test
    fun `debug mode on at entry blocks with zero attempts`() {
        val log = mutableListOf<String>()
        val backends = listOf(
            backend("do", WipeCapability.FULL_RESET, WipeOutcome.ACCEPTED, attemptLog = log),
            backend("manual", WipeCapability.BEST_EFFORT, WipeOutcome.COMPLETED, attemptLog = log),
        )

        val result = WipeOrchestrator(backends) { true }.execute()

        assertTrue(result is ResetResult.DebugBlocked)
        assertTrue((result as ResetResult.DebugBlocked).report.attempts.isEmpty())
        assertEquals(emptyList<String>(), log)
        assertEquals(0, backends.sumOf { it.attemptCalls })
    }

    @Test
    fun `throwing debug mode provider fails closed with zero attempts`() {
        val log = mutableListOf<String>()
        val backends = listOf(
            backend("do", WipeCapability.FULL_RESET, WipeOutcome.ACCEPTED, attemptLog = log),
        )

        val result = WipeOrchestrator(backends) {
            throw IllegalStateException("corrupt preference")
        }.execute()

        assertTrue(result is ResetResult.DebugBlocked)
        assertTrue((result as ResetResult.DebugBlocked).report.attempts.isEmpty())
        assertEquals(0, backends.single().attemptCalls)
    }

    @Test
    fun `debug mode enabled mid-sequence blocks remaining backends and reports earlier attempts`() {
        val log = mutableListOf<String>()
        var debug = false
        val first = backend(
            "do",
            WipeCapability.FULL_RESET,
            WipeOutcome.FAILED,
            message = "denied",
            attemptLog = log,
            onAttempt = { debug = true },
        )
        val second = backend(
            "legacy",
            WipeCapability.FULL_RESET,
            WipeOutcome.ACCEPTED,
            attemptLog = log,
        )
        val manual = backend(
            "manual",
            WipeCapability.BEST_EFFORT,
            WipeOutcome.COMPLETED,
            attemptLog = log,
        )

        val result = WipeOrchestrator(listOf(first, second, manual)) { debug }.execute()

        assertTrue(result is ResetResult.DebugBlocked)
        val report = (result as ResetResult.DebugBlocked).report
        assertEquals(listOf("do"), report.attempts.map { it.backendId })
        assertEquals(WipeOutcome.FAILED, report.attempts.single().outcome)
        assertEquals(listOf("do"), log)
        assertEquals(0, second.attemptCalls)
        assertEquals(0, manual.attemptCalls)
    }

    @Test
    fun `best effort completed then debug mode on returns partial preserving completion and blocked report`() {
        val log = mutableListOf<String>()
        var debug = false
        val full = backend(
            "do",
            WipeCapability.FULL_RESET,
            WipeOutcome.NOT_APPLICABLE,
            attemptLog = log,
        )
        val root = backend(
            "root",
            WipeCapability.BEST_EFFORT,
            WipeOutcome.COMPLETED,
            message = "root cleared app data",
            attemptLog = log,
            onAttempt = { debug = true },
        )
        val shizuku = backend(
            "shizuku",
            WipeCapability.BEST_EFFORT,
            WipeOutcome.COMPLETED,
            attemptLog = log,
        )
        val manual = backend(
            "manual",
            WipeCapability.BEST_EFFORT,
            WipeOutcome.COMPLETED,
            attemptLog = log,
        )

        val result = WipeOrchestrator(listOf(full, root, shizuku, manual)) { debug }.execute()

        assertTrue(result is ResetResult.Partial)
        val partial = result as ResetResult.Partial
        assertEquals(listOf("do", "root"), partial.report.attempts.map { it.backendId })
        assertEquals(
            listOf(WipeOutcome.NOT_APPLICABLE, WipeOutcome.COMPLETED),
            partial.report.attempts.map { it.outcome },
        )
        assertEquals("root cleared app data", partial.report.attempts.last().message)
        assertEquals(listOf("do", "root"), log)
        assertEquals(0, shizuku.attemptCalls)
        assertEquals(0, manual.attemptCalls)
        assertTrue(partial.message.contains("partial", ignoreCase = true))
        assertTrue(partial.message.contains("Debug Mode", ignoreCase = true))
        assertTrue(partial.message.contains("blocked", ignoreCase = true))
        assertTrue(partial.message.contains("shizuku"))
        assertTrue(partial.message.contains("manual"))
        assertEquals(listOf("shizuku", "manual"), partial.blockedBackendIds)
        assertFalse(partial.message.contains("not executed", ignoreCase = true))
        assertFalse(partial.message.contains("reset was not executed", ignoreCase = true))
    }

    @Test
    fun `best effort failure then debug mode on remains debug blocked with zero remaining attempts`() {
        val log = mutableListOf<String>()
        var debug = false
        val root = backend(
            "root",
            WipeCapability.BEST_EFFORT,
            WipeOutcome.FAILED,
            message = "root failed",
            attemptLog = log,
            onAttempt = { debug = true },
        )
        val manual = backend(
            "manual",
            WipeCapability.BEST_EFFORT,
            WipeOutcome.COMPLETED,
            attemptLog = log,
        )

        val result = WipeOrchestrator(listOf(root, manual)) { debug }.execute()

        assertTrue(result is ResetResult.DebugBlocked)
        assertEquals(
            listOf("root"),
            (result as ResetResult.DebugBlocked).report.attempts.map { it.backendId },
        )
        assertEquals(0, manual.attemptCalls)
    }

    @Test
    fun `debug mode enabled before best effort phase blocks remaining backends`() {
        val log = mutableListOf<String>()
        var debug = false
        val full = backend(
            "do",
            WipeCapability.FULL_RESET,
            WipeOutcome.FAILED,
            attemptLog = log,
            onAttempt = { debug = true },
        )
        val shizuku = backend(
            "shizuku",
            WipeCapability.BEST_EFFORT,
            WipeOutcome.COMPLETED,
            attemptLog = log,
        )
        val manual = backend(
            "manual",
            WipeCapability.BEST_EFFORT,
            WipeOutcome.COMPLETED,
            attemptLog = log,
        )

        val result = WipeOrchestrator(listOf(full, shizuku, manual)) { debug }.execute()

        assertTrue(result is ResetResult.DebugBlocked)
        assertEquals(
            listOf("do"),
            (result as ResetResult.DebugBlocked).report.attempts.map { it.backendId },
        )
        assertEquals(listOf("do"), log)
        assertEquals(0, shizuku.attemptCalls)
        assertEquals(0, manual.attemptCalls)
    }

    @Test
    fun `full reset failures exceptions and non applicability continue in order to best effort`() {
        val log = mutableListOf<String>()
        val backends = listOf(
            backend("do", WipeCapability.FULL_RESET, WipeOutcome.NOT_APPLICABLE, attemptLog = log),
            backend(
                "legacy",
                WipeCapability.FULL_RESET,
                WipeOutcome.FAILED,
                message = "legacy failed",
                attemptLog = log,
            ),
            backend(
                "dhizuku",
                WipeCapability.FULL_RESET,
                failure = IllegalStateException("binder exploded"),
                attemptLog = log,
            ),
            backend("shizuku", WipeCapability.BEST_EFFORT, WipeOutcome.NOT_APPLICABLE, attemptLog = log),
            backend(
                "manual",
                WipeCapability.BEST_EFFORT,
                WipeOutcome.COMPLETED,
                message = "manual done",
                attemptLog = log,
            ),
        )

        val result = WipeOrchestrator(backends) { false }.execute()

        assertTrue(result is ResetResult.BestEffort)
        assertEquals(
            listOf("do", "legacy", "dhizuku", "shizuku", "manual"),
            log,
        )
        val report = (result as ResetResult.BestEffort).report
        assertEquals(5, report.attempts.size)
        assertEquals(
            listOf(
                WipeOutcome.NOT_APPLICABLE,
                WipeOutcome.FAILED,
                WipeOutcome.FAILED,
                WipeOutcome.NOT_APPLICABLE,
                WipeOutcome.COMPLETED,
            ),
            report.attempts.map { it.outcome },
        )
        assertEquals("legacy failed", report.attempts[1].message)
        assertTrue(report.attempts[2].message!!.contains("binder exploded"))
        assertEquals("manual done", report.attempts[4].message)
        assertTrue(backends.all { it.readinessCalls == 0 })
    }

    @Test
    fun `full reset accepted stops sequence and returns initiated`() {
        val log = mutableListOf<String>()
        val accepted = backend(
            "do",
            WipeCapability.FULL_RESET,
            WipeOutcome.ACCEPTED,
            message = "accepted",
            attemptLog = log,
        )
        val legacy = backend(
            "legacy",
            WipeCapability.FULL_RESET,
            WipeOutcome.ACCEPTED,
            attemptLog = log,
        )
        val shizuku = backend(
            "shizuku",
            WipeCapability.BEST_EFFORT,
            WipeOutcome.COMPLETED,
            attemptLog = log,
        )
        val manual = backend(
            "manual",
            WipeCapability.BEST_EFFORT,
            WipeOutcome.COMPLETED,
            attemptLog = log,
        )

        val result = WipeOrchestrator(listOf(accepted, legacy, shizuku, manual)) { false }.execute()

        assertTrue(result is ResetResult.Initiated)
        assertEquals(listOf("do"), log)
        val report = (result as ResetResult.Initiated).report
        assertEquals(
            listOf(
                WipeAttemptResult(
                    "do",
                    WipeCapability.FULL_RESET,
                    WipeOutcome.ACCEPTED,
                    "accepted",
                ),
            ),
            report.attempts,
        )
        assertEquals(0, legacy.attemptCalls)
        assertEquals(0, shizuku.attemptCalls)
        assertEquals(0, manual.attemptCalls)
    }

    @Test
    fun `later full reset accepted after earlier full reset non applicability stops before best effort`() {
        val log = mutableListOf<String>()
        val doBackend = backend(
            "do",
            WipeCapability.FULL_RESET,
            WipeOutcome.NOT_APPLICABLE,
            attemptLog = log,
        )
        val legacy = backend(
            "legacy",
            WipeCapability.FULL_RESET,
            WipeOutcome.ACCEPTED,
            attemptLog = log,
        )
        val manual = backend(
            "manual",
            WipeCapability.BEST_EFFORT,
            WipeOutcome.COMPLETED,
            attemptLog = log,
        )

        val result = WipeOrchestrator(listOf(doBackend, legacy, manual)) { false }.execute()

        assertTrue(result is ResetResult.Initiated)
        assertEquals(listOf("do", "legacy"), log)
        assertEquals(
            listOf("do", "legacy"),
            (result as ResetResult.Initiated).report.attempts.map { it.backendId },
        )
        assertEquals(0, manual.attemptCalls)
    }

    @Test
    fun `best effort continues after failure and exception and manual remains available last`() {
        val log = mutableListOf<String>()
        val full = backend(
            "legacy",
            WipeCapability.FULL_RESET,
            WipeOutcome.NOT_APPLICABLE,
            attemptLog = log,
        )
        val root = backend(
            "root",
            WipeCapability.BEST_EFFORT,
            WipeOutcome.FAILED,
            message = "root failed",
            attemptLog = log,
        )
        val shizuku = backend(
            "shizuku",
            WipeCapability.BEST_EFFORT,
            failure = RuntimeException("shizuku threw"),
            attemptLog = log,
        )
        val manual = backend(
            "manual",
            WipeCapability.BEST_EFFORT,
            WipeOutcome.COMPLETED,
            attemptLog = log,
        )

        val result = WipeOrchestrator(listOf(full, root, shizuku, manual)) { false }.execute()

        assertTrue(result is ResetResult.BestEffort)
        assertEquals(listOf("legacy", "root", "shizuku", "manual"), log)
        val outcomes = (result as ResetResult.BestEffort).report.attempts.map { it.outcome }
        assertEquals(
            listOf(
                WipeOutcome.NOT_APPLICABLE,
                WipeOutcome.FAILED,
                WipeOutcome.FAILED,
                WipeOutcome.COMPLETED,
            ),
            outcomes,
        )
    }

    @Test
    fun `all backends attempted in capability order even when input is interleaved`() {
        val log = mutableListOf<String>()
        val bestOne = backend(
            "shizuku",
            WipeCapability.BEST_EFFORT,
            WipeOutcome.FAILED,
            attemptLog = log,
        )
        val fullOne = backend(
            "do",
            WipeCapability.FULL_RESET,
            WipeOutcome.NOT_APPLICABLE,
            attemptLog = log,
        )
        val bestTwo = backend(
            "manual",
            WipeCapability.BEST_EFFORT,
            WipeOutcome.COMPLETED,
            attemptLog = log,
        )
        val fullTwo = backend(
            "legacy",
            WipeCapability.FULL_RESET,
            WipeOutcome.NOT_APPLICABLE,
            attemptLog = log,
        )

        val result = WipeOrchestrator(listOf(bestOne, fullOne, bestTwo, fullTwo)) { false }.execute()

        assertTrue(result is ResetResult.BestEffort)
        assertEquals(listOf("do", "legacy", "shizuku", "manual"), log)
    }

    @Test
    fun `no full reset and no best effort completed returns failed not initiated`() {
        val log = mutableListOf<String>()
        val backends = listOf(
            backend("do", WipeCapability.FULL_RESET, WipeOutcome.NOT_APPLICABLE, attemptLog = log),
            backend(
                "shizuku",
                WipeCapability.BEST_EFFORT,
                WipeOutcome.FAILED,
                message = "TRIM failed",
                attemptLog = log,
            ),
            backend(
                "manual",
                WipeCapability.BEST_EFFORT,
                failure = RuntimeException("manual threw"),
                attemptLog = log,
            ),
        )

        val result = WipeOrchestrator(backends) { false }.execute()

        assertTrue(result is ResetResult.Failed)
        assertFalse(result is ResetResult.Initiated)
        val failed = result as ResetResult.Failed
        assertEquals("TRIM failed", failed.message)
        assertEquals(3, failed.report.attempts.size)
        assertEquals(listOf("do", "shizuku", "manual"), log)
    }

    @Test
    fun `full reset failure with all best effort not applicable is failed not not supported`() {
        val backends = listOf(
            backend("do", WipeCapability.FULL_RESET, WipeOutcome.FAILED, message = "DO failed"),
            backend("shizuku", WipeCapability.BEST_EFFORT, WipeOutcome.NOT_APPLICABLE),
            backend("manual", WipeCapability.BEST_EFFORT, WipeOutcome.NOT_APPLICABLE),
        )

        val result = WipeOrchestrator(backends) { false }.execute()

        assertTrue(result is ResetResult.Failed)
        assertEquals("DO failed", (result as ResetResult.Failed).message)
        assertEquals(3, (result as ResetResult.Failed).report.attempts.size)
    }

    @Test
    fun `all backends not applicable returns not supported with report`() {
        val backends = listOf(
            backend("do", WipeCapability.FULL_RESET, WipeOutcome.NOT_APPLICABLE),
            backend("shizuku", WipeCapability.BEST_EFFORT, WipeOutcome.NOT_APPLICABLE),
            backend("manual", WipeCapability.BEST_EFFORT, WipeOutcome.NOT_APPLICABLE),
        )

        val result = WipeOrchestrator(backends) { false }.execute()

        assertTrue(result is ResetResult.NotSupported)
        val report = (result as ResetResult.NotSupported).report
        assertEquals(3, report.attempts.size)
        assertTrue(report.attempts.all { it.outcome == WipeOutcome.NOT_APPLICABLE })
    }

    @Test
    fun `empty backend list returns not supported with empty report`() {
        val result = WipeOrchestrator(emptyList()) { false }.execute()

        assertTrue(result is ResetResult.NotSupported)
        assertTrue((result as ResetResult.NotSupported).report.attempts.isEmpty())
    }

    @Test
    fun `synthetic failure message preserves thrown exception details`() {
        val result = WipeOrchestrator(
            listOf(
                backend(
                    "do",
                    WipeCapability.FULL_RESET,
                    failure = IllegalStateException("system user cannot wipe"),
                ),
            ),
        ) { false }.execute()

        assertTrue(result is ResetResult.Failed)
        val report = (result as ResetResult.Failed).report
        val attempt = report.attempts.single()
        assertEquals("do", attempt.backendId)
        assertEquals(WipeCapability.FULL_RESET, attempt.capability)
        assertEquals(WipeOutcome.FAILED, attempt.outcome)
        assertNotNull(attempt.message)
        assertTrue(attempt.message!!.contains("system user"))
        assertTrue((result as ResetResult.Failed).message.contains("system user"))
    }

    @Test
    fun `milestone C registry order is DO legacy Dhizuku then root Shizuku manual`() {
        assertEquals(
            listOf("device_owner", "legacy_admin", "dhizuku", "root", "shizuku", "manual"),
            WipeBackends.ORDER,
        )
    }

    @Test
    fun `milestone C canonical order continues through all unavailable privileges`() {
        val log = mutableListOf<String>()
        val fullIds = setOf("device_owner", "legacy_admin", "dhizuku")
        val backends = WipeBackends.ORDER.map { id ->
            backend(
                id = id,
                capability = if (id in fullIds) WipeCapability.FULL_RESET else WipeCapability.BEST_EFFORT,
                outcome = WipeOutcome.NOT_APPLICABLE,
                attemptLog = log,
            )
        }

        val result = WipeOrchestrator(backends) { false }.execute()

        assertTrue(result is ResetResult.NotSupported)
        assertEquals(WipeBackends.ORDER, log)
        assertEquals(
            WipeBackends.ORDER,
            (result as ResetResult.NotSupported).report.attempts.map { it.backendId },
        )
    }

    @Test
    fun `milestone C canonical order continues through failing full reset and best effort privileges`() {
        val log = mutableListOf<String>()
        val fullIds = setOf("device_owner", "legacy_admin", "dhizuku")
        val failingIds = setOf("legacy_admin", "dhizuku", "root", "shizuku")
        val backends = WipeBackends.ORDER.map { id ->
            backend(
                id = id,
                capability = if (id in fullIds) WipeCapability.FULL_RESET else WipeCapability.BEST_EFFORT,
                outcome = when {
                    id in failingIds -> WipeOutcome.FAILED
                    id == "manual" -> WipeOutcome.COMPLETED
                    else -> WipeOutcome.NOT_APPLICABLE
                },
                message = if (id in failingIds) "$id failed" else "ok",
                attemptLog = log,
            )
        }

        val result = WipeOrchestrator(backends) { false }.execute()

        assertTrue(result is ResetResult.BestEffort)
        assertEquals(WipeBackends.ORDER, log)
        val report = (result as ResetResult.BestEffort).report
        assertEquals(WipeBackends.ORDER, report.attempts.map { it.backendId })
        assertEquals(
            listOf(
                WipeOutcome.NOT_APPLICABLE,
                WipeOutcome.FAILED,
                WipeOutcome.FAILED,
                WipeOutcome.FAILED,
                WipeOutcome.FAILED,
                WipeOutcome.COMPLETED,
            ),
            report.attempts.map { it.outcome },
        )
    }

    @Test
    fun `milestone C all full reset and best effort failures return failed after attempting every backend`() {
        val log = mutableListOf<String>()
        val fullIds = setOf("device_owner", "legacy_admin", "dhizuku")
        val backends = WipeBackends.ORDER.map { id ->
            backend(
                id = id,
                capability = if (id in fullIds) WipeCapability.FULL_RESET else WipeCapability.BEST_EFFORT,
                outcome = if (id == "manual") WipeOutcome.NOT_APPLICABLE else WipeOutcome.FAILED,
                message = "$id rejected",
                attemptLog = log,
            )
        }

        val result = WipeOrchestrator(backends) { false }.execute()

        assertTrue(result is ResetResult.Failed)
        assertEquals(WipeBackends.ORDER, log)
        assertEquals(6, (result as ResetResult.Failed).report.attempts.size)
        assertEquals("device_owner rejected", result.message)
    }

    @Test
    fun `hung full reset backend times out and later full reset is attempted`() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val log = Collections.synchronizedList(mutableListOf<String>())
        val hung = FakeWipeBackend(
            id = "do_hung",
            capability = WipeCapability.FULL_RESET,
            outcome = WipeOutcome.ACCEPTED,
            attemptLog = log,
            onAttempt = {
                started.countDown()
                release.await()
            },
        )
        val legacy = backend(
            "legacy_after_timeout",
            WipeCapability.FULL_RESET,
            WipeOutcome.ACCEPTED,
            attemptLog = log,
        )
        val manual = backend(
            "manual_not_reached",
            WipeCapability.BEST_EFFORT,
            WipeOutcome.COMPLETED,
            attemptLog = log,
        )
        val policy = WipeTimeoutPolicy(
            fullResetAttemptTimeoutMs = 100,
            bestEffortAttemptTimeoutMs = 100,
            bestEffortOverallBudgetMs = 500,
        )
        try {
            val startNs = System.nanoTime()
            val result = WipeOrchestrator(listOf(hung, legacy, manual), policy, isDebugModeOn = { false }).execute()
            val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs)

            assertTrue(started.await(1, TimeUnit.SECONDS))
            assertTrue(result is ResetResult.Initiated)
            val attempts = (result as ResetResult.Initiated).report.attempts
            assertEquals(listOf("do_hung", "legacy_after_timeout"), attempts.map { it.backendId })
            assertEquals(WipeOutcome.TIMED_OUT, attempts[0].outcome)
            assertEquals(WipeOutcome.ACCEPTED, attempts[1].outcome)
            assertEquals(listOf("do_hung", "legacy_after_timeout"), log)
            assertEquals(0, manual.attemptCalls)
            assertTrue("Sequence was not bounded: ${elapsedMs} ms", elapsedMs < 2_000)
        } finally {
            release.countDown()
            awaitAttemptFinished("do_hung")
        }
    }

    @Test
    fun `timed out full reset completing later is never reported as accepted`() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val finished = CountDownLatch(1)
        val hung = FakeWipeBackend(
            id = "do_late_accept",
            capability = WipeCapability.FULL_RESET,
            outcome = WipeOutcome.ACCEPTED,
            onAttempt = {
                started.countDown()
                release.await()
                finished.countDown()
            },
        )
        val policy = WipeTimeoutPolicy(
            fullResetAttemptTimeoutMs = 100,
            bestEffortAttemptTimeoutMs = 100,
            bestEffortOverallBudgetMs = 500,
        )
        try {
            val result = WipeOrchestrator(listOf(hung), policy, isDebugModeOn = { false }).execute()

            assertTrue(started.await(1, TimeUnit.SECONDS))
            assertFalse(result is ResetResult.Initiated)
            assertTrue(result is ResetResult.Failed)
            val attempt = (result as ResetResult.Failed).report.attempts.single()
            assertEquals("do_late_accept", attempt.backendId)
            assertEquals(WipeOutcome.TIMED_OUT, attempt.outcome)
            assertTrue(attempt.message!!.contains("timed out", ignoreCase = true))
            assertFalse(attempt.outcome == WipeOutcome.ACCEPTED)
        } finally {
            release.countDown()
            awaitAttemptFinished("do_late_accept")
        }
        assertTrue(finished.await(1, TimeUnit.SECONDS))
    }

    @Test
    fun `hung best effort backend times out and manual cleanup still runs`() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val log = Collections.synchronizedList(mutableListOf<String>())
        val root = FakeWipeBackend(
            id = "root_hung",
            capability = WipeCapability.BEST_EFFORT,
            outcome = WipeOutcome.COMPLETED,
            attemptLog = log,
            onAttempt = {
                started.countDown()
                release.await()
            },
        )
        val manual = backend(
            "manual_after_timeout",
            WipeCapability.BEST_EFFORT,
            WipeOutcome.COMPLETED,
            message = "manual done",
            attemptLog = log,
        )
        val policy = WipeTimeoutPolicy(
            fullResetAttemptTimeoutMs = 100,
            bestEffortAttemptTimeoutMs = 100,
            bestEffortOverallBudgetMs = 1_000,
        )
        try {
            val startNs = System.nanoTime()
            val result = WipeOrchestrator(listOf(root, manual), policy, isDebugModeOn = { false }).execute()
            val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs)

            assertTrue(started.await(1, TimeUnit.SECONDS))
            assertTrue(result is ResetResult.BestEffort)
            val attempts = (result as ResetResult.BestEffort).report.attempts
            assertEquals(listOf("root_hung", "manual_after_timeout"), attempts.map { it.backendId })
            assertEquals(
                listOf(WipeOutcome.TIMED_OUT, WipeOutcome.COMPLETED),
                attempts.map { it.outcome },
            )
            assertEquals(listOf("root_hung", "manual_after_timeout"), log)
            assertTrue("Sequence was not bounded: ${elapsedMs} ms", elapsedMs < 2_000)
        } finally {
            release.countDown()
            awaitAttemptFinished("root_hung")
        }
    }

    @Test
    fun `overall best effort budget bounds the sequence and skips remaining backends`() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val root = FakeWipeBackend(
            id = "root_budget_hung",
            capability = WipeCapability.BEST_EFFORT,
            outcome = WipeOutcome.COMPLETED,
            onAttempt = {
                started.countDown()
                release.await()
            },
        )
        val shizuku = backend(
            "shizuku_budget_skipped",
            WipeCapability.BEST_EFFORT,
            WipeOutcome.COMPLETED,
        )
        val manual = backend(
            "manual_budget_skipped",
            WipeCapability.BEST_EFFORT,
            WipeOutcome.COMPLETED,
        )
        val policy = WipeTimeoutPolicy(
            fullResetAttemptTimeoutMs = 100,
            bestEffortAttemptTimeoutMs = 500,
            bestEffortOverallBudgetMs = 150,
        )
        try {
            val startNs = System.nanoTime()
            val result = WipeOrchestrator(listOf(root, shizuku, manual), policy, isDebugModeOn = { false }).execute()
            val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs)

            assertTrue(started.await(1, TimeUnit.SECONDS))
            assertTrue(result is ResetResult.Failed)
            val attempts = (result as ResetResult.Failed).report.attempts
            assertEquals(
                listOf("root_budget_hung", "shizuku_budget_skipped", "manual_budget_skipped"),
                attempts.map { it.backendId },
            )
            assertTrue(attempts.all { it.outcome == WipeOutcome.TIMED_OUT })
            assertTrue(attempts[1].message!!.contains("budget", ignoreCase = true))
            assertTrue(attempts[2].message!!.contains("budget", ignoreCase = true))
            assertEquals(1, root.attemptCalls)
            assertEquals(0, shizuku.attemptCalls)
            assertEquals(0, manual.attemptCalls)
            assertTrue("Sequence was not bounded: ${elapsedMs} ms", elapsedMs < 2_000)
        } finally {
            release.countDown()
            awaitAttemptFinished("root_budget_hung")
        }
    }

    @Test
    fun `overlapping duplicate attempt of still hung backend is skipped`() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val hung = FakeWipeBackend(
            id = "do_overlap",
            capability = WipeCapability.FULL_RESET,
            outcome = WipeOutcome.ACCEPTED,
            onAttempt = {
                started.countDown()
                release.await()
            },
        )
        val policy = WipeTimeoutPolicy(
            fullResetAttemptTimeoutMs = 100,
            bestEffortAttemptTimeoutMs = 100,
            bestEffortOverallBudgetMs = 500,
        )
        try {
            val first = WipeOrchestrator(listOf(hung), policy, isDebugModeOn = { false }).execute()
            assertTrue(started.await(1, TimeUnit.SECONDS))
            assertTrue(first is ResetResult.Failed)
            assertTrue(WipeAttemptRegistry.isInFlight("do_overlap"))

            val duplicate = FakeWipeBackend(
                id = "do_overlap",
                capability = WipeCapability.FULL_RESET,
                outcome = WipeOutcome.ACCEPTED,
            )
            val legacy = backend(
                "legacy_after_overlap",
                WipeCapability.FULL_RESET,
                WipeOutcome.ACCEPTED,
            )
            val second = WipeOrchestrator(listOf(duplicate, legacy), policy, isDebugModeOn = { false }).execute()

            assertTrue(second is ResetResult.Initiated)
            val attempts = (second as ResetResult.Initiated).report.attempts
            assertEquals(listOf("do_overlap", "legacy_after_overlap"), attempts.map { it.backendId })
            assertEquals(WipeOutcome.FAILED, attempts[0].outcome)
            assertTrue(attempts[0].message!!.contains("still running", ignoreCase = true))
            assertEquals(0, duplicate.attemptCalls)
            assertEquals(1, legacy.attemptCalls)
            assertEquals(WipeOutcome.ACCEPTED, attempts[1].outcome)
        } finally {
            release.countDown()
            awaitAttemptFinished("do_overlap")
        }
    }

    @Test
    fun `best effort timeout followed by debug mode on returns honest partial instead of debug blocked`() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        var debug = false
        val root = FakeWipeBackend(
            id = "root_timeout_debug",
            capability = WipeCapability.BEST_EFFORT,
            outcome = WipeOutcome.COMPLETED,
            onAttempt = {
                debug = true
                started.countDown()
                release.await()
            },
        )
        val manual = backend(
            "manual_timeout_debug",
            WipeCapability.BEST_EFFORT,
            WipeOutcome.COMPLETED,
        )
        val policy = WipeTimeoutPolicy(
            fullResetAttemptTimeoutMs = 100,
            bestEffortAttemptTimeoutMs = 100,
            bestEffortOverallBudgetMs = 1_000,
        )
        try {
            val result = WipeOrchestrator(
                listOf(root, manual),
                policy,
                isDebugModeOn = { debug },
            ).execute()

            assertTrue(started.await(1, TimeUnit.SECONDS))
            assertTrue(result is ResetResult.Partial)
            val partial = result as ResetResult.Partial
            val attempt = partial.report.attempts.single()
            assertEquals("root_timeout_debug", attempt.backendId)
            assertEquals(WipeOutcome.TIMED_OUT, attempt.outcome)
            assertEquals(listOf("manual_timeout_debug"), partial.blockedBackendIds)
            assertEquals(0, manual.attemptCalls)
            assertTrue(partial.message.contains("timed out", ignoreCase = true))
            assertTrue(
                partial.message.contains("may have performed destructive work", ignoreCase = true),
            )
            assertTrue(partial.message.contains("Debug Mode", ignoreCase = true))
            assertTrue(partial.message.contains("blocked", ignoreCase = true))
            assertFalse(partial.message.contains("not executed", ignoreCase = true))
            assertFalse(partial.message.contains("no destructive work", ignoreCase = true))
        } finally {
            release.countDown()
            awaitAttemptFinished("root_timeout_debug")
        }
    }

    @Test
    fun `full reset timeout followed by debug mode on returns partial with coherent blocked ids`() {
        var debug = false
        val hung = backend(
            "do_timeout_debug",
            WipeCapability.FULL_RESET,
            WipeOutcome.TIMED_OUT,
            message = "Backend timed out after 100 ms; result not accepted or confirmed",
            onAttempt = { debug = true },
        )
        val legacy = backend(
            "legacy_blocked_by_debug",
            WipeCapability.FULL_RESET,
            WipeOutcome.ACCEPTED,
        )
        val manual = backend(
            "manual_blocked_by_debug",
            WipeCapability.BEST_EFFORT,
            WipeOutcome.COMPLETED,
        )

        val result = WipeOrchestrator(listOf(hung, legacy, manual)) { debug }.execute()

        assertTrue(result is ResetResult.Partial)
        val partial = result as ResetResult.Partial
        assertEquals(listOf("do_timeout_debug"), partial.report.attempts.map { it.backendId })
        assertEquals(WipeOutcome.TIMED_OUT, partial.report.attempts.single().outcome)
        assertEquals(
            listOf("legacy_blocked_by_debug", "manual_blocked_by_debug"),
            partial.blockedBackendIds,
        )
        assertEquals(0, legacy.attemptCalls)
        assertEquals(0, manual.attemptCalls)
        assertTrue(partial.message.contains("timed out", ignoreCase = true))
        assertFalse(partial.message.contains("not executed", ignoreCase = true))
        assertFalse(partial.message.contains("no destructive work", ignoreCase = true))
    }

    @Test
    fun `mixed full reset timeout and best effort completion then debug mode on uses timeout safe wording`() {
        var debug = false
        val full = backend(
            "do_mixed_timeout",
            WipeCapability.FULL_RESET,
            WipeOutcome.TIMED_OUT,
            message = "Backend timed out after 100 ms; result not accepted or confirmed",
        )
        val root = FakeWipeBackend(
            id = "root_mixed_completed",
            capability = WipeCapability.BEST_EFFORT,
            outcome = WipeOutcome.COMPLETED,
            onAttempt = { debug = true },
        )
        val manual = backend(
            "manual_mixed_blocked",
            WipeCapability.BEST_EFFORT,
            WipeOutcome.COMPLETED,
        )

        val result = WipeOrchestrator(listOf(full, root, manual)) { debug }.execute()

        assertTrue(result is ResetResult.Partial)
        val partial = result as ResetResult.Partial
        assertEquals(
            listOf("do_mixed_timeout", "root_mixed_completed"),
            partial.report.attempts.map { it.backendId },
        )
        assertEquals(
            listOf(WipeOutcome.TIMED_OUT, WipeOutcome.COMPLETED),
            partial.report.attempts.map { it.outcome },
        )
        assertEquals(listOf("manual_mixed_blocked"), partial.blockedBackendIds)
        assertEquals(0, manual.attemptCalls)
        assertTrue(partial.message.contains("timed out", ignoreCase = true))
        assertTrue(partial.message.contains("not confirmed", ignoreCase = true))
        assertTrue(partial.message.contains("completed", ignoreCase = true))
        assertFalse(partial.message.contains("not initiated", ignoreCase = true))
        assertFalse(partial.message.contains("not executed", ignoreCase = true))
        assertFalse(partial.message.contains("no destructive work", ignoreCase = true))
    }

    @Test
    fun `timed out full reset followed by best effort completion reports unconfirmed reset`() {
        val full = backend(
            "do_timeout_then_best_effort",
            WipeCapability.FULL_RESET,
            WipeOutcome.TIMED_OUT,
            message = "Backend timed out after 100 ms; result not accepted or confirmed",
        )
        val manual = backend(
            "manual_after_full_timeout",
            WipeCapability.BEST_EFFORT,
            WipeOutcome.COMPLETED,
        )

        val result = WipeOrchestrator(listOf(full, manual)) { false }.execute()

        assertTrue(result is ResetResult.BestEffort)
        val bestEffort = result as ResetResult.BestEffort
        assertTrue(bestEffort.message.contains("not confirmed", ignoreCase = true))
        assertFalse(bestEffort.message.contains("not initiated", ignoreCase = true))
        assertEquals(WipeOutcome.TIMED_OUT, bestEffort.report.attempts.first().outcome)
    }

    private fun awaitAttemptFinished(backendId: String) {
        val deadlineNs = System.nanoTime() + TimeUnit.SECONDS.toNanos(3)
        while (WipeAttemptRegistry.isInFlight(backendId) && System.nanoTime() < deadlineNs) {
            Thread.sleep(5)
        }
        assertFalse("Attempt $backendId is still in flight", WipeAttemptRegistry.isInFlight(backendId))
    }

    @Test
    fun `milestone C full reset acceptance at each full reset position stops later backends`() {
        val fullOrder = listOf("device_owner", "legacy_admin", "dhizuku")
        for (acceptedId in fullOrder) {
            val log = mutableListOf<String>()
            val fullIds = fullOrder.toSet()
            val backends = WipeBackends.ORDER.map { id ->
                backend(
                    id = id,
                    capability = if (id in fullIds) WipeCapability.FULL_RESET else WipeCapability.BEST_EFFORT,
                    outcome = when {
                        id == acceptedId -> WipeOutcome.ACCEPTED
                        id in fullIds && fullOrder.indexOf(id) < fullOrder.indexOf(acceptedId) ->
                            WipeOutcome.NOT_APPLICABLE
                        id in fullIds -> WipeOutcome.FAILED
                        else -> WipeOutcome.COMPLETED
                    },
                    attemptLog = log,
                )
            }

            val result = WipeOrchestrator(backends) { false }.execute()

            assertTrue(result is ResetResult.Initiated)
            val expectedLog = fullOrder.take(fullOrder.indexOf(acceptedId) + 1)
            assertEquals(expectedLog, log)
            assertEquals(
                expectedLog,
                (result as ResetResult.Initiated).report.attempts.map { it.backendId },
            )
            assertTrue(
                backends.filter { it.id !in expectedLog }.all { it.attemptCalls == 0 },
            )
        }
    }
}
