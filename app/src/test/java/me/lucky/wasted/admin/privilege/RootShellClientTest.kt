package me.lucky.wasted.admin.privilege

import java.util.concurrent.atomic.AtomicInteger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RootShellClientTest {

    private class FakeSession(
        var sessionUid: Int = 0,
    ) : RootShellSession {
        var uidFailure: Throwable? = null
        var executeFailure: Throwable? = null
        val commands = mutableListOf<List<String>>()

        override val uid: Int
            get() {
                uidFailure?.let { throw it }
                return sessionUid
            }

        override fun execute(argv: Array<out String>?, timeoutMs: Long): ShellResult {
            argv?.let { commands += it.toList() }
            executeFailure?.let { throw it }
            return ShellResult(exitCode = 0, stdout = "ok")
        }
    }

    private class FakeBinder : RootShellBinder {
        var bindCalls = 0
        var unbindCalls = 0
        var bindFailure: Throwable? = null
        var bindAction: ((RootShellBindListener) -> Unit)? = null
        var listener: RootShellBindListener? = null

        override fun bind(listener: RootShellBindListener): RootShellConnection {
            bindCalls++
            this.listener = listener
            bindFailure?.let { throw it }
            val handle = RootShellConnection { unbindCalls++ }
            bindAction?.invoke(listener)
            return handle
        }
    }

    private fun client(
        binder: FakeBinder,
        granted: () -> Boolean = { true },
        bindTimeoutMs: Long = 200L,
    ) = RootShellClient(
        binder = binder,
        rootGrantedCheck = granted,
        bindTimeoutMs = bindTimeoutMs,
    )

    private fun connectSession(binder: FakeBinder, session: FakeSession) {
        binder.bindAction = { listener -> listener.onConnected(session) }
    }

    @Test
    fun `readiness is non prompting and never binds or runs commands`() {
        val binder = FakeBinder()
        val session = FakeSession()
        val grantChecks = AtomicInteger(0)
        val client = client(binder, granted = {
            grantChecks.incrementAndGet()
            true
        })

        repeat(3) {
            assertEquals(RootReadiness.READY, client.rootReadiness())
        }

        assertEquals(0, binder.bindCalls)
        assertTrue(session.commands.isEmpty())
        assertTrue(grantChecks.get() >= 3)
    }

    @Test
    fun `ungranted root is not granted and does not bind`() {
        val binder = FakeBinder()
        val client = client(binder, granted = { false })

        assertEquals(RootReadiness.NOT_GRANTED, client.rootReadiness())
        val result = client.execute(listOf("id"), 1_000)

        assertFalse(result.isProcessSuccess)
        assertTrue(result.processError!!.contains("not been granted"))
        assertEquals(0, binder.bindCalls)
    }

    @Test
    fun `bind failure returns unavailable and stays unavailable until reset`() {
        val binder = FakeBinder().apply {
            bindFailure = IllegalStateException("bind exploded")
        }
        val client = client(binder)

        val result = client.execute(listOf("id"), 1_000)

        assertFalse(result.isProcessSuccess)
        assertTrue(result.processError!!.contains("bind failed"))
        assertTrue(result.processError.contains("bind exploded"))
        assertEquals(RootReadiness.UNAVAILABLE, client.rootReadiness())
        assertEquals(RootReadiness.UNAVAILABLE, client.rootReadiness())
        assertEquals(1, binder.bindCalls)
    }

    @Test
    fun `asynchronous bind failure returns unavailable`() {
        val binder = FakeBinder().apply {
            bindAction = { listener ->
                listener.onBindFailed(IllegalStateException("binder refused"))
            }
        }
        val client = client(binder)

        val result = client.execute(listOf("id"), 1_000)

        assertFalse(result.isProcessSuccess)
        assertTrue(result.processError!!.contains("connection failed"))
        assertTrue(result.processError.contains("binder refused"))
        assertEquals(RootReadiness.UNAVAILABLE, client.rootReadiness())
        assertEquals(1, binder.bindCalls)
    }

    @Test
    fun `bind timeout returns unavailable unbinds and ignores late connect`() {
        val binder = FakeBinder()
        val client = client(binder, bindTimeoutMs = 50L)

        val result = client.execute(listOf("id"), 1_000)

        assertFalse(result.isProcessSuccess)
        assertTrue(result.processError!!.contains("timed out"))
        assertEquals(RootReadiness.UNAVAILABLE, client.rootReadiness())
        assertEquals(1, binder.unbindCalls)

        binder.listener!!.onConnected(FakeSession(0))
        assertEquals(RootReadiness.UNAVAILABLE, client.rootReadiness())
        assertEquals(1, binder.bindCalls)
        assertEquals(1, binder.unbindCalls)
    }

    @Test
    fun `disconnect marks readiness unavailable and rejects further commands until reset`() {
        val binder = FakeBinder()
        val first = FakeSession(0)
        connectSession(binder, first)
        val client = client(binder)

        val firstResult = client.execute(listOf("id"), 1_000)
        assertTrue(firstResult.isSuccess)
        assertEquals(RootReadiness.READY, client.rootReadiness())

        binder.listener!!.onDisconnected()

        assertEquals(RootReadiness.UNAVAILABLE, client.rootReadiness())
        val disconnectedResult = client.execute(listOf("id"), 1_000)
        assertFalse(disconnectedResult.isProcessSuccess)
        assertTrue(disconnectedResult.processError!!.contains("disconnected"))
        assertEquals(1, binder.bindCalls)
    }

    @Test
    fun `binding death marks readiness unavailable`() {
        val binder = FakeBinder()
        connectSession(binder, FakeSession(0))
        val client = client(binder)

        assertTrue(client.execute(listOf("id"), 1_000).isSuccess)
        assertEquals(RootReadiness.READY, client.rootReadiness())

        binder.listener!!.onBindingDied()

        assertEquals(RootReadiness.UNAVAILABLE, client.rootReadiness())
        val result = client.execute(listOf("id"), 1_000)
        assertFalse(result.isProcessSuccess)
        assertTrue(result.processError!!.contains("binding died"))
    }

    @Test
    fun `close unbinds resets error state and allows a fresh successful bind`() {
        val binder = FakeBinder()
        val first = FakeSession(0)
        connectSession(binder, first)
        val client = client(binder)

        assertTrue(client.execute(listOf("id"), 1_000).isSuccess)
        assertEquals(RootReadiness.READY, client.rootReadiness())

        binder.listener!!.onDisconnected()
        assertEquals(RootReadiness.UNAVAILABLE, client.rootReadiness())

        client.close()

        assertEquals(1, binder.unbindCalls)
        assertEquals(RootReadiness.READY, client.rootReadiness())
        val second = FakeSession(0)
        connectSession(binder, second)
        val result = client.execute(listOf("id"), 1_000)
        assertTrue(result.isSuccess)
        assertEquals(2, binder.bindCalls)
        assertEquals(RootReadiness.READY, client.rootReadiness())
    }

    @Test
    fun `retry resets error state and allows rebinding after failure`() {
        val binder = FakeBinder().apply {
            bindFailure = IllegalStateException("first bind failed")
        }
        val client = client(binder)

        assertFalse(client.execute(listOf("id"), 1_000).isProcessSuccess)
        assertEquals(RootReadiness.UNAVAILABLE, client.rootReadiness())

        binder.bindFailure = null
        val session = FakeSession(0)
        connectSession(binder, session)
        client.retry()

        assertEquals(RootReadiness.READY, client.rootReadiness())
        val result = client.execute(listOf("id"), 1_000)
        assertTrue(result.isSuccess)
        assertEquals(2, binder.bindCalls)
        assertEquals(RootReadiness.READY, client.rootReadiness())
    }

    @Test
    fun `retry after disconnect unbinds and reconnects`() {
        val binder = FakeBinder()
        connectSession(binder, FakeSession(0))
        val client = client(binder)

        assertTrue(client.execute(listOf("id"), 1_000).isSuccess)
        binder.listener!!.onDisconnected()
        assertEquals(RootReadiness.UNAVAILABLE, client.rootReadiness())

        client.retry()

        assertEquals(1, binder.unbindCalls)
        assertEquals(RootReadiness.READY, client.rootReadiness())
        connectSession(binder, FakeSession(0))
        assertTrue(client.execute(listOf("id"), 1_000).isSuccess)
        assertEquals(2, binder.bindCalls)
    }

    @Test
    fun `non root session is rejected and close resets the rejection`() {
        val binder = FakeBinder()
        connectSession(binder, FakeSession(2000))
        val client = client(binder)

        val result = client.execute(listOf("id"), 1_000)

        assertFalse(result.isProcessSuccess)
        assertTrue(result.processError!!.contains("UID 0"))
        assertEquals(RootReadiness.NOT_ROOT, client.rootReadiness())

        client.close()

        assertEquals(RootReadiness.READY, client.rootReadiness())
        connectSession(binder, FakeSession(0))
        assertTrue(client.execute(listOf("id"), 1_000).isSuccess)
        assertEquals(2, binder.bindCalls)
    }

    @Test
    fun `uid check failure marks readiness unavailable`() {
        val session = FakeSession(0)
        val binder = FakeBinder()
        connectSession(binder, session)
        val client = client(binder)

        assertTrue(client.execute(listOf("id"), 1_000).isSuccess)
        session.uidFailure = IllegalStateException("binder dead")

        assertEquals(RootReadiness.UNAVAILABLE, client.rootReadiness())
        val result = client.execute(listOf("id"), 1_000)
        assertFalse(result.isProcessSuccess)
    }

    @Test
    fun `ipc failure marks readiness unavailable until close`() {
        val session = FakeSession(0).apply {
            executeFailure = IllegalStateException("ipc dead")
        }
        val binder = FakeBinder()
        connectSession(binder, session)
        val client = client(binder)

        val result = client.execute(listOf("id"), 1_000)

        assertFalse(result.isProcessSuccess)
        assertTrue(result.processError!!.contains("IPC failed"))
        assertEquals(RootReadiness.UNAVAILABLE, client.rootReadiness())
        client.close()
        assertEquals(RootReadiness.READY, client.rootReadiness())
    }
}
