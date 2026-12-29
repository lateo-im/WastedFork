package me.lucky.wasted.remote.data

import android.content.Context
import android.content.SharedPreferences

import me.lucky.wasted.DebugModePersistenceException
import me.lucky.wasted.DebugModePolicy
import me.lucky.wasted.DirectBootPreferences
import me.lucky.wasted.Preferences
import me.lucky.wasted.Trigger

/**
 * Minimal, device-protected plaintext policy needed by the direct-boot remote agent.
 * It shares the device-protected plaintext preference mirror with [Preferences] (D10/LOW-01)
 * so every relevant write is immediately visible before unlock, without any dependency on
 * protected/encrypted storage. It enforces the same fail-closed Debug Mode state model as
 * [Preferences] (D11/F3).
 */
class RemoteBootPolicy(
    private val prefs: SharedPreferences,
    private val defaultDebugMode: Boolean = true,
    private val debugModeMarker: SharedPreferences? = null,
) {
    companion object {
        private const val LOCK_TRIGGER = "lock_trigger_enabled"
        private const val LOCK_TIMER = "lock_timer_minutes"
        private const val USB_TRIGGER = "usb_trigger_enabled"
        private const val INITIALIZED = "initialized"
        private const val TRIGGERS = "triggers"
        private const val TRIGGER_LOCK_COUNT = "trigger_lock_count"
        private const val DEFAULT_LOCK_TIMER_MINUTES = 10080

        fun new(ctx: Context): RemoteBootPolicy = RemoteBootPolicy(
            DirectBootPreferences.open(ctx),
            defaultDebugMode = DebugModePolicy.defaultForBuild(
                DebugModePolicy.isDebuggable(ctx),
            ),
            debugModeMarker = DirectBootPreferences.openDebugModeMarker(ctx),
        )
    }

    var debugMode: Boolean
        get() = DebugModePolicy.resolveWithDefault(
            DebugModePolicy.read(prefs, debugModeMarker),
            defaultDebugMode,
        )
        set(value) {
            if (!setDebugMode(value)) {
                throw DebugModePersistenceException("Unable to persist Debug Mode=$value")
            }
        }

    fun setDebugMode(value: Boolean): Boolean =
        DebugModePolicy.writeVerified(prefs, value, debugModeMarker)

    var lockTriggerEnabled: Boolean
        get() = runCatching {
            if (prefs.contains(LOCK_TRIGGER)) {
                prefs.getBoolean(LOCK_TRIGGER, false)
            } else {
                prefs.getInt(TRIGGERS, 0).and(Trigger.LOCK.value) != 0
            }
        }.getOrDefault(false)
        set(value) = putBoolean(LOCK_TRIGGER, value)

    var lockTimerMinutes: Int
        get() = runCatching {
            if (prefs.contains(LOCK_TIMER)) {
                prefs.getInt(LOCK_TIMER, DEFAULT_LOCK_TIMER_MINUTES)
            } else {
                prefs.getInt(TRIGGER_LOCK_COUNT, DEFAULT_LOCK_TIMER_MINUTES)
            }
        }.getOrDefault(DEFAULT_LOCK_TIMER_MINUTES)
        set(value) = putInt(LOCK_TIMER, value.coerceIn(1, 525600))

    var usbTriggerEnabled: Boolean
        get() = runCatching {
            if (prefs.contains(USB_TRIGGER)) {
                prefs.getBoolean(USB_TRIGGER, false)
            } else {
                prefs.getInt(TRIGGERS, 0).and(Trigger.USB.value) != 0
            }
        }.getOrDefault(false)
        set(value) = putBoolean(USB_TRIGGER, value)

    fun syncFrom(settings: Preferences) {
        debugMode = settings.isDebugMode
        lockTriggerEnabled = settings.triggers.and(Trigger.LOCK.value) != 0
        lockTimerMinutes = settings.triggerLockCount
        usbTriggerEnabled = settings.triggers.and(Trigger.USB.value) != 0
        putBoolean(INITIALIZED, true)
    }

    /** Apply the last direct-boot snapshot once CE storage becomes available. */
    fun applyTo(settings: Preferences): Boolean {
        if (!hasSnapshot()) return true
        if (!settings.setDebugMode(debugMode)) return false
        settings.triggerLockCount = lockTimerMinutes
        var triggers = settings.triggers
        triggers = setFlag(triggers, Trigger.LOCK.value, lockTriggerEnabled)
        triggers = setFlag(triggers, Trigger.USB.value, usbTriggerEnabled)
        settings.triggers = triggers
        return true
    }

    fun markSettingsApplied() {
        putBoolean(INITIALIZED, true)
    }

    fun hasSnapshot(): Boolean = runCatching {
        prefs.getBoolean(INITIALIZED, false)
    }.getOrDefault(false)

    private fun putBoolean(key: String, value: Boolean) {
        runCatching { prefs.edit().putBoolean(key, value).commit() }
    }

    private fun putInt(key: String, value: Int) {
        runCatching { prefs.edit().putInt(key, value).commit() }
    }

    private fun setFlag(mask: Int, flag: Int, enabled: Boolean): Int =
        if (enabled) mask or flag else mask and flag.inv()
}
