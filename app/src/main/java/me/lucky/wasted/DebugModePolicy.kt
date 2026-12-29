package me.lucky.wasted

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo

/**
 * Build-type defaults and fail-closed state model for Debug Mode.
 *
 * Debug builds start with Debug Mode ON so wipe paths stay blocked during development.
 * Release builds start with Debug Mode OFF so a fresh emergency installation is not silently
 * suppressed. A stored explicit value always wins; unreadable, corrupt, wrong-type, or
 * initialized-but-missing state fails closed (ON) in every build type.
 *
 * The version marker distinguishes a fresh install (marker absent) from a store that was
 * initialized and later lost its value (marker present, value missing). When a separate marker
 * store is available, losing the main store while the marker survives also fails closed.
 */
object DebugModePolicy {
    const val DEBUG_MODE_KEY = "debug_mode"
    const val STATE_VERSION_KEY = "debug_mode_state_version"
    const val STATE_VERSION = 1

    data class State(
        val stored: Boolean?,
        val initialized: Boolean,
        val readFailed: Boolean,
    )

    private data class Marker(val present: Boolean, val valid: Boolean)

    fun defaultForBuild(isDebuggable: Boolean): Boolean = isDebuggable

    fun resolve(
        stored: Boolean?,
        isDebuggable: Boolean,
        readFailed: Boolean = false,
        initialized: Boolean = false,
    ): Boolean = resolve(State(stored, initialized, readFailed), isDebuggable)

    fun resolve(state: State, isDebuggable: Boolean): Boolean =
        resolveWithDefault(state, defaultForBuild(isDebuggable))

    fun resolveWithDefault(state: State, defaultDebugMode: Boolean): Boolean = when {
        state.readFailed -> true
        state.stored != null -> state.stored
        state.initialized -> true
        else -> defaultDebugMode
    }

    /**
     * Reads the explicit Debug Mode state without falling back to a factory default.
     *
     * Uses [SharedPreferences.getAll] so wrong decoded value types (which the typed getters
     * silently coerce to the supplied default) and decode exceptions are detected and fail
     * closed instead of returning the default.
     */
    fun read(prefs: SharedPreferences, markerPrefs: SharedPreferences? = null): State {
        return try {
            val all = prefs.all
            val mainMarker = markerFrom(all) ?: return State(null, true, true)
            val extraMarker = if (markerPrefs != null && markerPrefs !== prefs) {
                val markerAll = markerPrefs.all
                markerFrom(markerAll) ?: return State(null, true, true)
            } else {
                Marker(false, true)
            }
            val stored = if (all.containsKey(DEBUG_MODE_KEY)) {
                when (val raw = all[DEBUG_MODE_KEY]) {
                    is Boolean -> raw
                    else -> return State(null, mainMarker.present || extraMarker.present, true)
                }
            } else {
                null
            }
            State(
                stored = stored,
                initialized = mainMarker.present || extraMarker.present,
                readFailed = false,
            )
        } catch (_: Throwable) {
            State(stored = null, initialized = true, readFailed = true)
        }
    }

    /**
     * Persists Debug Mode with commit + read-back verification on the primary store, the
     * device-protected plaintext mirror, and the optional marker store. A failure restores
     * the previous state where possible and returns false so callers never report a false
     * "applied".
     */
    fun writeVerified(
        primary: SharedPreferences,
        mirror: SharedPreferences?,
        value: Boolean,
        markerPrefs: SharedPreferences? = null,
    ): Boolean {
        val primaryBefore = read(primary, markerPrefs)
        val mirrorBefore = mirror?.takeIf { it !== primary }?.let { read(it, markerPrefs) }
        val markerBefore = markerPrefs
            ?.takeIf { it !== primary && it !== mirror }
            ?.let { markerState(it) }
        if (!commitVerified(primary, value)) {
            restore(primary, primaryBefore)
            restoreMarker(markerPrefs, markerBefore)
            return false
        }
        val effectiveMirror = mirror?.takeIf { it !== primary }
        if (effectiveMirror != null) {
            if (!commitVerified(effectiveMirror, value)) {
                restore(effectiveMirror, mirrorBefore ?: State(null, false, false))
                restore(primary, primaryBefore)
                restoreMarker(markerPrefs, markerBefore)
                return false
            }
        }
        val effectiveMarker = markerPrefs?.takeIf { it !== primary && it !== mirror }
        if (effectiveMarker != null) {
            if (!commitVerifiedMarker(effectiveMarker)) {
                restoreMarker(effectiveMarker, markerBefore)
                if (effectiveMirror != null) {
                    restore(effectiveMirror, mirrorBefore ?: State(null, false, false))
                }
                restore(primary, primaryBefore)
                return false
            }
        }
        return true
    }

