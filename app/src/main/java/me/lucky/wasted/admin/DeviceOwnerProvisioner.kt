package me.lucky.wasted.admin

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.Process
import android.util.Log

import me.lucky.wasted.Application as WastedApp
import me.lucky.wasted.admin.privilege.PrivilegedShell
import me.lucky.wasted.admin.privilege.ShellReadiness
import me.lucky.wasted.admin.privilege.ShellResult
import me.lucky.wasted.admin.wipe.DeviceOwnerStatus
import me.lucky.wasted.shizuku.ShizukuManager

sealed class ProvisioningResult {
    data object AlreadyDeviceOwner : ProvisioningResult()

    data class Provisioned(
        val method: Method,
        val message: String,
    ) : ProvisioningResult()

    data class Failed(
        val reason: FailureReason,
        val message: String,
    ) : ProvisioningResult()

    enum class Method {
        PRIVILEGED_BINDER,
        CLI_FALLBACK,
    }

    enum class FailureReason {
        SHIZUKU_NOT_RUNNING,
        SHIZUKU_PERMISSION_MISSING,
        SHELL_NOT_CONNECTED,
        SHELL_UNAVAILABLE,
        SETUP_STATE_READ_FAILED,
        SETUP_STATE_WRITE_FAILED,
        CLI_FAILED,
        OWNERSHIP_NOT_CONFIRMED,
        SETUP_STATE_SNAPSHOT_FAILED,
        SETUP_STATE_RESTORE_FAILED,
        UNEXPECTED_ERROR,
    }
}

sealed class SetupStateRead {
    data class Value(val raw: String) : SetupStateRead()
    data class Failed(val detail: String) : SetupStateRead()
}

sealed class SetupStateWrite {
    data object Ok : SetupStateWrite()
    data class Failed(val detail: String) : SetupStateWrite()
}

/** Snapshot/set/restore port for `secure user_setup_complete`. */
interface DeviceOwnerSetupState {
    fun read(): SetupStateRead
    fun write(value: String): SetupStateWrite
    fun restore(rawValue: String): SetupStateWrite
}

sealed class PendingSetupSnapshotRead {
    data object None : PendingSetupSnapshotRead()
    data class Pending(val rawValue: String) : PendingSetupSnapshotRead()
    data class Failed(val detail: String) : PendingSetupSnapshotRead()
}

sealed class PendingSetupSnapshotWrite {
    data object Ok : PendingSetupSnapshotWrite()
    data class Failed(val detail: String) : PendingSetupSnapshotWrite()
}

/**
 * Durable crash-recovery marker for the setup-state snapshot. The pending snapshot is persisted
 * synchronously before `secure user_setup_complete` is mutated and cleared only after a verified
 * restore, so process death between the write and restore can be recovered by a later provisioner
 * instance.
 */
interface PendingSetupSnapshotStore {
    fun read(): PendingSetupSnapshotRead
    fun save(rawValue: String): PendingSetupSnapshotWrite
    fun clear(): PendingSetupSnapshotWrite
}

class SharedPrefsPendingSetupSnapshotStore(
    private val prefs: SharedPreferences,
) : PendingSetupSnapshotStore {
    constructor(ctx: Context) : this(
        (ctx.applicationContext ?: ctx).getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
    )

    override fun read(): PendingSetupSnapshotRead = try {
        val value = prefs.getString(KEY, null)
        if (value == null) {
            PendingSetupSnapshotRead.None
        } else {
            PendingSetupSnapshotRead.Pending(value)
        }
    } catch (t: Throwable) {
        PendingSetupSnapshotRead.Failed(t.describe())
    }

    override fun save(rawValue: String): PendingSetupSnapshotWrite = commit {
        putString(KEY, rawValue)
    }

    override fun clear(): PendingSetupSnapshotWrite = commit {
        remove(KEY)
    }

    private fun commit(change: SharedPreferences.Editor.() -> Unit): PendingSetupSnapshotWrite = try {
        val editor = prefs.edit()
        editor.change()
        if (editor.commit()) {
            PendingSetupSnapshotWrite.Ok
        } else {
            PendingSetupSnapshotWrite.Failed("SharedPreferences commit returned false")
        }
    } catch (t: Throwable) {
        PendingSetupSnapshotWrite.Failed(t.describe())
    }

    companion object {
        const val PREFS_NAME = "wasted_device_owner_provisioning"
        const val KEY = "pending_user_setup_complete"
    }
}

