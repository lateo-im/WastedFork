package me.lucky.wasted.admin.privilege

import android.os.Build

import org.lsposed.hiddenapibypass.HiddenApiBypass

/**
 * Isolated hidden-API exemption used only by the Dhizuku DevicePolicyManager binder bridge.
 *
 * The Dhizuku client needs to wrap the system DPM binder (`DevicePolicyManager.mService`).
 * Access to that hidden field and the hidden `IDevicePolicyManager` interface is exempted
 * narrowly for the `android.app.admin` package instead of globally disabling hidden-API
 * enforcement for the whole app. Any failure is ignored and surfaced by the caller as a
 * normal binder failure.
 */
internal object HiddenApiExemptions {
    @Volatile
    private var applied = false

    fun ensureAdminExemptions() {
        if (applied) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            applied = true
            return
        }
        synchronized(this) {
            if (applied) return
            runCatching {
                HiddenApiBypass.addHiddenApiExemptions(
                    "Landroid/app/admin/DevicePolicyManager;",
                    "Landroid/app/admin/IDevicePolicyManager;",
                )
            }
            applied = true
        }
    }
}
