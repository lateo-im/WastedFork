package me.lucky.wasted.admin.wipe

import android.app.admin.DevicePolicyManager

import me.lucky.wasted.admin.privilege.HiddenApiExemptionFailedException
import me.lucky.wasted.admin.privilege.HiddenApiExemptionUnsupportedException
import me.lucky.wasted.admin.privilege.HiddenApiExemptions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DhizukuWipeBackendTest {

    private class FakeStatus(
        override val sdkInt: Int,
        override val isReady: Boolean,
    ) : DhizukuStatus

    private class FakeApi : DhizukuWipeApi {
        val calls = mutableListOf<String>()
        var failure: Throwable? = null

        override fun wipeDevice(flags: Int) {
            calls += "wipeDevice($flags)"
            failure?.let { throw it }
        }

        override fun wipeData(flags: Int, reason: String) {
            calls += "wipeData($flags,$reason)"
            failure?.let { throw it }
        }

        override fun wipeData(flags: Int) {
            calls += "wipeData($flags)"
            failure?.let { throw it }
        }
    }

    @Test
    fun `not ready returns not applicable with zero wipe calls and no prompt`() {
        val api = FakeApi()
        val backend = DhizukuWipeBackend(FakeStatus(34, isReady = false), api)

        assertEquals(WipeAvailability.UNAVAILABLE, backend.readiness())
        val result = backend.attempt()

        assertEquals(WipeOutcome.NOT_APPLICABLE, result.outcome)
        assertTrue(api.calls.isEmpty())
    }

    @Test
    fun `status exception during readiness is unavailable and not applicable`() {
        val throwing = object : DhizukuStatus {
            override val sdkInt: Int
                get() = throw IllegalStateException("status failed")
            override val isReady: Boolean
                get() = throw IllegalStateException("status failed")
        }
        val api = FakeApi()
        val backend = DhizukuWipeBackend(throwing, api)

        assertEquals(WipeAvailability.UNAVAILABLE, backend.readiness())
        assertEquals(WipeOutcome.NOT_APPLICABLE, backend.attempt().outcome)
        assertTrue(api.calls.isEmpty())
    }

    @Test
    fun `api 34 calls wipeDevice with legacy silently flag and optional euicc`() {
        val api = FakeApi()
        val backend = DhizukuWipeBackend(FakeStatus(34, isReady = true), api) { false }

        assertEquals(WipeAvailability.READY, backend.readiness())
        assertTrue(api.calls.isEmpty())
        val result = backend.attempt()

        assertEquals(WipeOutcome.ACCEPTED, result.outcome)
        assertEquals(
            listOf("wipeDevice(${DevicePolicyManager.WIPE_SILENTLY})"),
            api.calls,
        )
    }

    @Test
    fun `api 34 includes euicc flag only when preference is enabled`() {
        val api = FakeApi()
        val backend = DhizukuWipeBackend(FakeStatus(34, isReady = true), api) { true }

        val result = backend.attempt()

        assertEquals(WipeOutcome.ACCEPTED, result.outcome)
        assertEquals(
            listOf(
                "wipeDevice(${DevicePolicyManager.WIPE_SILENTLY or DevicePolicyManager.WIPE_EUICC})",
            ),
            api.calls,
        )
    }

    @Test
    fun `api 28 through 33 calls wipeData with flags and reason`() {
        for (sdk in listOf(28, 29, 33)) {
            val api = FakeApi()
            val backend = DhizukuWipeBackend(FakeStatus(sdk, isReady = true), api) { true }
            val expectedFlags = if (sdk >= 29) DevicePolicyManager.WIPE_SILENTLY else 0

            val result = backend.attempt()

            assertEquals(WipeOutcome.ACCEPTED, result.outcome)
            assertEquals(listOf("wipeData($expectedFlags,${DhizukuWipeBackend.WIPE_REASON})"), api.calls)
        }
    }

    @Test
    fun `api 24 through 27 calls single argument wipeData without euicc`() {
        for (sdk in listOf(24, 25, 27)) {
            val api = FakeApi()
            val backend = DhizukuWipeBackend(FakeStatus(sdk, isReady = true), api) { true }

            val result = backend.attempt()

            assertEquals(WipeOutcome.ACCEPTED, result.outcome)
            assertEquals(listOf("wipeData(0)"), api.calls)
        }
    }

    @Test
    fun `binder exception returns failed with detail`() {
        val api = FakeApi().apply {
            failure = SecurityException("binder died")
        }
        val backend = DhizukuWipeBackend(FakeStatus(34, isReady = true), api)

        val result = backend.attempt()

        assertEquals(WipeOutcome.FAILED, result.outcome)
        assertTrue(result.message!!.contains("binder died"))
        assertEquals(1, api.calls.size)
    }

    @Test
    fun `lower api binder exception returns failed`() {
        val api = FakeApi().apply {
            failure = RuntimeException("system user cannot wipe")
        }
        val backend = DhizukuWipeBackend(FakeStatus(30, isReady = true), api)

        val result = backend.attempt()

        assertEquals(WipeOutcome.FAILED, result.outcome)
        assertTrue(result.message!!.contains("system user"))
        assertEquals(1, api.calls.size)
    }

    @Test
    fun `readiness never calls wipe api`() {
        val api = FakeApi()
        val backend = DhizukuWipeBackend(FakeStatus(34, isReady = true), api)

        assertEquals(WipeAvailability.READY, backend.readiness())
        assertTrue(api.calls.isEmpty())
    }

    @Test
    fun `owner dpm factory surfaces exemption failed and unsupported without resolving owner`() {
        val cases = listOf(
            HiddenApiExemptions.Result.Failed("addHiddenApiExemptions returned false") to
                HiddenApiExemptionFailedException::class.java,
            HiddenApiExemptions.Result.Unsupported("HiddenApiBypass missing") to
                HiddenApiExemptionUnsupportedException::class.java,
        )
        for ((exemption, expectedType) in cases) {
            var ownerResolved = false
            val exception = runCatching {
                DhizukuOwnerDpmFactory.create(
                    sdkInt = 34,
                    exemptionProvider = { exemption },
                    ownerManagerProvider = {
                        ownerResolved = true
                        null
                    },
                    wrapBinder = { it },
                )
            }.exceptionOrNull()

            assertTrue("Expected $expectedType but got $exception", expectedType.isInstance(exception))
            assertTrue(exception!!.message!!.contains("Hidden API exemption"))
            assertFalse(ownerResolved)
        }
    }

    @Test
    fun `hidden api exemption failure maps to failed with explicit detail`() {
        val api = FakeApi().apply {
            failure = HiddenApiExemptionFailedException("addHiddenApiExemptions returned false")
        }
        val backend = DhizukuWipeBackend(FakeStatus(34, isReady = true), api)

        val result = backend.attempt()

        assertEquals(WipeOutcome.FAILED, result.outcome)
        assertTrue(result.message!!.contains("Hidden API exemption failed"))
        assertTrue(result.message!!.contains("returned false"))
        assertEquals(1, api.calls.size)
    }

    @Test
    fun `hidden api exemption unsupported maps to failed with explicit detail`() {
        val api = FakeApi().apply {
            failure = HiddenApiExemptionUnsupportedException("HiddenApiBypass missing")
        }
        val backend = DhizukuWipeBackend(FakeStatus(30, isReady = true), api)

        val result = backend.attempt()

        assertEquals(WipeOutcome.FAILED, result.outcome)
        assertTrue(result.message!!.contains("Hidden API exemption unsupported"))
        assertTrue(result.message!!.contains("HiddenApiBypass missing"))
    }
}