/**
 * Production setup-state store backed by structured Shizuku shell commands:
 * `settings --user <userId> get/put/delete secure user_setup_complete`.
 */
class ShellDeviceOwnerSetupState(
    private val shell: PrivilegedShell,
    private val userId: Int,
    private val timeoutMs: Long = SETUP_COMMAND_TIMEOUT_MS,
) : DeviceOwnerSetupState {
    override fun read(): SetupStateRead {
        val result = safeExecute(
            listOf(
                "settings",
                "--user",
                userId.toString(),
                "get",
                "secure",
                USER_SETUP_COMPLETE,
            ),
        )
        if (!result.isSuccess) {
            return SetupStateRead.Failed(result.diagnostic.ifBlank { "settings get failed" })
        }
        val raw = result.stdout.trim()
        if (raw.isEmpty()) {
            return SetupStateRead.Failed("settings get returned no value")
        }
        return SetupStateRead.Value(raw)
    }

    override fun write(value: String): SetupStateWrite = safeExecute(
        listOf(
            "settings",
            "--user",
            userId.toString(),
            "put",
            "secure",
            USER_SETUP_COMPLETE,
            value,
        ),
    ).toWriteResult()

    override fun restore(rawValue: String): SetupStateWrite {
        val argv = if (rawValue == "null") {
            listOf(
                "settings",
                "--user",
                userId.toString(),
                "delete",
                "secure",
                USER_SETUP_COMPLETE,
            )
        } else {
            listOf(
                "settings",
                "--user",
                userId.toString(),
                "put",
                "secure",
                USER_SETUP_COMPLETE,
                rawValue,
            )
        }
        return safeExecute(argv).toWriteResult()
    }

    private fun safeExecute(argv: List<String>): ShellResult = try {
        shell.execute(argv, timeoutMs)
    } catch (t: Throwable) {
        ShellResult(exitCode = null, processError = t.describe())
    }

    private fun ShellResult.toWriteResult(): SetupStateWrite =
        if (isSuccess) {
            SetupStateWrite.Ok
        } else {
            SetupStateWrite.Failed(diagnostic.ifBlank { "settings command failed" })
        }

    companion object {
        const val USER_SETUP_COMPLETE = "user_setup_complete"
        const val SETUP_COMMAND_TIMEOUT_MS = 10_000L
    }
}

/**
 * Explicit, UI-triggered Device Owner provisioning flow.
 *
 * Never runs a wipe and never removes accounts, managed profiles, or packages. Settings state
 * is snapshotted before any mutation, the snapshot is always restored in `finally`, and DPM
 * ownership is the only authoritative success criterion.
 */
