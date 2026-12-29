package me.lucky.wasted.admin.privilege

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HiddenApiExemptionsTest {

    private class FakeBinder {
        class Stub {
            class Proxy
        }
    }

    private fun applier(block: (List<String>) -> Boolean) =
        HiddenApiExemptions.Applier { prefixes -> block(prefixes) }

    @Test
    fun `package scope prefix covers fake nested binder targets but exact prefix does not`() {
        val names = listOf(
            FakeBinder::class.java.name,
            FakeBinder.Stub::class.java.name,
            FakeBinder.Stub.Proxy::class.java.name,
        )
        assertTrue(names.any { it.contains("$") })

        val packagePrefix = HiddenApiExemptions.packageScopePrefix(FakeBinder::class.java.packageName)
        assertTrue(names.all { HiddenApiExemptions.coversClass(listOf(packagePrefix), it) })

        val exactPrefix = "L${FakeBinder::class.java.name.replace('.', '/')};"
        assertTrue(HiddenApiExemptions.coversClass(listOf(exactPrefix), FakeBinder::class.java.name))
        assertFalse(
            HiddenApiExemptions.coversClass(listOf(exactPrefix), FakeBinder.Stub::class.java.name),
        )
        assertFalse(
            HiddenApiExemptions.coversClass(
                listOf(exactPrefix),
                FakeBinder.Stub.Proxy::class.java.name,
            ),
        )
    }

    @Test
    fun `admin exemptions cover DPM interface and nested stub classes`() {
        assertEquals(listOf("Landroid/app/admin/"), HiddenApiExemptions.ADMIN_PREFIXES)
        val prefixes = HiddenApiExemptions.ADMIN_PREFIXES
        assertTrue(
            HiddenApiExemptions.coversClass(prefixes, "android.app.admin.DevicePolicyManager"),
        )
        assertTrue(
            HiddenApiExemptions.coversClass(prefixes, "android.app.admin.IDevicePolicyManager"),
        )
        assertTrue(
            HiddenApiExemptions.coversClass(
                prefixes,
                "android.app.admin.IDevicePolicyManager\$Stub",
            ),
        )
        assertTrue(
            HiddenApiExemptions.coversClass(
                prefixes,
                "android.app.admin.IDevicePolicyManager\$Stub\$Proxy",
            ),
        )
        assertFalse(
            HiddenApiExemptions.coversClass(
                listOf("Landroid/app/admin/IDevicePolicyManager;"),
                "android.app.admin.IDevicePolicyManager\$Stub",
            ),
        )
    }

    @Test
    fun `below android 9 exemptions are not required and applier is not called`() {
        var calls = 0
        val controller = HiddenApiExemptions.Controller(
            sdkInt = 27,
            applier = applier { calls++; true },
        )

        assertEquals(HiddenApiExemptions.Result.NotRequired, controller.ensureAdminExemptions())
        assertEquals(0, calls)
    }

    @Test
    fun `successful exemption is applied once with package scope prefixes`() {
        var calls = 0
        val seen = mutableListOf<List<String>>()
        val controller = HiddenApiExemptions.Controller(
            sdkInt = 28,
            applier = applier {
                calls++
                seen += it
                true
            },
        )

        assertEquals(HiddenApiExemptions.Result.Applied, controller.ensureAdminExemptions())
        assertEquals(HiddenApiExemptions.Result.Applied, controller.ensureAdminExemptions())
        assertEquals(1, calls)
        assertEquals(listOf(HiddenApiExemptions.ADMIN_PREFIXES), seen)
    }

    @Test
    fun `failed exemption is surfaced and never marked applied`() {
        var calls = 0
        val controller = HiddenApiExemptions.Controller(
            sdkInt = 28,
            applier = applier {
                calls++
                false
            },
        )

        val first = controller.ensureAdminExemptions()
        assertTrue(first is HiddenApiExemptions.Result.Failed)
        assertTrue((first as HiddenApiExemptions.Result.Failed).reason.contains("false"))
        val second = controller.ensureAdminExemptions()
        assertTrue(second is HiddenApiExemptions.Result.Failed)
        assertEquals(2, calls)
    }

    @Test
    fun `throwing exemption is failed not applied and can retry`() {
        var calls = 0
        val controller = HiddenApiExemptions.Controller(
            sdkInt = 33,
            applier = applier {
                calls++
                if (calls == 1) throw IllegalStateException("platform rejected")
                true
            },
        )

        val first = controller.ensureAdminExemptions()
        assertTrue(first is HiddenApiExemptions.Result.Failed)
        assertTrue((first as HiddenApiExemptions.Result.Failed).reason.contains("platform rejected"))
        assertEquals(HiddenApiExemptions.Result.Applied, controller.ensureAdminExemptions())
        assertEquals(2, calls)
    }

    @Test
    fun `missing exemption runtime is surfaced as unsupported`() {
        val controller = HiddenApiExemptions.Controller(
            sdkInt = 34,
            applier = applier { throw NoClassDefFoundError("org/lsposed/hiddenapibypass/HiddenApiBypass") },
        )

        val result = controller.ensureAdminExemptions()
        assertTrue(result is HiddenApiExemptions.Result.Unsupported)
        assertTrue(
            (result as HiddenApiExemptions.Result.Unsupported).reason.contains("HiddenApiBypass"),
        )
    }
}
