package me.lucky.wasted.admin.wipe

import android.app.admin.DevicePolicyManager

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LegacyAdminWipeBackendTest {

    private class CountingStatus(
        override val sdkInt: Int,
        private val active: Boolean,
    ) : LegacyAdminStatus {
        var activeReads = 0
            private set

        override val isAdminActive: Boolean
            get() {
                activeReads++
                return active
            }
    }

    private class FakeApi : LegacyAdminWipeApi {
        val calls = mutableListOf<Int>()
        var failure: Throwable? = null

        override fun wipeData(flags: Int) {
            calls += flags
            failure?.let { throw it }
        }
    }

    @Test
    fun `active admin on api 29 through 33 calls wipeData with legacy flags`() {
        for (sdk in listOf(29, 30, 33)) {
            val api = FakeApi()
            val backend = LegacyAdminWipeBackend(
                CountingStatus(sdk, active = true),
                api,
            )

            assertEquals(WipeAvailability.READY, backend.readiness())
            assertTrue(api.calls.isEmpty())
            val result = backend.attempt()

            assertEquals(WipeOutcome.ACCEPTED, result.outcome)
            assertEquals(listOf(DevicePolicyManager.WIPE_SILENTLY), api.calls)
        }
    }

    @Test
    fun `active admin below api 29 calls wipeData with zero flags`() {
        for (sdk in listOf(24, 28)) {
            val api = FakeApi()
            val backend = LegacyAdminWipeBackend(
                CountingStatus(sdk, active = true),
                api,
            )

            val result = backend.attempt()

            assertEquals(WipeOutcome.ACCEPTED, result.outcome)
            assertEquals(listOf(0), api.calls)
        }
    }

    @Test
    fun `api 34 and above is not applicable even with active admin`() {
        for (sdk in listOf(34, 36)) {
            val status = CountingStatus(sdk, active = true)
            val api = FakeApi()
            val backend = LegacyAdminWipeBackend(status, api)

            assertEquals(WipeAvailability.UNAVAILABLE, backend.readiness())
            val result = backend.attempt()

            assertEquals(WipeOutcome.NOT_APPLICABLE, result.outcome)
            assertEquals(0, status.activeReads)
            assertTrue(api.calls.isEmpty())
        }
    }

    @Test
    fun `inactive admin is not applicable on supported api levels`() {
        val api = FakeApi()
        val backend = LegacyAdminWipeBackend(CountingStatus(33, active = false), api)

        assertEquals(WipeAvailability.UNAVAILABLE, backend.readiness())
        val result = backend.attempt()

        assertEquals(WipeOutcome.NOT_APPLICABLE, result.outcome)
        assertTrue(api.calls.isEmpty())
    }

    @Test
    fun `platform rejection returns failed and never performs file deletion fallback`() {
        val api = FakeApi().apply {
            failure = SecurityException("system user cannot wipe")
        }
        val backend = LegacyAdminWipeBackend(CountingStatus(33, active = true), api)

        val result = backend.attempt()

        assertEquals(WipeOutcome.FAILED, result.outcome)
        assertTrue(result.message!!.contains("system user"))
        assertEquals(1, api.calls.size)
    }

    @Test
    fun `readiness never calls wipe api`() {
        val api = FakeApi()
        val backend = LegacyAdminWipeBackend(CountingStatus(33, active = true), api)

        assertEquals(WipeAvailability.READY, backend.readiness())
        assertTrue(api.calls.isEmpty())
    }
}
