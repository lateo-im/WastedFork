package me.lucky.wasted.admin.wipe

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
