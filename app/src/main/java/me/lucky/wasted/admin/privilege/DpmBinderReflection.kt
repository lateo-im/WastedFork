package me.lucky.wasted.admin.privilege

import android.os.IBinder
import android.os.IInterface

import java.lang.reflect.Field

/**
 * Shared reflection helper for the system DevicePolicyManager binder used by both the Dhizuku
 * and Device Owner privileged bridges.
 *
 * It loads the nested `IDevicePolicyManager$Stub` class so `asInterface` can wrap the binder.
 * Callers must apply [HiddenApiExemptions] first; failures are surfaced by the callers as
 * explicit Unsupported/Failed outcomes.
 */
internal object DpmBinderReflection {
    const val SERVICE_FIELD_NAME = "mService"
    const val DEVICE_POLICY_INTERFACE = "android.app.admin.IDevicePolicyManager"

    /** Returns a proxy for [manager]'s `mService` binder, or null when unavailable. */
    fun wrappedInterface(
        manager: Any?,
        managerClass: Class<*>,
        interfaceClassName: String = DEVICE_POLICY_INTERFACE,
        wrapBinder: (IBinder) -> IBinder,
        serviceFieldName: String = SERVICE_FIELD_NAME,
    ): Any? {
        if (manager == null) return null
        val serviceField = serviceField(managerClass, serviceFieldName)
        val rawService = serviceField.get(manager) ?: return null
        return interfaceForBinder(rawService, interfaceClassName, wrapBinder)
    }

    /**
     * Replaces [manager]'s `mService` field with a wrapped interface proxy and returns that
     * proxy, or null when the binder/interface is unavailable.
     */
    fun replaceService(
        manager: Any,
        managerClass: Class<*>,
        interfaceClassName: String = DEVICE_POLICY_INTERFACE,
        wrapBinder: (IBinder) -> IBinder,
        serviceFieldName: String = SERVICE_FIELD_NAME,
    ): Any? {
        val serviceField = serviceField(managerClass, serviceFieldName)
        val rawService = serviceField.get(manager) ?: return null
        val proxy = interfaceForBinder(rawService, interfaceClassName, wrapBinder) ?: return null
        serviceField.set(manager, proxy)
        return proxy
    }

    private fun serviceField(managerClass: Class<*>, serviceFieldName: String): Field =
        managerClass.getDeclaredField(serviceFieldName).apply { isAccessible = true }

    private fun interfaceForBinder(
        rawService: Any,
        interfaceClassName: String,
        wrapBinder: (IBinder) -> IBinder,
    ): Any? {
        val binder = when (rawService) {
            is IBinder -> rawService
            is IInterface -> rawService.asBinder()
            else -> return null
        }
        val wrappedBinder = wrapBinder(binder)
        val stubClass = Class.forName("$interfaceClassName\$Stub")
        val asInterface = stubClass.getMethod("asInterface", IBinder::class.java)
        return asInterface.invoke(null, wrappedBinder)
    }
}