class DeviceOwnerProvisioner(
    private val status: DeviceOwnerStatus,
    private val shell: PrivilegedShell,
    private val binder: DeviceOwnerBinder,
    private val setupState: DeviceOwnerSetupState,
    private val pendingSnapshots: PendingSetupSnapshotStore,
    private val adminPackage: String = DEFAULT_ADMIN_PACKAGE,
    private val adminReceiverClass: String = DEFAULT_ADMIN_RECEIVER,
    private val userId: Int = 0,
) {
    fun provision(): ProvisioningResult {
        recoverPendingSnapshot()?.let { return it }

        val alreadyOwner = try {
            status.isDeviceOwner
        } catch (t: Throwable) {
            return ProvisioningResult.Failed(
                ProvisioningResult.FailureReason.UNEXPECTED_ERROR,
                "Could not check current Device Owner status: ${t.describe()}",
            )
        }
        if (alreadyOwner) return ProvisioningResult.AlreadyDeviceOwner

        val readiness = try {
            shell.readiness()
        } catch (_: Throwable) {
            ShellReadiness.UNAVAILABLE
        }
        preconditionFailure(readiness)?.let { return it }

        val snapshot = try {
            setupState.read()
        } catch (t: Throwable) {
            SetupStateRead.Failed(t.describe())
        }
        val snapshotValue = when (snapshot) {
            is SetupStateRead.Value -> snapshot.raw
            is SetupStateRead.Failed -> return ProvisioningResult.Failed(
                ProvisioningResult.FailureReason.SETUP_STATE_READ_FAILED,
                "Could not read secure $SETUP_STATE_KEY before provisioning; nothing was changed. " +
                    "Details: ${snapshot.detail}",
            )
        }

        val markerResult = try {
            pendingSnapshots.save(snapshotValue)
        } catch (t: Throwable) {
            PendingSetupSnapshotWrite.Failed(t.describe())
        }
        if (markerResult is PendingSetupSnapshotWrite.Failed) {
            return ProvisioningResult.Failed(
                ProvisioningResult.FailureReason.SETUP_STATE_SNAPSHOT_FAILED,
                "Could not persist the secure $SETUP_STATE_KEY snapshot before provisioning; " +
                    "nothing was changed. Details: ${markerResult.detail}",
            )
        }

        var outcome: ProvisioningResult
        val warnings = mutableListOf<String>()
        try {
            val setResult = try {
                setupState.write("0")
            } catch (t: Throwable) {
                SetupStateWrite.Failed(t.describe())
            }
            outcome = when (setResult) {
                is SetupStateWrite.Failed -> ProvisioningResult.Failed(
                    ProvisioningResult.FailureReason.SETUP_STATE_WRITE_FAILED,
                    "Could not temporarily set secure $SETUP_STATE_KEY to 0; provisioning was not " +
                        "attempted. Details: ${setResult.detail}",
                )
                SetupStateWrite.Ok -> attemptProvisioning()
            }
        } catch (t: Throwable) {
            outcome = ProvisioningResult.Failed(
                ProvisioningResult.FailureReason.UNEXPECTED_ERROR,
                "Device Owner provisioning failed unexpectedly: ${t.describe()}",
            )
        } finally {
            val restoreResult = restoreAndVerify(snapshotValue)
            if (restoreResult is SetupStateWrite.Failed) {
                warnings += "Warning: failed to restore secure $SETUP_STATE_KEY: ${restoreResult.detail}"
                Log.e(
                    TAG,
                    "Failed to restore secure $SETUP_STATE_KEY: ${restoreResult.detail}",
                )
            } else {
                val clearResult = try {
                    pendingSnapshots.clear()
                } catch (t: Throwable) {
                    PendingSetupSnapshotWrite.Failed(t.describe())
                }
                if (clearResult is PendingSetupSnapshotWrite.Failed) {
                    warnings += "Warning: restored secure $SETUP_STATE_KEY but could not clear the " +
                        "pending recovery marker: ${clearResult.detail}"
                    Log.e(
                        TAG,
                        "Could not clear pending setup snapshot marker: ${clearResult.detail}",
                    )
                }
            }
            try {
                binder.forceUpdateUserSetupComplete(userId)
            } catch (t: Throwable) {
                Log.w(TAG, "forceUpdateUserSetupComplete failed: ${t.describe()}")
            }
        }

        return if (warnings.isEmpty()) {
            outcome
        } else {
            appendWarning(outcome, warnings.joinToString("\n\n"))
        }
    }

    /**
     * Restores a pending snapshot left by an interrupted provisioning run before doing anything
     * else, including the idempotent ownership check. The marker is cleared only after the restore
     * is verified by a read-back matching the snapshotted value. Returns null when there was no
     * pending snapshot (or it was recovered), or a surfaced failure with the marker retained.
     */
    fun recoverPendingSnapshot(): ProvisioningResult? {
        val pending = try {
            pendingSnapshots.read()
        } catch (t: Throwable) {
            PendingSetupSnapshotRead.Failed(t.describe())
        }
        val rawValue = when (pending) {
            PendingSetupSnapshotRead.None -> return null
            is PendingSetupSnapshotRead.Failed -> return ProvisioningResult.Failed(
                ProvisioningResult.FailureReason.SETUP_STATE_SNAPSHOT_FAILED,
                "Could not read the pending secure $SETUP_STATE_KEY snapshot marker. " +
                    "Provisioning was not attempted. Details: ${pending.detail}",
            )
            is PendingSetupSnapshotRead.Pending -> pending.rawValue
        }
        val restoreResult = restoreAndVerify(rawValue)
        if (restoreResult is SetupStateWrite.Failed) {
            Log.e(
                TAG,
                "Failed to recover pending secure $SETUP_STATE_KEY snapshot: ${restoreResult.detail}",
            )
            return ProvisioningResult.Failed(
                ProvisioningResult.FailureReason.SETUP_STATE_RESTORE_FAILED,
                "A previous provisioning attempt was interrupted and secure $SETUP_STATE_KEY " +
                    "could not be restored to the saved value. Details: ${restoreResult.detail}",
            )
        }
        val clearResult = try {
            pendingSnapshots.clear()
        } catch (t: Throwable) {
            PendingSetupSnapshotWrite.Failed(t.describe())
        }
        if (clearResult is PendingSetupSnapshotWrite.Failed) {
            Log.e(TAG, "Could not clear recovered setup snapshot marker: ${clearResult.detail}")
            // The state is restored; keep the marker so the next flow retries the idempotent clear.
        }
        try {
            binder.forceUpdateUserSetupComplete(userId)
        } catch (t: Throwable) {
            Log.w(TAG, "forceUpdateUserSetupComplete failed: ${t.describe()}")
        }
        return null
    }

    /** Restores and verifies the setup-state value; failures leave the pending marker intact. */
    private fun restoreAndVerify(rawValue: String): SetupStateWrite {
        val restoreResult = try {
            setupState.restore(rawValue)
        } catch (t: Throwable) {
            SetupStateWrite.Failed(t.describe())
        }
        if (restoreResult is SetupStateWrite.Failed) return restoreResult

        val readBack = try {
            setupState.read()
        } catch (t: Throwable) {
            SetupStateRead.Failed(t.describe())
        }
        val expected = rawValue.trim()
        return when (readBack) {
            is SetupStateRead.Failed ->
                SetupStateWrite.Failed(
                    "could not verify restore of '$expected': ${readBack.detail}",
                )
            is SetupStateRead.Value -> {
                val actual = readBack.raw.trim()
                if (actual == expected) {
                    SetupStateWrite.Ok
                } else {
                    SetupStateWrite.Failed(
                        "restore verification failed: expected '$expected' but read '$actual'",
                    )
                }
            }
        }
    }

    private fun attemptProvisioning(): ProvisioningResult {
        val binderOutcome = try {
            binder.setActiveAdminAndDeviceOwner(adminPackage, adminReceiverClass, userId)
        } catch (t: Throwable) {
            BinderProvisioningOutcome.Failed(t.describe())
        }

        if (binderOutcome is BinderProvisioningOutcome.Success && isDeviceOwnerNow()) {
            Log.i(TAG, "Device Owner provisioned via privileged binder")
            return ProvisioningResult.Provisioned(
                ProvisioningResult.Method.PRIVILEGED_BINDER,
                "Wasted is now Device Owner (privileged binder).",
            )
        }

        val component = cliComponent()
        val cliResult = try {
            shell.execute(listOf("dpm", "set-device-owner", component), CLI_TIMEOUT_MS)
        } catch (t: Throwable) {
            ShellResult(exitCode = null, processError = t.describe())
        }
        val ownerAfterCli = isDeviceOwnerNow()
        return when {
            ownerAfterCli -> {
                val suffix = if (cliResult.isSuccess) {
                    ""
                } else {
                    " (diagnostic: ${cliResult.diagnostic})"
                }
                ProvisioningResult.Provisioned(
                    ProvisioningResult.Method.CLI_FALLBACK,
                    "Wasted is now Device Owner (dpm CLI fallback)$suffix.",
                )
            }
            !cliResult.isSuccess -> ProvisioningResult.Failed(
                ProvisioningResult.FailureReason.CLI_FAILED,
                cliFailureMessage(cliResult, binderOutcome),
            )
            else -> ProvisioningResult.Failed(
                ProvisioningResult.FailureReason.OWNERSHIP_NOT_CONFIRMED,
                "The provisioning command finished, but Android does not confirm Wasted as Device " +
                    "Owner. Check for accounts, managed profiles, or an existing owner and try again. " +
                    "Diagnostic: ${cliResult.diagnostic.ifBlank { "no command output" }}",
            )
        }
    }

    private fun preconditionFailure(readiness: ShellReadiness): ProvisioningResult? =
        when (readiness) {
            ShellReadiness.READY -> null
            ShellReadiness.SHIZUKU_NOT_RUNNING -> ProvisioningResult.Failed(
                ProvisioningResult.FailureReason.SHIZUKU_NOT_RUNNING,
                "Shizuku is not running. Open Shizuku and start it via Wireless Debugging, then try again.",
            )
            ShellReadiness.SHIZUKU_PERMISSION_MISSING -> ProvisioningResult.Failed(
                ProvisioningResult.FailureReason.SHIZUKU_PERMISSION_MISSING,
                "Shizuku permission has not been granted. Grant permission in the Wasted setup " +
                    "card, then try again.",
            )
            ShellReadiness.SHELL_NOT_CONNECTED -> ProvisioningResult.Failed(
                ProvisioningResult.FailureReason.SHELL_NOT_CONNECTED,
                "Shizuku shell is not connected yet. Wait a moment and try again.",
            )
            ShellReadiness.UNAVAILABLE -> ProvisioningResult.Failed(
                ProvisioningResult.FailureReason.SHELL_UNAVAILABLE,
                "The Shizuku shell is unavailable on this device. Open Shizuku, make sure it is " +
                    "running and permitted, then try again.",
            )
        }

    private fun isDeviceOwnerNow(): Boolean = try {
        status.isDeviceOwner
    } catch (_: Throwable) {
        false
    }

    private fun cliComponent(): String {
        val shortClass = if (adminReceiverClass.startsWith("$adminPackage.")) {
            ".${adminReceiverClass.removePrefix("$adminPackage.")}"
        } else {
            adminReceiverClass
        }
        return "$adminPackage/$shortClass"
    }

    private fun cliFailureMessage(
        result: ShellResult,
        binderOutcome: BinderProvisioningOutcome,
    ): String {
        val output = listOf(result.stderr, result.stdout)
            .filter { it.isNotBlank() }
            .joinToString("\n")
            .trim()
        val lower = output.lowercase()
        val binderDetail = when (binderOutcome) {
            is BinderProvisioningOutcome.Failed ->
                " Privileged binder attempt: ${binderOutcome.reason}."
            is BinderProvisioningOutcome.Unsupported ->
                " Privileged binder attempt: ${binderOutcome.reason}."
            BinderProvisioningOutcome.Success -> ""
        }
        val diagnostic = if (output.isNotEmpty()) output else result.diagnostic
        return when {
            lower.contains("account") -> buildString {
                append("Device Owner was not set because the phone still has accounts registered.\n\n")
                append("Remove every account in Settings → Accounts (including Gmail, Samsung, and ")
                append("Google), reboot the phone, then try again.\n\n")
                append("Details: ").append(diagnostic).append(binderDetail)
            }
            lower.contains("managed profile") ||
                lower.contains("work profile") ||
                (lower.contains("profile") && lower.contains("owner")) -> buildString {
                append("Device Owner was not set because a managed profile or another profile ")
                append("owner exists on this phone.\n\n")
                append("Remove the work/managed profile from Settings, then try again.\n\n")
                append("Details: ").append(diagnostic).append(binderDetail)
            }
            lower.contains("already") && lower.contains("owner") -> buildString {
                append("A device or profile owner is already set on this phone.\n\n")
                append("A factory reset is required before Wasted can become Device Owner.\n\n")
                append("Details: ").append(diagnostic).append(binderDetail)
            }
            else -> "Device Owner setup failed: $diagnostic.$binderDetail".trim()
        }
    }

    private fun appendWarning(
        result: ProvisioningResult,
        warning: String,
    ): ProvisioningResult = when (result) {
        is ProvisioningResult.Provisioned ->
            result.copy(message = "${result.message}\n\n$warning")
        is ProvisioningResult.Failed ->
            result.copy(message = "${result.message}\n\n$warning")
        ProvisioningResult.AlreadyDeviceOwner -> result
    }

    companion object {
        private const val TAG = "DeviceOwnerProvisioner"
        private const val CLI_TIMEOUT_MS = 30_000L
        private const val SETUP_STATE_KEY = "user_setup_complete"
        private const val PER_USER_RANGE = 100_000

        const val DEFAULT_ADMIN_PACKAGE = "me.lucky.wasted"
        const val DEFAULT_ADMIN_RECEIVER = "me.lucky.wasted.admin.DeviceAdminReceiver"

        fun create(ctx: Context): DeviceOwnerProvisioner {
            val appContext = ctx.applicationContext ?: ctx
            val shizuku = runCatching<ShizukuManager?> {
                if (appContext is WastedApp) WastedApp.shizuku else null
            }.getOrNull()
            val shell: PrivilegedShell = shizuku ?: UnavailableShell
            val userId = currentUserId()
            return DeviceOwnerProvisioner(
                status = AndroidDeviceOwnerStatus(appContext),
                shell = shell,
                binder = DeviceOwnerBinderBridge(appContext),
                setupState = ShellDeviceOwnerSetupState(shell, userId),
                pendingSnapshots = SharedPrefsPendingSetupSnapshotStore(appContext),
                adminPackage = appContext.packageName,
                adminReceiverClass = DeviceAdminReceiver::class.java.name,
                userId = userId,
            )
        }

        private fun currentUserId(): Int = try {
            Process.myUid() / PER_USER_RANGE
        } catch (_: Throwable) {
            0
        }

        private object UnavailableShell : PrivilegedShell {
            override fun readiness(): ShellReadiness = ShellReadiness.UNAVAILABLE

            override fun execute(argv: List<String>, timeoutMs: Long): ShellResult =
                ShellResult(
                    exitCode = null,
                    processError = "Shizuku shell is unavailable",
                )
        }
    }
}

private fun Throwable.describe(): String =
    message?.trim()?.takeIf { it.isNotEmpty() } ?: javaClass.simpleName

private class AndroidDeviceOwnerStatus(private val ctx: Context) : DeviceOwnerStatus {
    private val dpm: DevicePolicyManager? by lazy {
        runCatching { ctx.getSystemService(DevicePolicyManager::class.java) }.getOrNull()
    }

    override val sdkInt: Int
        get() = Build.VERSION.SDK_INT

    override val isDeviceOwner: Boolean
        get() = dpm?.isDeviceOwnerApp(ctx.packageName) == true

    override val isProfileOwner: Boolean
        get() = dpm?.isProfileOwnerApp(ctx.packageName) == true

    override val isOrganizationOwnedDeviceWithManagedProfile: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            dpm?.isOrganizationOwnedDeviceWithManagedProfile == true
}