    fun writeVerified(
        prefs: SharedPreferences,
        value: Boolean,
        markerPrefs: SharedPreferences? = null,
    ): Boolean = writeVerified(prefs, null, value, markerPrefs)

    private fun markerFrom(all: Map<String, *>): Marker? {
        if (!all.containsKey(STATE_VERSION_KEY)) return Marker(false, true)
        return when (val raw = all[STATE_VERSION_KEY]) {
            is Int -> if (raw == STATE_VERSION) Marker(true, true) else null
            else -> null
        }
    }

    private fun markerState(prefs: SharedPreferences): State {
        return try {
            val marker = markerFrom(prefs.all)
            if (marker == null || !marker.valid) {
                State(null, true, true)
            } else {
                State(null, marker.present, readFailed = false)
            }
        } catch (_: Throwable) {
            State(null, true, true)
        }
    }

    private fun commitVerified(prefs: SharedPreferences, value: Boolean): Boolean {
        val committed = try {
            prefs.edit()
                .putInt(STATE_VERSION_KEY, STATE_VERSION)
                .putBoolean(DEBUG_MODE_KEY, value)
                .commit()
        } catch (_: Throwable) {
            false
        }
        if (!committed) return false
        val after = read(prefs)
        return !after.readFailed &&
            after.initialized &&
            after.stored == value
    }

    private fun commitVerifiedMarker(prefs: SharedPreferences): Boolean {
        val committed = try {
            prefs.edit()
                .putInt(STATE_VERSION_KEY, STATE_VERSION)
                .commit()
        } catch (_: Throwable) {
            false
        }
        if (!committed) return false
        val state = markerState(prefs)
        return !state.readFailed && state.initialized
    }

    private fun restore(prefs: SharedPreferences, previous: State) {
        if (previous.readFailed) return
        try {
            val editor = prefs.edit()
            when {
                previous.stored != null -> {
                    if (previous.initialized) {
                        editor.putInt(STATE_VERSION_KEY, STATE_VERSION)
                    } else {
                        editor.remove(STATE_VERSION_KEY)
                    }
                    editor.putBoolean(DEBUG_MODE_KEY, previous.stored)
                }
                previous.initialized -> editor
                    .putInt(STATE_VERSION_KEY, STATE_VERSION)
                    .remove(DEBUG_MODE_KEY)
                else -> editor
                    .remove(STATE_VERSION_KEY)
                    .remove(DEBUG_MODE_KEY)
            }
            editor.commit()
        } catch (_: Throwable) {
            // Best-effort rollback only; the caller still reports the write as failed.
        }
    }

    private fun restoreMarker(prefs: SharedPreferences?, previous: State?) {
        if (prefs == null || previous == null) return
        try {
            val editor = prefs.edit()
            if (previous.initialized) {
                editor.putInt(STATE_VERSION_KEY, STATE_VERSION)
            } else {
                editor.remove(STATE_VERSION_KEY)
            }
            editor.commit()
        } catch (_: Throwable) {
            // Best-effort rollback only; the caller still reports the write as failed.
        }
    }

    fun isDebuggable(context: Context): Boolean =
        (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
}

class DebugModePersistenceException(message: String) : IllegalStateException(message)
