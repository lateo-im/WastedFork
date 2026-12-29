package me.lucky.wasted.settings

import android.content.Context

import me.lucky.wasted.ApplicationOption
import me.lucky.wasted.Preferences
import me.lucky.wasted.Trigger
import me.lucky.wasted.Utils
import me.lucky.wasted.p2p.models.DeviceSettingsSnapshot
import me.lucky.wasted.remote.data.RemoteBootPolicy
import me.lucky.wasted.trigger.lock.TimerCoordinator

internal interface LocalSettingsEffects {
    fun setEnabled(enabled: Boolean)
    fun setPanicKitEnabled(enabled: Boolean)
    fun setTileEnabled(enabled: Boolean)
    fun setShortcutEnabled(enabled: Boolean)
    fun setBroadcastEnabled(enabled: Boolean)
    fun setNotificationEnabled(enabled: Boolean)
    fun updateForegroundRequiredEnabled()
    fun updateApplicationEnabled()
    fun cancelTimer()
}

private class AndroidLocalSettingsEffects(
    private val utils: Utils,
    private val timer: TimerCoordinator,
) : LocalSettingsEffects {
    override fun setEnabled(enabled: Boolean) = utils.setEnabled(enabled)
    override fun setPanicKitEnabled(enabled: Boolean) = utils.setPanicKitEnabled(enabled)
    override fun setTileEnabled(enabled: Boolean) = utils.setTileEnabled(enabled)
    override fun setShortcutEnabled(enabled: Boolean) = utils.setShortcutEnabled(enabled)
    override fun setBroadcastEnabled(enabled: Boolean) = utils.setBroadcastEnabled(enabled)
    override fun setNotificationEnabled(enabled: Boolean) = utils.setNotificationEnabled(enabled)
    override fun updateForegroundRequiredEnabled() = utils.updateForegroundRequiredEnabled()
    override fun updateApplicationEnabled() = utils.updateApplicationEnabled()
    override fun cancelTimer() = timer.cancel()
}

/**
 * Single write path for local settings shared by the UI, P2P sync, and remote sync.
 * Validates inputs, writes preferences (which write through synchronously to the DPS
 * plaintext mirror), updates Android components, and reschedules/cancels the lock timer
 * job as needed.
 */
class LocalSettingsApplier internal constructor(
    private val prefs: Preferences,
    private val bootPolicy: RemoteBootPolicy,
    private val effects: LocalSettingsEffects,
) {
    companion object {
        private const val MAX_LOCK_TIMER_MINUTES = 525_600

        fun create(ctx: Context) = LocalSettingsApplier(
            prefs = Preferences.new(ctx),
            bootPolicy = RemoteBootPolicy.new(ctx),
            effects = AndroidLocalSettingsEffects(
                utils = Utils(ctx),
                timer = TimerCoordinator.create(ctx),
            ),
        )

        internal fun createForTest(
            prefs: Preferences,
            bootPolicy: RemoteBootPolicy,
            effects: LocalSettingsEffects,
        ): LocalSettingsApplier = LocalSettingsApplier(prefs, bootPolicy, effects)
    }

    fun setMasterEnabled(enabled: Boolean) {
        prefs.isEnabled = enabled
        effects.setEnabled(enabled)
        if (!enabled) effects.cancelTimer()
    }

    fun setWipeData(enabled: Boolean) {
        prefs.isWipeData = enabled
    }

    fun setWipeEmbeddedSim(enabled: Boolean) {
        prefs.isWipeEmbeddedSim = enabled
    }

    fun setTrigger(trigger: Trigger, enabled: Boolean) {
        prefs.triggers = Utils.setFlag(prefs.triggers, trigger.value, enabled)
        when (trigger) {
            Trigger.PANIC_KIT -> effects.setPanicKitEnabled(enabled && prefs.isEnabled)
            Trigger.TILE -> effects.setTileEnabled(enabled && prefs.isEnabled)
            Trigger.SHORTCUT -> effects.setShortcutEnabled(enabled && prefs.isEnabled)
            Trigger.BROADCAST -> effects.setBroadcastEnabled(enabled && prefs.isEnabled)
            Trigger.NOTIFICATION -> effects.setNotificationEnabled(enabled && prefs.isEnabled)
            Trigger.LOCK, Trigger.USB -> effects.updateForegroundRequiredEnabled()
            Trigger.APPLICATION -> effects.updateApplicationEnabled()
        }
        if (trigger == Trigger.LOCK) {
            bootPolicy.lockTriggerEnabled = enabled
            if (!enabled) effects.cancelTimer()
        }
        if (trigger == Trigger.USB) bootPolicy.usbTriggerEnabled = enabled
    }

    fun setLockTimerMinutes(minutes: Int) {
        val safeMinutes = minutes.coerceIn(1, MAX_LOCK_TIMER_MINUTES)
        prefs.triggerLockCount = safeMinutes
        bootPolicy.lockTimerMinutes = safeMinutes
    }

    fun setTileDelay(ms: Long) {
        prefs.triggerTileDelay = ms
    }

    fun setApplicationOption(option: ApplicationOption, enabled: Boolean) {
        prefs.triggerApplicationOptions =
            Utils.setFlag(prefs.triggerApplicationOptions, option.value, enabled)
        effects.updateApplicationEnabled()
    }

    fun setRecastEnabled(enabled: Boolean) {
        prefs.isRecastEnabled = enabled
    }

    fun setRecastAction(action: String) {
        prefs.recastAction = action.trim()
    }

    fun setRecastReceiver(receiver: String) {
        prefs.recastReceiver = receiver.trim()
    }

    fun setRecastExtraKey(key: String) {
        prefs.recastExtraKey = key.trim()
    }

    fun setRecastExtraValue(value: String) {
        prefs.recastExtraValue = value.trim()
    }

    fun setRemoteResetConfirmationEnabled(enabled: Boolean) {
        prefs.remoteResetConfirmationEnabled = enabled
    }

    fun applySnapshot(settings: DeviceSettingsSnapshot) {
        prefs.isEnabled = settings.appEnabled
        prefs.isWipeData = settings.wipeDataEnabled
        prefs.isWipeEmbeddedSim = settings.wipeEmbeddedSimEnabled && settings.wipeDataEnabled
        prefs.remoteResetConfirmationEnabled = settings.remoteResetConfirmationEnabled
        prefs.triggers = settings.triggerMask
        prefs.triggerLockCount =
            (settings.inactivityTimeout / 60_000L).toInt().coerceIn(1, MAX_LOCK_TIMER_MINUTES)
        prefs.triggerTileDelay = settings.tileDelayMs
        prefs.triggerApplicationOptions = settings.applicationOptionsMask
        prefs.isRecastEnabled = settings.recastEnabled
        prefs.recastAction = settings.recastAction
        prefs.recastReceiver = settings.recastReceiver
        prefs.recastExtraKey = settings.recastExtraKey
        prefs.recastExtraValue = settings.recastExtraValue
        effects.setEnabled(settings.appEnabled)
        effects.updateForegroundRequiredEnabled()
        effects.updateApplicationEnabled()
        bootPolicy.syncFrom(prefs)
        if (!settings.appEnabled) effects.cancelTimer()
    }
}
