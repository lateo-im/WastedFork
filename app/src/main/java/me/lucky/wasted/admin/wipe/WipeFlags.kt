package me.lucky.wasted.admin.wipe

import android.app.admin.DevicePolicyManager
import android.os.Build

/** Preserves the baseline wipe flag rules while allowing API levels to be injected in tests. */
object WipeFlags {
    fun legacy(sdkInt: Int): Int =
        if (sdkInt >= Build.VERSION_CODES.Q) DevicePolicyManager.WIPE_SILENTLY else 0

    fun wipeDevice(sdkInt: Int, wipeEmbeddedSim: Boolean): Int {
        var flags = legacy(sdkInt)
        if (wipeEmbeddedSim && sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            flags = flags or DevicePolicyManager.WIPE_EUICC
        }
        return flags
    }
}
