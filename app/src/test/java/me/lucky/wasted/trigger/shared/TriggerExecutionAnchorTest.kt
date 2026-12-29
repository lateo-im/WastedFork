package me.lucky.wasted.trigger.shared

import java.io.File
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerExecutionAnchorTest {

    @Test
    fun `anchored dispatch registers the task before launch and service consumes it once`() {
        val registry = TriggerTaskRegistry()
        val events = Collections.synchronizedList(mutableListOf<String>())
        val taskRuns = AtomicInteger(0)
        var launchedToken = -1L
        val dispatcher = AnchoredTriggerDispatcher(
            registry = registry,
            nextToken = { 7L },
            launch = { token ->
                launchedToken = token
                events += "launch"
                assertEquals(1, registry.size())
            },
            fallback = TriggerDispatcher { events += "fallback" },
            onFallback = { events += "onFallback" },
        )

        dispatcher.dispatch {
            events += "task"
            taskRuns.incrementAndGet()
        }

        assertEquals(7L, launchedToken)
        assertEquals(listOf("launch"), events)
        assertEquals(1, registry.size())
        val taken = registry.take(7L)
        assertNotNull(taken)
        assertNull("task must be consumable exactly once", registry.take(7L))
        taken!!.invoke()
        assertEquals(1, taskRuns.get())
        assertEquals(listOf("launch", "task"), events)
    }

    @Test
    fun `failed foreground launch hands the task to fallback exactly once`() {
        val registry = TriggerTaskRegistry()
        val taskRuns = AtomicInteger(0)
        val fallbackRuns = AtomicInteger(0)
        var observedFailure: Throwable? = null
        val dispatcher = AnchoredTriggerDispatcher(
            registry = registry,
            nextToken = { 9L },
            launch = { throw IllegalStateException("foreground start denied") },
            fallback = TriggerDispatcher { task ->
                fallbackRuns.incrementAndGet()
                task()
            },
            onFallback = { observedFailure = it },
        )

        dispatcher.dispatch { taskRuns.incrementAndGet() }

        assertTrue(observedFailure is IllegalStateException)
        assertEquals(1, fallbackRuns.get())
        assertEquals(1, taskRuns.get())
        assertEquals("failed launch must remove the registry entry", 0, registry.size())
        assertNull(registry.take(9L))
    }

    @Test
    fun `failed foreground launch and failed fallback propagate without running twice`() {
        val registry = TriggerTaskRegistry()
        val taskRuns = AtomicInteger(0)
        val dispatcher = AnchoredTriggerDispatcher(
            registry = registry,
            nextToken = { 3L },
            launch = { throw IllegalStateException("fgs denied") },
            fallback = TriggerDispatcher { throw IllegalStateException("executor rejected") },
        )

        val error = runCatching {
            dispatcher.dispatch { taskRuns.incrementAndGet() }
        }.exceptionOrNull()

        assertTrue(error is IllegalStateException)
        assertEquals("executor rejected", error!!.message)
        assertEquals(0, taskRuns.get())
        assertEquals(0, registry.size())
    }

    @Test
    fun `service runner consumes a handoff once and signals idle after the task finishes`() {
        val registry = TriggerTaskRegistry()
        val events = Collections.synchronizedList(mutableListOf<String>())
        val executor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "anchor-test").apply { isDaemon = true }
        }
        try {
            val taskDone = CountDownLatch(1)
            val idle = CountDownLatch(1)
            val runner = TriggerServiceRunner(registry, executor) {
                events += "idle"
                idle.countDown()
            }
            registry.register(1L) {
                events += "task"
                taskDone.countDown()
            }

            assertTrue(runner.submit(1L))
            assertFalse("a token cannot be consumed twice", runner.submit(1L))
            assertTrue(taskDone.await(2, TimeUnit.SECONDS))
            assertTrue(idle.await(2, TimeUnit.SECONDS))
            assertEquals(listOf("task", "idle"), events)
            assertFalse(runner.hasActiveTasks())
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun `service runner keeps sequential order and only signals idle after queued tasks`() {
        val registry = TriggerTaskRegistry()
        val events = Collections.synchronizedList(mutableListOf<String>())
        val executor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "anchor-order-test").apply { isDaemon = true }
        }
        try {
            val firstStarted = CountDownLatch(1)
            val releaseFirst = CountDownLatch(1)
            val idle = CountDownLatch(1)
            val runner = TriggerServiceRunner(registry, executor) {
                events += "idle"
                idle.countDown()
            }
            registry.register(1L) {
                events += "first-start"
                firstStarted.countDown()
                releaseFirst.await(2, TimeUnit.SECONDS)
                events += "first-end"
            }
            registry.register(2L) {
                events += "second"
            }

            assertTrue(runner.submit(1L))
            assertTrue(firstStarted.await(2, TimeUnit.SECONDS))
            assertTrue(runner.submit(2L))
            assertTrue(runner.hasActiveTasks())
            releaseFirst.countDown()

            assertTrue(idle.await(2, TimeUnit.SECONDS))
            assertEquals(
                listOf("first-start", "first-end", "second", "idle"),
                events,
            )
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun `static guard keeps local triggers on the foreground anchor and lifecycle handoff`() {
        val repoRoot = generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "app/src/main/java/me/lucky/wasted").isDirectory }
            ?: error("Could not locate repository root from ${File("").absolutePath}")
        val sourceRoot = File(repoRoot, "app/src/main/java/me/lucky/wasted")
        val manifest = File(repoRoot, "app/src/main/AndroidManifest.xml").readText()
        val utils = File(sourceRoot, "Utils.kt").readText()
        val service = File(sourceRoot, "trigger/shared/TriggerExecutionService.kt").readText()
        val triggerAction = File(sourceRoot, "trigger/shared/TriggerAction.kt").readText()
        val triggerDispatcher = File(sourceRoot, "trigger/shared/TriggerDispatcher.kt").readText()
        val applicationActivity = File(sourceRoot, "trigger/application/ApplicationActivity.kt").readText()
        val shortcutActivity = File(sourceRoot, "trigger/shortcut/ShortcutActivity.kt").readText()
        val panicActivity = File(sourceRoot, "trigger/panic/PanicResponderActivity.kt").readText()
        val broadcast = File(sourceRoot, "trigger/broadcast/BroadcastReceiver.kt").readText()
        val usb = File(sourceRoot, "trigger/usb/UsbReceiver.kt").readText()
        val lockJob = File(sourceRoot, "trigger/lock/LockJobService.kt").readText()

        val serviceStart = manifest.indexOf(".trigger.shared.TriggerExecutionService")
        assertTrue(serviceStart >= 0)
        val serviceBlock = manifest.substring(serviceStart, manifest.indexOf("</service>", serviceStart))
        assertTrue(serviceBlock.contains("android:directBootAware=\"true\""))
        assertTrue(serviceBlock.contains("android:exported=\"false\""))
        assertTrue(serviceBlock.contains("android:foregroundServiceType=\"specialUse\""))
        assertTrue(serviceBlock.contains("PROPERTY_SPECIAL_USE_FGS_SUBTYPE"))

        assertTrue(utils.contains("TriggerExecutionService.dispatcher(appCtx)"))
        assertTrue(utils.contains("onHandoff = onComplete"))
        assertTrue(service.contains("promoteToForeground()"))
        assertTrue(service.contains("startForeground("))
        assertTrue(service.indexOf("promoteToForeground()") < service.indexOf("runner.submit("))
        assertFalse(service.contains("import me.lucky.wasted.p2p"))
        assertFalse(service.contains("import me.lucky.wasted.remote"))
        assertFalse(triggerAction.contains("import me.lucky.wasted.p2p"))
        assertFalse(triggerAction.contains("import me.lucky.wasted.remote"))

        // D15/F18-corr: recognized duplicate local triggers are accepted and queued sequentially.
        assertFalse(triggerAction.contains("TriggerFlightGate"))
        assertFalse(triggerAction.contains("duplicateRejected"))
        assertFalse(triggerDispatcher.contains("TriggerFlightGate"))
        assertFalse(utils.contains("duplicateRejected"))

        assertTrue(applicationActivity.indexOf("Utils(this).fire") <
            applicationActivity.indexOf("finishAndRemoveTask()"))
        assertTrue(shortcutActivity.indexOf("BroadcastReceiver.panic") <
            shortcutActivity.indexOf("finishAndRemoveTask()"))
        assertTrue(panicActivity.indexOf("Utils(this).fire") <
            panicActivity.lastIndexOf("finishAndRemoveTask()"))

        assertTrue(broadcast.contains("goAsync()"))
        assertTrue(broadcast.contains("onComplete = onComplete"))
        assertTrue(usb.contains("goAsync()"))
        assertTrue(usb.contains("onComplete = finish"))
        assertTrue(lockJob.contains("jobFinished("))
        assertTrue(lockJob.contains("onComplete = finish"))
    }
}
