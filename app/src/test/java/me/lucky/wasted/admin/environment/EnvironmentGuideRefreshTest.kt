package me.lucky.wasted.admin.environment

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
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test

class EnvironmentGuideRefreshTest {

    private fun assessment(sdkInt: Int = 34): EnvironmentAssessment =
        EnvironmentEvaluator.evaluate(EnvironmentSnapshot(sdkInt = sdkInt))

    @Test
    fun `load delegates to the probe loader exactly once`() {
        var calls = 0
        val expected = assessment(36)
        val refresh = EnvironmentGuideRefresh {
            calls++
            expected
        }

        val loaded = runBlocking { refresh.load() }

        assertEquals(1, calls)
        assertEquals(expected, loaded)
    }

    @Test
    fun `launchInto runs the loader on io and delivers on the lifecycle scope`() {
        val uiExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "ui-main").apply { isDaemon = true }
        }
        val ioExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "environment-io").apply { isDaemon = true }
        }
        val uiDispatcher = uiExecutor.asCoroutineDispatcher()
        val ioDispatcher = ioExecutor.asCoroutineDispatcher()
        try {
            var loaderThread: Thread? = null
            val refresh = EnvironmentGuideRefresh {
                withContext(ioDispatcher) {
                    loaderThread = Thread.currentThread()
                    assessment(34)
                }
            }
            val deliveredLatch = CountDownLatch(1)
            var callbackThread: Thread? = null
            var delivered: EnvironmentAssessment? = null
            val scope = CoroutineScope(SupervisorJob() + uiDispatcher)

            val job = refresh.launchInto(scope) { result ->
                callbackThread = Thread.currentThread()
                delivered = result.getOrNull()
                deliveredLatch.countDown()
            }

            assertTrue(deliveredLatch.await(5, TimeUnit.SECONDS))
            runBlocking { withTimeout(5_000) { job.join() } }
            assertEquals("environment-io", loaderThread!!.name)
            assertEquals("ui-main", callbackThread!!.name)
            assertEquals(34, delivered!!.snapshot.sdkInt)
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
            Thread(runnable, "environment-io").apply { isDaemon = true }
        }
        val ioDispatcher = ioExecutor.asCoroutineDispatcher()
        try {
            val started = CountDownLatch(1)
            val release = CountDownLatch(1)
            val evaluations = AtomicInteger(0)
            val refresh = EnvironmentGuideRefresh {
                started.countDown()
                release.await(5, TimeUnit.SECONDS)
                evaluations.incrementAndGet()
                assessment(33)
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
    fun `loader failure is contained as a failed result`() {
        val refresh = EnvironmentGuideRefresh {
            throw IllegalStateException("probe failed")
        }
        var failure: Throwable? = null
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val latch = CountDownLatch(1)
        val job = refresh.launchInto(scope) { result ->
            failure = result.exceptionOrNull()
            latch.countDown()
        }
        assertTrue(latch.await(5, TimeUnit.SECONDS))
        runBlocking { withTimeout(5_000) { job.join() } }
        assertTrue(failure is IllegalStateException)
        assertTrue(failure!!.message!!.contains("probe failed"))
        scope.cancel()
    }

    @Test
    fun `main fragment wires probe evaluator presenter with lifecycle cancellation and safe delivery`() {
        val repoRoot = generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "app/src/main/java/me/lucky/wasted").isDirectory }
            ?: error("Could not locate repository root from ${File("").absolutePath}")
        val mainFragment = File(
            repoRoot,
            "app/src/main/java/me/lucky/wasted/fragment/MainFragment.kt",
        ).readText()

        assertTrue(mainFragment.contains("AndroidEnvironmentProbe"))
        assertTrue(mainFragment.contains("EnvironmentEvaluator.evaluate"))
        assertTrue(mainFragment.contains("EnvironmentGuidancePresenter.present"))
        assertTrue(mainFragment.contains("EnvironmentGuideRefresh"))
        assertTrue(mainFragment.contains("environmentRefreshJob?.cancel()"))
        assertTrue(mainFragment.contains("viewLifecycleOwner.lifecycleScope"))
        assertTrue(mainFragment.contains("AndroidEnvironmentProbe(ctx)"))
        assertTrue(mainFragment.contains("environmentProbe.load()"))
        assertTrue(mainFragment.contains("guideAdvisory.text = EnvironmentGuidancePresenter.ADVISORY_NOTE"))
        assertTrue(mainFragment.contains("EnvironmentGuidancePresenter.DEVICE_OWNER_PREFERRED_NOTE"))
        assertTrue(mainFragment.contains("if (!isAdded || view == null) return@launchInto"))

        val probeStart = mainFragment.indexOf("private val environmentProbe")
        val refreshPropStart = mainFragment.indexOf("private val environmentRefresh")
        val nextProp = mainFragment.indexOf("private var protectionRefreshJob")
        assertTrue(probeStart >= 0 && refreshPropStart > probeStart && nextProp > refreshPropStart)
        val probeBlock = mainFragment.substring(probeStart, nextProp)
        assertTrue(probeBlock.contains("EnvironmentGuideRefresh"))
        assertTrue(probeBlock.contains("EnvironmentEvaluator.evaluate(environmentProbe.load())"))
        for (token in listOf(
            "requestPermission",
            "requestRoot",
            "DeviceOwnerProvisioner",
            ".provision(",
            "requestFilesAccess",
            "wipeData",
        )) {
            assertFalse("Probe loader block must not contain '$token'", probeBlock.contains(token))
        }

        val refreshStart = mainFragment.indexOf("private fun refreshEnvironmentGuide()")
        val refreshEnd = mainFragment.indexOf("private fun applyEnvironmentGuidance", refreshStart)
        assertTrue(refreshStart >= 0 && refreshEnd > refreshStart)
        val refreshBlock = mainFragment.substring(refreshStart, refreshEnd)
        assertTrue(refreshBlock.contains("environmentRefresh.launchInto"))
        assertTrue(refreshBlock.contains("EnvironmentGuidancePresenter.present"))
        assertTrue(refreshBlock.contains("binding.guideError.visibility = View.VISIBLE"))
        for (token in listOf(
            "requestPermission",
            "requestRoot",
            "DeviceOwnerProvisioner",
            ".provision(",
            "requestFilesAccess",
        )) {
            assertFalse("Refresh block must not contain '$token'", refreshBlock.contains(token))
        }

        assertFalse(mainFragment.contains("toggle.isEnabled ="))
        assertFalse(mainFragment.contains("wipeData.isEnabled ="))
        assertFalse(mainFragment.contains("Debug Mode stays ON"))
        assertFalse(mainFragment.contains("getResetSupport()"))
        assertFalse(mainFragment.contains("getProtectionTier()"))
    }

    @Test
    fun `main and p2p fragments wire the environment guide consistently`() {
        val repoRoot = generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "app/src/main/java/me/lucky/wasted").isDirectory }
            ?: error("Could not locate repository root from ${File("").absolutePath}")
        val p2pFragment = File(
            repoRoot,
            "app/src/main/java/me/lucky/wasted/p2p/P2PNetworkFragment.kt",
        ).readText()
        assertTrue(p2pFragment.contains("AndroidEnvironmentProbe"))
        assertTrue(p2pFragment.contains("EnvironmentEvaluator.evaluate"))
        assertTrue(p2pFragment.contains("EnvironmentGuidancePresenter.present"))
        assertTrue(p2pFragment.contains("EnvironmentGuideRefresh"))
        assertTrue(p2pFragment.contains("environmentRefresh.launchInto"))
        assertTrue(p2pFragment.contains("p2pSetupRefreshJob?.cancel()"))
        assertTrue(p2pFragment.contains("EnvironmentGuidancePresenter.DEVICE_OWNER_SETUP_BRIDGE_NOTE"))
        assertTrue(p2pFragment.contains("openHomeScreen()"))
        assertTrue(p2pFragment.contains("EnvironmentGuideAction.NONE"))

        val refreshStart = p2pFragment.indexOf("fun refreshP2pSetupCard()")
        val refreshEnd = p2pFragment.indexOf("/** Show Device Owner setup in a bottom sheet dialog. */", refreshStart)
        assertTrue("Could not locate P2P setup refresh block", refreshStart >= 0 && refreshEnd > refreshStart)
        val refreshBlock = p2pFragment.substring(refreshStart, refreshEnd)
        assertTrue(refreshBlock.contains("environmentRefresh.launchInto"))
        assertTrue(refreshBlock.contains("p2pSetupRefreshJob?.cancel()"))
        assertTrue(refreshBlock.contains("if (!isAdded || view == null || _binding == null) return@launchInto"))
        assertFalse(
            "P2P refresh must not swallow cancellation/exceptions around the probe",
            refreshBlock.contains("catch (_: Throwable)") &&
                refreshBlock.substringBefore("EnvironmentGuidancePresenter.present")
                    .contains("catch (_: Throwable)"),
        )
        assertFalse(refreshBlock.contains("AndroidEnvironmentProbe(appCtx).load()"))
        assertFalse(refreshBlock.contains("viewLifecycleOwner.lifecycleScope.launch"))

        val environmentDir = File(
            repoRoot,
            "app/src/main/java/me/lucky/wasted/admin/environment",
        )
        val sources = environmentDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .toList()
        assertTrue(sources.any { it.name == "EnvironmentGuidancePresenter.kt" })
        assertTrue(sources.any { it.name == "EnvironmentGuideRefresh.kt" })
        for (file in sources) {
            val text = file.readText()
            for (token in listOf(
                "requestPermission",
                "requestRoot",
                "bindShell",
                "bindUserService",
                "unbindUserService",
                "Shizuku.bind",
                "RootService.bind",
                ".bind(",
                "removeActiveAdmin",
                "removeManagedProfile",
                "disablePackage",
                "DeviceOwnerProvisioner",
                ".provision(",
                "wipeData",
                "wipeDevice",
                "ResetExecutor",
                "WipeOrchestrator",
            )) {
                assertFalse(
                    "${file.name} must not contain '$token'",
                    text.contains(token),
                )
            }
        }
    }
}
