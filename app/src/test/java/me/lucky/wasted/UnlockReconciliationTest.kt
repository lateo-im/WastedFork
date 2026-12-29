package me.lucky.wasted

import me.lucky.wasted.remote.data.RemoteBootPolicy
import me.lucky.wasted.testing.InMemorySharedPreferences

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UnlockReconciliationTest {

    private fun seedInitialized(prefs: InMemorySharedPreferences, value: Boolean? = null) {
        prefs.seed(DebugModePolicy.STATE_VERSION_KEY, DebugModePolicy.STATE_VERSION)
        if (value != null) prefs.seed(DebugModePolicy.DEBUG_MODE_KEY, value)
    }

    private fun unlocked(
        credential: InMemorySharedPreferences,
        mirror: InMemorySharedPreferences,
        marker: InMemorySharedPreferences? = null,
        debuggable: Boolean = false,
    ) = Preferences.create(true, debuggable, mirror, { credential }, marker)

    private fun locked(
        mirror: InMemorySharedPreferences,
        marker: InMemorySharedPreferences? = null,
        debuggable: Boolean = false,
    ) = Preferences.create(
        false,
        debuggable,
        mirror,
        { error("protected storage must not be opened before unlock") },
        marker,
    )

    @Test
    fun `direct boot debug mode on survives application unlock sequence`() {
        val credential = InMemorySharedPreferences()
        val mirror = InMemorySharedPreferences()
        val marker = InMemorySharedPreferences()
        val initial = unlocked(credential, mirror, marker)
        assertTrue(initial.setDebugMode(false))
        val directPolicy = RemoteBootPolicy(mirror, defaultDebugMode = false, debugModeMarker = marker)
        assertTrue(directPolicy.setDebugMode(true))

        val prefs = unlocked(credential, mirror, marker)
        assertTrue("mismatched valid states read fail-closed before reconcile", prefs.isDebugMode)

        val errors = mutableListOf<String>()
        val result = UnlockReconciliation.reconcile(prefs, directPolicy) { errors += it }
        assertTrue(errors.toString(), result.success)
        assertTrue(result.debugMode)
        assertTrue(result.debugModeReconciled)
        assertTrue(prefs.isDebugMode)
        assertTrue(locked(mirror, marker).isDebugMode)
        assertEquals(true, DebugModePolicy.read(credential, marker).stored)
        assertEquals(true, DebugModePolicy.read(mirror, marker).stored)
    }

    @Test
    fun `direct boot debug mode off survives application unlock sequence`() {
        val credential = InMemorySharedPreferences()
        val mirror = InMemorySharedPreferences()
        val marker = InMemorySharedPreferences()
        val initial = unlocked(credential, mirror, marker)
        assertTrue(initial.setDebugMode(true))
        val directPolicy = RemoteBootPolicy(mirror, defaultDebugMode = false, debugModeMarker = marker)
        assertTrue(directPolicy.setDebugMode(false))

        val prefs = unlocked(credential, mirror, marker)
        val errors = mutableListOf<String>()
        val result = UnlockReconciliation.reconcile(prefs, directPolicy) { errors += it }
        assertTrue(errors.toString(), result.success)
        assertFalse(result.debugMode)
        assertTrue(result.debugModeReconciled)
        assertFalse(prefs.isDebugMode)
        assertFalse(locked(mirror, marker).isDebugMode)
        assertEquals(false, DebugModePolicy.read(credential, marker).stored)
        assertEquals(false, DebugModePolicy.read(mirror, marker).stored)
    }

    @Test
    fun `initialized empty credential with valid mirror false stays fail closed on`() {
        val credential = InMemorySharedPreferences().apply { seedInitialized(this) }
        val mirror = InMemorySharedPreferences()
        val marker = InMemorySharedPreferences()
        val directPolicy = RemoteBootPolicy(mirror, defaultDebugMode = false, debugModeMarker = marker)
        assertTrue(directPolicy.setDebugMode(false))
        mirror.seed("initialized", true)

        val prefs = unlocked(credential, mirror, marker)
        val errors = mutableListOf<String>()
        val result = UnlockReconciliation.reconcile(prefs, directPolicy) { errors += it }

        assertFalse(result.success)
        assertFalse(result.debugModeReconciled)
        assertTrue(result.debugMode)
        assertTrue(prefs.isDebugMode)
        assertEquals(null, DebugModePolicy.read(credential, marker).stored)
        assertTrue(locked(mirror, marker).isDebugMode)
        assertTrue(errors.isNotEmpty())
    }

    @Test
    fun `wrong type credential with valid mirror false stays fail closed on`() {
        val credential = InMemorySharedPreferences()
        seedInitialized(credential)
        credential.seed(DebugModePolicy.DEBUG_MODE_KEY, "false")
        val mirror = InMemorySharedPreferences()
        val marker = InMemorySharedPreferences()
        val directPolicy = RemoteBootPolicy(mirror, defaultDebugMode = false, debugModeMarker = marker)
        assertTrue(directPolicy.setDebugMode(false))
        mirror.seed("initialized", true)

        val prefs = unlocked(credential, mirror, marker)
        val result = UnlockReconciliation.reconcile(prefs, directPolicy)

        assertFalse(result.success)
        assertTrue(result.debugMode)
        assertTrue(prefs.isDebugMode)
        assertEquals("false", credential.getAll()[DebugModePolicy.DEBUG_MODE_KEY])
        assertTrue(locked(mirror, marker).isDebugMode)
    }

    @Test
    fun `unreadable credential with valid mirror false stays fail closed on`() {
        val credential = InMemorySharedPreferences()
        seedInitialized(credential, false)
        val mirror = InMemorySharedPreferences()
        val marker = InMemorySharedPreferences()
        val directPolicy = RemoteBootPolicy(mirror, defaultDebugMode = false, debugModeMarker = marker)
        assertTrue(directPolicy.setDebugMode(false))
        mirror.seed("initialized", true)
        credential.readThrows = IllegalStateException("keystore invalidated")

        val prefs = unlocked(credential, mirror, marker)
        val errors = mutableListOf<String>()
        val result = UnlockReconciliation.reconcile(prefs, directPolicy) { errors += it }

        assertFalse(result.success)
        assertTrue(result.debugMode)
        assertTrue(prefs.isDebugMode)
        assertTrue(errors.isNotEmpty())
        assertTrue(locked(mirror, marker).isDebugMode)
    }

    @Test
    fun `credential store construction failure keeps debug mode fail closed`() {
        val mirror = InMemorySharedPreferences()
        mirror.seed("enabled", true)
        mirror.seed("triggers", Trigger.BROADCAST.value)
        mirror.seed("wipe_data", true)
        val marker = InMemorySharedPreferences()
        val policy = RemoteBootPolicy(mirror, defaultDebugMode = false, debugModeMarker = marker)
        assertTrue(policy.setDebugMode(false))

        val prefs = Preferences.create(
            true,
            false,
            mirror,
            { throw IllegalStateException("keystore invalidated") },
            marker,
        )
        assertTrue(prefs.isEnabled)
        assertEquals(Trigger.BROADCAST.value, prefs.triggers)
        assertTrue(prefs.isWipeData)
        assertTrue(prefs.isDebugMode)
        assertFalse(prefs.setDebugMode(false))
        assertTrue(prefs.isDebugMode)

        val result = UnlockReconciliation.reconcile(prefs, policy)
        assertFalse(result.success)
        assertTrue(result.debugMode)
        assertTrue(prefs.isDebugMode)
        assertTrue(locked(mirror, marker).isDebugMode)
    }

    @Test
    fun `write verified rolls back primary when only mirror commit fails`() {
        val credential = InMemorySharedPreferences()
        val mirror = InMemorySharedPreferences()
        val marker = InMemorySharedPreferences()
        val prefs = unlocked(credential, mirror, marker)
        assertTrue(prefs.setDebugMode(true))

        mirror.commitResult = false
        assertFalse(prefs.setDebugMode(false))

        assertTrue(prefs.isDebugMode)
        assertEquals(true, DebugModePolicy.read(credential, marker).stored)
        assertEquals(true, DebugModePolicy.read(mirror, marker).stored)
        assertEquals(DebugModePolicy.STATE_VERSION, marker.getAll()[DebugModePolicy.STATE_VERSION_KEY])
    }

    @Test
    fun `write verified rolls back primary when only mirror drops writes`() {
        val credential = InMemorySharedPreferences()
        val mirror = InMemorySharedPreferences()
        val marker = InMemorySharedPreferences()
        val prefs = unlocked(credential, mirror, marker)
        assertTrue(prefs.setDebugMode(true))

        mirror.dropWrites = true
        assertFalse(prefs.setDebugMode(false))

        assertTrue(prefs.isDebugMode)
        assertEquals(true, DebugModePolicy.read(credential, marker).stored)
        assertEquals(true, DebugModePolicy.read(mirror, marker).stored)
    }

    @Test
    fun `write verified rolls back both stores when only marker commit fails`() {
        val credential = InMemorySharedPreferences()
        val mirror = InMemorySharedPreferences()
        val marker = InMemorySharedPreferences()
        val prefs = unlocked(credential, mirror, marker)
        assertTrue(prefs.setDebugMode(true))

        marker.commitResult = false
        assertFalse(prefs.setDebugMode(false))

        assertTrue(prefs.isDebugMode)
        assertEquals(true, DebugModePolicy.read(credential, marker).stored)
        assertEquals(true, DebugModePolicy.read(mirror, marker).stored)
    }

    @Test
    fun `unlock reconciliation warning only claims debug mode stays on when fail closed`() {
        val success = UnlockReconciliationResult(
            debugModeReconciled = true,
            debugMode = false,
            directBootSnapshotApplied = true,
            mirrorSynced = true,
        )
        assertNull(UnlockReconciliationWarning.message(success))

        val syncFailureDebugOff = UnlockReconciliationResult(
            debugModeReconciled = true,
            debugMode = false,
            directBootSnapshotApplied = true,
            mirrorSynced = false,
            errors = listOf("DPS mirror sync reported failure"),
        )
        val neutral = UnlockReconciliationWarning.message(syncFailureDebugOff)
        assertNotNull(neutral)
        assertTrue(neutral!!.contains("not fully reconciled", ignoreCase = true))
        assertFalse(neutral.contains("Debug Mode stays ON", ignoreCase = true))
        assertTrue(neutral.contains("Debug Mode", ignoreCase = true))

        val syncFailureDebugOn = UnlockReconciliationResult(
            debugModeReconciled = true,
            debugMode = true,
            directBootSnapshotApplied = true,
            mirrorSynced = false,
            errors = listOf("DPS mirror sync reported failure"),
        )
        val onMessage = UnlockReconciliationWarning.message(syncFailureDebugOn)
        assertNotNull(onMessage)
        assertFalse(onMessage!!.contains("stays ON", ignoreCase = true))
        assertTrue(onMessage.contains("Debug Mode is ON", ignoreCase = true))

        val failClosed = UnlockReconciliationResult(
            debugModeReconciled = false,
            debugMode = true,
            directBootSnapshotApplied = true,
            mirrorSynced = true,
            errors = listOf("Debug Mode reconciliation failed"),
        )
        val failMessage = UnlockReconciliationWarning.message(failClosed)
        assertNotNull(failMessage)
        assertTrue(failMessage!!.contains("Debug Mode stays ON", ignoreCase = true))
        assertTrue(failMessage.contains("fail-closed", ignoreCase = true))
    }

    @Test
    fun `main fragment uses the differentiated reconciliation warning helper`() {
        val repoRoot = generateSequence(java.io.File("").absoluteFile) { it.parentFile }
            .firstOrNull {
                java.io.File(it, "app/src/main/java/me/lucky/wasted").isDirectory
            }
            ?: error("Could not locate repository root from ${java.io.File("").absolutePath}")
        val source = java.io.File(
            repoRoot,
            "app/src/main/java/me/lucky/wasted/fragment/MainFragment.kt",
        ).readText()
        assertTrue(source.contains("UnlockReconciliationWarning.message(result)"))
        assertFalse(source.contains("Debug Mode stays ON"))
    }

    @Test
    fun `applyTo alone does not overwrite corrupt credential debug mode with mirror false`() {
        val credential = InMemorySharedPreferences().apply { seedInitialized(this) }
        val mirror = InMemorySharedPreferences()
        val marker = InMemorySharedPreferences()
        val policy = RemoteBootPolicy(mirror, defaultDebugMode = false, debugModeMarker = marker)
        assertTrue(policy.setDebugMode(false))
        policy.markSettingsApplied()

        val prefs = unlocked(credential, mirror, marker)
        assertFalse(policy.applyTo(prefs))
        assertTrue(prefs.isDebugMode)
        assertEquals(null, DebugModePolicy.read(credential, marker).stored)
    }
}
