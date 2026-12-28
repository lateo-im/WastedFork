package me.lucky.wasted.admin.privilege

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RootShellServiceTest {

    @Test
    fun `non root process is rejected without running commands`() {
        var runnerCalls = 0
        val dispatcher = RootShellDispatcher(
            uidProvider = { 2000 },
            runner = { _, _ ->
                runnerCalls++
                ShellResult(exitCode = 0)
            },
        )

        assertEquals(2000, dispatcher.uid())
        val result = dispatcher.execute(WipeShellCommands.trim().toTypedArray(), 1_000)

        assertFalse(result.isProcessSuccess)
        assertTrue(result.processError!!.contains("UID 0"))
        assertEquals(0, runnerCalls)
    }

    @Test
    fun `root process executes bounded commands with timeout`() {
        var receivedArgv: List<String>? = null
        var receivedTimeout = 0L
        val dispatcher = RootShellDispatcher(
            uidProvider = { 0 },
            runner = { argv, timeoutMs ->
                receivedArgv = argv
                receivedTimeout = timeoutMs
                ShellResult(exitCode = 0, stdout = "ok")
            },
        )

        val result = dispatcher.execute(
            WipeShellCommands.clearPackage(0, "com.example.alpha").toTypedArray(),
            WipeShellCommands.CLEAR_TIMEOUT_MS,
        )

        assertTrue(result.isSuccess)
        assertEquals(WipeShellCommands.clearPackage(0, "com.example.alpha"), receivedArgv)
        assertEquals(WipeShellCommands.CLEAR_TIMEOUT_MS, receivedTimeout)
    }

    @Test
    fun `root policy accepts every bounded wipe operation and rejects forbidden ones`() {
        val allowed = listOf(
            WipeShellCommands.trim(),
            WipeShellCommands.listUsers(),
            WipeShellCommands.listPackages(0),
            WipeShellCommands.clearPackage(10, "com.example.alpha"),
            WipeShellCommands.deleteExternalStorage(0, 34),
            WipeShellCommands.deleteExternalStorage(10, 28),
        )
        for (argv in allowed) {
            assertNull("expected allowed: $argv", WipeShellCommands.rootPolicyViolation(argv))
        }

        val rejected = listOf(
            listOf("reboot"),
            listOf("reboot", "recovery"),
            listOf("sm", "format"),
            listOf("sm", "fstrim", "&"),
            listOf("sh", "-c", "rm -rf /"),
            listOf("rm", "-rf", "--", "/system"),
            listOf("rm", "-rf", "--", "/data/data/me.lucky.wasted"),
            listOf("rm", "-rf", "--", "/storage/emulated/0/../system"),
            listOf("rm", "-rf", "--", "/storage/emulated/0/Download/../DCIM"),
            listOf("rm", "-rf", "--", "/storage/emulated/0/*"),
            listOf("pm", "clear", "--user", "0", "com.example.alpha;reboot"),
            listOf("pm", "clear", "--user", "-1", "com.example.alpha"),
            listOf("pm", "uninstall", "com.example.alpha"),
            listOf("dd", "if=/dev/zero", "of=/dev/block/bootdevice"),
            listOf("setprop", "sys.powerctl", "reboot"),
            emptyList(),
        )
        for (argv in rejected) {
            assertNotNull("expected rejected: $argv", WipeShellCommands.rootPolicyViolation(argv))
        }
    }

    @Test
    fun `dispatcher rejects forbidden commands and null argv without invoking runner`() {
        var runnerCalls = 0
        val dispatcher = RootShellDispatcher(
            uidProvider = { 0 },
            runner = { _, _ ->
                runnerCalls++
                ShellResult(exitCode = 0)
            },
        )

        val forbidden = dispatcher.execute(arrayOf("reboot"), 1_000)
        val nullArgv = dispatcher.execute(null, 1_000)

        assertFalse(forbidden.isSuccess)
        assertTrue(forbidden.processError!!.contains("bounded root wipe"))
        assertFalse(nullArgv.isSuccess)
        assertNotNull(nullArgv.processError)
        assertEquals(0, runnerCalls)
    }
}
