package me.lucky.wasted

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DebugModePolicyTest {

    @Test
    fun `debug build defaults debug mode on`() {
        assertTrue(DebugModePolicy.resolve(stored = null, isDebuggable = true))
    }

    @Test
    fun `release build defaults debug mode off`() {
        assertFalse(DebugModePolicy.resolve(stored = null, isDebuggable = false))
    }

    @Test
    fun `explicit stored value wins over debug build default`() {
        assertFalse(DebugModePolicy.resolve(stored = false, isDebuggable = true))
    }

    @Test
    fun `explicit stored value wins over release build default`() {
        assertTrue(DebugModePolicy.resolve(stored = true, isDebuggable = false))
    }

    @Test
    fun `read failure fails closed in debug build`() {
        assertTrue(DebugModePolicy.resolve(stored = null, isDebuggable = true, readFailed = true))
    }

    @Test
    fun `read failure fails closed in release build`() {
        assertTrue(DebugModePolicy.resolve(stored = null, isDebuggable = false, readFailed = true))
    }
}
