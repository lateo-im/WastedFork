package me.lucky.wasted.admin

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.IBinder
import android.os.IInterface
import android.util.Log

import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method

import rikka.shizuku.ShizukuBinderWrapper

sealed class BinderProvisioningOutcome {
    data object Success : BinderProvisioningOutcome()
    data class Unsupported(val reason: String) : BinderProvisioningOutcome()
    data class Failed(val reason: String) : BinderProvisioningOutcome()
}

/**
 * Port used by [DeviceOwnerProvisioner] for the privileged DPM binder attempt and the
 * best-effort setup-state observation call. All reflection/private API access lives in
 * [DeviceOwnerBinderBridge].
 */
interface DeviceOwnerBinder {
    fun setActiveAdminAndDeviceOwner(
        packageName: String,
        receiverClassName: String,
        userId: Int,
    ): BinderProvisioningOutcome

    /** Best-effort: ask DPM to observe the restored setup state. Never throws. */
    fun forceUpdateUserSetupComplete(userId: Int)
}

/**
 * Isolated reflection/private-API bridge to the system DevicePolicyManager binder.
 *
 * The DPM binder is wrapped with [ShizukuBinderWrapper] so the call is attributed to the
 * ADB-level Shizuku process. Method lookup is signature-tolerant across Android versions;
 * when a required private API is unavailable or blocked (for example by hidden-API
 * restrictions), the bridge returns [BinderProvisioningOutcome.Unsupported] so the
 * provisioner can use the structured-shell `dpm set-device-owner` fallback instead of crashing.
 */
