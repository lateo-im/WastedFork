package me.lucky.wasted.p2p

import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

import me.lucky.wasted.p2p.protocol.P2PResetCommandHandler

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class P2PLocalResetRunnerTest {

    @Test
    fun `explicit P2P local reset executes off main and delivers on the caller dispatcher`() {
        val ioExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "p2p-reset-io").apply { isDaemon = true }
        }
        val uiExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "p2p-ui-main").apply { isDaemon = true }
        }
        val ioDispatcher = ioExecutor.asCoroutineDispatcher()
        val uiDispatcher = uiExecutor.asCoroutineDispatcher()
        try {
            val scope = CoroutineScope(SupervisorJob() + uiDispatcher)
            val started = CountDownLatch(1)
            val delivered = CountDownLatch(1)
            var executeThread: Thread? = null
            var deliverThread: Thread? = null
            var deliveredMessage: String? = null
            val result = P2PResetCommandHandler.ExecutionResult(
                success = true,
                userMessage = "Device reset requested",
                ackStatus = "confirmed",
            )

            val job = scope.launch {
                P2PLocalResetRunner.runOffMain(
                    ioDispatcher = ioDispatcher,
                    isActive = { true },
                    execute = {
                        executeThread = Thread.currentThread()
                        started.countDown()
                        result
                    },
                ) { value ->
                    deliverThread = Thread.currentThread()
                    deliveredMessage = value.userMessage
                    delivered.countDown()
                }
            }

            assertTrue(started.await(5, TimeUnit.SECONDS))
            assertTrue(delivered.await(5, TimeUnit.SECONDS))
            runBlocking { withTimeout(5_000) { job.join() } }

            // Coroutine debug mode appends " @coroutine#N" to the worker thread name; assert the
            // configured prefix rather than an exact name so the test is stable on CI too.
            assertTrue(executeThread!!.name.startsWith("p2p-reset-io"))
            assertTrue(deliverThread!!.name.startsWith("p2p-ui-main"))
            assertEquals("Device reset requested", deliveredMessage)
            scope.cancel()
        } finally {
            ioDispatcher.close()
            uiDispatcher.close()
            ioExecutor.shutdownNow()
            uiExecutor.shutdownNow()
        }
    }

    @Test
    fun `detached fragment host suppresses UI delivery after reset ran off main`() = runBlocking {
        val ioExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "p2p-reset-io").apply { isDaemon = true }
        }
        val ioDispatcher = ioExecutor.asCoroutineDispatcher()
        try {
            val callerThread = Thread.currentThread()
            var executeThread: Thread? = null
            val executed = AtomicInteger(0)
            val delivered = AtomicInteger(0)
            val result = P2PResetCommandHandler.ExecutionResult(
                success = false,
                userMessage = "blocked",
                ackStatus = "debug_blocked",
            )

            P2PLocalResetRunner.runOffMain(
                ioDispatcher = ioDispatcher,
                isActive = { false },
                execute = {
                    executeThread = Thread.currentThread()
                    executed.incrementAndGet()
                    result
                },
                deliver = { delivered.incrementAndGet() },
            )

            assertEquals(1, executed.get())
            assertEquals(0, delivered.get())
            assertTrue(executeThread != null && executeThread !== callerThread)
            // Coroutine debug mode may append " @coroutine#N" to the worker thread name.
            assertTrue(executeThread!!.name.startsWith("p2p-reset-io"))
        } finally {
            ioDispatcher.close()
            ioExecutor.shutdownNow()
        }
    }

    @Test
    fun `static guard keeps P2P local reset off-main and lifecycle-gated`() {
        val repoRoot = generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "app/src/main/java/me/lucky/wasted").isDirectory }
            ?: error("Could not locate repository root from ${File("").absolutePath}")
        val fragment = File(
            repoRoot,
            "app/src/main/java/me/lucky/wasted/p2p/P2PNetworkFragment.kt",
        ).readText()
        val controlManager = File(
            repoRoot,
            "app/src/main/java/me/lucky/wasted/p2p/protocol/RemoteControlManager.kt",
        ).readText()

        assertTrue(fragment.contains("setPositiveButton(R.string.ui_action_reset)"))
        assertTrue(fragment.contains("runLocalReset()"))
        assertTrue(fragment.contains("P2PLocalResetRunner.runOffMain("))
        assertTrue(fragment.contains("isActive = { isAdded && view != null }"))
        assertTrue(fragment.contains(".remoteControlManager.executeLocalReset()"))
        assertTrue(fragment.contains("showMessage(result.userMessage)"))
        assertTrue(
            fragment.indexOf("P2PLocalResetRunner.runOffMain(") <
                fragment.indexOf(".remoteControlManager.executeLocalReset()"),
        )
        assertTrue(fragment.indexOf("isAdded && view != null") <
            fragment.indexOf("showMessage(result.userMessage)"))
        assertTrue(controlManager.contains("fun executeLocalReset()"))
    }
}
