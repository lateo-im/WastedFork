package me.lucky.wasted.admin.wipe

import me.lucky.wasted.admin.privilege.PrivilegedShell
import me.lucky.wasted.admin.privilege.ShellReadiness
import me.lucky.wasted.admin.privilege.ShellResult
import me.lucky.wasted.admin.privilege.WipeShellCommands

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShizukuWipeBackendTest {

    private class FakeShell(
        var readiness: ShellReadiness = ShellReadiness.READY,
    ) : PrivilegedShell {
        var readinessFailure: Throwable? = null
        var handler: (List<String>, Long) -> ShellResult = { _, _ -> ShellResult(exitCode = 0) }
        val commands = mutableListOf<List<String>>()
        val timeouts = mutableListOf<Long>()

        override fun readiness(): ShellReadiness {
            readinessFailure?.let { throw it }
            return readiness
        }

        override fun execute(argv: List<String>, timeoutMs: Long): ShellResult {
            commands += argv
            timeouts += timeoutMs
            return handler(argv, timeoutMs)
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
                stdout = buildString {
                    append("Users:\n")
                    for (userId in users) {
                        append("\tUserInfo{").append(userId).append(":User:13} running\n")
                    }
                },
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
        shell: FakeShell,
        ownPackageName: String = "me.lucky.wasted",
        currentUserId: Int = 0,
        sdkInt: Int = 34,
    ) = ShizukuWipeBackend(
        shell = shell,
        ownPackageName = ownPackageName,
        currentUserId = currentUserId,
        sdkInt = sdkInt,
    )

    @Test
    fun `not running is not applicable with zero shell calls`() {
        val shell = FakeShell(readiness = ShellReadiness.SHIZUKU_NOT_RUNNING)
        shell.handler = defaultHandler()
        val backend = backend(shell)

        assertEquals(WipeAvailability.UNAVAILABLE, backend.readiness())
        val result = backend.attempt()

        assertEquals(WipeOutcome.NOT_APPLICABLE, result.outcome)
        assertTrue(shell.commands.isEmpty())
    }

    @Test
    fun `missing permission is not applicable with zero shell calls`() {
        val shell = FakeShell(readiness = ShellReadiness.SHIZUKU_PERMISSION_MISSING)
        val backend = backend(shell)

        assertEquals(WipeAvailability.UNAVAILABLE, backend.readiness())
        val result = backend.attempt()

        assertEquals(WipeOutcome.NOT_APPLICABLE, result.outcome)
        assertTrue(shell.commands.isEmpty())
    }

    @Test
    fun `disconnected shell is not applicable with zero shell calls`() {
        val shell = FakeShell(readiness = ShellReadiness.SHELL_NOT_CONNECTED)
        val backend = backend(shell)

        assertEquals(WipeAvailability.UNAVAILABLE, backend.readiness())
        val result = backend.attempt()

        assertEquals(WipeOutcome.NOT_APPLICABLE, result.outcome)
        assertTrue(shell.commands.isEmpty())
    }

    @Test
    fun `generic unavailable shell readiness is not applicable with zero shell calls`() {
        val shell = FakeShell(readiness = ShellReadiness.UNAVAILABLE)
        val backend = backend(shell)

        assertEquals(WipeAvailability.UNAVAILABLE, backend.readiness())
        val result = backend.attempt()

        assertEquals(WipeOutcome.NOT_APPLICABLE, result.outcome)
        assertTrue(shell.commands.isEmpty())
    }

    @Test
    fun `readiness exception is not applicable with zero shell calls`() {
        val shell = FakeShell().apply {
            readinessFailure = IllegalStateException("binder died")
        }
        val backend = backend(shell)

        assertEquals(WipeAvailability.UNAVAILABLE, backend.readiness())
        val result = backend.attempt()

        assertEquals(WipeOutcome.NOT_APPLICABLE, result.outcome)
        assertTrue(shell.commands.isEmpty())
    }

    @Test
    fun `ready backend trims then clears packages for every user with argv and timeouts`() {
        val shell = FakeShell()
        shell.handler = defaultHandler(
            users = listOf(0, 10),
            packagesByUser = mapOf(
                0 to listOf("com.example.alpha", "com.example.beta", "me.lucky.wasted"),
                10 to listOf("com.example.alpha", "com.example.gamma"),
            ),
        )
        val backend = backend(shell, currentUserId = 0)

        assertEquals(WipeAvailability.READY, backend.readiness())
        assertTrue(shell.commands.isEmpty())

        val result = backend.attempt()

        assertEquals(WipeOutcome.COMPLETED, result.outcome)
        assertEquals(
            listOf(
                WipeShellCommands.trim(),
                WipeShellCommands.listUsers(),
                WipeShellCommands.listPackages(0),
                WipeShellCommands.clearPackage(0, "com.example.alpha"),
                WipeShellCommands.clearPackage(0, "com.example.beta"),
                WipeShellCommands.listPackages(10),
                WipeShellCommands.clearPackage(10, "com.example.alpha"),
                WipeShellCommands.clearPackage(10, "com.example.gamma"),
            ),
            shell.commands,
        )
        assertEquals(WipeShellCommands.TRIM_TIMEOUT_MS, shell.timeouts.first())
        assertTrue(shell.timeouts.all { it > 0L })
        assertTrue(shell.commands.flatten().none { it.contains("&") || it == "sh" || it == "-c" })
    }

    @Test
    fun `trim timeout is surfaced and later package clears still run`() {
        val shell = FakeShell()
        val base = defaultHandler()
        shell.handler = { argv, timeout ->
            if (argv == WipeShellCommands.trim()) {
                ShellResult(exitCode = null, timedOut = true)
            } else {
                base(argv, timeout)
            }
        }
        val backend = backend(shell)

        val result = backend.attempt()

        assertEquals(WipeOutcome.COMPLETED, result.outcome)
        assertTrue(result.message!!.contains("TRIM"))
        assertTrue(result.message!!.contains("timed out"))
        assertTrue(shell.commands.contains(WipeShellCommands.clearPackage(0, "com.example.alpha")))
        assertTrue(shell.commands.contains(WipeShellCommands.clearPackage(0, "com.example.beta")))
    }

    @Test
    fun `single package failure with exit code continues to later packages`() {
        val shell = FakeShell()
        val base = defaultHandler()
        shell.handler = { argv, timeout ->
            if (argv == WipeShellCommands.clearPackage(0, "com.example.alpha")) {
                ShellResult(exitCode = 1, stderr = "clear denied")
            } else {
                base(argv, timeout)
            }
        }
        val backend = backend(shell)

        val result = backend.attempt()

        assertEquals(WipeOutcome.COMPLETED, result.outcome)
        assertTrue(result.message!!.contains("com.example.alpha"))
        assertTrue(result.message!!.contains("exit code 1"))
        assertTrue(result.message!!.contains("clear denied"))
        assertTrue(shell.commands.contains(WipeShellCommands.clearPackage(0, "com.example.beta")))
    }

    @Test
    fun `all command failures return failed with exit codes without silent success`() {
        val shell = FakeShell()
        val base = defaultHandler()
        shell.handler = { argv, timeout ->
            if (argv == WipeShellCommands.trim() ||
                (argv.firstOrNull() == "pm" && argv.getOrNull(1) == "clear")
            ) {
                ShellResult(exitCode = 1, stderr = "denied")
            } else {
                base(argv, timeout)
            }
        }
        val backend = backend(shell)

        val result = backend.attempt()

        assertEquals(WipeOutcome.FAILED, result.outcome)
        assertTrue(result.message!!.contains("TRIM"))
        assertTrue(result.message!!.contains("exit code 1"))
        assertTrue(result.message!!.contains("com.example.alpha"))
        assertTrue(shell.commands.contains(WipeShellCommands.clearPackage(0, "com.example.beta")))
    }

    @Test
    fun `command exceptions are isolated and all commands still attempted`() {
        val shell = FakeShell()
        val base = defaultHandler()
        shell.handler = { argv, timeout ->
            if (argv == WipeShellCommands.trim() ||
                argv == WipeShellCommands.clearPackage(0, "com.example.alpha")
            ) {
                throw RuntimeException("transport failed")
            }
            base(argv, timeout)
        }
        val backend = backend(shell)

        val result = backend.attempt()

        assertEquals(WipeOutcome.COMPLETED, result.outcome)
        assertTrue(result.message!!.contains("transport failed"))
        assertTrue(shell.commands.contains(WipeShellCommands.clearPackage(0, "com.example.beta")))
    }

    @Test
    fun `all throwing commands return failed without escaping`() {
        val shell = FakeShell().apply {
            handler = { _, _ -> throw RuntimeException("transport dead") }
        }
        val backend = backend(shell)

        val result = backend.attempt()

        assertEquals(WipeOutcome.FAILED, result.outcome)
        assertTrue(result.message!!.contains("transport dead"))
        assertEquals(WipeShellCommands.trim(), shell.commands.first())
        assertTrue(shell.commands.any { it == WipeShellCommands.listUsers() })
    }

    @Test
    fun `package enumeration failure after trim success reports partial completion`() {
        val shell = FakeShell()
        val base = defaultHandler()
        shell.handler = { argv, timeout ->
            if (argv == WipeShellCommands.listPackages(0)) {
                ShellResult(exitCode = 2, stderr = "pm list failed")
            } else {
                base(argv, timeout)
            }
        }
        val backend = backend(shell)

        val result = backend.attempt()

        assertEquals(WipeOutcome.COMPLETED, result.outcome)
        assertTrue(result.message!!.contains("list packages"))
        assertTrue(result.message!!.contains("exit code 2"))
        assertEquals(
            listOf(
                WipeShellCommands.trim(),
                WipeShellCommands.listUsers(),
                WipeShellCommands.listPackages(0),
            ),
            shell.commands,
        )
    }

    @Test
    fun `user enumeration failure falls back to current user and still clears packages`() {
        val shell = FakeShell()
        val base = defaultHandler(
            packagesByUser = mapOf(7 to listOf("com.example.alpha")),
        )
        shell.handler = { argv, timeout ->
            if (argv == WipeShellCommands.listUsers()) {
                ShellResult(exitCode = 1, stderr = "users failed")
            } else {
                base(argv, timeout)
            }
        }
        val backend = backend(shell, currentUserId = 7)

        val result = backend.attempt()

        assertEquals(WipeOutcome.COMPLETED, result.outcome)
        assertTrue(shell.commands.contains(WipeShellCommands.listPackages(7)))
        assertTrue(shell.commands.contains(WipeShellCommands.clearPackage(7, "com.example.alpha")))
        assertTrue(result.message!!.contains("list users"))
    }

    @Test
    fun `no user packages with successful trim completes`() {
        val shell = FakeShell()
        shell.handler = defaultHandler(packagesByUser = mapOf(0 to emptyList()))
        val backend = backend(shell)

        val result = backend.attempt()

        assertEquals(WipeOutcome.COMPLETED, result.outcome)
        assertEquals(
            listOf(
                WipeShellCommands.trim(),
                WipeShellCommands.listUsers(),
                WipeShellCommands.listPackages(0),
            ),
            shell.commands,
        )
    }

    @Test
    fun `readiness never executes shell commands`() {
        val shell = FakeShell()
        val backend = backend(shell)

        assertEquals(WipeAvailability.READY, backend.readiness())
        assertTrue(shell.commands.isEmpty())
        assertFalse(shell.timeouts.isNotEmpty())
    }
}
