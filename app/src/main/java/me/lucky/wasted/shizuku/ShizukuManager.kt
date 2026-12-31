package me.lucky.wasted.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import android.util.Log

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

import me.lucky.wasted.IRemoteShell
import me.lucky.wasted.R
import me.lucky.wasted.admin.privilege.PrivilegedShell
import me.lucky.wasted.admin.privilege.ShellReadiness
import me.lucky.wasted.admin.privilege.ShellResult
import rikka.shizuku.Shizuku

/**
 * Manages the lifecycle of the Shizuku connection and exposes structured shell execution.
 *
 * Architecture:
 * - Shizuku runs with ADB-level privileges (no root required).
 * - Activated via Wireless Debugging on Android 11+.
 * - This manager binds once at startup (if already running) and keeps the shell alive.
 * - Commands are dispatched synchronously via the pre-bound IRemoteShell as argv arrays.
 *
 * Setup flow for the user:
 * 1. Install Shizuku from Play Store.
 * 2. Enable Wireless Debugging in Developer Options.
 * 3. Open Shizuku → "Start via Wireless Debugging" → pair.
 * 4. Grant Wasted permission inside Shizuku.
 * 5. Optionally: use DeviceOwnerProvisioner for full factory-reset capability.
 */
class ShizukuManager(private val ctx: Context) : PrivilegedShell {

    data class State(
        val installed: Boolean,
        val running: Boolean,
        val permissionGranted: Boolean,
        val connected: Boolean,
    )

    @Volatile private var shell: IRemoteShell? = null
    private var boundArgs: Shizuku.UserServiceArgs? = null
    private var boundConn: ServiceConnection? = null

    private val _state = MutableStateFlow(
        State(
            installed = false,
            running = false,
            permissionGranted = false,
            connected = false,
        ),
    )
    val state: StateFlow<State> = _state.asStateFlow()

    // ─── Shizuku lifecycle listeners ─────────────────────────────────────────

    private val onBinderReceived = Shizuku.OnBinderReceivedListener {
        Log.d(TAG, "Shizuku binder received")
        publishState()
        if (hasPermission()) bindShell()
    }

    private val onBinderDead = Shizuku.OnBinderDeadListener {
        Log.w(TAG, "Shizuku binder died")
        shell = null
        publishState()
    }

    private val onPermissionResult = Shizuku.OnRequestPermissionResultListener { _, result ->
        publishState()
        if (result == PackageManager.PERMISSION_GRANTED) {
            Log.i(TAG, "Shizuku permission granted — binding shell")
            bindShell()
        } else {
            Log.w(TAG, "Shizuku permission denied")
        }
    }

