package me.lucky.wasted.admin.environment

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EnvironmentEvaluatorTest {

    private fun snapshot(
        sdkInt: Int,
        admin: DeviceAdminEnvironment = DeviceAdminEnvironment(),
        otherOwner: BlockerState = BlockerState.ABSENT,
        accounts: BlockerState = BlockerState.ABSENT,
        managedProfiles: BlockerState = BlockerState.ABSENT,
        shizuku: ShizukuEnvironment = ShizukuEnvironment(),
        dhizuku: DhizukuEnvironment = DhizukuEnvironment(),
        root: RootEnvironment = RootEnvironment(),
        storage: Boolean = false,
    ) = EnvironmentSnapshot(
        sdkInt = sdkInt,
        admin = admin,
        otherOwner = otherOwner,
        accounts = accounts,
        managedProfiles = managedProfiles,
        shizuku = shizuku,
        dhizuku = dhizuku,
        root = root,
        hasExternalStorageAccess = storage,
    )

    private val readyShizuku = ShizukuEnvironment(
        installed = true,
        running = true,
        permissionGranted = true,
        shellConnected = true,
    )

    private fun assessment(
        sdkInt: Int,
        path: EnvironmentPathId,
        snapshot: EnvironmentSnapshot,
    ): EnvironmentPathAssessment {
        val result = EnvironmentEvaluator.evaluate(snapshot)
        return requireNotNull(result.path(path)) { "Missing assessment for $path" }
    }

    @Test
    fun `android version labels cover every supported api level`() {
        assertEquals("Android 7.0 (API 24)", AndroidVersion.describe(24))
        assertEquals("Android 9 (API 28)", AndroidVersion.describe(28))
        assertEquals("Android 10 (API 29)", AndroidVersion.describe(29))
        assertEquals("Android 13 (API 33)", AndroidVersion.describe(33))
        assertEquals("Android 14 (API 34)", AndroidVersion.describe(34))
        assertEquals("Android 16 (API 36)", AndroidVersion.describe(36))
        assertTrue(AndroidVersion.describe(37).contains("37"))
        assertEquals("Android 14 (API 34)", snapshot(34).androidVersion)
    }

    @Test
    fun `ready device owner provides full reset on every supported api level`() {
        for (sdk in listOf(24, 28, 29, 33, 34, 36)) {
            val s = snapshot(sdk, admin = DeviceAdminEnvironment(isDeviceOwner = true))
            val doPath = assessment(sdk, EnvironmentPathId.DEVICE_OWNER, s)
            assertEquals(EnvironmentCapabilityState.READY, doPath.state)
            assertEquals(NoWipePossibility.READY, doPath.noWipePossibility)
            assertTrue(doPath.blockers.isEmpty())
            assertTrue(doPath.steps.isNotEmpty())
            assertTrue(doPath.warnings.joinToString(" ").contains("factory reset"))
        }
    }

    @Test
    fun `org owned profile owner is full reset ready only on api 34 plus`() {
        val admin = DeviceAdminEnvironment(
            isProfileOwner = true,
            isOrgOwnedProfileOwner = true,
        )
        for (sdk in listOf(34, 36)) {
            val ready = assessment(
                sdk,
                EnvironmentPathId.DEVICE_OWNER,
                snapshot(sdk, admin = admin),
            )
            assertEquals(EnvironmentCapabilityState.READY, ready.state)
            assertEquals(NoWipePossibility.READY, ready.noWipePossibility)
        }
        for (sdk in listOf(30, 33)) {
            val unsupported = assessment(
                sdk,
                EnvironmentPathId.DEVICE_OWNER,
                snapshot(sdk, admin = admin),
            )
            assertEquals(EnvironmentCapabilityState.UNSUPPORTED_API, unsupported.state)
            assertEquals(NoWipePossibility.NO_UNSUPPORTED_API, unsupported.noWipePossibility)
            assertTrue(unsupported.blockers.isNotEmpty())
        }
    }

    @Test
    fun `active legacy admin is full reset ready below api 34`() {
        for (sdk in listOf(24, 28, 29, 33)) {
            val result = assessment(
                sdk,
                EnvironmentPathId.LEGACY_ADMIN,
                snapshot(sdk, admin = DeviceAdminEnvironment(isDeviceAdminActive = true)),
            )
            assertEquals(EnvironmentCapabilityState.READY, result.state)
            assertEquals(NoWipePossibility.READY, result.noWipePossibility)
            assertTrue(result.warnings.joinToString(" ").contains("Android 13"))
        }
    }

    @Test
    fun `inactive legacy admin below api 34 is setup without wipe`() {
        for (sdk in listOf(24, 29, 33)) {
            val result = assessment(sdk, EnvironmentPathId.LEGACY_ADMIN, snapshot(sdk))
            assertEquals(EnvironmentCapabilityState.SETUP_NEEDED, result.state)
            assertEquals(NoWipePossibility.YES_WITH_SETUP, result.noWipePossibility)
            assertTrue(result.blockers.isNotEmpty())
            assertTrue(result.steps.joinToString(" ").contains("Device Admin"))
        }
    }

    @Test
    fun `legacy admin on api 34 plus is unsupported for full reset`() {
        for (sdk in listOf(34, 36)) {
            for (active in listOf(false, true)) {
                val result = assessment(
                    sdk,
                    EnvironmentPathId.LEGACY_ADMIN,
                    snapshot(sdk, admin = DeviceAdminEnvironment(isDeviceAdminActive = active)),
                )
                assertEquals(EnvironmentCapabilityState.UNSUPPORTED_API, result.state)
                assertEquals(NoWipePossibility.NO_UNSUPPORTED_API, result.noWipePossibility)
                assertTrue(result.summary.contains("cannot perform a full factory reset"))
                val steps = result.steps.joinToString(" ").lowercase()
                assertTrue(steps.contains("do not enable legacy device admin"))
                assertFalse(steps.contains("enable wasted as a device admin"))
                assertTrue(result.warnings.joinToString(" ").contains("does not provide a full factory reset"))
            }
        }
    }

    @Test
    fun `dhizuku ready on api 26 plus is full reset ready`() {
        val dhizuku = DhizukuEnvironment(
            installed = true,
            initialized = true,
            permissionGranted = true,
        )
        for (sdk in listOf(26, 28, 33, 34, 36)) {
            val result = assessment(
                sdk,
                EnvironmentPathId.DHIZUKU,
                snapshot(sdk, dhizuku = dhizuku),
            )
            assertEquals(EnvironmentCapabilityState.READY, result.state)
            assertEquals(NoWipePossibility.READY, result.noWipePossibility)
            assertTrue(result.steps.isNotEmpty())
        }
    }

    @Test
    fun `dhizuku permission missing with active owner is setup without wipe`() {
        val dhizuku = DhizukuEnvironment(
            installed = true,
            initialized = true,
            permissionGranted = false,
        )
        for (sdk in listOf(26, 34, 36)) {
            val result = assessment(
                sdk,
                EnvironmentPathId.DHIZUKU,
                snapshot(sdk, dhizuku = dhizuku),
            )
            assertEquals(EnvironmentCapabilityState.SETUP_NEEDED, result.state)
            assertEquals(NoWipePossibility.YES_WITH_SETUP, result.noWipePossibility)
            assertTrue(result.steps.joinToString(" ").contains("Grant"))
            assertTrue(result.warnings.joinToString(" ").contains("never"))
        }
    }

    @Test
    fun `dhizuku is unsupported below api 26 even when probe flags are set`() {
        val readyDhizuku = DhizukuEnvironment(
            installed = true,
            initialized = true,
            permissionGranted = true,
        )
        for (sdk in listOf(24, 25)) {
            val result = assessment(
                sdk,
                EnvironmentPathId.DHIZUKU,
                snapshot(sdk, dhizuku = readyDhizuku),
            )
            assertEquals(EnvironmentCapabilityState.UNSUPPORTED_API, result.state)
            assertEquals(NoWipePossibility.NO_UNSUPPORTED_API, result.noWipePossibility)
            assertTrue(result.blockers.joinToString(" ").contains("API 26"))
        }
    }

    @Test
    fun `inactive dhizuku never promises a no-wipe install`() {
        for (installed in listOf(false, true)) {
            for (otherOwner in listOf(BlockerState.ABSENT, BlockerState.UNKNOWN)) {
                val result = assessment(
                    34,
                    EnvironmentPathId.DHIZUKU,
                    snapshot(
                        34,
                        dhizuku = DhizukuEnvironment(installed = installed),
                        otherOwner = otherOwner,
                    ),
                )
                assertEquals(EnvironmentCapabilityState.UNAVAILABLE, result.state)
                assertEquals(NoWipePossibility.CONDITIONAL, result.noWipePossibility)
                val allText = (listOf(result.summary) + result.steps + result.warnings)
                    .joinToString(" ")
                assertTrue(allText.contains("Installing Dhizuku alone"))
                assertTrue(allText.contains("cannot appoint Dhizuku"))
                assertTrue(result.steps.joinToString(" ").contains("external setup"))
                assertFalse(result.steps.joinToString(" ").contains("no wipe is required"))
            }
        }
        val otherOwnerPresent = assessment(
            34,
            EnvironmentPathId.DHIZUKU,
            snapshot(34, otherOwner = BlockerState.PRESENT),
        )
        assertEquals(
            NoWipePossibility.NO_TYPICALLY_REQUIRES_WIPE,
            otherOwnerPresent.noWipePossibility,
        )
        assertTrue(otherOwnerPresent.blockers.joinToString(" ").contains("factory reset"))
    }

    @Test
    fun `shizuku ready is best effort ready`() {
        val result = assessment(
            34,
            EnvironmentPathId.SHIZUKU,
            snapshot(34, shizuku = readyShizuku),
        )
        assertEquals(EnvironmentCapabilityState.READY, result.state)
        assertEquals(NoWipePossibility.READY, result.noWipePossibility)
        assertTrue(result.blockers.isEmpty())
        val warnings = result.warnings.joinToString(" ")
        assertTrue(warnings.contains("not a full factory reset"))
        assertTrue(warnings.contains("never starts Shizuku or requests permission"))
    }

    @Test
    fun `shizuku not installed is setup without wipe with api appropriate steps`() {
        for (sdk in listOf(24, 29, 30, 36)) {
            val result = assessment(sdk, EnvironmentPathId.SHIZUKU, snapshot(sdk))
            assertEquals(EnvironmentCapabilityState.SETUP_NEEDED, result.state)
            assertEquals(NoWipePossibility.YES_WITH_SETUP, result.noWipePossibility)
            val steps = result.steps.joinToString(" ")
            assertTrue(steps.contains("Install Shizuku"))
            if (sdk >= 30) {
                assertTrue(steps.contains("Wireless Debugging"))
                assertFalse(steps.contains("ADB from a PC"))
            } else {
                assertTrue(steps.contains("ADB from a PC"))
                assertFalse(steps.contains("start it via Wireless Debugging"))
            }
        }
    }

    @Test
    fun `shizuku installed not running asks to start it without wipe`() {
        val result = assessment(
            34,
            EnvironmentPathId.SHIZUKU,
            snapshot(34, shizuku = ShizukuEnvironment(installed = true)),
        )
        assertEquals(EnvironmentCapabilityState.SETUP_NEEDED, result.state)
        assertEquals(NoWipePossibility.YES_WITH_SETUP, result.noWipePossibility)
        assertTrue(result.summary.contains("not running"))
        assertTrue(result.steps.joinToString(" ").contains("Wireless Debugging"))
        assertFalse(result.steps.joinToString(" ").contains("Install Shizuku"))
    }

    @Test
    fun `shizuku running without permission asks to grant it explicitly`() {
        val result = assessment(
            34,
            EnvironmentPathId.SHIZUKU,
            snapshot(
                34,
                shizuku = ShizukuEnvironment(
                    installed = true,
                    running = true,
                    permissionGranted = false,
                ),
            ),
        )
        assertEquals(EnvironmentCapabilityState.SETUP_NEEDED, result.state)
        assertEquals(NoWipePossibility.YES_WITH_SETUP, result.noWipePossibility)
        assertTrue(result.steps.joinToString(" ").contains("Grant Permission"))
    }

    @Test
    fun `shizuku shell not connected yet is a setup state`() {
        val result = assessment(
            34,
            EnvironmentPathId.SHIZUKU,
            snapshot(
                34,
                shizuku = ShizukuEnvironment(
                    installed = true,
                    running = true,
                    permissionGranted = true,
                    shellConnected = false,
                ),
            ),
        )
        assertEquals(EnvironmentCapabilityState.SETUP_NEEDED, result.state)
        assertEquals(NoWipePossibility.YES_WITH_SETUP, result.noWipePossibility)
        assertTrue(result.blockers.joinToString(" ").contains("not connected"))
        assertTrue(result.steps.joinToString(" ").contains("shell"))
    }

    @Test
    fun `root granted is best effort ready`() {
        val result = assessment(
            34,
            EnvironmentPathId.ROOT,
            snapshot(34, root = RootEnvironment(granted = true)),
        )
        assertEquals(EnvironmentCapabilityState.READY, result.state)
        assertEquals(NoWipePossibility.READY, result.noWipePossibility)
        assertTrue(result.blockers.isEmpty())
    }

    @Test
    fun `root manager detected without grant is setup without wipe`() {
        val result = assessment(
            34,
            EnvironmentPathId.ROOT,
            snapshot(34, root = RootEnvironment(granted = false, managerName = "Magisk")),
        )
        assertEquals(EnvironmentCapabilityState.SETUP_NEEDED, result.state)
        assertEquals(NoWipePossibility.YES_WITH_SETUP, result.noWipePossibility)
        assertTrue(result.summary.contains("Magisk"))
        assertTrue(result.steps.joinToString(" ").contains("Grant Root"))
        assertTrue(result.warnings.joinToString(" ").contains("never prompts"))
    }

    @Test
    fun `root absent warns that obtaining root typically requires a wipe`() {
        val result = assessment(34, EnvironmentPathId.ROOT, snapshot(34))
        assertEquals(EnvironmentCapabilityState.UNAVAILABLE, result.state)
        assertEquals(NoWipePossibility.NO_TYPICALLY_REQUIRES_WIPE, result.noWipePossibility)
        val warnings = result.warnings.joinToString(" ").lowercase()
        assertTrue(warnings.contains("bootloader"))
        assertTrue(warnings.contains("wipe"))
        assertTrue(result.steps.joinToString(" ").contains("wipe"))
        assertFalse(result.summary.contains("no wipe"))
    }

    @Test
    fun `manual files permission is ready or setup without wipe per api`() {
        for (sdk in listOf(24, 29, 30, 36)) {
            val granted = assessment(
                sdk,
                EnvironmentPathId.MANUAL_FILES,
                snapshot(sdk, storage = true),
            )
            assertEquals(EnvironmentCapabilityState.READY, granted.state)
            assertEquals(NoWipePossibility.READY, granted.noWipePossibility)
            assertTrue(granted.warnings.joinToString(" ").contains("not a factory reset"))

            val missing = assessment(
                sdk,
                EnvironmentPathId.MANUAL_FILES,
                snapshot(sdk, storage = false),
            )
            assertEquals(EnvironmentCapabilityState.SETUP_NEEDED, missing.state)
            assertEquals(NoWipePossibility.YES_WITH_SETUP, missing.noWipePossibility)
            val steps = missing.steps.joinToString(" ")
            if (sdk >= 30) {
                assertTrue(steps.contains("All Files Access"))
            } else {
                assertTrue(steps.contains("WRITE_EXTERNAL_STORAGE"))
            }
            assertTrue(missing.steps.joinToString(" ").contains("no wipe is required"))
        }
    }

    @Test
    fun `own data cleanup is always ready`() {
        for (sdk in listOf(24, 28, 29, 33, 34, 36)) {
            val result = assessment(sdk, EnvironmentPathId.OWN_DATA, snapshot(sdk))
            assertEquals(EnvironmentCapabilityState.READY, result.state)
            assertEquals(NoWipePossibility.READY, result.noWipePossibility)
            assertTrue(result.steps.isNotEmpty())
            assertTrue(result.warnings.joinToString(" ").contains("not a factory reset"))
        }
    }

    @Test
    fun `device owner provisioning is setup without wipe when shizuku ready and blockers absent`() {
        val result = assessment(
            34,
            EnvironmentPathId.DEVICE_OWNER,
            snapshot(34, shizuku = readyShizuku),
        )
        assertEquals(EnvironmentCapabilityState.SETUP_NEEDED, result.state)
        assertEquals(NoWipePossibility.YES_WITH_SETUP, result.noWipePossibility)
        assertTrue(result.blockers.joinToString(" ").contains("not Device Owner"))
        assertTrue(result.steps.joinToString(" ").contains("Device Owner setup guide"))
        val warnings = result.warnings.joinToString(" ")
        assertTrue(warnings.contains("final"))
        assertTrue(warnings.contains("factory reset"))
    }

    @Test
    fun `device owner provisioning with account or profile blocker is manual setup without wipe`() {
        for (blocked in listOf(
            snapshot(
                34,
                accounts = BlockerState.PRESENT,
                shizuku = readyShizuku,
            ),
            snapshot(
                34,
                managedProfiles = BlockerState.PRESENT,
                shizuku = readyShizuku,
            ),
        )) {
            val result = assessment(34, EnvironmentPathId.DEVICE_OWNER, blocked)
            assertEquals(EnvironmentCapabilityState.SETUP_NEEDED, result.state)
            assertEquals(NoWipePossibility.YES_WITH_SETUP, result.noWipePossibility)
            val text = (result.blockers + result.steps).joinToString(" ")
            assertTrue(text.contains("manually"))
            assertTrue(text.contains("never removes them automatically"))
        }
    }

    @Test
    fun `device owner provisioning with unknown prerequisite is conditional`() {
        val cases = listOf(
            snapshot(34, accounts = BlockerState.UNKNOWN, shizuku = readyShizuku),
            snapshot(34, managedProfiles = BlockerState.UNKNOWN, shizuku = readyShizuku),
            snapshot(34, otherOwner = BlockerState.UNKNOWN, shizuku = readyShizuku),
        )
        for (s in cases) {
            val result = assessment(34, EnvironmentPathId.DEVICE_OWNER, s)
            assertEquals(EnvironmentCapabilityState.SETUP_NEEDED, result.state)
            assertEquals(NoWipePossibility.CONDITIONAL, result.noWipePossibility)
            assertTrue(result.blockers.joinToString(" ").contains("could not"))
            assertTrue(result.steps.joinToString(" ").contains("Verify"))
        }
    }

    @Test
    fun `device owner provisioning with another owner present requires factory reset`() {
        val result = assessment(
            34,
            EnvironmentPathId.DEVICE_OWNER,
            snapshot(34, otherOwner = BlockerState.PRESENT, shizuku = readyShizuku),
        )
        assertEquals(EnvironmentCapabilityState.UNAVAILABLE, result.state)
        assertEquals(NoWipePossibility.NO_TYPICALLY_REQUIRES_WIPE, result.noWipePossibility)
        assertTrue(result.blockers.joinToString(" ").contains("factory reset"))
        assertTrue(result.warnings.joinToString(" ").contains("factory reset"))
    }

    @Test
    fun `device owner provisioning requires shizuku setup first when shizuku is not ready`() {
        val result = assessment(30, EnvironmentPathId.DEVICE_OWNER, snapshot(30))
        assertEquals(EnvironmentCapabilityState.SETUP_NEEDED, result.state)
        assertEquals(NoWipePossibility.YES_WITH_SETUP, result.noWipePossibility)
        assertTrue(result.blockers.joinToString(" ").contains("Shizuku is not ready"))
        val steps = result.steps.joinToString(" ")
        assertTrue(steps.contains("Set up Shizuku first"))
        assertTrue(steps.contains("Install Shizuku"))
    }

    @Test
    fun `wasted non org profile owner cannot become device owner without removal`() {
        val result = assessment(
            34,
            EnvironmentPathId.DEVICE_OWNER,
            snapshot(
                34,
                admin = DeviceAdminEnvironment(isProfileOwner = true),
                shizuku = readyShizuku,
            ),
        )
        assertEquals(EnvironmentCapabilityState.UNAVAILABLE, result.state)
        assertEquals(NoWipePossibility.NO_TYPICALLY_REQUIRES_WIPE, result.noWipePossibility)
        assertTrue(result.blockers.joinToString(" ").contains("profile owner"))
    }

    @Test
    fun `every path has truthful non empty guidance across api levels`() {
        val expectedOrder = listOf(
            EnvironmentPathId.DEVICE_OWNER,
            EnvironmentPathId.LEGACY_ADMIN,
            EnvironmentPathId.DHIZUKU,
            EnvironmentPathId.ROOT,
            EnvironmentPathId.SHIZUKU,
            EnvironmentPathId.MANUAL_FILES,
            EnvironmentPathId.OWN_DATA,
        )
        for (sdk in listOf(24, 28, 29, 33, 34, 36)) {
            val result = EnvironmentEvaluator.evaluate(snapshot(sdk))
            assertEquals(expectedOrder, result.paths.map { it.path })
            for (item in result.paths) {
                assertTrue("${item.path} summary blank", item.summary.isNotBlank())
                assertTrue("${item.path} steps blank", item.steps.isNotEmpty())
                assertTrue("${item.path} warnings blank", item.warnings.isNotEmpty())
                if (item.state != EnvironmentCapabilityState.READY) {
                    assertTrue("${item.path} blockers blank", item.blockers.isNotEmpty())
                }
                if (item.path == EnvironmentPathId.LEGACY_ADMIN && sdk >= 34) {
                    assertFalse(item.summary.contains("full factory reset is available"))
                }
                if (item.path == EnvironmentPathId.DHIZUKU && sdk < 26) {
                    assertTrue(item.summary.contains("requires Android 8.0"))
                }
            }
        }
    }
}
