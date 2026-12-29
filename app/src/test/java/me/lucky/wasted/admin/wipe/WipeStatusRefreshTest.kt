package me.lucky.wasted.admin.wipe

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

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test

class WipeStatusRefreshTest {

    @Test
    fun `support and tier are evaluated once off the caller thread and reused`() {
        val callerThread = Thread.currentThread()
        val ioExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "status-io").apply { isDaemon = true }
        }
        val ioDispatcher = ioExecutor.asCoroutineDispatcher()
        try {
            val doBackend = FakeWipeBackend(
                DeviceOwnerWipeBackend.ID,
                WipeCapability.FULL_RESET,
                availability = WipeAvailability.UNAVAILABLE,
            )
            val shizuku = FakeWipeBackend(
                ShizukuWipeBackend.ID,
                WipeCapability.BEST_EFFORT,
                availability = WipeAvailability.READY,
            )
            val manual = FakeWipeBackend(
                ManualWipeBackend.ID,
                WipeCapability.BEST_EFFORT,
                availability = WipeAvailability.READY,
            )
            var factoryCalls = 0
            var evaluateThread: Thread? = null
            val provider = WipeStatusProvider(
                createBackends = {
                    factoryCalls++
                    evaluateThread = Thread.currentThread()
                    listOf(doBackend, shizuku, manual)
                },
                hasExternalStoragePermission = { false },
            )
            val refresh = WipeStatusRefresh(ioDispatcher) { provider.snapshot() }

            val snapshot = runBlocking { refresh.load() }

            assertNotSame(callerThread, evaluateThread)
            val evaluateName = evaluateThread!!.name
            assertTrue(
                "expected evaluation on status-io thread, got $evaluateName",
                evaluateName.startsWith("status-io"),
            )
            assertEquals(1, factoryCalls)
            assertEquals(1, doBackend.readinessCalls)
            assertEquals(1, shizuku.readinessCalls)
            assertEquals(1, manual.readinessCalls)
            assertEquals(0, doBackend.attemptCalls)
            assertEquals(0, shizuku.attemptCalls)
            assertEquals(0, manual.attemptCalls)
            assertTrue(snapshot.isSupported)
            assertEquals(WipeSupport.TIER_STRONG_BEST_EFFORT, snapshot.tier)

            val homeVisible = WipeStatusPresentation.showProtectionCard(true, snapshot)
            val homeTier = WipeStatusPresentation.protectionTier(snapshot)
            val tileAvailable = WipeStatusPresentation.tileAvailable(true, snapshot)
            assertTrue(homeVisible)
            assertEquals(WipeSupport.TIER_STRONG_BEST_EFFORT, homeTier)
            assertTrue(tileAvailable)
            assertFalse(WipeStatusPresentation.showProtectionCard(false, snapshot))
            assertFalse(WipeStatusPresentation.tileAvailable(false, snapshot))
        } finally {
            ioDispatcher.close()
            ioExecutor.shutdownNow()
        }
    }

    @Test
    fun `launchInto delivers on the lifecycle scope dispatcher while evaluation stays on io`() {
        val uiExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "ui-main").apply { isDaemon = true }
        }
        val ioExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "status-io").apply { isDaemon = true }
        }
        val uiDispatcher = uiExecutor.asCoroutineDispatcher()
        val ioDispatcher = ioExecutor.asCoroutineDispatcher()
        try {
            var evaluateThread: Thread? = null
            val refresh = WipeStatusRefresh(ioDispatcher) {
                evaluateThread = Thread.currentThread()
                WipeSupportStatus(true, WipeSupport.TIER_FULL_RESET, "ready")
            }
            val deliveredLatch = CountDownLatch(1)
            var callbackThread: Thread? = null
            var delivered: WipeSupportStatus? = null
            val scope = CoroutineScope(SupervisorJob() + uiDispatcher)

            val job = refresh.launchInto(scope) { result ->
                callbackThread = Thread.currentThread()
                delivered = result.getOrNull()
                deliveredLatch.countDown()
            }

            assertTrue(deliveredLatch.await(5, TimeUnit.SECONDS))
            runBlocking { withTimeout(5_000) { job.join() } }
            assertEquals("status-io", evaluateThread!!.name)
            assertEquals("ui-main", callbackThread!!.name)
            assertEquals(WipeSupport.TIER_FULL_RESET, delivered!!.tier)
            assertTrue(delivered!!.isSupported)
            scope.cancel()
        } finally {
            ioDispatcher.close()
            uiDispatcher.close()
            ioExecutor.shutdownNow()
            uiExecutor.shutdownNow()
        }
    }

    @Test
    fun `cancelled lifecycle refresh suppresses result delivery`() {
        val ioExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "status-io").apply { isDaemon = true }
        }
        val ioDispatcher = ioExecutor.asCoroutineDispatcher()
        try {
            val started = CountDownLatch(1)
            val release = CountDownLatch(1)
            val evaluations = AtomicInteger(0)
            val refresh = WipeStatusRefresh(ioDispatcher) {
                started.countDown()
                release.await(5, TimeUnit.SECONDS)
                evaluations.incrementAndGet()
                WipeSupportStatus(true, WipeSupport.TIER_OWN_DATA_ONLY, "late")
            }
            val delivered = AtomicInteger(0)
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

            val job = refresh.launchInto(scope) { delivered.incrementAndGet() }
            assertTrue(started.await(5, TimeUnit.SECONDS))
            job.cancel()
            release.countDown()
            runBlocking { withTimeout(5_000) { job.join() } }

            assertEquals(1, evaluations.get())
            assertEquals(0, delivered.get())
        } finally {
            ioDispatcher.close()
            ioExecutor.shutdownNow()
        }
    }

    @Test
    fun `evaluation failure is contained and presentation falls back to unavailable`() {
        val ioExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "status-io").apply { isDaemon = true }
        }
        val ioDispatcher = ioExecutor.asCoroutineDispatcher()
        try {
            val refresh = WipeStatusRefresh(ioDispatcher) {
                throw IllegalStateException("status query failed")
            }
            val failure = runBlocking { runCatching { refresh.load() }.exceptionOrNull() }

            assertTrue(failure is IllegalStateException)
            assertFalse(WipeStatusPresentation.showProtectionCard(true, null))
            assertFalse(WipeStatusPresentation.tileAvailable(true, null))
            assertEquals(WipeSupport.TIER_OWN_DATA_ONLY, WipeStatusPresentation.protectionTier(null))
        } finally {
            ioDispatcher.close()
            ioExecutor.shutdownNow()
        }
    }

    @Test
    fun `static guard keeps Home and tile on the async shared snapshot path`() {
        val repoRoot = generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "app/src/main/java/me/lucky/wasted").isDirectory }
            ?: error("Could not locate repository root from ${File("").absolutePath}")
        val mainFragment = File(
            repoRoot,
            "app/src/main/java/me/lucky/wasted/fragment/MainFragment.kt",
        ).readText()
        val tileService = File(
            repoRoot,
            "app/src/main/java/me/lucky/wasted/trigger/tile/TileService.kt",
        ).readText()
        val adminManager = File(
            repoRoot,
            "app/src/main/java/me/lucky/wasted/admin/DeviceAdminManager.kt",
        ).readText()

        assertTrue(mainFragment.contains("WipeStatusRefresh"))
        assertTrue(mainFragment.contains("getWipeStatusSnapshot()"))
        assertTrue(mainFragment.contains("WipeStatusPresentation.showProtectionCard"))
        assertTrue(mainFragment.contains("protectionRefreshJob?.cancel()"))
        assertFalse(mainFragment.contains("getResetSupport()"))
        assertFalse(mainFragment.contains("getProtectionTier()"))

        assertTrue(tileService.contains("WipeStatusRefresh"))
        assertTrue(tileService.contains("getWipeStatusSnapshot()"))
        assertTrue(tileService.contains("WipeStatusPresentation.tileAvailable"))
        assertTrue(tileService.contains("override fun onStopListening()"))
        assertTrue(tileService.contains("statusCoordinator.stop()"))
        assertTrue(tileService.contains("statusCoordinator.destroy()"))
        assertTrue(tileService.contains("val tile = qsTile ?: return"))
        assertTrue(tileService.contains("tileScope.cancel()"))
        assertFalse(tileService.contains("getResetSupport()"))

        assertTrue(adminManager.contains("fun getWipeStatusSnapshot(): WipeSupportStatus"))
        assertTrue(adminManager.contains("fun getResetSupport()"))
        assertTrue(adminManager.contains("fun getProtectionTier(): Int = getWipeStatusSnapshot().tier"))
    }
}
