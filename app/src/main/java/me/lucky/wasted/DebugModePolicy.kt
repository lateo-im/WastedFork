package me.lucky.wasted

import android.content.Context
import android.content.pm.ApplicationInfo

/**
 * Build-type defaults for Debug Mode.
 *
 * Debug builds start with Debug Mode ON so wipe paths stay blocked during development.
 * Release builds start with Debug Mode OFF so a fresh emergency installation is not silently
 * suppressed. A stored explicit value always wins; unreadable or corrupt preferences fail closed
 * (ON) in every build type.
 */
object DebugModePolicy {
    fun defaultForBuild(isDebuggable: Boolean): Boolean = isDebuggable

    fun resolve(
        stored: Boolean?,
        isDebuggable: Boolean,
        readFailed: Boolean = false,
    ): Boolean = when {
        readFailed -> true
        stored != null -> stored
        else -> defaultForBuild(isDebuggable)
    }

    fun isDebuggable(context: Context): Boolean =
        (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
}
