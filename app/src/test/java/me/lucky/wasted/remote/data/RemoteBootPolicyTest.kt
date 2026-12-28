package me.lucky.wasted.remote.data

import me.lucky.wasted.testing.InMemorySharedPreferences

import org.junit.Assert.assertFalse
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
}
