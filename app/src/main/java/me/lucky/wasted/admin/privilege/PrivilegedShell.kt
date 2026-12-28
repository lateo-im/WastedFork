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
 * Bounded argv-safe command vocabulary shared by the Shizuku and root best-effort backends.
 *
 * The root service only accepts commands recognized by [rootPolicyViolation], so partition,
 * recovery, bootloader, FRP, and arbitrary shell commands can never be executed through it.
 */
object WipeShellCommands {
    const val TRIM_TIMEOUT_MS: Long = 30_000L
    const val LIST_TIMEOUT_MS: Long = 15_000L
    const val CLEAR_TIMEOUT_MS: Long = 15_000L
    const val EXTERNAL_STORAGE_TIMEOUT_MS: Long = 30_000L

    private const val PER_USER_RANGE = 100_000
    private val USER_REGEX = Regex("""UserInfo\{\s*(\d+)\s*:""")
    private val PACKAGE_NAME_REGEX = Regex("""^[A-Za-z0-9_]+(\.[A-Za-z0-9_]+)*$""")
    private val USER_ID_REGEX = Regex("""^\d+$""")
    private val EXTERNAL_PATH_REGEX = Regex("""^/storage/emulated/(\d+)/(.+)$""")

    private val PUBLIC_DIRECTORIES = listOf(
        "Download",
        "DCIM",
        "Documents",
        "Pictures",
        "Movies",
        "Music",
        "Alarms",
        "Notifications",
        "Podcasts",
        "Ringtones",
    )
    private val Q_DIRECTORIES = listOf("Screenshots")
    private val ANDROID_DIRECTORIES = listOf(
        "Android/data",
        "Android/obb",
        "Android/media",
    )
    private val ALL_EXTERNAL_SUFFIXES: Set<String> =
        (PUBLIC_DIRECTORIES + Q_DIRECTORIES + ANDROID_DIRECTORIES).toSet()

    fun currentUserId(): Int = android.os.Process.myUid() / PER_USER_RANGE

    fun trim(): List<String> = listOf("sm", "fstrim")

    fun listUsers(): List<String> = listOf("pm", "list", "users")

    fun listPackages(userId: Int): List<String> =
        listOf("pm", "list", "packages", "-3", "--user", userId.toString())

    fun clearPackage(userId: Int, packageName: String): List<String> =
        listOf("pm", "clear", "--user", userId.toString(), packageName)

    fun externalDirectories(sdkInt: Int): List<String> = buildList {
        addAll(PUBLIC_DIRECTORIES)
        if (sdkInt >= 29) addAll(Q_DIRECTORIES)
        addAll(ANDROID_DIRECTORIES)
    }

    fun deleteExternalStorage(userId: Int, sdkInt: Int): List<String> =
        listOf("rm", "-rf", "--") +
            externalDirectories(sdkInt).map { "/storage/emulated/$userId/$it" }

    fun parseUserIds(stdout: String): List<Int> =
        USER_REGEX.findAll(stdout)
            .mapNotNull { match -> match.groupValues[1].toIntOrNull() }
            .filter { it >= 0 }
            .distinct()
            .toList()

    fun parsePackageNames(stdout: String): List<String> =
        stdout.lineSequence()
            .map { line -> line.trim() }
            .mapNotNull { line ->
                if (!line.startsWith("package:")) {
                    null
                } else {
                    line.removePrefix("package:").trim().takeIf { it.isNotEmpty() }
                }
            }
            .distinct()
            .toList()

    /** Returns null when [argv] is one of the bounded root wipe operations, else a reason. */
    fun rootPolicyViolation(argv: List<String>): String? {
        if (argv.isEmpty()) return "No command specified"
        if (argv == trim() || argv == listUsers()) return null
        if (argv.size == 6 &&
            argv[0] == "pm" &&
            argv[1] == "list" &&
            argv[2] == "packages" &&
            argv[3] == "-3" &&
            argv[4] == "--user" &&
            isUserId(argv[5])
        ) {
            return null
        }
        if (argv.size == 5 &&
            argv[0] == "pm" &&
            argv[1] == "clear" &&
            argv[2] == "--user" &&
            isUserId(argv[3]) &&
            PACKAGE_NAME_REGEX.matches(argv[4])
        ) {
            return null
        }
        if (argv.size > 3 && argv[0] == "rm" && argv[1] == "-rf" && argv[2] == "--") {
            for (path in argv.drop(3)) {
                if (!isAllowedExternalPath(path)) {
                    return "Path is not in the bounded external storage wipe set: $path"
                }
            }
            return null
        }
        return "Command is not in the bounded root wipe operation set"
    }

    private fun isUserId(value: String): Boolean =
        USER_ID_REGEX.matches(value) && (value.toIntOrNull() ?: -1) >= 0

    private fun isAllowedExternalPath(path: String): Boolean {
        val match = EXTERNAL_PATH_REGEX.matchEntire(path) ?: return false
        val userId = match.groupValues[1]
        val suffix = match.groupValues[2]
        return isUserId(userId) &&
            !suffix.contains("..") &&
            !suffix.contains("*") &&
            suffix in ALL_EXTERNAL_SUFFIXES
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
