package me.lucky.wasted.admin

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment

import me.lucky.wasted.Preferences
import me.lucky.wasted.admin.wipe.ManualStoragePolicy
import me.lucky.wasted.admin.wipe.WipeBackends
import me.lucky.wasted.admin.wipe.WipeFlags
import me.lucky.wasted.admin.wipe.WipeStatusProvider
import me.lucky.wasted.admin.wipe.WipeSupport
import me.lucky.wasted.admin.wipe.WipeSupportStatus

class DeviceAdminManager(private val ctx: Context) {
    data class ResetSupport(
        val isSupported: Boolean,
        val userMessage: String,
    )

    private val dpm = ctx.getSystemService(DevicePolicyManager::class.java)
    private val deviceAdmin by lazy { ComponentName(ctx, DeviceAdminReceiver::class.java) }
    private val prefs by lazy { Preferences.new(ctx) }
    private val statusProvider by lazy {
        WipeStatusProvider(
            createBackends = { WipeBackends.create(ctx) },
            hasExternalStoragePermission = { hasManageExternalStoragePermission() },
        )
    }

    fun remove() = dpm?.removeActiveAdmin(deviceAdmin)
    fun isActive() = dpm?.isAdminActive(deviceAdmin) ?: false
    fun isDeviceOwner() = dpm?.isDeviceOwnerApp(ctx.packageName) == true
    fun isProfileOwner() = dpm?.isProfileOwnerApp(ctx.packageName) == true

    fun getManagementSummary(): String {
        return when {
            isDeviceOwner() -> "Wasted is enrolled as Device Owner on this phone"
            isOrgOwnedProfileOwner() -> "Wasted manages this phone as an organization-owned profile owner"
            isProfileOwner() -> "Wasted is enrolled as a profile owner on this phone"
            isActive() -> "Device Admin is active on this phone"
            else -> "Wasted is not enrolled on this phone"
        }
    }

    fun lockNow() { if (!lockPrivilegedNow()) dpm?.lockNow() }

    /**
     * One read-only support+tier snapshot derived from backend readiness. Device Admin active
     * state alone never makes reset unsupported: Shizuku and the always-present manual backend
     * are included. UI and tile consumers load this once off the main thread and reuse it.
     */
    fun getWipeStatusSnapshot(): WipeSupportStatus = statusProvider.snapshot()

    /**
     * Read-only support summary derived from backend readiness. Device Admin active state alone
     * never makes reset unsupported: Shizuku and the always-present manual backend are included.
     */
    fun getResetSupport(): ResetSupport {
        val status = getWipeStatusSnapshot()
        return ResetSupport(
            isSupported = status.isSupported,
            userMessage = status.userMessage,
        )
    }

    /**
     * Returns the current wipe tier:
     * 1 = a full-reset backend is ready (Device Owner/org-owned, legacy admin on Android 13-)
     * 2 = a strong best-effort backend (such as Shizuku) is ready
     * 3 = MANAGE_EXTERNAL_STORAGE/file deletion is ready
     * 4 = own app data only
     */
    fun getProtectionTier(): Int = getWipeStatusSnapshot().tier

    private fun lockPrivilegedNow(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        var ok = true
        try {
            dpm?.getParentProfileInstance(deviceAdmin)?.lockNow()
        } catch (exc: SecurityException) { ok = false }
        if (!ok || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        try {
            dpm?.lockNow(DevicePolicyManager.FLAG_EVICT_CREDENTIAL_ENCRYPTION_KEY)
        } catch (exc: Exception) { ok = false }
        return ok
    }

    fun hasManageExternalStoragePermission(): Boolean = when (
        ManualStoragePolicy.strategyFor(Build.VERSION.SDK_INT)
    ) {
        ManualStoragePolicy.Strategy.MANAGE_EXTERNAL_STORAGE ->
            Environment.isExternalStorageManager()
        ManualStoragePolicy.Strategy.LEGACY_WRITE_PERMISSION,
        ManualStoragePolicy.Strategy.LEGACY_Q_SCOPED_STORAGE_OPT_OUT,
        -> ctx.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    fun makeRequestIntent() =
        Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
            .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, deviceAdmin)

    fun canUseFullDeviceWipeApi(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return false
        }

        val isDeviceOwner = isDeviceOwner()
        val isOrgOwnedProfileOwner = isOrgOwnedProfileOwner()

        return isDeviceOwner || isOrgOwnedProfileOwner
    }

    fun isOrgOwnedProfileOwner(): Boolean {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            isProfileOwner() &&
            dpm?.isOrganizationOwnedDeviceWithManagedProfile == true
    }

    fun buildLegacyWipeFlags(): Int = WipeFlags.legacy(Build.VERSION.SDK_INT)

    fun buildWipeDeviceFlags(): Int =
        WipeFlags.wipeDevice(Build.VERSION.SDK_INT, prefs.isWipeEmbeddedSim)
}
