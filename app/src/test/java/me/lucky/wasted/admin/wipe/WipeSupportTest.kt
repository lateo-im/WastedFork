package me.lucky.wasted.admin.wipe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WipeSupportTest {

    private class ThrowingReadinessBackend(
        override val id: String,
        override val capability: WipeCapability,
    ) : WipeBackend {
        var attemptCalls = 0

        override fun readiness(): WipeAvailability =
            throw IllegalStateException("readiness failed")

        override fun attempt(): WipeAttemptResult {
            attemptCalls++
            return WipeAttemptResult(id, capability, WipeOutcome.FAILED)
        }
    }

    @Test
    fun `ready device owner maps to tier 1 and is supported`() {
        val doBackend = FakeWipeBackend(
            DeviceOwnerWipeBackend.ID,
            WipeCapability.FULL_RESET,
            availability = WipeAvailability.READY,
        )
        val shizuku = FakeWipeBackend(
            ShizukuWipeBackend.ID,
            WipeCapability.BEST_EFFORT,
            availability = WipeAvailability.READY,
        )
        val manual = FakeWipeBackend(
            ManualWipeBackend.ID,
            WipeCapability.BEST_EFFORT,
            availability = WipeAvailability.READY,
        )

        val status = WipeSupport.evaluate(listOf(doBackend, shizuku, manual), true)

        assertTrue(status.isSupported)
        assertEquals(WipeSupport.TIER_FULL_RESET, status.tier)
        assertTrue(status.userMessage.contains("Device Owner"))
        assertEquals(1, doBackend.readinessCalls)
        assertEquals(1, shizuku.readinessCalls)
        assertEquals(1, manual.readinessCalls)
        assertEquals(0, doBackend.attemptCalls)
        assertEquals(0, shizuku.attemptCalls)
        assertEquals(0, manual.attemptCalls)
    }

    @Test
    fun `ready legacy admin maps to tier 1`() {
        val legacy = FakeWipeBackend(
            LegacyAdminWipeBackend.ID,
            WipeCapability.FULL_RESET,
            availability = WipeAvailability.READY,
        )
        val manual = FakeWipeBackend(
            ManualWipeBackend.ID,
            WipeCapability.BEST_EFFORT,
            availability = WipeAvailability.READY,
        )

        val status = WipeSupport.evaluate(listOf(legacy, manual), false)

        assertTrue(status.isSupported)
        assertEquals(WipeSupport.TIER_FULL_RESET, status.tier)
        assertTrue(status.userMessage.contains("Android 13 or earlier"))
    }

    @Test
    fun `ready shizuku without full reset maps to tier 2 even without file access`() {
        val doBackend = FakeWipeBackend(
            DeviceOwnerWipeBackend.ID,
            WipeCapability.FULL_RESET,
            availability = WipeAvailability.UNAVAILABLE,
        )
        val shizuku = FakeWipeBackend(
            ShizukuWipeBackend.ID,
            WipeCapability.BEST_EFFORT,
            availability = WipeAvailability.READY,
        )
        val manual = FakeWipeBackend(
            ManualWipeBackend.ID,
            WipeCapability.BEST_EFFORT,
            availability = WipeAvailability.READY,
        )

        val status = WipeSupport.evaluate(listOf(doBackend, shizuku, manual), false)

        assertTrue(status.isSupported)
        assertEquals(WipeSupport.TIER_STRONG_BEST_EFFORT, status.tier)
        assertTrue(status.userMessage.contains("Strong wipe"))
    }

    @Test
    fun `manual cleanup with external storage permission maps to tier 3`() {
        val manual = FakeWipeBackend(
            ManualWipeBackend.ID,
            WipeCapability.BEST_EFFORT,
            availability = WipeAvailability.READY,
        )

        val status = WipeSupport.evaluate(listOf(manual), true)

        assertTrue(status.isSupported)
        assertEquals(WipeSupport.TIER_PARTIAL_FILE_WIPE, status.tier)
        assertTrue(status.userMessage.contains("Partial wipe"))
    }

    @Test
    fun `manual cleanup only maps to tier 4 and is still supported without active admin`() {
        val full = FakeWipeBackend(
            DeviceOwnerWipeBackend.ID,
            WipeCapability.FULL_RESET,
            availability = WipeAvailability.UNAVAILABLE,
        )
        val legacy = FakeWipeBackend(
            LegacyAdminWipeBackend.ID,
            WipeCapability.FULL_RESET,
            availability = WipeAvailability.UNAVAILABLE,
        )
        val shizuku = FakeWipeBackend(
            ShizukuWipeBackend.ID,
            WipeCapability.BEST_EFFORT,
            availability = WipeAvailability.UNAVAILABLE,
        )
        val manual = FakeWipeBackend(
            ManualWipeBackend.ID,
            WipeCapability.BEST_EFFORT,
            availability = WipeAvailability.READY,
        )

        val status = WipeSupport.evaluate(listOf(full, legacy, shizuku, manual), false)

        assertTrue(status.isSupported)
        assertEquals(WipeSupport.TIER_OWN_DATA_ONLY, status.tier)
        assertTrue(status.userMessage.contains("Minimal wipe"))
    }

    @Test
    fun `no ready backend is unsupported and readiness is read without attempts`() {
        val full = FakeWipeBackend(
            DeviceOwnerWipeBackend.ID,
            WipeCapability.FULL_RESET,
            availability = WipeAvailability.UNAVAILABLE,
        )
        val manual = FakeWipeBackend(
            ManualWipeBackend.ID,
            WipeCapability.BEST_EFFORT,
            availability = WipeAvailability.UNAVAILABLE,
        )

        val status = WipeSupport.evaluate(listOf(full, manual), true)

        assertFalse(status.isSupported)
        assertTrue(status.userMessage.contains("No wipe backend"))
        assertEquals(0, full.attemptCalls)
        assertEquals(0, manual.attemptCalls)
        assertEquals(1, full.readinessCalls)
        assertEquals(1, manual.readinessCalls)
    }

    @Test
    fun `readiness exception is treated as unavailable and never attempts`() {
        val throwing = ThrowingReadinessBackend(
            DeviceOwnerWipeBackend.ID,
            WipeCapability.FULL_RESET,
        )
        val manual = FakeWipeBackend(
            ManualWipeBackend.ID,
            WipeCapability.BEST_EFFORT,
            availability = WipeAvailability.READY,
        )

        val status = WipeSupport.evaluate(listOf(throwing, manual), false)

        assertTrue(status.isSupported)
        assertEquals(WipeSupport.TIER_OWN_DATA_ONLY, status.tier)
        assertEquals(0, throwing.attemptCalls)
        assertEquals(0, manual.attemptCalls)
    }

    @Test
    fun `ready dhizuku maps to tier 1 without prompting or attempting`() {
        val dhizuku = FakeWipeBackend(
            DhizukuWipeBackend.ID,
            WipeCapability.FULL_RESET,
            availability = WipeAvailability.READY,
        )
        val manual = FakeWipeBackend(
            ManualWipeBackend.ID,
            WipeCapability.BEST_EFFORT,
            availability = WipeAvailability.READY,
        )

        val status = WipeSupport.evaluate(listOf(dhizuku, manual), true)

        assertTrue(status.isSupported)
        assertEquals(WipeSupport.TIER_FULL_RESET, status.tier)
        assertTrue(status.userMessage.contains("Dhizuku"))
        assertEquals(0, dhizuku.attemptCalls)
        assertEquals(0, manual.attemptCalls)
    }

    @Test
    fun `ready root without shizuku maps to tier 2`() {
        val dhizuku = FakeWipeBackend(
            DhizukuWipeBackend.ID,
            WipeCapability.FULL_RESET,
            availability = WipeAvailability.UNAVAILABLE,
        )
        val root = FakeWipeBackend(
            RootWipeBackend.ID,
            WipeCapability.BEST_EFFORT,
            availability = WipeAvailability.READY,
        )
        val shizuku = FakeWipeBackend(
            ShizukuWipeBackend.ID,
            WipeCapability.BEST_EFFORT,
            availability = WipeAvailability.UNAVAILABLE,
        )
        val manual = FakeWipeBackend(
            ManualWipeBackend.ID,
            WipeCapability.BEST_EFFORT,
            availability = WipeAvailability.READY,
        )

        val status = WipeSupport.evaluate(listOf(dhizuku, root, shizuku, manual), false)

        assertTrue(status.isSupported)
        assertEquals(WipeSupport.TIER_STRONG_BEST_EFFORT, status.tier)
        assertTrue(status.userMessage.contains("Strong wipe"))
        assertEquals(0, root.attemptCalls)
    }
}
