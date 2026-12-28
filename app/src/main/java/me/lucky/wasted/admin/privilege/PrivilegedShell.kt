package me.lucky.wasted.admin.privilege

import android.os.Parcel
import android.os.Parcelable

import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Structured result of a privileged shell command.
 *
 * A [processError] means the command process could not be started or its IPC/IO failed
 * (process-level failure). Otherwise the process ran: command-level success is
 * [isSuccess] (exit code 0, no timeout); non-zero exit codes and timeout are reported
 * explicitly instead of by inspecting stdout/stderr prefixes.
 */
data class ShellResult(
    val exitCode: Int?,
    val stdout: String = "",
    val stderr: String = "",
    val timedOut: Boolean = false,
    val processError: String? = null,
) : Parcelable {
    /** True when the command process started and exited without a process-level failure. */
    val isProcessSuccess: Boolean
        get() = processError == null && !timedOut && exitCode != null

    /** True only when the process started, did not time out, and exited with code 0. */
    val isSuccess: Boolean
        get() = isProcessSuccess && exitCode == 0

    /** Human-readable diagnostic for failures; empty when the command succeeded. */
    val diagnostic: String
        get() = when {
            processError != null -> processError
            timedOut -> "command timed out"
            exitCode != null && exitCode != 0 -> buildString {
                append("exit code ").append(exitCode)
                val err = stderr.trim()
                if (err.isNotEmpty()) append(": ").append(err)
                val out = stdout.trim()
                if (err.isEmpty() && out.isNotEmpty()) append(": ").append(out)
            }
            else -> ""
        }

    override fun describeContents(): Int = 0

    override fun writeToParcel(dest: Parcel, flags: Int) {
        if (exitCode == null) {
            dest.writeInt(0)
        } else {
            dest.writeInt(1)
            dest.writeInt(exitCode)
        }
        dest.writeString(stdout)
        dest.writeString(stderr)
        dest.writeInt(if (timedOut) 1 else 0)
        dest.writeString(processError)
    }

    companion object {
        @JvmField
        val CREATOR: Parcelable.Creator<ShellResult> =
            object : Parcelable.Creator<ShellResult> {
                override fun createFromParcel(source: Parcel): ShellResult {
                    val exitCode = if (source.readInt() != 0) source.readInt() else null
                    val stdout = source.readString().orEmpty()
                    val stderr = source.readString().orEmpty()
                    val timedOut = source.readInt() != 0
                    val processError = source.readString()
                    return ShellResult(
                        exitCode = exitCode,
                        stdout = stdout,
                        stderr = stderr,
                        timedOut = timedOut,
                        processError = processError,
                    )
                }

                override fun newArray(size: Int): Array<ShellResult?> = arrayOfNulls(size)
            }
    }
}

/** Readiness of a privileged shell transport without prompting the user. */
enum class ShellReadiness {
    READY,
    SHIZUKU_NOT_RUNNING,
    SHIZUKU_PERMISSION_MISSING,
    SHELL_NOT_CONNECTED,
    UNAVAILABLE,
}

/**
 * Common structured shell contract used by setup/provisioning (Milestone B) and the wipe
 * backends (Milestone C). Implementations execute an argv list without shell interpolation.
 */
interface PrivilegedShell {
    /** Read-only availability check. Must never prompt or mutate state. */
    fun readiness(): ShellReadiness

    /** Execute [argv] (program and arguments) with a hard timeout. Never throws for command failures. */
    fun execute(argv: List<String>, timeoutMs: Long = DEFAULT_TIMEOUT_MS): ShellResult

    companion object {
        const val DEFAULT_TIMEOUT_MS: Long = 15_000L
    }
}

/**
 * Runs a command given as an argv list (never through an intermediate shell) and captures
 * stdout, stderr, exit code, and timeout state. Pure JVM so it can be unit-tested with a fake
 * [Process] starter.
 */
object ShellProcessRunner {
    private const val POLL_INTERVAL_MS = 10L
    private const val KILL_GRACE_MS = 500L
    private const val READER_JOIN_MS = 1_000L

    fun run(
        argv: List<String>,
        timeoutMs: Long,
        startProcess: (List<String>) -> Process = { ProcessBuilder(it).start() },
    ): ShellResult {
        if (argv.isEmpty() || argv.first().isBlank()) {
            return ShellResult(
                exitCode = null,
                processError = "No command specified",
            )
        }

        val process = try {
            startProcess(argv)
        } catch (e: Throwable) {
            return ShellResult(
                exitCode = null,
                processError = "Failed to start process: ${e.describe()}",
            )
        }

        val stdout = AtomicReference("")
        val stderr = AtomicReference("")
        val stdoutReader = startReader(process.inputStream, stdout)
        val stderrReader = startReader(process.errorStream, stderr)

        val deadline = System.nanoTime() +
            TimeUnit.MILLISECONDS.toNanos(timeoutMs.coerceAtLeast(1L))
        var exitCode: Int? = null
        var timedOut = false

        while (true) {
            exitCode = try {
                process.exitValue()
            } catch (_: IllegalThreadStateException) {
                null
            }
            if (exitCode != null) break
            if (System.nanoTime() >= deadline) {
                timedOut = true
                break
            }
            try {
                Thread.sleep(POLL_INTERVAL_MS)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                timedOut = true
                break
            }
        }

        if (timedOut) {
            destroyProcess(process)
            val graceDeadline = System.nanoTime() +
                TimeUnit.MILLISECONDS.toNanos(KILL_GRACE_MS)
            while (System.nanoTime() < graceDeadline) {
                val exited = try {
                    process.exitValue()
                    true
                } catch (_: IllegalThreadStateException) {
                    false
                }
                if (exited) break
                try {
                    Thread.sleep(POLL_INTERVAL_MS)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    break
                }
            }
            runCatching { process.inputStream.close() }
            runCatching { process.errorStream.close() }
        }

        joinQuietly(stdoutReader)
        joinQuietly(stderrReader)
        if (stdoutReader.isAlive) stdoutReader.interrupt()
        if (stderrReader.isAlive) stderrReader.interrupt()
        runCatching { process.inputStream.close() }
        runCatching { process.errorStream.close() }

        return ShellResult(
            exitCode = if (timedOut) null else exitCode,
            stdout = stdout.get(),
            stderr = stderr.get(),
            timedOut = timedOut,
            processError = null,
        )
    }

    private fun startReader(
        stream: InputStream,
        target: AtomicReference<String>,
    ): Thread {
        val thread = Thread {
            val buffer = StringBuilder()
            try {
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { reader ->
                    val chunk = CharArray(4_096)
                    while (true) {
                        val read = reader.read(chunk)
                        if (read < 0) break
                        buffer.append(chunk, 0, read)
                    }
                }
            } catch (_: Throwable) {
                // Keep whatever was read before the stream closed/was killed.
            }
            target.set(buffer.toString())
        }
        thread.isDaemon = true
        thread.start()
        return thread
    }

    private fun joinQuietly(thread: Thread) {
        try {
            thread.join(READER_JOIN_MS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    private fun destroyProcess(process: Process) {
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                process.destroyForcibly()
            } else {
                process.destroy()
            }
        } catch (_: Throwable) {
            runCatching { process.destroy() }
        }
    }

    private fun Throwable.describe(): String =
        message?.trim()?.takeIf { it.isNotEmpty() } ?: javaClass.simpleName
}
