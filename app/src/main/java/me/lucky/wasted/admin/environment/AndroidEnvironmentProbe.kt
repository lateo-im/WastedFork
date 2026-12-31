package me.lucky.wasted.admin.environment

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

import me.lucky.wasted.Application as WastedApp
import me.lucky.wasted.admin.DeviceAdminManager
import me.lucky.wasted.admin.privilege.PrivilegedShell
import me.lucky.wasted.admin.privilege.RootAccess
import me.lucky.wasted.admin.privilege.ShellReadiness
import me.lucky.wasted.admin.wipe.DhizukuSetup
import me.lucky.wasted.shizuku.AccountDiagnosticsFormatter
import me.lucky.wasted.shizuku.ShizukuManager

/**
 * Read-only, non-prompting Android implementation of [EnvironmentProbePort].
 *
 * It uses the existing status/readiness helpers only: no service connection, no permission/root
 * prompt, no provisioning, and no destructive operation. Account/profile/other-owner diagnostics
 * run through an already ready Shizuku shell and log only redacted summaries (F14).
 */
class AndroidEnvironmentProbePort(
    ctx: Context,
) : EnvironmentProbePort {
    private val appContext = ctx.applicationContext ?: ctx
    private val admin by lazy { DeviceAdminManager(appContext) }
    private val dpm: DevicePolicyManager? by lazy {
        runCatching { appContext.getSystemService(DevicePolicyManager::class.java) }.getOrNull()
    }
    private val shizuku: ShizukuManager? by lazy {
        runCatching {
            if (appContext is WastedApp) WastedApp.shizuku else null
        }.getOrNull()
    }

    override fun sdkInt(): Int = Build.VERSION.SDK_INT

    override fun admin(): AdminProbeData = try {
        AdminProbeData(
            isDeviceOwner = admin.isDeviceOwner(),
            isProfileOwner = admin.isProfileOwner(),
            isOrgOwnedProfileOwner = admin.isOrgOwnedProfileOwner(),
            isDeviceAdminActive = admin.isActive(),
        )
    } catch (_: Throwable) {
        AdminProbeData()
    }

    override fun shizuku(): ShizukuProbeData {
        val manager = shizuku ?: return ShizukuProbeData()
        return try {
            ShizukuProbeData(
                installed = manager.isInstalled(),
                running = manager.isRunning(),
                permissionGranted = manager.hasPermission(),
                shellConnected = manager.isConnected(),
            )
        } catch (_: Throwable) {
            ShizukuProbeData()
        }
    }

    override fun dhizukuInstalled(): Boolean = isPackageInstalled(EnvironmentPackages.DHIZUKU)

    override fun dhizukuStatus(): DhizukuStatusProbe {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return DhizukuStatusProbe.UNSUPPORTED
        }
        return try {
            when (DhizukuSetup.status(appContext)) {
                DhizukuSetup.Status.READY -> DhizukuStatusProbe.READY
                DhizukuSetup.Status.PERMISSION_MISSING -> DhizukuStatusProbe.PERMISSION_MISSING
                DhizukuSetup.Status.NOT_AVAILABLE -> DhizukuStatusProbe.NOT_AVAILABLE
                DhizukuSetup.Status.UNSUPPORTED -> DhizukuStatusProbe.UNSUPPORTED
            }
        } catch (_: Throwable) {
            DhizukuStatusProbe.NOT_AVAILABLE
        }
    }

    override fun root(): RootProbeData = try {
        RootProbeData(
            granted = RootAccess.isGranted(),
            managerName = detectRootManager(),
        )
    } catch (_: Throwable) {
        RootProbeData()
    }

    override fun hasExternalStorageAccess(): Boolean = try {
        admin.hasManageExternalStoragePermission()
    } catch (_: Throwable) {
        false
    }

    override fun unprivilegedBlockers(): BlockerProbeData {
        val dhizukuOwner = try {
            dpm?.isDeviceOwnerApp(EnvironmentPackages.DHIZUKU) == true ||
                dpm?.isProfileOwnerApp(EnvironmentPackages.DHIZUKU) == true
        } catch (_: Throwable) {
            false
        }
        return BlockerProbeData(
            accounts = BlockerState.UNKNOWN,
            managedProfiles = BlockerState.UNKNOWN,
            otherOwner = if (dhizukuOwner) BlockerState.PRESENT else BlockerState.UNKNOWN,
        )
    }

    override fun privilegedBlockers(): BlockerProbeData {
        val manager = shizuku ?: return BlockerProbeData()
        val readiness = try {
            manager.readiness()
        } catch (_: Throwable) {
            ShellReadiness.UNAVAILABLE
        }
        if (readiness != ShellReadiness.READY) return BlockerProbeData()

        val accountOutput = readDiagnostics(manager, ACCOUNT_COMMAND)
        val accounts = if (accountOutput == null) {
            BlockerState.UNKNOWN
        } else {
            Log.d(TAG, AccountDiagnosticsFormatter.formatAccountListSummary(accountOutput))
            EnvironmentBlockerParser.classifyAccounts(accountOutput)
        }
        val userOutput = readDiagnostics(manager, USER_COMMAND)
        val managedProfiles = if (userOutput == null) {
            BlockerState.UNKNOWN
        } else {
            val state = EnvironmentBlockerParser.classifyManagedProfiles(userOutput)
            Log.d(TAG, "Managed profile blocker state: ${state.name}")
            state
        }
        val ownersOutput = readDiagnostics(manager, OWNERS_LIST_COMMAND)
        val listedOwnerState = if (ownersOutput == null) {
            BlockerState.UNKNOWN
        } else {
            EnvironmentBlockerParser.classifyListedOwners(ownersOutput, appContext.packageName)
        }
        val policyOutput = readDiagnostics(manager, DEVICE_POLICY_COMMAND)
        val dumpedOwnerState = if (policyOutput == null) {
            BlockerState.UNKNOWN
        } else {
            EnvironmentBlockerParser.classifyOtherOwner(policyOutput, appContext.packageName)
        }
        val otherOwner = mergeOwnerStates(listedOwnerState, dumpedOwnerState)
        Log.d(TAG, "Other Device/Profile Owner blocker state: ${otherOwner.name}")
        return BlockerProbeData(
            accounts = accounts,
            managedProfiles = managedProfiles,
            otherOwner = otherOwner,
        )
    }

    private fun mergeOwnerStates(first: BlockerState, second: BlockerState): BlockerState = when {
        first == BlockerState.PRESENT || second == BlockerState.PRESENT -> BlockerState.PRESENT
        first == BlockerState.ABSENT || second == BlockerState.ABSENT -> BlockerState.ABSENT
        else -> BlockerState.UNKNOWN
    }

    private fun readDiagnostics(shell: PrivilegedShell, argv: List<String>): String? = try {
        val result = shell.execute(argv, DIAGNOSTICS_TIMEOUT_MS)
        if (result.isSuccess) {
            result.stdout
        } else {
            Log.d(
                TAG,
                "Environment diagnostics unavailable (exit=${result.exitCode}, " +
                    "timedOut=${result.timedOut})",
            )
            null
        }
    } catch (_: Throwable) {
        null
    }

    private fun detectRootManager(): String? {
        for ((packageName, displayName) in EnvironmentPackages.ROOT_MANAGERS) {
            if (isPackageInstalled(packageName)) return displayName
        }
        return null
    }

    @Suppress("DEPRECATION")
    private fun isPackageInstalled(packageName: String): Boolean = try {
        appContext.packageManager.getPackageInfo(packageName, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    } catch (_: Throwable) {
        false
    }

    companion object {
        private const val TAG = "EnvironmentProbe"
        private const val DIAGNOSTICS_TIMEOUT_MS = 10_000L
        private val ACCOUNT_COMMAND = listOf("dumpsys", "account", "list")
        private val USER_COMMAND = listOf("dumpsys", "user")
        private val DEVICE_POLICY_COMMAND = listOf("dumpsys", "device_policy")
        private val OWNERS_LIST_COMMAND = listOf("dpm", "list-owners")
    }
}

/**
 * Android entry point for the read-only environment probe. [load] runs off the main thread on the
 * IO dispatcher; [snapshot] is synchronous and should only be called from a background worker.
 */
class AndroidEnvironmentProbe(
    ctx: Context,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val delegate = EnvironmentProbe(AndroidEnvironmentProbePort(ctx), ioDispatcher)

    fun snapshot(): EnvironmentSnapshot = delegate.snapshot()

    suspend fun load(): EnvironmentSnapshot = delegate.load()
}
