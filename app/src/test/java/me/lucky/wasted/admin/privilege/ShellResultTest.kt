package me.lucky.wasted.admin.privilege

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShellResultTest {

    private class FakeProcess(
        stdout: String = "",
        stderr: String = "",
        private val exit: Int = 0,
        private val neverExits: Boolean = false,
    ) : Process() {
        @Volatile var destroyed = false

        private val stdoutStream = ByteArrayInputStream(stdout.toByteArray(Charsets.UTF_8))
        private val stderrStream = ByteArrayInputStream(stderr.toByteArray(Charsets.UTF_8))
        private val stdinStream = ByteArrayOutputStream()

        override fun getOutputStream(): OutputStream = stdinStream
        override fun getInputStream(): InputStream = stdoutStream
        override fun getErrorStream(): InputStream = stderrStream

        override fun waitFor(): Int {
            if (neverExits && !destroyed) throw InterruptedException("still running")
            return exit
        }

        override fun exitValue(): Int {
            if (neverExits && !destroyed) throw IllegalThreadStateException("still running")
            return exit
        }

        override fun destroy() {
            destroyed = true
        }

        override fun destroyForcibly(): Process {
            destroyed = true
            return this
        }
    }

    @Test
    fun `successful result requires zero exit and no timeout or process error`() {
        assertTrue(ShellResult(exitCode = 0).isSuccess)
        assertTrue(ShellResult(exitCode = 0).isProcessSuccess)
        assertEquals("", ShellResult(exitCode = 0).diagnostic)

        assertFalse(ShellResult(exitCode = 1).isSuccess)
        assertTrue(ShellResult(exitCode = 1).isProcessSuccess)
        assertTrue(ShellResult(exitCode = 1).diagnostic.contains("exit code 1"))

        assertFalse(ShellResult(exitCode = 0, timedOut = true).isSuccess)
        assertFalse(ShellResult(exitCode = 0, timedOut = true).isProcessSuccess)
        assertTrue(ShellResult(exitCode = 0, timedOut = true).diagnostic.contains("timed out"))

        assertFalse(ShellResult(exitCode = 0, processError = "spawn failed").isSuccess)
        assertFalse(ShellResult(exitCode = 0, processError = "spawn failed").isProcessSuccess)
        assertEquals("spawn failed", ShellResult(exitCode = 0, processError = "spawn failed").diagnostic)
    }

    @Test
    fun `output text prefixes never decide success`() {
        val literalErrorText = ShellResult(exitCode = 0, stdout = "ERROR: not a failure prefix")
        assertTrue("ERROR: text must not override exit code 0", literalErrorText.isSuccess)

        val literalExceptionText = ShellResult(exitCode = 0, stderr = "EXCEPTION: still not a failure")
        assertTrue("EXCEPTION: text must not override exit code 0", literalExceptionText.isSuccess)

        val literalSuccessText = ShellResult(exitCode = 1, stdout = "Success")
        assertFalse("Success text must not override non-zero exit code", literalSuccessText.isSuccess)
    }

    @Test
    fun `process runner captures stdout stderr exit code and passes argv unchanged`() {
        val argv = listOf(
            "settings",
            "--user",
            "0",
            "put",
            "secure",
            "key with spaces; rm -rf /",
        )
        var receivedArgv: List<String>? = null
        val fake = FakeProcess(stdout = "out line\n", stderr = "err line\n", exit = 7)

        val result = ShellProcessRunner.run(argv, timeoutMs = 2_000) {
            receivedArgv = it
            fake
        }

        assertEquals(argv, receivedArgv)
        assertEquals(7, result.exitCode)
        assertEquals("out line\n", result.stdout)
        assertEquals("err line\n", result.stderr)
        assertFalse(result.timedOut)
        assertNull(result.processError)
        assertFalse(result.isSuccess)
        assertTrue(result.isProcessSuccess)
        assertTrue(result.diagnostic.contains("exit code 7"))
        assertTrue(result.diagnostic.contains("err line"))
    }

    @Test
    fun `process runner does not use shell interpolation for single executable argv`() {
        val argv = listOf("dpm", "set-device-owner", "me.lucky.wasted/.admin.DeviceAdminReceiver")
        var receivedArgv: List<String>? = null

        ShellProcessRunner.run(argv, timeoutMs = 2_000) {
            receivedArgv = it
            FakeProcess(exit = 0)
        }

        val captured = receivedArgv
        assertNotNull(captured)
        assertEquals(
            listOf("dpm", "set-device-owner", "me.lucky.wasted/.admin.DeviceAdminReceiver"),
            captured,
        )
        assertFalse(captured.orEmpty().contains("sh"))
        assertFalse(captured.orEmpty().contains("-c"))
    }

    @Test
    fun `process start failure returns process level error`() {
        val result = ShellProcessRunner.run(listOf("missing-binary"), timeoutMs = 1_000) {
            throw IOException("spawn denied")
        }

        assertNull(result.exitCode)
        assertFalse(result.isSuccess)
        assertFalse(result.isProcessSuccess)
        assertFalse(result.timedOut)
        assertNotNull(result.processError)
        assertTrue(result.processError!!.contains("spawn denied"))
        assertTrue(result.diagnostic.contains("spawn denied"))
    }

    @Test
    fun `empty argv is rejected without starting a process`() {
        var started = false
        val result = ShellProcessRunner.run(emptyList(), timeoutMs = 1_000) {
            started = true
            FakeProcess()
        }

        assertFalse(started)
        assertFalse(result.isSuccess)
        assertNull(result.exitCode)
        assertNotNull(result.processError)
    }

    @Test
    fun `timeout destroys the process and reports timed out with partial output`() {
        val fake = FakeProcess(stdout = "partial", exit = 0, neverExits = true)
        val startedAt = System.nanoTime()

        val result = ShellProcessRunner.run(listOf("slow"), timeoutMs = 80) { fake }

        val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000L
        assertTrue(fake.destroyed)
        assertTrue(result.timedOut)
        assertNull(result.exitCode)
        assertFalse(result.isSuccess)
        assertFalse(result.isProcessSuccess)
        assertNull(result.processError)
        assertEquals("partial", result.stdout)
        assertTrue(result.diagnostic.contains("timed out"))
        assertTrue("timeout should return promptly, took ${elapsedMs}ms", elapsedMs < 2_000)
    }
}
