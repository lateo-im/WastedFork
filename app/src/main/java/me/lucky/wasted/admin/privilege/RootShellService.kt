package me.lucky.wasted.admin.privilege

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.os.Process
import android.util.Log

import com.topjohnwu.superuser.Shell
import com.topjohnwu.superuser.ipc.RootService

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

/** Non-prompting readiness of the optional root backend. */
enum class RootReadiness {
    READY,
    NOT_GRANTED,
    NOT_ROOT,
    UNAVAILABLE,
}

/**
 * Root shell transport port. It reuses the structured [PrivilegedShell] contract from
 * Milestone B; [rootReadiness] keeps the root-specific states separate from Shizuku.
 */
interface RootPort : PrivilegedShell {
    fun rootReadiness(): RootReadiness

    fun close() {}

    override fun readiness(): ShellReadiness =
        when (rootReadiness()) {
            RootReadiness.READY -> ShellReadiness.READY
            else -> ShellReadiness.UNAVAILABLE
        }
}

/**
 * Pure root binder dispatcher with the UID 0 guard and bounded command policy.
 *
 * It is separated from Android's Binder/RootService types so JVM tests can prove that a
 * non-root process is rejected and forbidden command categories never reach the process runner.
 */
class RootShellDispatcher(
    private val uidProvider: () -> Int = { Process.myUid() },
    private val runner: (List<String>, Long) -> ShellResult = { argv, timeoutMs ->
        ShellProcessRunner.run(argv, timeoutMs)
    },
) {
    fun uid(): Int = uidProvider()

    fun execute(argv: Array<out String>?, timeoutMs: Long): ShellResult {
        if (uidProvider() != 0) {
            return ShellResult(
                exitCode = null,
                processError = "Root service is not running as UID 0",
            )
        }
        if (argv == null) {
            return ShellResult(exitCode = null, processError = "No command arguments supplied")
        }
        val command = argv.toList()
        WipeShellCommands.rootPolicyViolation(command)?.let { violation ->
            return ShellResult(exitCode = null, processError = violation)
        }
        return try {
            runner(command, timeoutMs)
        } catch (t: Throwable) {
            ShellResult(exitCode = null, processError = "Root command failed: ${t.describe()}")
        }
    }
}

/**
 * libsu RootService running in the root context. It is not exported and is registered in its
 * own process. Any process that is not UID 0 is rejected both at bind time and per command.
 */
class RootShellService : RootService() {
    private val dispatcher = RootShellDispatcher()

    private val binder = object : IRootShell.Stub() {
        override fun getUid(): Int = dispatcher.uid()

        override fun execute(argv: Array<out String>?, timeoutMs: Long): ShellResult =
            dispatcher.execute(argv, timeoutMs)
    }

    override fun onBind(intent: Intent): IBinder? {
        if (Process.myUid() != 0) {
            Log.e(TAG, "Rejecting root shell bind from non-root UID ${Process.myUid()}")
            return null
        }
        return binder
    }

    companion object {
        private const val TAG = "RootShellService"
    }
}

/**
 * Explicit setup UI helper for root. [requestRoot] triggers the root manager prompt and must
 * only be called from user-initiated setup, never from wipe triggers or readiness checks.
 */
object RootAccess {
    /** Non-prompting check: root was already confirmed in this process or a root shell is cached. */
    fun isGranted(): Boolean = try {
        Shell.isAppGrantedRoot() == true || Shell.getCachedShell()?.isRoot == true
    } catch (_: Throwable) {
        false
    }

    /** Explicit setup only: asks libsu to start a root shell and verifies UID 0. */
    fun requestRoot(): Boolean = try {
        val result = Shell.cmd("id").exec()
        val output = result.out.joinToString("\n")
        result.isSuccess && output.contains("uid=0") && (Shell.isAppGrantedRoot() == true ||
            Shell.getCachedShell()?.isRoot == true)
    } catch (_: Throwable) {
        false
    }
}

/**
 * Client for [RootShellService].
 *
 * Readiness never binds or prompts: root must already be granted (`isAppGrantedRoot() == true`).
 * Binding happens only from an actual wipe attempt after that check, and the service must
 * report UID 0 or the connection is rejected.
 */