    /**
     * Register Shizuku listeners. Call from Application.onCreate().
     * No-op on API < 24 (Shizuku library requires API 24 at minimum even though Shizuku app
     * itself supports API 23 — safe to skip on ancient devices that can't run Wireless Debugging).
     */
    fun init() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return
        Shizuku.addBinderReceivedListenerSticky(onBinderReceived)
        Shizuku.addBinderDeadListener(onBinderDead)
        Shizuku.addRequestPermissionResultListener(onPermissionResult)
        publishState()
        Log.d(TAG, "ShizukuManager initialized")
    }

    fun destroy() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return
        Shizuku.removeBinderReceivedListener(onBinderReceived)
        Shizuku.removeBinderDeadListener(onBinderDead)
        Shizuku.removeRequestPermissionResultListener(onPermissionResult)
        unbindShell()
        publishState()
        Log.d(TAG, "ShizukuManager destroyed")
    }

    // ─── Status checks ───────────────────────────────────────────────────────

    /** True if the Shizuku app is installed on the device. */
    fun isInstalled(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        return try {
            ctx.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) { false }
    }

    /** True if the Shizuku service is actively running. */
    fun isRunning(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        return try { Shizuku.pingBinder() } catch (_: Exception) { false }
    }

    /** True if Wasted has been granted Shizuku permission. */
    fun hasPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        return try {
            isRunning() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (_: Exception) { false }
    }

    /** True if the IRemoteShell binder is live and ready to accept commands. */
    fun isConnected(): Boolean = shell?.let {
        try { it.asBinder().isBinderAlive } catch (_: Exception) { false }
    } ?: false

    private fun publishState() {
        _state.value = State(
            installed = isInstalled(),
            running = isRunning(),
            permissionGranted = hasPermission(),
            connected = isConnected(),
        )
    }

    // ─── Permission ──────────────────────────────────────────────────────────

    /** Show the Shizuku permission request dialog to the user. */
    fun requestPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return
        try { Shizuku.requestPermission(RC_PERMISSION) } catch (_: Exception) {}
    }

    // ─── Shell binding ───────────────────────────────────────────────────────

    /**
     * Bind ShizukuShell as a UserService. Shizuku will start it in the ADB shell process.
     * The shell reference becomes available asynchronously via onServiceConnected.
     */
    fun bindShell() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return
        if (isConnected()) return
        Log.d(TAG, "Binding Shizuku shell")

        val args = Shizuku.UserServiceArgs(ComponentName(ctx, ShizukuShell::class.java))
            .processNameSuffix("wasted_shell")
            .daemon(false)
            .version(SHELL_VERSION)
            .also { boundArgs = it }

        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                shell = IRemoteShell.Stub.asInterface(binder)
                publishState()
                Log.i(TAG, "Shell connected")
            }
            override fun onServiceDisconnected(name: ComponentName) {
                shell = null
                publishState()
                Log.w(TAG, "Shell disconnected")
            }
        }.also { boundConn = it }

        try {
            Shizuku.bindUserService(args, conn)
            publishState()
        } catch (e: Exception) {
            Log.e(TAG, "bindUserService failed: ${e.message}")
            publishState()
        }
    }

    private fun unbindShell() {
        val args = boundArgs ?: return
        val conn = boundConn ?: return
        try { Shizuku.unbindUserService(args, conn, true) } catch (_: Exception) {}
        shell = null
        boundArgs = null
        boundConn = null
    }

    // ─── Structured shell execution ──────────────────────────────────────────

    override fun readiness(): ShellReadiness = ShizukuReadiness.resolve(
        isRunning = ::isRunning,
        hasPermission = ::hasPermission,
        isConnected = ::isConnected,
    )

    override fun execute(argv: List<String>, timeoutMs: Long): ShellResult {
        val s = shell ?: return ShellResult(
            exitCode = null,
            processError = "Shizuku shell is not connected",
        )
        return try {
            s.execute(argv.toTypedArray(), timeoutMs)
        } catch (e: Throwable) {
            Log.e(TAG, "Shell command failed: ${e.message}")
            ShellResult(
                exitCode = null,
                processError = "Shell IPC failed: ${e.message ?: e.javaClass.simpleName}",
            )
        }
    }

    private fun runSetupCommand(vararg argv: String, timeoutMs: Long = SETUP_COMMAND_TIMEOUT_MS): ShellResult {
        if (!isRunning()) throw Exception("Shizuku is not running.")
        if (!hasPermission()) throw Exception("Shizuku permission not granted.")
        if (shell == null) throw Exception("Shell not connected yet.")
        val result = execute(argv.toList(), timeoutMs)
        result.processError?.let { throw Exception(it) }
        return result
    }

    private fun ShellResult.combinedOutput(): String = buildString {
        append(stdout)
        if (stderr.isNotBlank()) {
            if (isNotEmpty() && !endsWith("\n")) append('\n')
            append(stderr)
        }
    }.trim()

    // ─── Account checking ────────────────────────────────────────────────────

    /**
     * Parse dumpsys account output to extract packages providing accounts.
     * Returns list of unique package names found in account providers.
     * Format: Extracts from lines like "Authenticator{account-type}:" and related package info.
     */
    fun getAccountProviderPackages(): List<String> {
        Log.i(TAG, "Running: dumpsys account list")
        val result = runSetupCommand("dumpsys", "account", "list")
        if (!result.isSuccess) {
            throw Exception("dumpsys account list failed: ${result.diagnostic}")
        }
        val output = result.combinedOutput()
        Log.d(TAG, "dumpsys account list read: chars=${output.length}")

        val packages = mutableSetOf<String>()
        
        // Parse dumpsys account output to extract package names
        // Lines typically contain package names after authenticator types
        val lines = output.split("\n")
        for (line in lines) {
            val trimmed = line.trim()
            // Look for lines with package names (contain dots and are lowercase)
            when {
                trimmed.contains("Account {") && trimmed.contains("}") -> {
                    // Extract package from lines like: Account {name=example@gmail.com type=com.google accounts=...}
                    val regex = """type=([a-zA-Z0-9._]+)""".toRegex()
                    regex.find(trimmed)?.groupValues?.get(1)?.let { packages.add(it) }
                }
                trimmed.startsWith("Authenticator") && trimmed.contains("{") -> {
                    // Extract from lines like: Authenticator{com.motorola.contacts...}
                    val start = trimmed.indexOf("{") + 1
                    val end = trimmed.indexOf("}")
                    if (start > 0 && end > start) {
                        val pkg = trimmed.substring(start, end)
                        if (pkg.contains(".") && !pkg.contains(" ")) {
                            packages.add(pkg)
                        }
                    }
                }
                trimmed.contains("@") && trimmed.contains("type=") -> {
                    // Extract package from account entries
                    val regex = """type=([a-zA-Z0-9._]+)""".toRegex()
                    regex.find(trimmed)?.groupValues?.get(1)?.let { packages.add(it) }
                }
            }
        }

        val resultPackages = packages.filter { it.isNotEmpty() }.sorted()
        Log.d(TAG, AccountDiagnosticsFormatter.formatProviderPackages(resultPackages))
        return resultPackages
    }

    /**
     * Disable a specific package via `pm disable-user`.
     * Returns true if successful.
     */
    fun disablePackage(packageName: String): Boolean {
        Log.i(
            TAG,
            "Running: pm disable-user --user 0 ${AccountDiagnosticsFormatter.redactPackageName(packageName)}",
        )
        val result = runSetupCommand("pm", "disable-user", "--user", "0", packageName)
        Log.d(TAG, "pm disable result: exit=${result.exitCode} error=${result.diagnostic}")
        return result.isSuccess
    }

    /**
     * Enable a specific package via `pm enable`.
     * Returns true if successful.
     */
    fun enablePackage(packageName: String): Boolean {
        Log.i(
            TAG,
            "Running: pm enable --user 0 ${AccountDiagnosticsFormatter.redactPackageName(packageName)}",
        )
        val result = runSetupCommand("pm", "enable", "--user", "0", packageName)
        Log.d(TAG, "pm enable result: exit=${result.exitCode} error=${result.diagnostic}")
        return result.isSuccess
    }

    /**
     * Check for managed profiles (Work Profile, etc.) that would block Device Owner enrollment.
     * Returns a list of managed profile user IDs and names, or empty list if none exist.
     * Wasted cannot be Device Owner if ANY managed profile exists.
     */
    fun getManagedProfiles(): List<Pair<Int, String>> {
        Log.i(TAG, "Running: dumpsys user")
        val result = runSetupCommand("dumpsys", "user")
        if (!result.isSuccess) {
            throw Exception("dumpsys user failed: ${result.diagnostic}")
        }
        val output = result.combinedOutput()
        Log.d(TAG, "dumpsys user output length: ${output.length}")

        val profiles = mutableListOf<Pair<Int, String>>()
        
        // Parse output looking for managed profiles
        // AOSP format: UserInfo{id:name:flags} with flags as hexadecimal (Integer.toHexString).
        val lines = output.split("\n")
        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.contains("UserInfo{") && trimmed.contains("}")) {
                try {
                    val start = trimmed.indexOf("{") + 1
                    val end = trimmed.indexOf("}")
                    if (start > 0 && end > start) {
                        val content = trimmed.substring(start, end)
                        val firstColon = content.indexOf(':')
                        val lastColon = content.lastIndexOf(':')
                        if (firstColon > 0 && lastColon > firstColon) {
                            val userId = content.substring(0, firstColon).trim().toIntOrNull()
                                ?: continue
                            val userName = content.substring(firstColon + 1, lastColon)
                            val rawFlags = content.substring(lastColon + 1).trim()
                            val hexFlags = rawFlags.removePrefix("0x").removePrefix("0X")
                            if (hexFlags.isEmpty() || hexFlags.length > 8 ||
                                hexFlags.any { it.digitToIntOrNull(16) == null }
                            ) {
                                continue
                            }
                            val flags = hexFlags.toLong(16).toInt()
                            // Flag 0x20 = MANAGED_PROFILE, 0x30 = managed profile type
                            if ((flags and 0x20) != 0 || (flags and 0x30) == 0x30) {
                                Log.w(
                                    TAG,
                                    "Found managed profile: userId=$userId " +
                                        "name=${AccountDiagnosticsFormatter.redactProfileName(userName)} " +
                                        "flags=$flags",
                                )
                                profiles.add(Pair(userId, userName))
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.d(TAG, "Error parsing UserInfo line: ${e.javaClass.simpleName}")
                }
            }
        }
        Log.d(TAG, "Managed profiles detected: ${profiles.size}")

        return profiles
    }

    /**
     * Remove a managed profile by user ID.
     * After removal, device can become Device Owner.
     */
    fun removeManagedProfile(userId: Int): Boolean {
        Log.i(TAG, "Running: pm remove-user $userId")
        val result = runSetupCommand("pm", "remove-user", userId.toString())
        Log.d(TAG, "pm remove-user result: exit=${result.exitCode} error=${result.diagnostic}")
        return result.isSuccess
    }

    /**
     * Check for hidden or synced accounts on the device via `dumpsys account list`.
     * Returns a user-readable string: either "No accounts detected" or a list of found accounts.
     * Requires Shizuku to be running and shell to be connected.
     */
    fun checkHiddenAccounts(): String = try {
        if (shell == null) {
            return ctx.getString(R.string.shizuku_shell_not_connected_check)
        }
        Log.i(TAG, "Running: dumpsys account list")
        val result = runSetupCommand("dumpsys", "account", "list")
        val output = result.combinedOutput()
        Log.d(
            TAG,
            "dumpsys account list success=${result.isSuccess} " +
                AccountDiagnosticsFormatter.formatAccountListSummary(output),
        )
        if (!result.isProcessSuccess) {
            ctx.getString(R.string.shizuku_error_checking_accounts, result.diagnostic)
        } else {
            when {
                output.isBlank() || output.contains("Accounts: 0", ignoreCase = true) ||
                    output.contains("No accounts", ignoreCase = true) -> {
                    Log.i(TAG, "No accounts detected")
                    ctx.getString(R.string.shizuku_no_accounts)
                }
                else -> {
                    Log.w(
                        TAG,
                        "Found accounts: " + AccountDiagnosticsFormatter.formatAccountListSummary(output),
                    )
                    ctx.getString(R.string.shizuku_accounts_detected, output)
                }
            }
        }
    } catch (e: Exception) {
        Log.e(TAG, "checkHiddenAccounts failed: ${e.javaClass.simpleName}")
        ctx.getString(
            R.string.shizuku_error_checking_accounts,
            e.message.orEmpty(),
        )
    }

    companion object {
        private const val TAG = "ShizukuManager"
        const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
        private const val RC_PERMISSION = 1
        private const val SHELL_VERSION = 2
        private const val SETUP_COMMAND_TIMEOUT_MS = 15_000L

        /** Locale-independent success detection for [checkHiddenAccounts] output. */
        fun isNoAccountsResult(result: String): Boolean =
            result.trimStart().startsWith("✓")
    }
}
