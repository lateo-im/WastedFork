package me.lucky.wasted.admin.wipe

import android.app.admin.DevicePolicyManager

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceOwnerWipeBackendTest {

    private class FakeStatus(
        override val sdkInt: Int,
        override val isDeviceOwner: Boolean = false,
        override val isProfileOwner: Boolean = false,
        override val isOrganizationOwnedDeviceWithManagedProfile: Boolean = false,
    ) : DeviceOwnerStatus

    private class FakeApi : DeviceOwnerWipeApi {
        val calls = mutableListOf<Pair<String, Int>>()
        var failure: Throwable? = null

        override fun wipeDevice(flags: Int) {
            calls += "wipeDevice" to flags
            failure?.let { throw it }
        }

        override fun wipeData(flags: Int) {
            calls += "wipeData" to flags
            failure?.let { throw it }
        }
    }

    @Test
    fun `device owner on api 34 calls wipeDevice with legacy flags and no euicc by default`() {
        val status = FakeStatus(sdkInt = 34, isDeviceOwner = true)
        val api = FakeApi()
        val backend = DeviceOwnerWipeBackend(status, api) { false }

        assertEquals(WipeAvailability.READY, backend.readiness())
        assertTrue(api.calls.isEmpty())

        val result = backend.attempt()

        assertEquals(WipeOutcome.ACCEPTED, result.outcome)
        assertEquals(listOf("wipeDevice" to DevicePolicyManager.WIPE_SILENTLY), api.calls)
    }

    @Test
    fun `device owner on api 34 includes euicc flag when preference is enabled`() {
        val api = FakeApi()
        val backend = DeviceOwnerWipeBackend(
            FakeStatus(sdkInt = 34, isDeviceOwner = true),
            api,
        ) { true }

        val result = backend.attempt()

        assertEquals(WipeOutcome.ACCEPTED, result.outcome)
        assertEquals(
            listOf(
                "wipeDevice" to
                    (DevicePolicyManager.WIPE_SILENTLY or DevicePolicyManager.WIPE_EUICC),
            ),
            api.calls,
        )
    }

    @Test
    fun `device owner on api 29 through 33 calls wipeData with reset protection flag`() {
        for (sdk in listOf(29, 30, 33)) {
            val api = FakeApi()
            val backend = DeviceOwnerWipeBackend(
                FakeStatus(sdkInt = sdk, isDeviceOwner = true),
                api,
            )

            assertEquals(WipeAvailability.READY, backend.readiness())
            val result = backend.attempt()

            assertEquals(WipeOutcome.ACCEPTED, result.outcome)
            assertEquals(
                listOf(
                    "wipeData" to
                        (DevicePolicyManager.WIPE_SILENTLY or
                            DevicePolicyManager.WIPE_RESET_PROTECTION_DATA),
                ),
                api.calls,
            )
        }
    }

    @Test
    fun `device owner on api 24 through 28 calls wipeData with zero flags`() {
        for (sdk in listOf(24, 28)) {
            val api = FakeApi()
            val backend = DeviceOwnerWipeBackend(
                FakeStatus(sdkInt = sdk, isDeviceOwner = true),
                api,
            )

            assertEquals(WipeAvailability.READY, backend.readiness())
            val result = backend.attempt()

            assertEquals(WipeOutcome.ACCEPTED, result.outcome)
            assertEquals(listOf("wipeData" to 0), api.calls)
        }
    }

    @Test
    fun `organization owned profile owner on api 34 is eligible without device owner or active admin`() {
        val api = FakeApi()
        val backend = DeviceOwnerWipeBackend(
            FakeStatus(
                sdkInt = 34,
                isDeviceOwner = false,
                isProfileOwner = true,
                isOrganizationOwnedDeviceWithManagedProfile = true,
            ),
            api,
        ) { true }

        assertEquals(WipeAvailability.READY, backend.readiness())
        val result = backend.attempt()

        assertEquals(WipeOutcome.ACCEPTED, result.outcome)
        assertEquals(
            listOf(
                "wipeDevice" to
                    (DevicePolicyManager.WIPE_SILENTLY or DevicePolicyManager.WIPE_EUICC),
            ),
            api.calls,
        )
    }

    @Test
    fun `organization owned profile owner below api 34 is not applicable`() {
        for (sdk in listOf(30, 33)) {
            val api = FakeApi()
            val backend = DeviceOwnerWipeBackend(
                FakeStatus(
                    sdkInt = sdk,
                    isProfileOwner = true,
                    isOrganizationOwnedDeviceWithManagedProfile = true,
                ),
                api,
            )

            assertEquals(WipeAvailability.UNAVAILABLE, backend.readiness())
            val result = backend.attempt()

            assertEquals(WipeOutcome.NOT_APPLICABLE, result.outcome)
            assertTrue(api.calls.isEmpty())
        }
    }

    @Test
    fun `profile owner that is not organization owned is not applicable`() {
        val api = FakeApi()
        val backend = DeviceOwnerWipeBackend(
            FakeStatus(sdkInt = 34, isProfileOwner = true),
            api,
        )

        assertEquals(WipeAvailability.UNAVAILABLE, backend.readiness())
        val result = backend.attempt()

        assertEquals(WipeOutcome.NOT_APPLICABLE, result.outcome)
        assertTrue(api.calls.isEmpty())
    }

    @Test
    fun `neither device owner nor organization owned profile owner is not applicable`() {
        val api = FakeApi()
        val backend = DeviceOwnerWipeBackend(FakeStatus(sdkInt = 34), api)

        assertEquals(WipeAvailability.UNAVAILABLE, backend.readiness())
        val result = backend.attempt()

        assertEquals(WipeOutcome.NOT_APPLICABLE, result.outcome)
        assertTrue(api.calls.isEmpty())
    }

    @Test
    fun `platform rejection returns failed without escaping and preserves system user message`() {
        val api = FakeApi().apply {
            failure = SecurityException("system user cannot wipe")
        }
        val backend = DeviceOwnerWipeBackend(
            FakeStatus(sdkInt = 34, isDeviceOwner = true),
            api,
        )

        val result = backend.attempt()

        assertEquals(WipeOutcome.FAILED, result.outcome)
        assertTrue(result.message!!.contains("system user"))
        assertEquals(1, api.calls.size)
    }

    @Test
    fun `platform exception returns failed with detail`() {
        val api = FakeApi().apply {
            failure = RuntimeException("binder failed")
        }
        val backend = DeviceOwnerWipeBackend(
            FakeStatus(sdkInt = 34, isDeviceOwner = true),
            api,
        )

        val result = backend.attempt()

        assertEquals(WipeOutcome.FAILED, result.outcome)
        assertTrue(result.message!!.contains("binder failed"))
    }

    @Test
    fun `status exception during readiness and attempt fails safely`() {
        val throwingStatus = object : DeviceOwnerStatus {
            override val sdkInt: Int
                get() = throw RuntimeException("dpm unavailable")
            override val isDeviceOwner: Boolean
                get() = throw RuntimeException("dpm unavailable")
            override val isProfileOwner: Boolean
                get() = throw RuntimeException("dpm unavailable")
            override val isOrganizationOwnedDeviceWithManagedProfile: Boolean
                get() = false
        }
        val api = FakeApi()
        val backend = DeviceOwnerWipeBackend(throwingStatus, api)

        assertEquals(WipeAvailability.UNAVAILABLE, backend.readiness())
        val result = backend.attempt()
        assertEquals(WipeOutcome.FAILED, result.outcome)
        assertTrue(api.calls.isEmpty())
    }

    @Test
    fun `readiness never calls wipe api`() {
        val api = FakeApi()
        val backend = DeviceOwnerWipeBackend(
            FakeStatus(sdkInt = 34, isDeviceOwner = true),
            api,
        )

        assertEquals(WipeAvailability.READY, backend.readiness())
        assertTrue(api.calls.isEmpty())
    }
}
