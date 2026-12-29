package me.lucky.wasted.shizuku

import java.io.File

import me.lucky.wasted.admin.privilege.ShellReadiness

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShizukuReadinessTest {

    private class Calls {
        var running = 0
        var permission = 0
        var connected = 0
    }

    @Test
    fun `not running resolves without checking permission or connection`() {
        val calls = Calls()
        val readiness = ShizukuReadiness.resolve(
            isRunning = { calls.running++; false },
            hasPermission = { calls.permission++; true },
            isConnected = { calls.connected++; true },
        )

        assertEquals(ShellReadiness.SHIZUKU_NOT_RUNNING, readiness)
        assertEquals(1, calls.running)
        assertEquals(0, calls.permission)
        assertEquals(0, calls.connected)
    }

    @Test
    fun `missing permission resolves without checking the shell connection`() {
        val calls = Calls()
        val readiness = ShizukuReadiness.resolve(
            isRunning = { calls.running++; true },
            hasPermission = { calls.permission++; false },
            isConnected = { calls.connected++; true },
        )

        assertEquals(ShellReadiness.SHIZUKU_PERMISSION_MISSING, readiness)
        assertEquals(1, calls.running)
        assertEquals(1, calls.permission)
        assertEquals(0, calls.connected)
    }

    @Test
    fun `disconnected shell resolves as shell not connected`() {
        val readiness = ShizukuReadiness.resolve(
            isRunning = { true },
            hasPermission = { true },
            isConnected = { false },
        )

        assertEquals(ShellReadiness.SHELL_NOT_CONNECTED, readiness)
    }

    @Test
    fun `running permission granted and connected shell resolves ready`() {
        val readiness = ShizukuReadiness.resolve(
            isRunning = { true },
            hasPermission = { true },
            isConnected = { true },
        )

        assertEquals(ShellReadiness.READY, readiness)
    }

    @Test
    fun `any readiness check throwing fails closed as unavailable`() {
        assertEquals(
            ShellReadiness.UNAVAILABLE,
            ShizukuReadiness.resolve(
                isRunning = { throw IllegalStateException("binder died") },
                hasPermission = { true },
                isConnected = { true },
            ),
        )
        assertEquals(
            ShellReadiness.UNAVAILABLE,
            ShizukuReadiness.resolve(
                isRunning = { true },
                hasPermission = { throw SecurityException("permission IPC died") },
                isConnected = { true },
            ),
        )
        assertEquals(
            ShellReadiness.UNAVAILABLE,
            ShizukuReadiness.resolve(
                isRunning = { true },
                hasPermission = { true },
                isConnected = { throw IllegalStateException("shell binder died") },
            ),
        )
    }

    @Test
    fun `production readiness delegates to pure resolver without prompting or binding`() {
        val repoRoot = generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "app/src/main/java/me/lucky/wasted").isDirectory }
            ?: error("Could not locate repository root from ${File("").absolutePath}")
        val text = File(
            repoRoot,
            "app/src/main/java/me/lucky/wasted/shizuku/ShizukuManager.kt",
        ).readText()
        assertTrue(text.contains("ShizukuReadiness.resolve("))
        assertTrue(text.contains("isRunning = ::isRunning"))
        assertTrue(text.contains("hasPermission = ::hasPermission"))
        assertTrue(text.contains("isConnected = ::isConnected"))

        val readinessMethod = text.substringAfter("override fun readiness(): ShellReadiness")
            .substringBefore("override fun execute(")
        for (token in listOf("requestPermission", "bindShell", "execute(", "unbindShell")) {
            assertFalse(
                "ShizukuManager.readiness must stay non-prompting/non-binding; found '$token'",
                readinessMethod.contains(token),
            )
        }
    }
}
