package me.lucky.wasted

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.preference.PreferenceManager

/**
 * Device-protected plaintext preference stores shared by the pre-unlock mirror and the
 * direct-boot policy. They deliberately do not depend on protected/encrypted storage so an
 * unreadable keystore cannot block trigger delivery or the Debug Mode gate before unlock
 * (owner decision D10; LOW-01 accepted risk).
 */
object DirectBootPreferences {
    private const val DEBUG_MODE_MARKER_FILE = "wasted_debug_mode_state_prefs"

    fun open(ctx: Context): SharedPreferences {
        val context = directBootContext(ctx)
        return PreferenceManager.getDefaultSharedPreferences(context)
    }

    /**
     * Separate plaintext marker file so a main store that is lost/emptied is still recognized
     * as initialized (fail-closed ON) instead of looking like a fresh release install.
     */
    fun openDebugModeMarker(ctx: Context): SharedPreferences =
        directBootContext(ctx).getSharedPreferences(DEBUG_MODE_MARKER_FILE, Context.MODE_PRIVATE)

    private fun directBootContext(ctx: Context): Context =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N)
            ctx.createDeviceProtectedStorageContext() else ctx
}
