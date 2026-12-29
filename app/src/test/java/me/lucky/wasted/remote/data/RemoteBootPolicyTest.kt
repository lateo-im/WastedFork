package me.lucky.wasted.remote.data

import me.lucky.wasted.DebugModePersistenceException
import me.lucky.wasted.DebugModePolicy
import me.lucky.wasted.testing.InMemorySharedPreferences

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteBootPolicyTest {

    @Test
    fun `debug build boot policy defaults debug mode on when missing`() {
        val policy = RemoteBootPolicy(InMemorySharedPreferences(), defaultDebugMode = true)

        assertTrue(policy.debugMode)
    }

    @Test
    fun `release build boot policy defaults debug mode off when missing`() {
        val policy = RemoteBootPolicy(InMemorySharedPreferences(), defaultDebugMode = false)

        assertFalse(policy.debugMode)
    }

    @Test
    fun `stored false wins over debug build boot policy default`() {
        val prefs = InMemorySharedPreferences()
        RemoteBootPolicy(prefs, defaultDebugMode = true).debugMode = false

        assertFalse(RemoteBootPolicy(prefs, defaultDebugMode = true).debugMode)
    }

    @Test
    fun `stored true wins over release build boot policy default`() {
        val prefs = InMemorySharedPreferences()
        RemoteBootPolicy(prefs, defaultDebugMode = false).debugMode = true

        assertTrue(RemoteBootPolicy(prefs, defaultDebugMode = false).debugMode)
    }

    @Test
    fun `commit false fails debug mode write and keeps previous value`() {
        val prefs = InMemorySharedPreferences()
        val policy = RemoteBootPolicy(prefs, defaultDebugMode = false)
        prefs.commitResult = false

        assertFalse(policy.setDebugMode(true))
        assertThrows(DebugModePersistenceException::class.java) {
            policy.debugMode = true
        }
        assertFalse(policy.debugMode)
    }

    @Test
    fun `throwing commit fails debug mode write and keeps previous value`() {
        val prefs = InMemorySharedPreferences()
        val policy = RemoteBootPolicy(prefs, defaultDebugMode = false)
        policy.debugMode = true
        prefs.commitThrows = IllegalStateException("disk full")

        assertFalse(policy.setDebugMode(false))
        assertThrows(DebugModePersistenceException::class.java) {
            policy.debugMode = false
        }
        assertTrue(policy.debugMode)
    }

    @Test
    fun `read-back mismatch fails debug mode write`() {
        val prefs = InMemorySharedPreferences()
        val policy = RemoteBootPolicy(prefs, defaultDebugMode = false)
        prefs.dropWrites = true

        assertFalse(policy.setDebugMode(true))
        assertThrows(DebugModePersistenceException::class.java) {
            policy.debugMode = true
        }
        assertFalse(policy.debugMode)
    }

    @Test
    fun `verified debug mode write persists marker and value`() {
        val prefs = InMemorySharedPreferences()
        val policy = RemoteBootPolicy(prefs, defaultDebugMode = false)

        assertTrue(policy.setDebugMode(true))
        assertTrue(policy.debugMode)
        assertEquals(
            DebugModePolicy.STATE_VERSION,
            prefs.getAll()[DebugModePolicy.STATE_VERSION_KEY],
        )
        assertEquals(true, prefs.getAll()[DebugModePolicy.DEBUG_MODE_KEY])

        assertTrue(policy.setDebugMode(false))
        assertFalse(policy.debugMode)
        assertEquals(false, prefs.getAll()[DebugModePolicy.DEBUG_MODE_KEY])
    }

    @Test
    fun `initialized empty boot policy store fails closed while fresh store uses default`() {
        val initialized = InMemorySharedPreferences()
        initialized.seed(DebugModePolicy.STATE_VERSION_KEY, DebugModePolicy.STATE_VERSION)
        assertTrue(RemoteBootPolicy(initialized, defaultDebugMode = false).debugMode)

        val fresh = InMemorySharedPreferences()
        assertFalse(RemoteBootPolicy(fresh, defaultDebugMode = false).debugMode)
    }
}
