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

    /** Clears a previous connection error so the next operation may bind again. */
    fun retry() {}

    override fun readiness(): ShellReadiness =
        when (rootReadiness()) {
            RootReadiness.READY -> ShellReadiness.READY
            else -> ShellReadiness.UNAVAILABLE
        }
}

/** A connected root shell endpoint exposed by the bind/connection seam. */
interface RootShellSession {
    val uid: Int
    fun execute(argv: Array<out String>?, timeoutMs: Long): ShellResult
}

/** Callbacks fired by a [RootShellBinder] for one bind attempt. */
interface RootShellBindListener {
    fun onConnected(session: RootShellSession)
    fun onDisconnected()
    fun onBindingDied()
    fun onBindFailed(error: Throwable)
}

/** Handle for an active bind attempt; [unbind] releases the service connection. */
fun interface RootShellConnection {
    fun unbind()
}

/**
 * Injectable bind/connection seam for [RootShellClient]. Production binds libsu's [RootService];
 * JVM tests use a fake to drive connect, bind failure, timeout, disconnect, and binding death.
 */
interface RootShellBinder {
    /** Starts binding. May throw synchronously or report failure via [listener]. */
    fun bind(listener: RootShellBindListener): RootShellConnection
}

/** Production libsu implementation of [RootShellBinder]. */
private class AndroidRootShellBinder(private val appContext: Context) : RootShellBinder {
    override fun bind(listener: RootShellBindListener): RootShellConnection {
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                if (binder == null) {
                    listener.onBindFailed(IllegalStateException("Root service binder is null"))
                    return
                }
                try {
                    val iface = IRootShell.Stub.asInterface(binder)
                    if (iface == null) {
                        listener.onBindFailed(IllegalStateException("Root service binder is null"))
                        return
                    }
                    listener.onConnected(object : RootShellSession {
                        override val uid: Int
                            get() = iface.uid

                        override fun execute(argv: Array<out String>?, timeoutMs: Long): ShellResult =
                            iface.execute(argv, timeoutMs)
                    })
                } catch (t: Throwable) {
                    listener.onBindFailed(t)
                }
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                listener.onDisconnected()
            }

            override fun onBindingDied(name: ComponentName?) {
                listener.onBindingDied()
            }

            override fun onNullBinding(name: ComponentName?) {
                listener.onBindFailed(IllegalStateException("Root service returned null binding"))
            }
        }
        val intent = Intent(appContext, RootShellService::class.java)
        RootService.bind(intent, Executor { it.run() }, conn)
        return RootShellConnection {
            try {
                RootService.unbind(conn)
            } catch (_: Throwable) {
            }
        }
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
 * report UID 0 or the connection is rejected. A failed bind, timeout, disconnect, or binding
 * death marks the connection as failed; readiness stays UNAVAILABLE until [close] or [retry]
 * resets the error state for a fresh attempt.
 */
