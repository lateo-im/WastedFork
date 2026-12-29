package me.lucky.wasted

import me.lucky.wasted.admin.ResetExecutor
import me.lucky.wasted.admin.ResetResult
import me.lucky.wasted.admin.wipe.FakeWipeBackend
import me.lucky.wasted.admin.wipe.WipeCapability
import me.lucky.wasted.admin.wipe.WipeOutcome
import me.lucky.wasted.testing.InMemorySharedPreferences
import me.lucky.wasted.trigger.shared.TriggerAction

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RobustPreferencesTest {

    private fun unlocked(
        credential: InMemorySharedPreferences,
        mirror: InMemorySharedPreferences,
        debuggable: Boolean = false,
    ) = Preferences.create(true, debuggable, mirror, { credential })

    @Test
    fun `credential read exception falls back to mirror and debug mode fails closed`() {
        val credential = InMemorySharedPreferences()
        val mirror = InMemorySharedPreferences()
        val prefs = unlocked(credential, mirror)
        prefs.isEnabled = true
        prefs.triggers = Trigger.BROADCAST.value
        prefs.isWipeData = true
        prefs.isRecastEnabled = true
        credential.readThrows = IllegalStateException("tink store unreadable")

        assertTrue(prefs.isEnabled)
        assertEquals(Trigger.BROADCAST.value, prefs.triggers)
        assertTrue(prefs.isWipeData)
        assertTrue(prefs.isRecastEnabled)
        assertTrue(prefs.isDebugMode)
        assertTrue(prefs.secret.isEmpty())

        val parameters = TriggerAction.parametersFromPreferences(
            preferences = { prefs },
            trigger = Trigger.BROADCAST,
            safe = true,
        )
        assertTrue(parameters.isEnabled)
        assertEquals(Trigger.BROADCAST.value, parameters.triggerMask)
        assertTrue(parameters.isWipeData)
        assertTrue(parameters.isRecastEnabled)

        val backend = FakeWipeBackend("full", WipeCapability.FULL_RESET, outcome = WipeOutcome.ACCEPTED)
        val result = ResetExecutor({ prefs.isDebugMode }, listOf(backend)).execute()
        assertTrue(result is ResetResult.DebugBlocked)
        assertEquals(0, backend.attemptCalls)
        assertFalse(prefs.setDebugMode(false))
        assertTrue(prefs.isDebugMode)
    }

    @Test
    fun `trigger parameter provider failure produces controlled fail closed parameters`() {
        val errors = mutableListOf<Throwable>()
        val parameters = TriggerAction.parametersFromPreferences(
            preferences = { throw IllegalStateException("storage unreadable") },
            trigger = Trigger.BROADCAST,
            safe = true,
            onError = { errors += it },
        )

        assertTrue(parameters.isEnabled)
        assertEquals(Trigger.BROADCAST.value, parameters.triggerMask)
        assertTrue(parameters.isWipeData)
        assertFalse(parameters.isRecastEnabled)
        assertTrue(parameters.safe)
        assertEquals(1, errors.size)

        val calls = mutableListOf<String>()
        val outcome = TriggerAction.execute(
            trigger = Trigger.BROADCAST,
            parameters = parameters,
            lock = { calls += "lock" },
            reset = { calls += "reset"; ResetResult.DebugBlocked("fail-closed") },
            recast = { calls += "recast" },
        )
        assertEquals(listOf("lock", "reset"), calls)
        assertTrue(outcome.resetResult is ResetResult.DebugBlocked)
        assertFalse(outcome.recastAttempted)
    }

    @Test
    fun `non debug mirror commit failure is observed and verified`() {
        val credential = InMemorySharedPreferences()
        val mirror = InMemorySharedPreferences()
        val prefs = unlocked(credential, mirror)
        val failures = mutableListOf<Pair<String, Boolean>>()
        prefs.onWriteFailure = { key, mirrorFailure -> failures += key to mirrorFailure }
        mirror.commitResult = false

        prefs.isEnabled = true

        assertTrue(credential.getBoolean("enabled", false))
        assertFalse(mirror.contains("enabled"))
        assertEquals(listOf("enabled" to true), failures)
    }

    @Test
    fun `non debug mirror read-back mismatch is observed`() {
        val credential = InMemorySharedPreferences()
        val mirror = InMemorySharedPreferences()
        val prefs = unlocked(credential, mirror)
        val failures = mutableListOf<Pair<String, Boolean>>()
        prefs.onWriteFailure = { key, mirrorFailure -> failures += key to mirrorFailure }
        mirror.dropWrites = true

        prefs.triggers = Trigger.BROADCAST.value

        assertEquals(Trigger.BROADCAST.value, credential.getInt("triggers", 0))
        assertFalse(mirror.contains("triggers"))
        assertEquals(listOf("triggers" to true), failures)
    }
}
