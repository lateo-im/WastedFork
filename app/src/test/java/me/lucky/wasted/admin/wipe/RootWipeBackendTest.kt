package me.lucky.wasted.admin.wipe

import me.lucky.wasted.admin.privilege.RootPort
import me.lucky.wasted.admin.privilege.RootReadiness
import me.lucky.wasted.admin.privilege.ShellResult
import me.lucky.wasted.admin.privilege.WipeShellCommands

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RootWipeBackendTest {

    private class FakeRootPort(
        var readiness: RootReadiness = RootReadiness.READY,
    ) : RootPort {
        var readinessFailure: Throwable? = null
        var handler: (List<String>, Long) -> ShellResult = { _, _ -> ShellResult(exitCode = 0) }
        val commands = mutableListOf<List<String>>()
        val timeouts = mutableListOf<Long>()
        var closeCalls = 0
            private set

        override fun rootReadiness(): RootReadiness {
            readinessFailure?.let { throw it }
            return readiness
        }

        override fun execute(argv: List<String>, timeoutMs: Long): ShellResult {
            commands += argv
            timeouts += timeoutMs
            return handler(argv, timeoutMs)
        }

        override fun close() {
            closeCalls++
        }
    }

    private fun defaultHandler(
        users: List<Int> = listOf(0),
        packagesByUser: Map<Int, List<String>> = mapOf(
            0 to listOf("com.example.alpha", "com.example.beta", "me.lucky.wasted"),
        ),
    ): (List<String>, Long) -> ShellResult = { argv, _ ->
        when {
            argv == WipeShellCommands.trim() -> ShellResult(exitCode = 0)
            argv == WipeShellCommands.listUsers() -> ShellResult(
                exitCode = 0,
                stdout = users.joinToString("\n") { "UserInfo{$it:User:13} running" },
            )
            argv.size == 6 &&
                argv[0] == "pm" &&
                argv[1] == "list" &&
                argv[2] == "packages" -> {
                val userId = argv[5].toInt()
                ShellResult(
                    exitCode = 0,
                    stdout = packagesByUser[userId].orEmpty().joinToString("\n") { "package:$it" },
                )
            }
            else -> ShellResult(exitCode = 0)
        }
    }

    private fun backend(
        port: FakeRootPort,
        ownPackageName: String = "me.lucky.wasted",
        currentUserId: Int = 0,
        sdkInt: Int = 34,
    ) = RootWipeBackend(
        port = port,
        ownPackageName = ownPackageName,
        currentUserId = currentUserId,
        sdkInt = sdkInt,
    )

    @Test
    fun `root not already granted is not applicable with zero calls and no prompt`() {
        val port = FakeRootPort(RootReadiness.NOT_GRANTED)
        val backend = backend(port)

        assertEquals(WipeAvailability.UNAVAILABLE, backend.readiness())
        val result = backend.attempt()

        assertEquals(WipeOutcome.NOT_APPLICABLE, result.outcome)
        assertTrue(result.message!!.contains("not been granted"))
        assertTrue(port.commands.isEmpty())
        assertEquals(0, port.closeCalls)
    }

    @Test
    fun `non root service is rejected without destructive calls`() {
        val port = FakeRootPort(RootReadiness.NOT_ROOT)
        val backend = backend(port)

        assertEquals(WipeAvailability.UNAVAILABLE, backend.readiness())
        val result = backend.attempt()

        assertEquals(WipeOutcome.FAILED, result.outcome)
        assertTrue(result.message!!.contains("UID 0"))
        assertTrue(port.commands.isEmpty())
        assertEquals(0, port.closeCalls)
    }

    @Test
    fun `unavailable root readiness is failed without destructive calls`() {
        val port = FakeRootPort(RootReadiness.UNAVAILABLE)
        val backend = backend(port)

        val result = backend.attempt()

        assertEquals(WipeOutcome.FAILED, result.outcome)
        assertTrue(port.commands.isEmpty())
    }

    @Test
    fun `readiness exception is isolated and reports not applicable`() {
        val port = FakeRootPort().apply {
            readinessFailure = IllegalStateException("root check failed")
        }
        val backend = backend(port)

        assertEquals(WipeAvailability.UNAVAILABLE, backend.readiness())
        val result = backend.attempt()

        assertEquals(WipeOutcome.NOT_APPLICABLE, result.outcome)
        assertTrue(port.commands.isEmpty())
    }

    @Test
    fun `ready backend runs trim app clears and external storage cleanup per user`() {
        val port = FakeRootPort()
        port.handler = defaultHandler(
            users = listOf(0, 10),
            packagesByUser = mapOf(
                0 to listOf("com.example.alpha", "com.example.beta", "me.lucky.wasted"),
                10 to listOf("com.example.alpha"),
            ),
        )
        val backend = backend(port, sdkInt = 34)

        assertEquals(WipeAvailability.READY, backend.readiness())
        assertTrue(port.commands.isEmpty())

        val result = backend.attempt()

        assertEquals(WipeOutcome.COMPLETED, result.outcome)
        assertEquals(WipeShellCommands.trim(), port.commands.first())
        assertEquals(
            listOf(
                WipeShellCommands.trim(),
                WipeShellCommands.listUsers(),
                WipeShellCommands.listPackages(0),
                WipeShellCommands.clearPackage(0, "com.example.alpha"),
                WipeShellCommands.clearPackage(0, "com.example.beta"),
                WipeShellCommands.deleteExternalStorage(0, 34),
                WipeShellCommands.listPackages(10),
                WipeShellCommands.clearPackage(10, "com.example.alpha"),
                WipeShellCommands.deleteExternalStorage(10, 34),
            ),
            port.commands,
        )
        assertEquals(WipeShellCommands.TRIM_TIMEOUT_MS, port.timeouts.first())
        assertTrue(port.commands.flatten().none { it.contains("&") })
        assertEquals(1, port.closeCalls)
    }

    @Test
    fun `per operation failures and timeouts continue and are reported`() {
        val port = FakeRootPort()
        val base = defaultHandler()
        port.handler = { argv, timeout ->
            when (argv) {
                WipeShellCommands.clearPackage(0, "com.example.alpha") ->
                    ShellResult(exitCode = 1, stderr = "clear failed")
                WipeShellCommands.deleteExternalStorage(0, 34) ->
                    ShellResult(exitCode = null, timedOut = true)
                else -> base(argv, timeout)
            }
        }
        val backend = backend(port, sdkInt = 34)

        val result = backend.attempt()

        assertEquals(WipeOutcome.COMPLETED, result.outcome)
        assertTrue(result.message!!.contains("com.example.alpha"))
        assertTrue(result.message!!.contains("exit code 1"))
        assertTrue(result.message!!.contains("external storage"))
        assertTrue(result.message!!.contains("timed out"))
        assertTrue(port.commands.contains(WipeShellCommands.clearPackage(0, "com.example.beta")))
        assertEquals(1, port.closeCalls)
    }

    @Test
    fun `all root operations failing returns failed and closes port`() {
        val port = FakeRootPort()
        val base = defaultHandler()
        port.handler = { argv, timeout ->
            if (argv == WipeShellCommands.trim() ||
                argv.firstOrNull() == "rm" ||
                (argv.firstOrNull() == "pm" && argv.getOrNull(1) == "clear")
            ) {
                ShellResult(exitCode = 1, stderr = "denied")
            } else {
                base(argv, timeout)
            }
        }
        val backend = backend(port)

        val result = backend.attempt()

        assertEquals(WipeOutcome.FAILED, result.outcome)
        assertTrue(result.message!!.contains("TRIM"))
        assertTrue(result.message!!.contains("external storage"))
        assertTrue(port.commands.contains(WipeShellCommands.clearPackage(0, "com.example.beta")))
        assertEquals(1, port.closeCalls)
    }

    @Test
    fun `command exceptions are isolated and remaining operations continue`() {
        val port = FakeRootPort()
        val base = defaultHandler()
        port.handler = { argv, timeout ->
            if (argv == WipeShellCommands.clearPackage(0, "com.example.alpha")) {
                throw RuntimeException("root transport failed")
            }
            base(argv, timeout)
        }
        val backend = backend(port)

        val result = backend.attempt()

        assertEquals(WipeOutcome.COMPLETED, result.outcome)
        assertTrue(result.message!!.contains("root transport failed"))
        assertTrue(port.commands.contains(WipeShellCommands.clearPackage(0, "com.example.beta")))
        assertEquals(1, port.closeCalls)
    }

    @Test
    fun `forbidden command categories are never emitted and all commands pass root policy`() {
        val port = FakeRootPort()
        port.handler = defaultHandler(
            users = listOf(0, 10),
            packagesByUser = mapOf(
                0 to listOf("com.example.alpha"),
                10 to listOf("com.example.beta"),
            ),
        )
        val backend = backend(port, sdkInt = 34)

        assertEquals(WipeOutcome.COMPLETED, backend.attempt().outcome)

        val forbidden = listOf(
            "reboot",
            "recovery",
            "bootloader",
            "fastboot",
            "frp",
            "mkfs",
            "format",
            "fdisk",
            "parted",
            "setprop",
            "--wipe_data",
            "&",
        )
        val flat = port.commands.flatten().map { it.lowercase() }
        for (token in forbidden) {
            assertFalse(
                "forbidden token '$token' emitted in ${port.commands}",
                flat.any { arg -> arg.contains(token) },
            )
        }
        assertTrue(port.commands.none { it.firstOrNull() in setOf("sh", "su", "dd", "reboot") })
        assertTrue(flat.none { it == "-c" })
        assertTrue(port.commands.all { WipeShellCommands.rootPolicyViolation(it) == null })
    }

    @Test
    fun `readiness never executes root commands`() {
        val port = FakeRootPort()
        val backend = backend(port)

        assertEquals(WipeAvailability.READY, backend.readiness())
        assertTrue(port.commands.isEmpty())
        assertEquals(0, port.closeCalls)
    }
}
