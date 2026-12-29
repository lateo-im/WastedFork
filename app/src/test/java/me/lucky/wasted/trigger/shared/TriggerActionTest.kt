package me.lucky.wasted.trigger.shared

import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

import me.lucky.wasted.Trigger
import me.lucky.wasted.admin.ResetResult

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerActionTest {

    private fun parameters(
        isEnabled: Boolean = true,
        triggerMask: Int = Trigger.PANIC_KIT.value,
        isWipeData: Boolean = true,
        isRecastEnabled: Boolean = true,
        safe: Boolean = true,
    ) = TriggerAction.Parameters(
        isEnabled = isEnabled,
        triggerMask = triggerMask,
        isWipeData = isWipeData,
        isRecastEnabled = isRecastEnabled,
        safe = safe,
    )

    @Test
    fun `lock exception still runs wipe and recast`() {
        val calls = mutableListOf<String>()
        val errors = mutableListOf<String>()
        val result = ResetResult.Initiated("accepted")
        var reported: ResetResult? = null

        val outcome = TriggerAction.execute(
            trigger = Trigger.PANIC_KIT,
            parameters = parameters(),
            lock = {
                calls += "lock"
                throw SecurityException("lock denied")
            },
            reset = {
                calls += "reset"
                result
            },
            recast = { calls += "recast" },
            onResetResult = { reported = it },
            onError = { stage, _ -> errors += stage },
        )

        assertEquals(listOf("lock", "reset", "recast"), calls)
        assertTrue(outcome.lockAttempted)
        assertTrue(outcome.lockFailed)
        assertEquals(result, outcome.resetResult)
        assertEquals(result, reported)
        assertTrue(outcome.recastAttempted)
        assertEquals(listOf("lock"), errors)
        assertFalse(outcome.ignored)
    }

    @Test
    fun `disabled trigger does nothing`() {
        val calls = mutableListOf<String>()

        val outcome = TriggerAction.execute(
            trigger = Trigger.PANIC_KIT,
            parameters = parameters(isEnabled = false),
            lock = { calls += "lock" },
            reset = { calls += "reset"; ResetResult.Initiated("x") },
            recast = { calls += "recast" },
        )

        assertTrue(outcome.ignored)
        assertTrue(calls.isEmpty())
        assertNull(outcome.resetResult)
    }

    @Test
    fun `trigger bit off does nothing`() {
        val calls = mutableListOf<String>()

        val outcome = TriggerAction.execute(
            trigger = Trigger.USB,
            parameters = parameters(triggerMask = Trigger.TILE.value),
            lock = { calls += "lock" },
            reset = { calls += "reset"; ResetResult.Initiated("x") },
            recast = { calls += "recast" },
        )

        assertTrue(outcome.ignored)
        assertTrue(calls.isEmpty())
    }

    @Test
    fun `wipe disabled locks but skips reset`() {
        val calls = mutableListOf<String>()

        val outcome = TriggerAction.execute(
            trigger = Trigger.PANIC_KIT,
            parameters = parameters(isWipeData = false, isRecastEnabled = true, safe = true),
            lock = { calls += "lock" },
            reset = { calls += "reset"; ResetResult.Initiated("x") },
            recast = { calls += "recast" },
        )

        assertEquals(listOf("lock", "recast"), calls)
        assertNull(outcome.resetResult)
        assertTrue(outcome.recastAttempted)
    }

    @Test
    fun `unsafe trigger locks but skips reset and recast`() {
        val calls = mutableListOf<String>()

        val outcome = TriggerAction.execute(
            trigger = Trigger.TILE,
            parameters = parameters(
                triggerMask = Trigger.TILE.value,
                isWipeData = true,
                isRecastEnabled = true,
                safe = false,
            ),
            lock = { calls += "lock" },
            reset = { calls += "reset"; ResetResult.Initiated("x") },
            recast = { calls += "recast" },
        )

        assertEquals(listOf("lock"), calls)
        assertNull(outcome.resetResult)
        assertFalse(outcome.recastAttempted)
    }

    @Test
    fun `reset exception is isolated and recast still runs`() {
        val calls = mutableListOf<String>()
        val errors = mutableListOf<String>()

        val outcome = TriggerAction.execute(
            trigger = Trigger.PANIC_KIT,
            parameters = parameters(),
            lock = { calls += "lock" },
            reset = {
                calls += "reset"
                throw IllegalStateException("reset failed")
            },
            recast = { calls += "recast" },
            onError = { stage, _ -> errors += stage },
        )

        assertEquals(listOf("lock", "reset", "recast"), calls)
        assertTrue(outcome.resetFailed)
        assertNull(outcome.resetResult)
        assertEquals(listOf("reset"), errors)
    }

    @Test
    fun `all gates pass executes lock reset recast in order without other dependencies`() {
        val calls = mutableListOf<String>()
        val result = ResetResult.BestEffort("cleanup completed")

        val outcome = TriggerAction.execute(
            trigger = Trigger.APPLICATION,
            parameters = parameters(triggerMask = Trigger.APPLICATION.value),
            lock = { calls += "lock" },
            reset = { calls += "reset"; result },
            recast = { calls += "recast" },
        )

        assertEquals(listOf("lock", "reset", "recast"), calls)
        assertEquals(result, outcome.resetResult)
        assertFalse(outcome.lockFailed)
        assertFalse(outcome.resetFailed)
        assertTrue(outcome.recastAttempted)
    }

    @Test
    fun `async dispatch runs lock reset and recast off the caller thread in order`() {
        val callerThread = Thread.currentThread()
        val calls = Collections.synchronizedList(mutableListOf<String>())
        val threads = Collections.synchronizedList(mutableListOf<Thread>())
        val done = CountDownLatch(1)
        val outcomeRef = AtomicReference<TriggerAction.Outcome?>()
        var reported: ResetResult? = null
        val result = ResetResult.Initiated("accepted")

        TriggerAction.executeAsync(
            trigger = Trigger.PANIC_KIT,
            parameters = parameters(),
            lock = {
                calls += "lock"
                threads += Thread.currentThread()
            },
            reset = {
                calls += "reset"
                threads += Thread.currentThread()
                result
            },
            recast = {
                calls += "recast"
                threads += Thread.currentThread()
            },
            dispatcher = BackgroundTriggerDispatcher,
            onResetResult = { reported = it },
            onComplete = {
                outcomeRef.set(it)
                done.countDown()
            },
        )

        assertTrue(done.await(2, TimeUnit.SECONDS))
        assertEquals(listOf("lock", "reset", "recast"), calls)
        assertTrue(threads.isNotEmpty())
        assertTrue(threads.none { it === callerThread })
        assertEquals(result, outcomeRef.get()?.resetResult)
        assertEquals(result, reported)
        assertFalse(outcomeRef.get()!!.lockFailed)
        assertTrue(outcomeRef.get()!!.recastAttempted)
    }

    @Test
    fun `async lock exception still runs wipe and recast`() {
        val calls = Collections.synchronizedList(mutableListOf<String>())
        val errors = Collections.synchronizedList(mutableListOf<String>())
        val done = CountDownLatch(1)
        val outcomeRef = AtomicReference<TriggerAction.Outcome?>()
        val result = ResetResult.BestEffort("cleanup completed")

        TriggerAction.executeAsync(
            trigger = Trigger.PANIC_KIT,
            parameters = parameters(),
            lock = {
                calls += "lock"
                throw SecurityException("lock denied")
            },
            reset = {
                calls += "reset"
                result
            },
            recast = { calls += "recast" },
            dispatcher = BackgroundTriggerDispatcher,
            onError = { stage, _ -> errors += stage },
            onComplete = {
                outcomeRef.set(it)
                done.countDown()
            },
        )

        assertTrue(done.await(2, TimeUnit.SECONDS))
        assertEquals(listOf("lock", "reset", "recast"), calls)
        assertTrue(outcomeRef.get()!!.lockFailed)
        assertEquals(result, outcomeRef.get()!!.resetResult)
        assertTrue(outcomeRef.get()!!.recastAttempted)
        assertEquals(listOf("lock"), errors)
    }

    @Test
    fun `async dispatch returns promptly while reset blocks on a background thread`() {
        val callerThread = Thread.currentThread()
        val resetStarted = CountDownLatch(1)
        val release = CountDownLatch(1)
        val done = CountDownLatch(1)
        val resetThread = AtomicReference<Thread?>()

        val startNs = System.nanoTime()
        TriggerAction.executeAsync(
            trigger = Trigger.PANIC_KIT,
            parameters = parameters(isRecastEnabled = false),
            lock = {},
            reset = {
                resetThread.set(Thread.currentThread())
                resetStarted.countDown()
                release.await(1, TimeUnit.SECONDS)
                ResetResult.DebugBlocked("done")
            },
            recast = {},
            dispatcher = BackgroundTriggerDispatcher,
            onComplete = { done.countDown() },
        )
        val dispatchMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs)

        assertTrue("Dispatch blocked caller for ${dispatchMs} ms", dispatchMs < 500)
        assertTrue(resetStarted.await(2, TimeUnit.SECONDS))
        assertFalse(resetThread.get() === callerThread)
        release.countDown()
        assertTrue(done.await(2, TimeUnit.SECONDS))
    }

    @Test
    fun `handoff completes promptly before the background action finishes`() {
        var capturedTask: (() -> Unit)? = null
        val dispatches = AtomicInteger(0)
        val dispatcher = TriggerDispatcher { task ->
            dispatches.incrementAndGet()
            capturedTask = task
        }
        val handoff = CountDownLatch(1)
        val done = CountDownLatch(1)
        val outcomeRef = AtomicReference<TriggerAction.Outcome?>()
        val reported = mutableListOf<ResetResult>()
        val result = ResetResult.Initiated("accepted")

        TriggerAction.executeAsync(
            trigger = Trigger.PANIC_KIT,
            parameters = parameters(),
            lock = {},
            reset = { result },
            recast = {},
            dispatcher = dispatcher,
            onResetResult = { reported += it },
            onHandoff = { handoff.countDown() },
            onComplete = {
                outcomeRef.set(it)
                done.countDown()
            },
        )

        assertTrue(handoff.await(1, TimeUnit.SECONDS))
        assertEquals(1, dispatches.get())
        assertEquals("action completion must wait for the anchor task", 1L, done.count)
        assertNotNull(capturedTask)
        capturedTask!!.invoke()
        assertTrue(done.await(1, TimeUnit.SECONDS))
        assertEquals(result, outcomeRef.get()?.resetResult)
        assertEquals(listOf(result), reported)
    }

    @Test
    fun `ignored trigger completes handoff and outcome immediately without dispatch`() {
        val dispatches = AtomicInteger(0)
        val handoff = CountDownLatch(1)
        val done = CountDownLatch(1)
        val outcomeRef = AtomicReference<TriggerAction.Outcome?>()

        TriggerAction.executeAsync(
            trigger = Trigger.USB,
            parameters = parameters(isEnabled = false),
            lock = {},
            reset = { ResetResult.Initiated("unexpected") },
            recast = {},
            dispatcher = TriggerDispatcher { dispatches.incrementAndGet() },
            onHandoff = { handoff.countDown() },
            onComplete = {
                outcomeRef.set(it)
                done.countDown()
            },
        )

        assertTrue(handoff.await(1, TimeUnit.SECONDS))
        assertTrue(done.await(1, TimeUnit.SECONDS))
        assertEquals(0, dispatches.get())
        assertTrue(outcomeRef.get()?.ignored == true)
    }

    @Test
    fun `second local trigger while first is active is accepted and runs after the first`() {
        val firstStarted = CountDownLatch(1)
        val releaseFirst = CountDownLatch(1)
        val firstDone = CountDownLatch(1)
        val secondHandoff = CountDownLatch(1)
        val secondDone = CountDownLatch(1)
        val calls = Collections.synchronizedList(mutableListOf<String>())
        val resetCalls = AtomicInteger(0)
        val lockCalls = AtomicInteger(0)
        val recastCalls = AtomicInteger(0)
        val dispatches = AtomicInteger(0)
        val dispatcher = TriggerDispatcher { task ->
            dispatches.incrementAndGet()
            BackgroundTriggerDispatcher.dispatch(task)
        }
        val firstOutcome = AtomicReference<TriggerAction.Outcome?>()
        val secondOutcome = AtomicReference<TriggerAction.Outcome?>()

        try {
            TriggerAction.executeAsync(
                trigger = Trigger.PANIC_KIT,
                parameters = parameters(),
                lock = {
                    lockCalls.incrementAndGet()
                    calls += "first-lock"
                },
                reset = {
                    resetCalls.incrementAndGet()
                    calls += "first-reset-start"
                    firstStarted.countDown()
                    releaseFirst.await(5, TimeUnit.SECONDS)
                    calls += "first-reset-end"
                    ResetResult.Initiated("first")
                },
                recast = {
                    recastCalls.incrementAndGet()
                    calls += "first-recast"
                },
                dispatcher = dispatcher,
                onComplete = {
                    firstOutcome.set(it)
                    firstDone.countDown()
                },
            )
            assertTrue(firstStarted.await(2, TimeUnit.SECONDS))

            val secondStartNs = System.nanoTime()
            TriggerAction.executeAsync(
                trigger = Trigger.USB,
                parameters = parameters(triggerMask = Trigger.USB.value),
                lock = {
                    lockCalls.incrementAndGet()
                    calls += "second-lock"
                },
                reset = {
                    resetCalls.incrementAndGet()
                    calls += "second-reset"
                    ResetResult.Initiated("second")
                },
                recast = {
                    recastCalls.incrementAndGet()
                    calls += "second-recast"
                },
                dispatcher = dispatcher,
                onHandoff = { secondHandoff.countDown() },
                onComplete = {
                    secondOutcome.set(it)
                    secondDone.countDown()
                },
            )
            val secondMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - secondStartNs)

            assertTrue(secondHandoff.await(1, TimeUnit.SECONDS))
            assertTrue("second handoff took ${secondMs} ms", secondMs < 500)
            assertEquals("second trigger must be queued on the anchor", 2, dispatches.get())
            assertEquals("second trigger must wait for the first", 1L, secondDone.count)
            assertEquals(1, resetCalls.get())
            assertTrue(calls.none { it.startsWith("second-") })
        } finally {
            releaseFirst.countDown()
        }

        assertTrue(firstDone.await(2, TimeUnit.SECONDS))
        assertTrue(secondDone.await(2, TimeUnit.SECONDS))
        assertEquals(ResetResult.Initiated("first"), firstOutcome.get()?.resetResult)
        assertEquals(ResetResult.Initiated("second"), secondOutcome.get()?.resetResult)
        assertEquals(2, dispatches.get())
        assertEquals(2, lockCalls.get())
        assertEquals(2, resetCalls.get())
        assertEquals(2, recastCalls.get())
        assertEquals(
            listOf(
                "first-lock",
                "first-reset-start",
                "first-reset-end",
                "first-recast",
                "second-lock",
                "second-reset",
                "second-recast",
            ),
            calls,
        )
    }

    @Test
    fun `dispatch failure completes handoff promptly with no outcome and reports error`() {
        val handoff = CountDownLatch(1)
        val done = CountDownLatch(1)
        val errors = Collections.synchronizedList(mutableListOf<String>())
        val outcomeRef = AtomicReference<TriggerAction.Outcome?>()

        TriggerAction.executeAsync(
            trigger = Trigger.PANIC_KIT,
            parameters = parameters(),
            lock = {},
            reset = { ResetResult.Initiated("never") },
            recast = {},
            dispatcher = TriggerDispatcher { throw IllegalStateException("dispatch failed") },
            onError = { stage, _ -> errors += stage },
            onHandoff = { handoff.countDown() },
            onComplete = {
                outcomeRef.set(it)
                done.countDown()
            },
        )

        assertTrue(handoff.await(1, TimeUnit.SECONDS))
        assertTrue(done.await(1, TimeUnit.SECONDS))
        assertNull(outcomeRef.get())
        assertEquals(listOf("dispatch"), errors)
    }
}
