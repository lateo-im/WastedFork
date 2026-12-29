package me.lucky.wasted.admin.privilege

import android.os.IBinder
import android.os.IInterface

import java.lang.reflect.Proxy

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class DpmBinderReflectionTest {

    private interface FakeDevicePolicyInterface {
        class Stub {
            companion object {
                @Volatile
                var lastBinder: IBinder? = null
                @Volatile
                var created = 0
                private val impl = object : FakeDevicePolicyInterface {}

                @JvmStatic
                fun asInterface(binder: IBinder): FakeDevicePolicyInterface {
                    lastBinder = binder
                    created++
                    return impl
                }
            }
        }
    }

    private class FakeDevicePolicyManager {
        @JvmField
        var mService: Any? = null
    }

    private fun fakeBinder(): IBinder = Proxy.newProxyInstance(
        IBinder::class.java.classLoader,
        arrayOf(IBinder::class.java),
    ) { _, _, _ -> null } as IBinder

    @Test
    fun `wrappedInterface loads nested stub and passes raw binder to wrapper`() {
        FakeDevicePolicyInterface.Stub.lastBinder = null
        val manager = FakeDevicePolicyManager()
        val rawBinder = fakeBinder()
        manager.mService = rawBinder
        var wrappedInput: IBinder? = null

        val result = DpmBinderReflection.wrappedInterface(
            manager = manager,
            managerClass = FakeDevicePolicyManager::class.java,
            interfaceClassName = FakeDevicePolicyInterface::class.java.name,
            wrapBinder = { binder ->
                wrappedInput = binder
                binder
            },
        )

        assertNotNull(result)
        assertTrue(result is FakeDevicePolicyInterface)
        assertSame(rawBinder, wrappedInput)
        assertSame(rawBinder, FakeDevicePolicyInterface.Stub.lastBinder)
    }

    @Test
    fun `replaceService installs wrapped nested stub proxy into manager field`() {
        val manager = FakeDevicePolicyManager()
        manager.mService = fakeBinder()

        val replacement = DpmBinderReflection.replaceService(
            manager = manager,
            managerClass = FakeDevicePolicyManager::class.java,
            interfaceClassName = FakeDevicePolicyInterface::class.java.name,
            wrapBinder = { it },
        )

        assertNotNull(replacement)
        assertSame(replacement, manager.mService)
        assertTrue(replacement is FakeDevicePolicyInterface)
    }

    @Test
    fun `IInterface raw service is unwrapped to its binder`() {
        val manager = FakeDevicePolicyManager()
        val rawBinder = fakeBinder()
        val rawInterface = Proxy.newProxyInstance(
            IInterface::class.java.classLoader,
            arrayOf(IInterface::class.java),
        ) { _, method, _ ->
            if (method.name == "asBinder") rawBinder else null
        } as IInterface
        manager.mService = rawInterface

        val result = DpmBinderReflection.wrappedInterface(
            manager = manager,
            managerClass = FakeDevicePolicyManager::class.java,
            interfaceClassName = FakeDevicePolicyInterface::class.java.name,
            wrapBinder = { it },
        )

        assertNotNull(result)
        assertSame(rawBinder, FakeDevicePolicyInterface.Stub.lastBinder)
    }

    @Test
    fun `missing manager or service field returns null`() {
        val manager = FakeDevicePolicyManager()
        val missingService = DpmBinderReflection.wrappedInterface(
            manager = manager,
            managerClass = FakeDevicePolicyManager::class.java,
            interfaceClassName = FakeDevicePolicyInterface::class.java.name,
            wrapBinder = { it },
        )
        assertNull(missingService)

        val missingManager = DpmBinderReflection.wrappedInterface(
            manager = null,
            managerClass = FakeDevicePolicyManager::class.java,
            interfaceClassName = FakeDevicePolicyInterface::class.java.name,
            wrapBinder = { it },
        )
        assertNull(missingManager)
    }
}
