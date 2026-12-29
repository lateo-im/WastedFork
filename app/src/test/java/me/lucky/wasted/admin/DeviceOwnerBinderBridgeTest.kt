package me.lucky.wasted.admin

import java.lang.reflect.Method

import me.lucky.wasted.admin.privilege.HiddenApiExemptions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceOwnerBinderBridgeTest {

    private interface FakeDpmInterface {
        fun setActiveAdmin(admin: Any?, existing: Boolean, userId: Int)
        fun setDeviceOwner(admin: Any?, ownerName: String, userId: Int): Boolean
    }

    private class FakeDpmService : FakeDpmInterface {
        val calls = mutableListOf<String>()
        var setDeviceOwnerResult = true
        var setActiveAdminFailure: Throwable? = null

        override fun setActiveAdmin(admin: Any?, existing: Boolean, userId: Int) {
            calls += "setActiveAdmin(${admin != null},$existing,$userId)"
            setActiveAdminFailure?.let { throw it }
        }

        override fun setDeviceOwner(admin: Any?, ownerName: String, userId: Int): Boolean {
            calls += "setDeviceOwner(${admin != null},$ownerName,$userId)"
            return setDeviceOwnerResult
        }
    }

    private fun interfaceMethods(name: String): List<Method> =
        FakeDpmInterface::class.java.methods.filter { it.name == name }

    private fun bridge(
        exemption: HiddenApiExemptions.Result,
        service: FakeDpmService = FakeDpmService(),
        onServiceAccess: (() -> Unit)? = null,
    ): DeviceOwnerBinderBridge = DeviceOwnerBinderBridge(
        sdkInt = 34,
        exemptionProvider = { exemption },
        wrappedServiceProvider = {
            onServiceAccess?.invoke()
            service
        },
        interfaceMethodsProvider = { name -> interfaceMethods(name) },
    )

    @Test
    fun `exemption failure returns explicit failed outcome without touching service`() {
        var accessed = false
        val bridge = bridge(
            exemption = HiddenApiExemptions.Result.Failed("addHiddenApiExemptions returned false"),
            onServiceAccess = { accessed = true },
        )

        val outcome = bridge.setActiveAdminAndDeviceOwner("pkg", "Receiver", 7)

        assertTrue(outcome is BinderProvisioningOutcome.Failed)
        val failed = outcome as BinderProvisioningOutcome.Failed
        assertTrue(failed.reason.contains("Hidden API exemption failed"))
        assertTrue(failed.reason.contains("returned false"))
        assertFalse(accessed)
    }

    @Test
    fun `unsupported exemption returns explicit unsupported outcome without touching service`() {
        var accessed = false
        val bridge = bridge(
            exemption = HiddenApiExemptions.Result.Unsupported("HiddenApiBypass missing"),
            onServiceAccess = { accessed = true },
        )

        val outcome = bridge.setActiveAdminAndDeviceOwner("pkg", "Receiver", 7)

        assertTrue(outcome is BinderProvisioningOutcome.Unsupported)
        val unsupported = outcome as BinderProvisioningOutcome.Unsupported
        assertTrue(unsupported.reason.contains("Hidden API exemption unsupported"))
        assertTrue(unsupported.reason.contains("HiddenApiBypass missing"))
        assertFalse(accessed)
    }

    @Test
    fun `throwing exemption provider is surfaced as failed without touching service`() {
        var accessed = false
        val bridge = DeviceOwnerBinderBridge(
            sdkInt = 34,
            exemptionProvider = { throw IllegalStateException("reflect boom") },
            wrappedServiceProvider = {
                accessed = true
                FakeDpmService()
            },
            interfaceMethodsProvider = { name -> interfaceMethods(name) },
        )

        val outcome = bridge.setActiveAdminAndDeviceOwner("pkg", "Receiver", 0)

        assertTrue(outcome is BinderProvisioningOutcome.Failed)
        assertTrue((outcome as BinderProvisioningOutcome.Failed).reason.contains("reflect boom"))
        assertFalse(accessed)
    }

    @Test
    fun `exemption success invokes compatible setActiveAdmin and setDeviceOwner signatures`() {
        val service = FakeDpmService()
        val bridge = bridge(HiddenApiExemptions.Result.Applied, service)

        val outcome = bridge.setActiveAdminAndDeviceOwner("pkg", "Receiver", 9)

        assertEquals(BinderProvisioningOutcome.Success, outcome)
        assertEquals(
            listOf(
                "setActiveAdmin(true,false,9)",
                "setDeviceOwner(true,Wasted,9)",
            ),
            service.calls,
        )
    }

    @Test
    fun `not required exemption on legacy API still proceeds`() {
        val service = FakeDpmService()
        val bridge = bridge(HiddenApiExemptions.Result.NotRequired, service)

        val outcome = bridge.setActiveAdminAndDeviceOwner("pkg", "Receiver", 0)

        assertEquals(BinderProvisioningOutcome.Success, outcome)
        assertEquals(2, service.calls.size)
    }

    @Test
    fun `setDeviceOwner false is surfaced as failed`() {
        val service = FakeDpmService().apply { setDeviceOwnerResult = false }
        val bridge = bridge(HiddenApiExemptions.Result.Applied, service)

        val outcome = bridge.setActiveAdminAndDeviceOwner("pkg", "Receiver", 0)

        assertTrue(outcome is BinderProvisioningOutcome.Failed)
        assertTrue((outcome as BinderProvisioningOutcome.Failed).reason.contains("returned false"))
    }

    @Test
    fun `setActiveAdmin exception is surfaced as failed`() {
        val service = FakeDpmService().apply {
            setActiveAdminFailure = SecurityException("denied")
        }
        val bridge = bridge(HiddenApiExemptions.Result.Applied, service)

        val outcome = bridge.setActiveAdminAndDeviceOwner("pkg", "Receiver", 0)

        assertTrue(outcome is BinderProvisioningOutcome.Failed)
        assertTrue((outcome as BinderProvisioningOutcome.Failed).reason.contains("denied"))
    }

    @Test
    fun `missing interface method is surfaced as unsupported`() {
        val bridge = DeviceOwnerBinderBridge(
            sdkInt = 34,
            exemptionProvider = { HiddenApiExemptions.Result.Applied },
            wrappedServiceProvider = { FakeDpmService() },
            interfaceMethodsProvider = { emptyList() },
        )

        val outcome = bridge.setActiveAdminAndDeviceOwner("pkg", "Receiver", 0)

        assertTrue(outcome is BinderProvisioningOutcome.Unsupported)
        assertTrue((outcome as BinderProvisioningOutcome.Unsupported).reason.contains("setActiveAdmin"))
    }

    @Test
    fun `api below N returns unsupported before exemption or service access`() {
        var exemptionCalled = false
        var accessed = false
        val bridge = DeviceOwnerBinderBridge(
            sdkInt = 23,
            exemptionProvider = {
                exemptionCalled = true
                HiddenApiExemptions.Result.Applied
            },
            wrappedServiceProvider = {
                accessed = true
                FakeDpmService()
            },
            interfaceMethodsProvider = { name -> interfaceMethods(name) },
        )

        val outcome = bridge.setActiveAdminAndDeviceOwner("pkg", "Receiver", 0)

        assertTrue(outcome is BinderProvisioningOutcome.Unsupported)
        assertFalse(exemptionCalled)
        assertFalse(accessed)
    }

    @Test
    fun `forceUpdate swallows exemption failure and never throws`() {
        val bridge = bridge(HiddenApiExemptions.Result.Failed("denied"))

        bridge.forceUpdateUserSetupComplete(3)
    }
}