class RootShellClient(
    context: Context,
    private val rootGrantedCheck: () -> Boolean = { RootAccess.isGranted() },
    private val bindTimeoutMs: Long = DEFAULT_BIND_TIMEOUT_MS,
) : RootPort {
    private val appContext = context.applicationContext ?: context
    private val bindLock = Any()

    @Volatile
    private var service: IRootShell? = null

    @Volatile
    private var rejectedNonRoot = false

    @Volatile
    private var connectionError: String? = null

    @Volatile
    private var bindFailed = false

    private var connection: ServiceConnection? = null

    override fun rootReadiness(): RootReadiness {
        val granted = try {
            rootGrantedCheck()
        } catch (_: Throwable) {
            false
        }
        if (!granted) return RootReadiness.NOT_GRANTED
        val current = service
        if (current != null) {
            val uid = try {
                current.uid
            } catch (_: Throwable) {
                return RootReadiness.UNAVAILABLE
            }
            return if (uid == 0) RootReadiness.READY else RootReadiness.NOT_ROOT
        }
        if (rejectedNonRoot) return RootReadiness.NOT_ROOT
        return RootReadiness.READY
    }

    override fun execute(argv: List<String>, timeoutMs: Long): ShellResult {
        val granted = try {
            rootGrantedCheck()
        } catch (_: Throwable) {
            false
        }
        if (!granted) {
            return ShellResult(
                exitCode = null,
                processError = "Root access has not been granted",
            )
        }
        val shell = ensureService() ?: return ShellResult(
            exitCode = null,
            processError = connectionError ?: "Root shell service is unavailable",
        )
        val uid = try {
            shell.uid
        } catch (t: Throwable) {
            return ShellResult(
                exitCode = null,
                processError = "Root service UID check failed: ${t.describe()}",
            )
        }
        if (uid != 0) {
            rejectedNonRoot = true
            return ShellResult(
                exitCode = null,
                processError = "Root service is not running as UID 0 (UID $uid)",
            )
        }
        return try {
            shell.execute(argv.toTypedArray(), timeoutMs)
        } catch (t: Throwable) {
            ShellResult(
                exitCode = null,
                processError = "Root shell IPC failed: ${t.describe()}",
            )
        }
    }

    override fun close() {
        val conn = synchronized(bindLock) {
            val old = connection
            connection = null
            service = null
            bindFailed = false
            old
        }
        if (conn != null) {
            try {
                RootService.unbind(conn)
            } catch (_: Throwable) {
            }
        }
    }

    private fun ensureService(): IRootShell? {
        service?.let { return it }
        if (bindFailed) return null
        synchronized(bindLock) {
            service?.let { return it }
            if (rejectedNonRoot || bindFailed) return null
            val granted = try {
                rootGrantedCheck()
            } catch (_: Throwable) {
                false
            }
            if (!granted) {
                connectionError = "Root access has not been granted"
                return null
            }

            val latch = CountDownLatch(1)
            val conn = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                    try {
                        val iface = IRootShell.Stub.asInterface(binder)
                        val uid = iface.uid
                        if (uid == 0) {
                            service = iface
                        } else {
                            rejectedNonRoot = true
                            connectionError = "Root service is not running as UID 0 (UID $uid)"
                        }
                    } catch (t: Throwable) {
                        connectionError = "Root service connection failed: ${t.describe()}"
                    } finally {
                        latch.countDown()
                    }
                }

                override fun onServiceDisconnected(name: ComponentName?) {
                    service = null
                }

                override fun onBindingDied(name: ComponentName?) {
                    service = null
                }
            }
            connection = conn
            try {
                val intent = Intent(appContext, RootShellService::class.java)
                RootService.bind(intent, Executor { it.run() }, conn)
            } catch (t: Throwable) {
                connectionError = "Root service bind failed: ${t.describe()}"
                bindFailed = true
                latch.countDown()
            }
            if (!latch.await(bindTimeoutMs, TimeUnit.MILLISECONDS)) {
                connectionError = "Root service connection timed out"
                bindFailed = true
                try {
                    RootService.unbind(conn)
                } catch (_: Throwable) {
                }
                connection = null
            }
            if (service == null && !bindFailed && connectionError != null) {
                bindFailed = true
            }
            return service
        }
    }

    companion object {
        private const val DEFAULT_BIND_TIMEOUT_MS = 10_000L
    }
}

private fun Throwable.describe(): String =
    message?.trim()?.takeIf { it.isNotEmpty() } ?: javaClass.simpleName