class DeviceOwnerBinderBridge(
    context: Context,
    private val sdkInt: Int = Build.VERSION.SDK_INT,
) : DeviceOwnerBinder {
    private val appContext = context.applicationContext ?: context

    override fun setActiveAdminAndDeviceOwner(
        packageName: String,
        receiverClassName: String,
        userId: Int,
    ): BinderProvisioningOutcome {
        if (sdkInt < Build.VERSION_CODES.N) {
            return BinderProvisioningOutcome.Unsupported(
                "Privileged Device Owner binder requires Android 7.0+",
            )
        }
        return try {
            val service = wrappedDpmService()
                ?: return BinderProvisioningOutcome.Unsupported(
                    "DevicePolicyManager binder is unavailable",
                )
            val admin = ComponentName(packageName, receiverClassName)

            when (
                val activeResult = invokeCompatible(
                    service = service,
                    methodName = "setActiveAdmin",
                    argCandidates = listOf(listOf(admin, false, userId)),
                )
            ) {
                is InvokeOutcome.Ok -> Unit
                is InvokeOutcome.Unsupported ->
                    return BinderProvisioningOutcome.Unsupported(activeResult.reason)
                is InvokeOutcome.Failed ->
                    return BinderProvisioningOutcome.Failed(activeResult.reason)
            }

            when (
                val ownerResult = invokeCompatible(
                    service = service,
                    methodName = "setDeviceOwner",
                    argCandidates = listOf(
                        listOf(admin, OWNER_NAME, userId),
                        listOf(admin, OWNER_NAME, userId, false),
                        listOf(admin, userId),
                    ),
                )
            ) {
                is InvokeOutcome.Ok -> BinderProvisioningOutcome.Success
                is InvokeOutcome.Unsupported ->
                    BinderProvisioningOutcome.Unsupported(ownerResult.reason)
                is InvokeOutcome.Failed ->
                    BinderProvisioningOutcome.Failed(ownerResult.reason)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Privileged Device Owner binder unavailable: ${t.describe()}")
            BinderProvisioningOutcome.Unsupported(t.describe())
        }
    }

    override fun forceUpdateUserSetupComplete(userId: Int) {
        try {
            val service = wrappedDpmService() ?: return
            val method = interfaceMethods("forceUpdateUserSetupComplete")
                .firstOrNull { candidate ->
                    candidate.parameterTypes.size == 1 &&
                        accepts(candidate.parameterTypes[0], userId)
                } ?: return
            method.isAccessible = true
            method.invoke(service, userId)
        } catch (t: Throwable) {
            Log.w(TAG, "forceUpdateUserSetupComplete failed: ${t.describe()}")
        }
    }

    private fun wrappedDpmService(): Any? {
        val dpm = appContext.getSystemService(DevicePolicyManager::class.java)
            ?: return null
        val serviceField = DevicePolicyManager::class.java.getDeclaredField("mService")
        serviceField.isAccessible = true
        val rawService = serviceField.get(dpm) ?: return null
        val binder = when (rawService) {
            is IBinder -> rawService
            is IInterface -> rawService.asBinder()
            else -> return null
        }
        val wrappedBinder = ShizukuBinderWrapper(binder)
        val stubClass = Class.forName("android.app.admin.IDevicePolicyManager\$Stub")
        val asInterface = stubClass.getMethod("asInterface", IBinder::class.java)
        return asInterface.invoke(null, wrappedBinder)
    }

    private fun interfaceMethods(name: String): List<Method> = try {
        Class.forName(DEVICE_POLICY_INTERFACE)
            .methods
            .filter { it.name == name }
    } catch (_: Throwable) {
        emptyList()
    }

    private fun invokeCompatible(
        service: Any,
        methodName: String,
        argCandidates: List<List<Any>>,
    ): InvokeOutcome {
        val candidates = interfaceMethods(methodName)
        if (candidates.isEmpty()) {
            return InvokeOutcome.Unsupported(
                "$methodName is not available on Android API $sdkInt",
            )
        }
        for (args in argCandidates) {
            val method = candidates.firstOrNull { candidate ->
                matches(candidate.parameterTypes, args)
            } ?: continue
            return invoke(service, method, methodName, args)
        }
        return InvokeOutcome.Unsupported(
            "No compatible $methodName signature on Android API $sdkInt",
        )
    }

    private fun invoke(
        service: Any,
        method: Method,
        methodName: String,
        args: List<Any>,
    ): InvokeOutcome = try {
        method.isAccessible = true
        val result = method.invoke(service, *args.toTypedArray())
        if (result is Boolean && !result) {
            InvokeOutcome.Failed("$methodName returned false")
        } else {
            InvokeOutcome.Ok
        }
    } catch (e: InvocationTargetException) {
        val cause = e.targetException ?: e
        InvokeOutcome.Failed("$methodName failed: ${cause.describe()}")
    } catch (e: IllegalAccessException) {
        InvokeOutcome.Unsupported("$methodName is not accessible: ${e.describe()}")
    } catch (t: Throwable) {
        InvokeOutcome.Failed("$methodName failed: ${t.describe()}")
    }

    private fun matches(parameterTypes: Array<Class<*>>, args: List<Any>): Boolean =
        parameterTypes.size == args.size &&
            parameterTypes.indices.all { index -> accepts(parameterTypes[index], args[index]) }

    private fun accepts(parameterType: Class<*>, value: Any): Boolean = when (value) {
        is Boolean -> parameterType == Boolean::class.javaPrimitiveType ||
            parameterType == Boolean::class.javaObjectType
        is Int -> parameterType == Int::class.javaPrimitiveType ||
            parameterType == Int::class.javaObjectType
        else -> parameterType.isInstance(value)
    }

    private fun Throwable.describe(): String =
        message?.trim()?.takeIf { it.isNotEmpty() } ?: javaClass.simpleName

    private sealed class InvokeOutcome {
        data object Ok : InvokeOutcome()
        data class Unsupported(val reason: String) : InvokeOutcome()
        data class Failed(val reason: String) : InvokeOutcome()
    }

    companion object {
        private const val TAG = "DeviceOwnerBinderBridge"
        private const val OWNER_NAME = "Wasted"
        private const val DEVICE_POLICY_INTERFACE = "android.app.admin.IDevicePolicyManager"
    }
}
