package me.lucky.wasted.trigger.tile

import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

import me.lucky.wasted.admin.wipe.WipeStatusRefresh
import me.lucky.wasted.admin.wipe.WipeSupport
import me.lucky.wasted.admin.wipe.WipeSupportStatus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TileStatusRefreshCoordinatorTest {

    private class IoFixture {
        val executor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "tile-status-io").apply { isDaemon = true }
        }
        val dispatcher = executor.asCoroutineDispatcher()

        fun close() {
            dispatcher.close()
            executor.shutdownNow()
        }
    }

    @Test
    fun `started refresh delivers supported and failure results while listening`() {
        val io = IoFixture()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val supported = WipeSupportStatus(true, WipeSupport.TIER_FULL_RESET, "ready")
            val delivered = mutableListOf<WipeSupportStatus?>()
            val refresh = WipeStatusRefresh(io.dispatcher) { supported }
            val coordinator = TileStatusRefreshCoordinator(refresh) { delivered += it }

            val job = coordinator.start(scope)!!
            runBlocking { withTimeout(5_000) { job.join() } }

            assertTrue(coordinator.canApply())
            assertEquals(listOf<WipeSupportStatus?>(supported), delivered)

            val failingRefresh = WipeStatusRefresh(io.dispatcher) {
                throw IllegalStateException("status unavailable")
            }
            val failures = mutableListOf<WipeSupportStatus?>()
            val failingCoordinator = TileStatusRefreshCoordinator(failingRefresh) { failures += it }
            val failingJob = failingCoordinator.start(scope)!!
            runBlocking { withTimeout(5_000) { failingJob.join() } }
            assertEquals(listOf<WipeSupportStatus?>(null), failures)
        } finally {
            scope.cancel()
            io.close()
        }
    }

    @Test
    fun `stop cancels in flight refresh and suppresses late result`() {
        val io = IoFixture()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val started = CountDownLatch(1)
            val release = CountDownLatch(1)
            val evaluations = AtomicInteger(0)
            val delivered = AtomicInteger(0)
            val refresh = WipeStatusRefresh(io.dispatcher) {
                started.countDown()
                release.await(5, TimeUnit.SECONDS)
                evaluations.incrementAndGet()
                WipeSupportStatus(true, WipeSupport.TIER_OWN_DATA_ONLY, "late")
            }
            val coordinator = TileStatusRefreshCoordinator(refresh) { delivered.incrementAndGet() }

            val job = coordinator.start(scope)!!
            assertTrue(started.await(5, TimeUnit.SECONDS))
            coordinator.stop()
            assertFalse(coordinator.canApply())
            release.countDown()
            runBlocking { withTimeout(5_000) { job.join() } }

            assertEquals(1, evaluations.get())
            assertEquals(0, delivered.get())
        } finally {
            scope.cancel()
            io.close()
        }
    }

    @Test
    fun `restart cancels previous refresh and only latest result applies`() {
        val io = IoFixture()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val firstStarted = CountDownLatch(1)
            val releaseFirst = CountDownLatch(1)
            val evaluations = AtomicInteger(0)
            val delivered = mutableListOf<WipeSupportStatus?>()
            val refresh = WipeStatusRefresh(io.dispatcher) {
                if (evaluations.incrementAndGet() == 1) {
                    firstStarted.countDown()
                    releaseFirst.await(5, TimeUnit.SECONDS)
                    WipeSupportStatus(true, WipeSupport.TIER_OWN_DATA_ONLY, "stale")
                } else {
                    WipeSupportStatus(true, WipeSupport.TIER_FULL_RESET, "fresh")
                }
            }
            val coordinator = TileStatusRefreshCoordinator(refresh) { delivered += it }

            val firstJob = coordinator.start(scope)!!
            assertTrue(firstStarted.await(5, TimeUnit.SECONDS))
            val secondJob = coordinator.start(scope)!!
            releaseFirst.countDown()
            runBlocking {
                withTimeout(5_000) {
                    firstJob.join()
                    secondJob.join()
                }
            }

            assertEquals(2, evaluations.get())
            assertEquals(
                listOf<WipeSupportStatus?>(
                    WipeSupportStatus(true, WipeSupport.TIER_FULL_RESET, "fresh"),
                ),
                delivered,
            )
        } finally {
            scope.cancel()
            io.close()
        }
    }

    @Test
    fun `destroy suppresses new refreshes and late delivery`() {
        val io = IoFixture()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val started = CountDownLatch(1)
            val release = CountDownLatch(1)
            val evaluations = AtomicInteger(0)
            val delivered = AtomicInteger(0)
            val refresh = WipeStatusRefresh(io.dispatcher) {
                started.countDown()
                release.await(5, TimeUnit.SECONDS)
                evaluations.incrementAndGet()
                WipeSupportStatus(true, WipeSupport.TIER_OWN_DATA_ONLY, "late")
            }
            val coordinator = TileStatusRefreshCoordinator(refresh) { delivered.incrementAndGet() }

            val job = coordinator.start(scope)!!
            assertTrue(started.await(5, TimeUnit.SECONDS))
            coordinator.destroy()
            release.countDown()
            runBlocking { withTimeout(5_000) { job.join() } }

            assertFalse(coordinator.canApply())
            assertNull(coordinator.start(scope))
            assertEquals(1, evaluations.get())
            assertEquals(0, delivered.get())
        } finally {
            scope.cancel()
            io.close()
        }
    }

    @Test
    fun `static guard wires tile lifecycle to coordinator cancellation and null tile check`() {
        val repoRoot = generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "app/src/main/java/me/lucky/wasted").isDirectory }
            ?: error("Could not locate repository root from ${File("").absolutePath}")
        val tileService = File(
            repoRoot,
            "app/src/main/java/me/lucky/wasted/trigger/tile/TileService.kt",
        ).readText()
        val coordinator = File(
            repoRoot,
            "app/src/main/java/me/lucky/wasted/trigger/tile/TileStatusRefreshCoordinator.kt",
        ).readText()

        assertTrue(tileService.contains("TileStatusRefreshCoordinator"))
        assertTrue(tileService.contains("override fun onStopListening()"))
        assertTrue(tileService.contains("statusCoordinator.stop()"))
        assertTrue(tileService.contains("statusCoordinator.destroy()"))
        assertTrue(tileService.contains("if (!statusCoordinator.canApply()) return"))
        assertTrue(tileService.contains("val tile = qsTile ?: return"))
        assertTrue(coordinator.contains("job?.cancel()"))
        assertTrue(coordinator.contains("token != generation"))
    }
}
