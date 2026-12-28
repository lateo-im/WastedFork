package me.lucky.wasted.admin.wipe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShizukuWipeBackendTest {

    private class FakePort(
        var running: Boolean = true,
        var permission: Boolean = true,
        var connected: Boolean = true,
        var packages: List<String> = listOf("com.example.alpha", "com.example.beta"),
    ) : ShizukuPort {
        val commands = mutableListOf<String>()
        var packagesCalls = 0
            private set
        var packagesFailure: Throwable? = null
        var failedCommands: Set<String> = emptySet()
        var throwingCommands: Set<String> = emptySet()
        var commandFailureMessage: String? = "command failed"

        override fun isRunning(): Boolean = running
        override fun hasPermission(): Boolean = permission
        override fun isShellConnected(): Boolean = connected

        override fun userPackages(): List<String> {
            packagesCalls++
            packagesFailure?.let { throw it }
            return packages
        }

        override fun execute(command: String): ShizukuCommandResult {
            commands += command
            if (command in throwingCommands) throw RuntimeException("transport failed")
            if (command in failedCommands) {
                return ShizukuCommandResult(false, commandFailureMessage)
            }
            return ShizukuCommandResult(true)
        }
    }

    @Test
    fun `not running is not applicable with zero shell calls`() {
        val port = FakePort(running = false)
        val backend = ShizukuWipeBackend(port)

        assertEquals(WipeAvailability.UNAVAILABLE, backend.readiness())
        val result = backend.attempt()

        assertEquals(WipeOutcome.NOT_APPLICABLE, result.outcome)
        assertTrue(port.commands.isEmpty())
        assertEquals(0, port.packagesCalls)
    }

    @Test
    fun `missing permission is not applicable with zero shell calls`() {
        val port = FakePort(permission = false)
        val backend = ShizukuWipeBackend(port)

        assertEquals(WipeAvailability.UNAVAILABLE, backend.readiness())
        val result = backend.attempt()

        assertEquals(WipeOutcome.NOT_APPLICABLE, result.outcome)
        assertTrue(port.commands.isEmpty())
        assertEquals(0, port.packagesCalls)
    }

    @Test
    fun `disconnected shell is not applicable with zero shell calls`() {
        val port = FakePort(connected = false)
        val backend = ShizukuWipeBackend(port)

        assertEquals(WipeAvailability.UNAVAILABLE, backend.readiness())
        val result = backend.attempt()

        assertEquals(WipeOutcome.NOT_APPLICABLE, result.outcome)
        assertTrue(port.commands.isEmpty())
        assertEquals(0, port.packagesCalls)
    }

    @Test
    fun `ready backend trims then clears each package and reports completed`() {
        val port = FakePort()
        val backend = ShizukuWipeBackend(port)

        assertEquals(WipeAvailability.READY, backend.readiness())
        assertTrue(port.commands.isEmpty())
        assertEquals(0, port.packagesCalls)

        val result = backend.attempt()

        assertEquals(WipeOutcome.COMPLETED, result.outcome)
        assertEquals(
            listOf(
                "sm fstrim",
                "pm clear com.example.alpha",
                "pm clear com.example.beta",
            ),
            port.commands,
        )
        assertFalse(port.commands.any { it.contains("&") })
    }

    @Test
    fun `trim failure alone still reports partial completion when packages succeed`() {
        val port = FakePort().apply {
            failedCommands = setOf("sm fstrim")
        }
        val backend = ShizukuWipeBackend(port)

        val result = backend.attempt()

        assertEquals(WipeOutcome.COMPLETED, result.outcome)
        assertTrue(result.message!!.contains("TRIM"))
        assertEquals(
            listOf(
                "sm fstrim",
                "pm clear com.example.alpha",
                "pm clear com.example.beta",
            ),
            port.commands,
        )
    }

    @Test
    fun `single package failure continues to later packages and reports partial errors`() {
        val port = FakePort().apply {
            failedCommands = setOf("pm clear com.example.alpha")
        }
        val backend = ShizukuWipeBackend(port)

        val result = backend.attempt()

        assertEquals(WipeOutcome.COMPLETED, result.outcome)
        assertTrue(result.message!!.contains("com.example.alpha"))
        assertEquals(
            listOf(
                "sm fstrim",
                "pm clear com.example.alpha",
                "pm clear com.example.beta",
            ),
            port.commands,
        )
    }

    @Test
    fun `all command failures return failed without silent success`() {
        val port = FakePort(packages = listOf("com.example.alpha")).apply {
            failedCommands = setOf(
                "sm fstrim",
                "pm clear com.example.alpha",
            )
        }
        val backend = ShizukuWipeBackend(port)

        val result = backend.attempt()

        assertEquals(WipeOutcome.FAILED, result.outcome)
        assertTrue(result.message!!.contains("TRIM"))
        assertTrue(result.message!!.contains("com.example.alpha"))
        assertEquals(2, port.commands.size)
    }

    @Test
    fun `command exceptions are isolated and all commands still attempted`() {
        val port = FakePort().apply {
            throwingCommands = setOf(
                "sm fstrim",
                "pm clear com.example.alpha",
                "pm clear com.example.beta",
            )
        }
        val backend = ShizukuWipeBackend(port)

        val result = backend.attempt()

        assertEquals(WipeOutcome.FAILED, result.outcome)
        assertEquals(3, port.commands.size)
        assertTrue(result.message!!.contains("transport failed"))
    }

    @Test
    fun `package enumeration failure after trim success reports partial completion`() {
        val port = FakePort().apply {
            packagesFailure = RuntimeException("pm list failed")
        }
        val backend = ShizukuWipeBackend(port)

        val result = backend.attempt()

        assertEquals(WipeOutcome.COMPLETED, result.outcome)
        assertEquals(listOf("sm fstrim"), port.commands)
        assertTrue(result.message!!.contains("enumeration"))
    }

    @Test
    fun `package enumeration failure with trim failure returns failed`() {
        val port = FakePort().apply {
            packagesFailure = RuntimeException("pm list failed")
            failedCommands = setOf("sm fstrim")
        }
        val backend = ShizukuWipeBackend(port)

        val result = backend.attempt()

        assertEquals(WipeOutcome.FAILED, result.outcome)
        assertEquals(listOf("sm fstrim"), port.commands)
        assertTrue(result.message!!.contains("TRIM"))
        assertTrue(result.message!!.contains("enumeration"))
    }

    @Test
    fun `no user packages with successful trim completes`() {
        val port = FakePort(packages = emptyList())
        val backend = ShizukuWipeBackend(port)

        val result = backend.attempt()

        assertEquals(WipeOutcome.COMPLETED, result.outcome)
        assertEquals(listOf("sm fstrim"), port.commands)
    }
}
