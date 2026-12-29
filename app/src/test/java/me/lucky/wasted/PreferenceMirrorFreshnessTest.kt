package me.lucky.wasted

import me.lucky.wasted.admin.ResetExecutor
import me.lucky.wasted.admin.ResetResult
import me.lucky.wasted.admin.wipe.FakeWipeBackend
import me.lucky.wasted.admin.wipe.WipeCapability
import me.lucky.wasted.admin.wipe.WipeOutcome
import me.lucky.wasted.p2p.models.DeviceSettingsSnapshot
import me.lucky.wasted.remote.RemoteDebugModeWriter
import me.lucky.wasted.remote.data.RemoteBootPolicy
import me.lucky.wasted.settings.LocalSettingsApplier
import me.lucky.wasted.settings.LocalSettingsEffects
import me.lucky.wasted.testing.InMemorySharedPreferences
import me.lucky.wasted.trigger.shared.TriggerAction

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PreferenceMirrorFreshnessTest {

    private class FakeEffects : LocalSettingsEffects {
        var enabledCalls = 0
        var timerCancelCalls = 0
        override fun setEnabled(enabled: Boolean) { enabledCalls++ }
        override fun setPanicKitEnabled(enabled: Boolean) = Unit
        override fun setTileEnabled(enabled: Boolean) = Unit
        override fun setShortcutEnabled(enabled: Boolean) = Unit
        override fun setBroadcastEnabled(enabled: Boolean) = Unit
        override fun setNotificationEnabled(enabled: Boolean) = Unit
        override fun updateForegroundRequiredEnabled() = Unit
        override fun updateApplicationEnabled() = Unit
        override fun cancelTimer() { timerCancelCalls++ }
    }

    private fun unlocked(
        credential: InMemorySharedPreferences,
        mirror: InMemorySharedPreferences,
        debuggable: Boolean = false,
    ) = Preferences.create(
        isUserUnlocked = true,
        isDebuggable = debuggable,
        directBootPrefs = mirror,
        credentialPrefs = { credential },
    )

    private fun locked(
        mirror: InMemorySharedPreferences,
        debuggable: Boolean = false,
    ) = Preferences.create(
        isUserUnlocked = false,
        isDebuggable = debuggable,
        directBootPrefs = mirror,
        credentialPrefs = { error("protected storage must not be opened before unlock") },
    )

    private fun snapshot(
        enabled: Boolean = true,
        wipeData: Boolean = true,
        triggerMask: Int = Trigger.LOCK.value or Trigger.USB.value or Trigger.BROADCAST.value,
        timeoutMs: Long = 90 * 60_000L,
        recastAction: String = "com.example.RECAST",
    ) = DeviceSettingsSnapshot(
        ownerDeviceId = "owner",
        ownerDeviceName = "device",
        appEnabled = enabled,
        wipeDataEnabled = wipeData,
        wipeEmbeddedSimEnabled = true,
        remoteResetConfirmationEnabled = false,
        triggerMask = triggerMask,
        inactivityTimeout = timeoutMs,
        tileDelayMs = 4321L,
        applicationOptionsMask = ApplicationOption.SIGNAL.value,
        recastEnabled = true,
        recastAction = recastAction,
        recastReceiver = "com.example/.Receiver",
        recastExtraKey = "extra_key",
        recastExtraValue = "extra_value",
        deviceAdminActive = false,
        resetSupported = true,
        resetSupportMessage = "ok",
        usbDetectionEnabled = true,
        autoLockEnabled = true,
        updatedAt = 123L,
    )

    @Test
    fun `unlocked preference setters write through to the locked plaintext mirror`() {
        val credential = InMemorySharedPreferences()
        val mirror = InMemorySharedPreferences()
        val prefs = unlocked(credential, mirror)

        prefs.isEnabled = true
        prefs.triggers = Trigger.BROADCAST.value or Trigger.LOCK.value
        prefs.isWipeData = true
        prefs.isWipeEmbeddedSim = true
        prefs.isRecastEnabled = true
        prefs.recastAction = "com.example.ACTION"
        prefs.recastReceiver = "com.example/.Receiver"
        prefs.recastExtraKey = "k"
        prefs.recastExtraValue = "v"
        prefs.secret = "trigger-secret"
        prefs.triggerLockCount = 42
        prefs.triggerTileDelay = 1500L
        prefs.triggerApplicationOptions = ApplicationOption.TELEGRAM.value

        val locked = locked(mirror)
        assertTrue(locked.isEnabled)
        assertEquals(Trigger.BROADCAST.value or Trigger.LOCK.value, locked.triggers)
        assertTrue(locked.isWipeData)
        assertTrue(locked.isWipeEmbeddedSim)
        assertTrue(locked.isRecastEnabled)
        assertEquals("com.example.ACTION", locked.recastAction)
        assertEquals("com.example/.Receiver", locked.recastReceiver)
        assertEquals("k", locked.recastExtraKey)
        assertEquals("v", locked.recastExtraValue)
        assertEquals("trigger-secret", locked.secret)
        assertEquals(42, locked.triggerLockCount)
        assertEquals(1500L, locked.triggerTileDelay)
        assertEquals(ApplicationOption.TELEGRAM.value, locked.triggerApplicationOptions)
    }

    @Test
    fun `local settings applier writes every relevant field through to the locked mirror`() {
        val credential = InMemorySharedPreferences()
        val mirror = InMemorySharedPreferences()
        val prefs = unlocked(credential, mirror)
        val bootPolicy = RemoteBootPolicy(mirror, defaultDebugMode = false)
        val effects = FakeEffects()
        val applier = LocalSettingsApplier.createForTest(prefs, bootPolicy, effects)

        prefs.secret = "secret-value"
        applier.setMasterEnabled(true)
        applier.setWipeData(true)
        applier.setWipeEmbeddedSim(true)
        applier.setTrigger(Trigger.LOCK, true)
        applier.setTrigger(Trigger.USB, true)
        applier.setRecastEnabled(true)
        applier.setRecastAction("com.example.ACTION")
        applier.setRecastReceiver("com.example/.Receiver")
        applier.setRecastExtraKey("key")
        applier.setRecastExtraValue("value")
        applier.setLockTimerMinutes(75)
        applier.setTileDelay(2500L)
        applier.setApplicationOption(ApplicationOption.SIGNAL, true)

        val locked = locked(mirror)
        assertTrue(locked.isEnabled)
        assertTrue(locked.isWipeData)
        assertTrue(locked.isWipeEmbeddedSim)
        assertTrue(locked.triggers and Trigger.LOCK.value != 0)
        assertTrue(locked.triggers and Trigger.USB.value != 0)
        assertTrue(locked.isRecastEnabled)
        assertEquals("com.example.ACTION", locked.recastAction)
        assertEquals("com.example/.Receiver", locked.recastReceiver)
        assertEquals("key", locked.recastExtraKey)
        assertEquals("value", locked.recastExtraValue)
        assertEquals("secret-value", locked.secret)
        assertEquals(75, locked.triggerLockCount)
        assertEquals(2500L, locked.triggerTileDelay)
        assertEquals(ApplicationOption.SIGNAL.value, locked.triggerApplicationOptions)
        assertTrue(locked.triggers and Trigger.LOCK.value != 0)
        assertTrue(bootPolicy.lockTriggerEnabled)
        assertTrue(bootPolicy.usbTriggerEnabled)
        assertEquals(75, bootPolicy.lockTimerMinutes)
    }

    @Test
    fun `p2p snapshot apply writes through to the locked mirror`() {
        val credential = InMemorySharedPreferences()
        val mirror = InMemorySharedPreferences()
        val prefs = unlocked(credential, mirror)
        val bootPolicy = RemoteBootPolicy(mirror, defaultDebugMode = true)
        val effects = FakeEffects()
        val applier = LocalSettingsApplier.createForTest(prefs, bootPolicy, effects)

        applier.applySnapshot(snapshot())

        val locked = locked(mirror)
        assertTrue(locked.isEnabled)
        assertTrue(locked.isWipeData)
        assertTrue(locked.isWipeEmbeddedSim)
        assertEquals(
            Trigger.LOCK.value or Trigger.USB.value or Trigger.BROADCAST.value,
            locked.triggers,
        )
        assertEquals(90, locked.triggerLockCount)
        assertEquals(4321L, locked.triggerTileDelay)
        assertEquals(ApplicationOption.SIGNAL.value, locked.triggerApplicationOptions)
        assertTrue(locked.isRecastEnabled)
        assertEquals("com.example.RECAST", locked.recastAction)
        assertEquals("com.example/.Receiver", locked.recastReceiver)
        assertEquals("extra_key", locked.recastExtraKey)
        assertEquals("extra_value", locked.recastExtraValue)
        assertTrue(bootPolicy.lockTriggerEnabled)
        assertTrue(bootPolicy.usbTriggerEnabled)
        assertEquals(90, bootPolicy.lockTimerMinutes)
        assertEquals(1, effects.enabledCalls)
    }

    @Test
    fun `pre-unlock path never opens protected storage`() {
        val mirror = InMemorySharedPreferences()
        mirror.seed("enabled", true)
        mirror.seed("triggers", Trigger.BROADCAST.value)
        mirror.seed("wipe_data", true)

        var protectedOpened = false
        val locked = Preferences.create(
            isUserUnlocked = false,
            isDebuggable = false,
            directBootPrefs = mirror,
            credentialPrefs = {
                protectedOpened = true
                error("protected storage must not be opened before unlock")
            },
        )

        assertTrue(locked.isEnabled)
        assertEquals(Trigger.BROADCAST.value, locked.triggers)
        assertTrue(locked.isWipeData)
        assertFalse(locked.isDebugMode)

        assertFalse(protectedOpened)
    }

    @Test
    fun `debug mode on via preferences blocks wipe with zero destructive calls`() {
        val credential = InMemorySharedPreferences()
        val mirror = InMemorySharedPreferences()
        val prefs = unlocked(credential, mirror, debuggable = false)
        prefs.isEnabled = true
        prefs.triggers = Trigger.BROADCAST.value
        prefs.isWipeData = true
        prefs.isDebugMode = true

        val locked = locked(mirror, debuggable = false)
        assertTrue(locked.isDebugMode)

        val backend = FakeWipeBackend(
            "full",
            WipeCapability.FULL_RESET,
            outcome = WipeOutcome.ACCEPTED,
        )
        val result = ResetExecutor({ locked.isDebugMode }, listOf(backend)).execute()
        assertTrue(result is ResetResult.DebugBlocked)
        assertEquals(0, backend.attemptCalls)

        var resetCalls = 0
        val outcome = TriggerAction.execute(
            trigger = Trigger.BROADCAST,
            parameters = TriggerAction.Parameters(
                isEnabled = locked.isEnabled,
                triggerMask = locked.triggers,
                isWipeData = locked.isWipeData,
                isRecastEnabled = locked.isRecastEnabled,
                safe = true,
            ),
            lock = {},
            reset = {
                resetCalls++
                ResetExecutor({ locked.isDebugMode }, listOf(backend)).execute()
            },
            recast = {},
        )
        assertEquals(1, resetCalls)
        assertTrue(outcome.resetResult is ResetResult.DebugBlocked)
        assertEquals(0, backend.attemptCalls)
    }

    @Test
    fun `debug mode on via boot policy blocks wipe with zero destructive calls`() {
        val mirror = InMemorySharedPreferences()
        val bootPolicy = RemoteBootPolicy(mirror, defaultDebugMode = false)
        bootPolicy.debugMode = true

        val locked = locked(mirror, debuggable = false)
        assertTrue(locked.isDebugMode)
        assertTrue(bootPolicy.debugMode)

        val backend = FakeWipeBackend(
            "full",
            WipeCapability.FULL_RESET,
            outcome = WipeOutcome.ACCEPTED,
        )
        val result = ResetExecutor({ bootPolicy.debugMode }, listOf(backend)).execute()
        assertTrue(result is ResetResult.DebugBlocked)
        assertEquals(0, backend.attemptCalls)
    }

    @Test
    fun `boot policy reads lock trigger settings from the fresh mirror before sync`() {
        val credential = InMemorySharedPreferences()
        val mirror = InMemorySharedPreferences()
        val prefs = unlocked(credential, mirror)
        prefs.triggers = Trigger.LOCK.value or Trigger.USB.value
        prefs.triggerLockCount = 33

        val bootPolicy = RemoteBootPolicy(mirror, defaultDebugMode = false)
        assertTrue(bootPolicy.lockTriggerEnabled)
        assertTrue(bootPolicy.usbTriggerEnabled)
        assertEquals(33, bootPolicy.lockTimerMinutes)
    }

    @Test
    fun `boot policy syncFrom keeps the fresh mirror in sync`() {
        val credential = InMemorySharedPreferences()
        val mirror = InMemorySharedPreferences()
        val prefs = unlocked(credential, mirror)
        val bootPolicy = RemoteBootPolicy(mirror, defaultDebugMode = false)

        prefs.isEnabled = true
        prefs.triggers = Trigger.LOCK.value or Trigger.USB.value
        prefs.triggerLockCount = 55
        prefs.isDebugMode = true
        bootPolicy.syncFrom(prefs)

        val locked = locked(mirror)
        assertTrue(locked.isEnabled)
        assertEquals(Trigger.LOCK.value or Trigger.USB.value, locked.triggers)
        assertEquals(55, locked.triggerLockCount)
        assertTrue(locked.isDebugMode)
        assertTrue(bootPolicy.lockTriggerEnabled)
        assertTrue(bootPolicy.usbTriggerEnabled)
        assertEquals(55, bootPolicy.lockTimerMinutes)
        assertTrue(bootPolicy.hasSnapshot())
    }

    @Test
    fun `remote engine writer persists debug mode on through normal and direct boot paths`() {
        // Normal credential-protected mode writes the credential store and DPS mirror.
        val credential = InMemorySharedPreferences()
        val mirror = InMemorySharedPreferences()
        val normalPrefs = unlocked(credential, mirror)
        val normalPolicy = RemoteBootPolicy(mirror, defaultDebugMode = false)

        RemoteDebugModeWriter.persist(false, true, normalPolicy) { normalPrefs }

        val normalLocked = locked(mirror)
        assertTrue(normalLocked.isDebugMode)
        val normalBackend = FakeWipeBackend("full", WipeCapability.FULL_RESET, outcome = WipeOutcome.ACCEPTED)
        assertTrue(
            ResetExecutor({ normalLocked.isDebugMode }, listOf(normalBackend)).execute()
                is ResetResult.DebugBlocked,
        )
        assertEquals(0, normalBackend.attemptCalls)

        // Direct boot writes only the DPS plaintext policy/mirror, no protected storage.
        val directMirror = InMemorySharedPreferences()
        val directPolicy = RemoteBootPolicy(directMirror, defaultDebugMode = false)
        RemoteDebugModeWriter.persist(true, true, directPolicy) {
            error("normal credential preferences must not be used in direct boot")
        }

        val directLocked = locked(directMirror)
        assertTrue(directLocked.isDebugMode)
        val directBackend = FakeWipeBackend("full", WipeCapability.FULL_RESET, outcome = WipeOutcome.ACCEPTED)
        assertTrue(
            ResetExecutor({ directLocked.isDebugMode }, listOf(directBackend)).execute()
                is ResetResult.DebugBlocked,
        )
        assertEquals(0, directBackend.attemptCalls)
    }

    @Test
    fun `failed remote debug mode write propagates instead of claiming success`() {
        val credential = InMemorySharedPreferences()
        val mirror = InMemorySharedPreferences()
        val prefs = unlocked(credential, mirror)
        val policy = RemoteBootPolicy(mirror, defaultDebugMode = false)
        credential.commitResult = false

        assertThrows(DebugModePersistenceException::class.java) {
            RemoteDebugModeWriter.persist(false, true, policy) { prefs }
        }
        assertFalse(prefs.isDebugMode)
        assertFalse(locked(mirror).isDebugMode)
    }
}
