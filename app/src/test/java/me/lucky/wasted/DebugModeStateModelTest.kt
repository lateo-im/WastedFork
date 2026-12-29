package me.lucky.wasted

import me.lucky.wasted.remote.data.RemoteBootPolicy
import me.lucky.wasted.testing.InMemorySharedPreferences

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DebugModeStateModelTest {

    private fun seedInitialized(prefs: InMemorySharedPreferences, value: Boolean? = null) {
        prefs.seed(DebugModePolicy.STATE_VERSION_KEY, DebugModePolicy.STATE_VERSION)
        if (value != null) prefs.seed(DebugModePolicy.DEBUG_MODE_KEY, value)
    }

    private fun unlocked(
        credential: InMemorySharedPreferences,
        mirror: InMemorySharedPreferences,
        debuggable: Boolean = false,
    ) = Preferences.create(true, debuggable, mirror, { credential })

    private fun locked(
        mirror: InMemorySharedPreferences,
        debuggable: Boolean = false,
        marker: InMemorySharedPreferences? = null,
    ) = Preferences.create(
        isUserUnlocked = false,
        isDebuggable = debuggable,
        directBootPrefs = mirror,
        credentialPrefs = { error("protected storage must not be opened before unlock") },
        debugModeMarker = marker,
    )

    @Test
    fun `fresh absent store uses build default only`() {
        val store = InMemorySharedPreferences()
        val state = DebugModePolicy.read(store)
        assertFalse(state.initialized)
        assertFalse(state.readFailed)
        assertEquals(null, state.stored)
        assertFalse(DebugModePolicy.resolve(state, isDebuggable = false))
        assertTrue(DebugModePolicy.resolve(state, isDebuggable = true))

        val credential = InMemorySharedPreferences()
        val mirror = InMemorySharedPreferences()
        assertFalse(unlocked(credential, mirror, debuggable = false).isDebugMode)
        assertTrue(unlocked(credential, mirror, debuggable = true).isDebugMode)
        assertFalse(locked(mirror, debuggable = false).isDebugMode)
        assertTrue(locked(mirror, debuggable = true).isDebugMode)
        assertFalse(RemoteBootPolicy(InMemorySharedPreferences(), defaultDebugMode = false).debugMode)
        assertTrue(RemoteBootPolicy(InMemorySharedPreferences(), defaultDebugMode = true).debugMode)
    }

    @Test
    fun `explicit stored values win over build defaults`() {
        val releaseStore = InMemorySharedPreferences().apply { seedInitialized(this, true) }
        assertTrue(DebugModePolicy.read(releaseStore).stored!!)
        assertTrue(
            DebugModePolicy.resolve(DebugModePolicy.read(releaseStore), isDebuggable = false),
        )

        val debugStore = InMemorySharedPreferences().apply { seedInitialized(this, false) }
        assertFalse(
            DebugModePolicy.resolve(DebugModePolicy.read(debugStore), isDebuggable = true),
        )

        val credential = InMemorySharedPreferences()
        val mirror = InMemorySharedPreferences()
        val prefs = unlocked(credential, mirror, debuggable = false)
        prefs.isDebugMode = true
        assertTrue(prefs.isDebugMode)
        val lockedPrefs = locked(mirror, debuggable = false)
        assertTrue(lockedPrefs.isDebugMode)
        lockedPrefs.isDebugMode = false
        assertFalse(lockedPrefs.isDebugMode)

        val policy = RemoteBootPolicy(InMemorySharedPreferences(), defaultDebugMode = false)
        policy.debugMode = true
        assertTrue(policy.debugMode)
        policy.debugMode = false
        assertFalse(policy.debugMode)
    }

    @Test
    fun `wrong value type fails closed in every build type`() {
        val store = InMemorySharedPreferences()
        store.seed(DebugModePolicy.STATE_VERSION_KEY, DebugModePolicy.STATE_VERSION)
        store.seed(DebugModePolicy.DEBUG_MODE_KEY, "false")

        val state = DebugModePolicy.read(store)
        assertTrue(state.readFailed)
        assertTrue(DebugModePolicy.resolve(state, isDebuggable = false))
        assertTrue(DebugModePolicy.resolve(state, isDebuggable = true))

        val credential = InMemorySharedPreferences()
        val mirror = InMemorySharedPreferences()
        seedInitialized(mirror)
        mirror.seed(DebugModePolicy.DEBUG_MODE_KEY, 1)
        assertTrue(unlocked(credential, mirror, debuggable = false).isDebugMode)
        assertTrue(locked(mirror, debuggable = false).isDebugMode)

        assertTrue(
            RemoteBootPolicy(store, defaultDebugMode = false).debugMode,
        )
    }

    @Test
    fun `wrong marker type or unknown version fails closed`() {
        val wrongType = InMemorySharedPreferences()
        wrongType.seed(DebugModePolicy.STATE_VERSION_KEY, "1")
        wrongType.seed(DebugModePolicy.DEBUG_MODE_KEY, false)
        assertTrue(DebugModePolicy.read(wrongType).readFailed)
        assertTrue(DebugModePolicy.resolve(DebugModePolicy.read(wrongType), isDebuggable = false))
        assertTrue(RemoteBootPolicy(wrongType, defaultDebugMode = false).debugMode)

        val unknownVersion = InMemorySharedPreferences()
        unknownVersion.seed(DebugModePolicy.STATE_VERSION_KEY, DebugModePolicy.STATE_VERSION + 1)
        unknownVersion.seed(DebugModePolicy.DEBUG_MODE_KEY, false)
        assertTrue(DebugModePolicy.read(unknownVersion).readFailed)
        assertTrue(RemoteBootPolicy(unknownVersion, defaultDebugMode = false).debugMode)

        val credential = InMemorySharedPreferences()
        val mirror = InMemorySharedPreferences()
        mirror.seed(DebugModePolicy.DEBUG_MODE_KEY, false)
        mirror.seed(DebugModePolicy.STATE_VERSION_KEY, "bad")
        assertTrue(unlocked(credential, mirror, debuggable = false).isDebugMode)
    }

    @Test
    fun `initialized store with missing value fails closed`() {
        val store = InMemorySharedPreferences().apply { seedInitialized(this) }
        val state = DebugModePolicy.read(store)
        assertTrue(state.initialized)
        assertEquals(null, state.stored)
        assertFalse(state.readFailed)
        assertTrue(DebugModePolicy.resolve(state, isDebuggable = false))
        assertTrue(DebugModePolicy.resolve(state, isDebuggable = true))
        assertTrue(RemoteBootPolicy(store, defaultDebugMode = false).debugMode)

        val credential = InMemorySharedPreferences()
        val mirror = InMemorySharedPreferences().apply { seedInitialized(this) }
        assertTrue(unlocked(credential, mirror, debuggable = false).isDebugMode)
        assertTrue(locked(mirror, debuggable = false).isDebugMode)
    }

    @Test
    fun `decode exception fails closed`() {
        val store = InMemorySharedPreferences().apply {
            readThrows = IllegalStateException("decrypt failed")
        }
        val state = DebugModePolicy.read(store)
        assertTrue(state.readFailed)
        assertTrue(DebugModePolicy.resolve(state, isDebuggable = false))
        assertTrue(RemoteBootPolicy(store, defaultDebugMode = false).debugMode)

        val credential = InMemorySharedPreferences()
        val mirror = InMemorySharedPreferences()
        credential.readThrows = IllegalStateException("secure store unreadable")
        assertTrue(unlocked(credential, mirror, debuggable = false).isDebugMode)

        credential.readThrows = null
        mirror.readThrows = IllegalStateException("mirror unreadable")
        assertTrue(unlocked(credential, mirror, debuggable = false).isDebugMode)
        assertTrue(locked(mirror, debuggable = false).isDebugMode)
    }

    @Test
    fun `corrupt marker with explicit false fails closed`() {
        val store = InMemorySharedPreferences()
        store.seed(DebugModePolicy.STATE_VERSION_KEY, "corrupt")
        store.seed(DebugModePolicy.DEBUG_MODE_KEY, false)
        assertTrue(RemoteBootPolicy(store, defaultDebugMode = false).debugMode)
        val credential = InMemorySharedPreferences()
        val mirror = InMemorySharedPreferences()
        mirror.seed(DebugModePolicy.STATE_VERSION_KEY, -1)
        mirror.seed(DebugModePolicy.DEBUG_MODE_KEY, false)
        assertTrue(unlocked(credential, mirror, debuggable = false).isDebugMode)
    }

    @Test
    fun `initialized empty or corrupt store is not reset to the release default`() {
        val credential = InMemorySharedPreferences()
        val mirror = InMemorySharedPreferences().apply { seedInitialized(this) }
        val prefs = unlocked(credential, mirror, debuggable = false)

        assertFalse(prefs.initializeDebugModeIfMissing())
        assertTrue(prefs.isDebugMode)
        assertEquals(null, DebugModePolicy.read(credential).stored)
        assertEquals(null, DebugModePolicy.read(mirror).stored)

        val corruptStore = InMemorySharedPreferences()
        corruptStore.seed(DebugModePolicy.STATE_VERSION_KEY, "corrupt")
        val corruptPrefs = Preferences.create(true, false, InMemorySharedPreferences(), { corruptStore })
        assertFalse(corruptPrefs.initializeDebugModeIfMissing())
        assertTrue(corruptPrefs.isDebugMode)
    }

    @Test
    fun `fresh install initialization persists the build default and marker`() {
        val credential = InMemorySharedPreferences()
        val mirror = InMemorySharedPreferences()
        val releasePrefs = unlocked(credential, mirror, debuggable = false)

        assertTrue(releasePrefs.initializeDebugModeIfMissing())
        assertFalse(releasePrefs.isDebugMode)
        assertEquals(
            DebugModePolicy.STATE_VERSION,
            credential.getAll()[DebugModePolicy.STATE_VERSION_KEY],
        )
        assertEquals(false, credential.getAll()[DebugModePolicy.DEBUG_MODE_KEY])
        assertEquals(
            DebugModePolicy.STATE_VERSION,
            mirror.getAll()[DebugModePolicy.STATE_VERSION_KEY],
        )
        assertEquals(false, mirror.getAll()[DebugModePolicy.DEBUG_MODE_KEY])
        assertFalse(locked(mirror, debuggable = false).isDebugMode)

        val debugCredential = InMemorySharedPreferences()
        val debugMirror = InMemorySharedPreferences()
        val debugPrefs = unlocked(debugCredential, debugMirror, debuggable = true)
        assertTrue(debugPrefs.initializeDebugModeIfMissing())
        assertTrue(debugPrefs.isDebugMode)
        assertEquals(true, debugMirror.getAll()[DebugModePolicy.DEBUG_MODE_KEY])
    }

    @Test
    fun `legacy explicit value is preserved and gets a marker`() {
        val credential = InMemorySharedPreferences()
        val mirror = InMemorySharedPreferences()
        credential.seed(DebugModePolicy.DEBUG_MODE_KEY, false)
        mirror.seed(DebugModePolicy.DEBUG_MODE_KEY, false)

        val prefs = unlocked(credential, mirror, debuggable = false)
        assertFalse(prefs.isDebugMode)
        assertTrue(prefs.initializeDebugModeIfMissing())
        assertFalse(prefs.isDebugMode)
        assertEquals(
            DebugModePolicy.STATE_VERSION,
            credential.getAll()[DebugModePolicy.STATE_VERSION_KEY],
        )
        assertEquals(
            DebugModePolicy.STATE_VERSION,
            mirror.getAll()[DebugModePolicy.STATE_VERSION_KEY],
        )
    }

    @Test
    fun `separate marker detects cleared main store as initialized and fails closed`() {
        val credential = InMemorySharedPreferences()
        val mirror = InMemorySharedPreferences()
        val marker = InMemorySharedPreferences()
        val prefs = Preferences.create(true, false, mirror, { credential }, marker)
        prefs.isDebugMode = false
        assertFalse(prefs.isDebugMode)

        credential.edit().clear().commit()
        mirror.edit().clear().commit()

        assertTrue(prefs.isDebugMode)
        val lockedPrefs = Preferences.create(false, false, mirror, {
            error("protected storage must not be opened before unlock")
        }, marker)
        assertTrue(lockedPrefs.isDebugMode)
        assertTrue(RemoteBootPolicy(mirror, false, marker).debugMode)
        assertFalse(prefs.initializeDebugModeIfMissing())
        assertTrue(prefs.isDebugMode)
    }

    @Test
    fun `debug mode reads detect mirror corruption and mismatch fail closed`() {
        val credential = InMemorySharedPreferences()
        val mirror = InMemorySharedPreferences()
        val prefs = unlocked(credential, mirror, debuggable = false)
        prefs.isDebugMode = false
        assertFalse(prefs.isDebugMode)

        mirror.seed(DebugModePolicy.DEBUG_MODE_KEY, "not-a-boolean")
        assertTrue(prefs.isDebugMode)

        mirror.seed(DebugModePolicy.DEBUG_MODE_KEY, true)
        assertTrue(prefs.isDebugMode) // explicit mismatch fails closed
    }
}