class RootShellClient(
    private val binder: RootShellBinder,
    private val rootGrantedCheck: () -> Boolean = { RootAccess.isGranted() },
    private val bindTimeoutMs: Long = DEFAULT_BIND_TIMEOUT_MS,
) : RootPort {
    constructor(
        context: Context,
        rootGrantedCheck: () -> Boolean = { RootAccess.isGranted() },
        bindTimeoutMs: Long = DEFAULT_BIND_TIMEOUT_MS,
    ) : this(
        binder = AndroidRootShellBinder(context.applicationContext ?: context),
        rootGrantedCheck = rootGrantedCheck,
        bindTimeoutMs = bindTimeoutMs,
    )

    private val bindLock = Any()

    @Volatile
    private var service: RootShellSession? = null

    @Volatile
    private var rejectedNonRoot = false

    @Volatile
    private var connectionError: String? = null

    @Volatile
    private var connectionFailed = false

    private var activeAttempt: BindAttempt? = null
    private var activeConnection: RootShellConnection? = null

    override fun rootReadiness(): RootReadiness {
        val granted = try {
            rootGrantedCheck()
        } catch (_: Throwable) {
            false
        }
        if (!granted) return RootReadiness.NOT_GRANTED
        val current = service
        if (current != null) {
            return try {
                if (current.uid == 0) {
                    RootReadiness.READY
                } else {
                    synchronized(bindLock) {
                        if (service === current) service = null
                        rejectedNonRoot = true
                        connectionFailed = true
                        connectionError = "Root service is not running as UID 0"
                    }
                    RootReadiness.NOT_ROOT
                }
            } catch (_: Throwable) {
                synchronized(bindLock) {
                    if (service === current) {
                        service = null
                        connectionFailed = true
                        connectionError = "Root service UID check failed"
                    }
                }
                RootReadiness.UNAVAILABLE
            }
        }
        if (rejectedNonRoot) return RootReadiness.NOT_ROOT
        if (connectionFailed || connectionError != null) return RootReadiness.UNAVAILABLE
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
            markConnectionFailed(
                shell,
                "Root service UID check failed: ${t.describe()}",
            )
            return ShellResult(
                exitCode = null,
                processError = "Root service UID check failed: ${t.describe()}",
            )
        }
        if (uid != 0) {
            markNonRoot(shell, uid)
            return ShellResult(
                exitCode = null,
                processError = "Root service is not running as UID 0 (UID $uid)",
            )
        }
        return try {
            shell.execute(argv.toTypedArray(), timeoutMs)
        } catch (t: Throwable) {
            markConnectionFailed(shell, "Root shell IPC failed: ${t.describe()}")
            ShellResult(
                exitCode = null,
                processError = "Root shell IPC failed: ${t.describe()}",
            )
        }
    }

    override fun close() = resetConnection()

    override fun retry() = resetConnection()

    private fun resetConnection() {
        val handle = synchronized(bindLock) {
            val old = activeConnection
            activeConnection = null
            activeAttempt = null
            service = null
            rejectedNonRoot = false
            connectionFailed = false
            connectionError = null
            old
        }
        try {
            handle?.unbind()
        } catch (_: Throwable) {
        }
    }

    private fun ensureService(): RootShellSession? {
        service?.let { return it }
        val granted = try {
            rootGrantedCheck()
        } catch (_: Throwable) {
            false
        }
        if (!granted) return null

        val attempt: BindAttempt
        val handle: RootShellConnection
        synchronized(bindLock) {
            service?.let { return it }
            if (rejectedNonRoot || connectionFailed) return null
            connectionError = null
            attempt = BindAttempt()
            activeAttempt = attempt
            try {
                handle = binder.bind(attempt)
                activeConnection = handle
            } catch (t: Throwable) {
                activeAttempt = null
                connectionFailed = true
                connectionError = "Root service bind failed: ${t.describe()}"
                return null
            }
        }

        val connected = try {
            attempt.latch.await(bindTimeoutMs, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }
        if (!connected) {
            var handleToUnbind: RootShellConnection? = null
            synchronized(bindLock) {
                if (activeAttempt === attempt) {
                    activeAttempt = null
                    activeConnection = null
                    service = null
                    connectionFailed = true
                    connectionError = "Root service connection timed out"
                    handleToUnbind = handle
                }
            }
            try {
                handleToUnbind?.unbind()
            } catch (_: Throwable) {
            }
            return null
        }
        return service
    }

    private fun markNonRoot(session: RootShellSession, uid: Int) {
        synchronized(bindLock) {
            if (service === session) service = null
            rejectedNonRoot = true
            connectionFailed = true
            connectionError = "Root service is not running as UID 0 (UID $uid)"
        }
    }

    private fun markConnectionFailed(session: RootShellSession, message: String) {
        synchronized(bindLock) {
            if (service === session) service = null
            connectionFailed = true
            connectionError = message
        }
    }

    private inner class BindAttempt : RootShellBindListener {
        val latch = CountDownLatch(1)

        override fun onConnected(session: RootShellSession) {
            try {
                val uid = session.uid
                synchronized(bindLock) {
                    if (activeAttempt !== this) return
                    if (uid == 0) {
                        service = session
                        rejectedNonRoot = false
                        connectionFailed = false
                        connectionError = null
                    } else {
                        service = null
                        rejectedNonRoot = true
                        connectionFailed = true
                        connectionError = "Root service is not running as UID 0 (UID $uid)"
                    }
                }
            } catch (t: Throwable) {
                onBindFailed(t)
            } finally {
                latch.countDown()
            }
        }

        override fun onDisconnected() {
            synchronized(bindLock) {
                if (activeAttempt !== this) return
                service = null
                connectionFailed = true
                connectionError = "Root service disconnected"
            }
            latch.countDown()
        }

        override fun onBindingDied() {
            synchronized(bindLock) {
                if (activeAttempt !== this) return
                service = null
                connectionFailed = true
                connectionError = "Root service binding died"
            }
            latch.countDown()
        }

        override fun onBindFailed(error: Throwable) {
            synchronized(bindLock) {
                if (activeAttempt !== this) return
                service = null
                connectionFailed = true
                connectionError = "Root service connection failed: ${error.describe()}"
            }
            latch.countDown()
        }
    }

    companion object {
        private const val DEFAULT_BIND_TIMEOUT_MS = 10_000L
    }
}

private fun Throwable.describe(): String =
    message?.trim()?.takeIf { it.isNotEmpty() } ?: javaClass.simpleName
