package me.lucky.wasted.admin.environment

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EnvironmentGuidancePresenterTest {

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

    private fun guidance(snapshot: EnvironmentSnapshot): EnvironmentGuidance =
        EnvironmentGuidancePresenter.present(EnvironmentEvaluator.evaluate(snapshot))

    private fun EnvironmentGuidance.path(id: EnvironmentPathId): EnvironmentPathGuidance =
        requireNotNull(allPaths.firstOrNull { it.path == id }) { "Missing $id" }

    @Test
    fun `device owner ready is first with direct wipe callout and finality warning`() {
        val result = guidance(
            snapshot(
                34,
                admin = DeviceAdminEnvironment(isDeviceOwner = true),
                shizuku = ShizukuEnvironment(),
            ),
        )
        val owner = result.deviceOwner
        assertEquals(EnvironmentPathId.DEVICE_OWNER, owner.path)
        assertEquals(EnvironmentCapabilityState.READY, owner.state)
        assertEquals("Ready", owner.stateLabel)
        assertEquals("Available now", owner.possibilityLabel)
        assertEquals(EnvironmentGuideAction.NONE, owner.action)
        assertNull(owner.actionLabel)
        assertTrue(owner.summary.contains("full factory reset", ignoreCase = true))
        assertTrue(owner.warnings.joinToString(" ").contains("final", ignoreCase = true))
        assertTrue(owner.warnings.joinToString(" ").contains("factory reset", ignoreCase = true))
        assertTrue(result.deviceOwnerCallout.contains("DevicePolicyManager directly"))
        assertTrue(result.deviceOwnerCallout.contains("Android 14+"))
        assertTrue(result.deviceOwnerCallout.contains("without Shizuku, Dhizuku, or root"))
        assertTrue(result.deviceOwnerCallout.contains("Shizuku is only a setup bridge"))
        assertTrue(owner.recommendedAction.contains("No setup needed"))
        val details = EnvironmentGuidancePresenter.formatDetails(owner)
        assertTrue(details.contains(owner.stateLabel))
        assertTrue(details.contains(owner.summary))
        assertTrue(details.contains("Warnings:"))
        assertTrue(details.contains("Recommended action:"))
    }

    @Test
    fun `organization owned profile owner is ready on android 14 plus and unsupported below`() {
        val admin = DeviceAdminEnvironment(
            isProfileOwner = true,
            isOrgOwnedProfileOwner = true,
        )
        val ready = guidance(snapshot(34, admin = admin)).deviceOwner
        assertEquals(EnvironmentCapabilityState.READY, ready.state)
        assertEquals("Available now", ready.possibilityLabel)
        assertEquals(EnvironmentGuideAction.NONE, ready.action)
        assertTrue(ready.warnings.joinToString(" ").contains("factory reset", ignoreCase = true))
        val readyCallout = guidance(snapshot(34, admin = admin)).deviceOwnerCallout
        assertTrue(readyCallout.contains("organization-owned profile owner"))
        assertTrue(readyCallout.contains("DevicePolicyManager directly"))
        assertTrue(readyCallout.contains("without Shizuku, Dhizuku, or root"))

        val unsupported = guidance(snapshot(33, admin = admin))
        val unsupportedPath = unsupported.deviceOwner
        assertEquals(EnvironmentCapabilityState.UNSUPPORTED_API, unsupportedPath.state)
        assertEquals("Not supported on this Android version", unsupportedPath.stateLabel)
        assertEquals("Not supported on this Android version", unsupportedPath.possibilityLabel)
        assertEquals(EnvironmentGuideAction.NONE, unsupportedPath.action)
        assertNull(unsupportedPath.actionLabel)
        assertTrue(unsupported.deviceOwnerCallout.contains("Android 14+"))
        assertTrue(unsupported.deviceOwnerCallout.contains("API 34"))
    }

    @Test
    fun `device owner setup uses shizuku only as setup bridge and offers provisioning when ready`() {
        val result = guidance(snapshot(34, shizuku = readyShizuku))
        val owner = result.deviceOwner
        assertEquals(EnvironmentCapabilityState.SETUP_NEEDED, owner.state)
        assertEquals("Setup needed", owner.stateLabel)
        assertEquals("Can be set up without a wipe", owner.possibilityLabel)
        assertEquals(EnvironmentGuideAction.DEVICE_OWNER_PROVISION, owner.action)
        assertEquals("Set up Device Owner", owner.actionLabel)
        assertTrue(result.deviceOwnerCallout.contains("Shizuku only as a setup bridge"))
        assertTrue(
            result.deviceOwnerCallout.contains("must be running, permitted, and connected during setup"),
        )
        assertTrue(result.deviceOwnerCallout.contains("Once Wasted is Device Owner"))
        assertTrue(result.deviceOwnerCallout.contains("without Shizuku, Dhizuku, or root"))
        assertTrue(owner.steps.joinToString(" ").contains("Device Owner setup guide"))
        assertTrue(owner.warnings.joinToString(" ").contains("final", ignoreCase = true))
        assertTrue(owner.recommendedAction.contains("Shizuku is used only during setup"))
        assertFalse(result.deviceOwnerCallout.contains("no wipe is required"))
    }

    @Test
    fun `device owner with shizuku not ready stays visible with prerequisite action and message`() {
        val result = guidance(snapshot(34))
        val owner = result.deviceOwner
        assertEquals(EnvironmentCapabilityState.SETUP_NEEDED, owner.state)
        assertEquals(EnvironmentGuideAction.DEVICE_OWNER_SHIZUKU_PREREQ, owner.action)
        assertNotNull(owner.actionLabel)
        assertTrue(owner.actionLabel!!.contains("Shizuku"))
        assertTrue(owner.blockers.joinToString(" ").contains("Shizuku is not ready"))
        assertTrue(owner.steps.joinToString(" ").contains("Set up Shizuku first"))
        assertTrue(result.deviceOwnerCallout.contains("Shizuku only as a setup bridge"))
        assertTrue(result.deviceOwnerCallout.contains("Shizuku is not ready yet"))
        assertTrue(
            result.deviceOwnerCallout.contains("must be running, permitted, and connected during setup"),
        )
        val message = EnvironmentGuidancePresenter.deviceOwnerPreconditionMessage(result)
        assertTrue(
            message.contains("requires Shizuku to be running, permitted, and connected during setup"),
        )
        assertTrue(message.contains("Shizuku is only a setup bridge"))
        assertTrue(message.contains("without Shizuku, Dhizuku, or root"))
        assertTrue(message.contains("Current blockers:"))
        assertTrue(message.contains("Steps:"))
        assertTrue(message.contains("Set up Device Owner"))
        assertTrue(owner.recommendedAction.contains("Complete Shizuku setup first"))
    }

    @Test
    fun `device owner blockers are surfaced with manual cleanup guidance`() {
        val present = guidance(
            snapshot(
                34,
                shizuku = readyShizuku,
                accounts = BlockerState.PRESENT,
                managedProfiles = BlockerState.PRESENT,
            ),
        ).deviceOwner
        assertEquals(EnvironmentCapabilityState.SETUP_NEEDED, present.state)
        assertEquals("Can be set up without a wipe", present.possibilityLabel)
        assertEquals(EnvironmentGuideAction.DEVICE_OWNER_PROVISION, present.action)
        val presentText = (present.blockers + present.steps).joinToString(" ")
        assertTrue(presentText.contains("manually"))
        assertTrue(presentText.contains("never removes them automatically"))

        val unknown = guidance(
            snapshot(
                34,
                shizuku = readyShizuku,
                accounts = BlockerState.UNKNOWN,
                managedProfiles = BlockerState.UNKNOWN,
                otherOwner = BlockerState.UNKNOWN,
            ),
        ).deviceOwner
        assertEquals(EnvironmentCapabilityState.SETUP_NEEDED, unknown.state)
        assertEquals("Conditional — verify prerequisites", unknown.possibilityLabel)
        assertTrue(unknown.steps.joinToString(" ").contains("Verify"))
        assertTrue(unknown.blockers.joinToString(" ").contains("could not"))
    }

    @Test
    fun `device owner with another owner or wasted profile owner never offers provisioning`() {
        val otherOwner = guidance(
            snapshot(34, shizuku = readyShizuku, otherOwner = BlockerState.PRESENT),
        )
        val other = otherOwner.deviceOwner
        assertEquals(EnvironmentCapabilityState.UNAVAILABLE, other.state)
        assertEquals("Unavailable", other.stateLabel)
        assertEquals("Typically requires a wipe", other.possibilityLabel)
        assertEquals(EnvironmentGuideAction.NONE, other.action)
        assertNull(other.actionLabel)
        assertTrue(otherOwner.deviceOwnerCallout.contains("cannot become Device Owner"))
        assertTrue(otherOwner.deviceOwnerCallout.contains("factory reset"))
        assertTrue(other.recommendedAction.contains("Not available"))

        val profileOwner = guidance(
            snapshot(
                34,
                admin = DeviceAdminEnvironment(isProfileOwner = true),
                shizuku = readyShizuku,
            ),
        )
        val profile = profileOwner.deviceOwner
        assertEquals(EnvironmentCapabilityState.UNAVAILABLE, profile.state)
        assertEquals(EnvironmentGuideAction.NONE, profile.action)
        assertNull(profile.actionLabel)
        assertTrue(profile.blockers.joinToString(" ").contains("profile owner"))
        assertTrue(profileOwner.deviceOwnerCallout.contains("profile owner"))
        assertTrue(profileOwner.deviceOwnerCallout.contains("cannot become Device Owner"))
    }

    @Test
    fun `legacy admin states reflect the android 14 api cutoff`() {
        val active33 = guidance(
            snapshot(33, admin = DeviceAdminEnvironment(isDeviceAdminActive = true)),
        ).path(EnvironmentPathId.LEGACY_ADMIN)
        assertEquals(EnvironmentCapabilityState.READY, active33.state)
        assertEquals("Available now", active33.possibilityLabel)
        assertEquals(EnvironmentGuideAction.NONE, active33.action)
        assertTrue(active33.warnings.joinToString(" ").contains("Android 13"))

        val inactive33 = guidance(snapshot(33)).path(EnvironmentPathId.LEGACY_ADMIN)
        assertEquals(EnvironmentCapabilityState.SETUP_NEEDED, inactive33.state)
        assertEquals("Can be set up without a wipe", inactive33.possibilityLabel)
        assertEquals(EnvironmentGuideAction.NONE, inactive33.action)
        assertTrue(inactive33.recommendedAction.contains("Turn Wasted ON"))

        for (active in listOf(true, false)) {
            val api34 = guidance(
                snapshot(
                    34,
                    admin = DeviceAdminEnvironment(isDeviceAdminActive = active),
                ),
            ).path(EnvironmentPathId.LEGACY_ADMIN)
            assertEquals(EnvironmentCapabilityState.UNSUPPORTED_API, api34.state)
            assertEquals("Not supported on this Android version", api34.stateLabel)
            assertEquals("Not supported on this Android version", api34.possibilityLabel)
            assertEquals(EnvironmentGuideAction.NONE, api34.action)
            assertTrue(api34.recommendedAction.contains("Android 14+"))
            assertFalse(api34.recommendedAction.contains("Turn Wasted ON"))
            assertFalse(api34.summary.contains("full factory reset is available"))
        }
    }

    @Test
    fun `dhizuku states and external owner caveats are truthful`() {
        val ready = guidance(
            snapshot(
                34,
                dhizuku = DhizukuEnvironment(
                    installed = true,
                    initialized = true,
                    permissionGranted = true,
                ),
            ),
        ).path(EnvironmentPathId.DHIZUKU)
        assertEquals(EnvironmentCapabilityState.READY, ready.state)
        assertEquals("Available now", ready.possibilityLabel)
        assertEquals(EnvironmentGuideAction.DHIZUKU_CHECK, ready.action)
        assertEquals("Check Dhizuku", ready.actionLabel)
        assertTrue(ready.summary.contains("full factory reset", ignoreCase = true))

        val permission = guidance(
            snapshot(
                34,
                dhizuku = DhizukuEnvironment(
                    installed = true,
                    initialized = true,
                    permissionGranted = false,
                ),
            ),
        ).path(EnvironmentPathId.DHIZUKU)
        assertEquals(EnvironmentCapabilityState.SETUP_NEEDED, permission.state)
        assertEquals("Can be set up without a wipe", permission.possibilityLabel)
        assertEquals(EnvironmentGuideAction.DHIZUKU_GRANT_PERMISSION, permission.action)
        assertEquals("Grant Dhizuku Permission", permission.actionLabel)

        val unsupported = guidance(snapshot(25)).path(EnvironmentPathId.DHIZUKU)
        assertEquals(EnvironmentCapabilityState.UNSUPPORTED_API, unsupported.state)
        assertEquals(EnvironmentGuideAction.DHIZUKU_CHECK, unsupported.action)
        assertEquals("Check Dhizuku", unsupported.actionLabel)
        assertTrue(unsupported.summary.contains("Android 8.0", ignoreCase = true))
        assertTrue(unsupported.recommendedAction.contains("Not supported"))

        val inactive = guidance(
            snapshot(
                34,
                dhizuku = DhizukuEnvironment(installed = true),
            ),
        ).path(EnvironmentPathId.DHIZUKU)
        assertEquals(EnvironmentCapabilityState.UNAVAILABLE, inactive.state)
        assertEquals("Conditional — verify prerequisites", inactive.possibilityLabel)
        assertEquals(EnvironmentGuideAction.DHIZUKU_CHECK, inactive.action)
        assertEquals("Check Dhizuku", inactive.actionLabel)
        val inactiveText = (inactive.summary + " " + inactive.blockers.joinToString(" ") + " " +
            inactive.steps.joinToString(" ") + " " + inactive.warnings.joinToString(" ")).lowercase()
        assertTrue(inactiveText.contains("installing"))
        assertTrue(inactiveText.contains("does not"))
        assertTrue(inactiveText.contains("wasted cannot appoint dhizuku"))
        assertFalse(inactive.summary.lowercase().contains("no wipe"))
        assertFalse(inactive.summary.lowercase().contains("without a wipe"))

        val otherOwner = guidance(
            snapshot(
                34,
                otherOwner = BlockerState.PRESENT,
                dhizuku = DhizukuEnvironment(installed = true),
            ),
        ).path(EnvironmentPathId.DHIZUKU)
        assertEquals("Typically requires a wipe", otherOwner.possibilityLabel)
    }

    @Test
    fun `shizuku states map to explicit actions and setup guidance`() {
        val notInstalled = guidance(snapshot(34)).path(EnvironmentPathId.SHIZUKU)
        assertEquals(EnvironmentCapabilityState.SETUP_NEEDED, notInstalled.state)
        assertEquals("Can be set up without a wipe", notInstalled.possibilityLabel)
        assertEquals(EnvironmentGuideAction.SHIZUKU_DOWNLOAD, notInstalled.action)
        assertTrue(notInstalled.steps.joinToString(" ").contains("Wireless Debugging"))

        val notRunning = guidance(
            snapshot(34, shizuku = ShizukuEnvironment(installed = true)),
        ).path(EnvironmentPathId.SHIZUKU)
        assertEquals(EnvironmentGuideAction.SHIZUKU_OPEN, notRunning.action)
        assertTrue(notRunning.steps.joinToString(" ").contains("Wireless Debugging"))

        val noPermission = guidance(
            snapshot(
                34,
                shizuku = ShizukuEnvironment(
                    installed = true,
                    running = true,
                    permissionGranted = false,
                ),
            ),
        ).path(EnvironmentPathId.SHIZUKU)
        assertEquals(EnvironmentGuideAction.SHIZUKU_GRANT_PERMISSION, noPermission.action)
        assertTrue(noPermission.summary.contains("permission", ignoreCase = true))

        val notConnected = guidance(
            snapshot(
                34,
                shizuku = ShizukuEnvironment(
                    installed = true,
                    running = true,
                    permissionGranted = true,
                    shellConnected = false,
                ),
            ),
        ).path(EnvironmentPathId.SHIZUKU)
        assertEquals(EnvironmentGuideAction.SHIZUKU_RECHECK, notConnected.action)
        assertTrue(notConnected.blockers.joinToString(" ").contains("not connected"))

        val ready = guidance(snapshot(34, shizuku = readyShizuku)).path(EnvironmentPathId.SHIZUKU)
        assertEquals(EnvironmentCapabilityState.READY, ready.state)
        assertEquals("Available now", ready.possibilityLabel)
        assertEquals(EnvironmentGuideAction.NONE, ready.action)
        assertTrue(ready.warnings.joinToString(" ").contains("not a full factory reset"))

        val oldAndroid = guidance(
            snapshot(28, shizuku = ShizukuEnvironment(installed = true)),
        ).path(EnvironmentPathId.SHIZUKU)
        assertTrue(oldAndroid.steps.joinToString(" ").contains("ADB"))
        assertTrue(oldAndroid.steps.joinToString(" ").contains("PC"))
    }

    @Test
    fun `root states reflect best effort and wipe caveat when absent`() {
        val granted = guidance(
            snapshot(34, root = RootEnvironment(granted = true)),
        ).path(EnvironmentPathId.ROOT)
        assertEquals(EnvironmentCapabilityState.READY, granted.state)
        assertEquals("Available now", granted.possibilityLabel)
        assertEquals(EnvironmentGuideAction.ROOT_ACTION, granted.action)
        assertEquals("Recheck Root", granted.actionLabel)
        assertTrue(granted.recommendedAction.contains("best effort"))
        assertTrue(granted.warnings.joinToString(" ").contains("not a full factory reset"))

        val manager = guidance(
            snapshot(34, root = RootEnvironment(managerName = "Magisk")),
        ).path(EnvironmentPathId.ROOT)
        assertEquals(EnvironmentCapabilityState.SETUP_NEEDED, manager.state)
        assertEquals("Can be set up without a wipe", manager.possibilityLabel)
        assertEquals(EnvironmentGuideAction.ROOT_ACTION, manager.action)
        assertEquals("Grant Root", manager.actionLabel)
        assertTrue(manager.summary.contains("Magisk"))

        val absent = guidance(snapshot(34)).path(EnvironmentPathId.ROOT)
        assertEquals(EnvironmentCapabilityState.UNAVAILABLE, absent.state)
        assertEquals("Typically requires a wipe", absent.possibilityLabel)
        assertEquals(EnvironmentGuideAction.ROOT_ACTION, absent.action)
        assertEquals("Grant Root (if already rooted)", absent.actionLabel)
        val caveatText = (absent.steps + absent.warnings).joinToString(" ").lowercase()
        assertTrue(caveatText.contains("bootloader"))
        assertTrue(caveatText.contains("wipe"))
        assertFalse(absent.summary.lowercase().contains("no wipe"))
        assertFalse(absent.summary.lowercase().contains("without a wipe"))
    }

    @Test
    fun `manual files and own data are represented`() {
        val readyFiles = guidance(snapshot(34, storage = true)).path(EnvironmentPathId.MANUAL_FILES)
        assertEquals(EnvironmentCapabilityState.READY, readyFiles.state)
        assertEquals("Available now", readyFiles.possibilityLabel)
        assertEquals(EnvironmentGuideAction.NONE, readyFiles.action)
        assertTrue(readyFiles.warnings.joinToString(" ").contains("not a factory reset"))

        val setupFiles = guidance(snapshot(34)).path(EnvironmentPathId.MANUAL_FILES)
        assertEquals(EnvironmentCapabilityState.SETUP_NEEDED, setupFiles.state)
        assertEquals("Can be set up without a wipe", setupFiles.possibilityLabel)
        assertEquals(EnvironmentGuideAction.FILES_ACCESS_REQUEST, setupFiles.action)
        assertEquals("Grant Files Access", setupFiles.actionLabel)
        assertTrue(setupFiles.steps.joinToString(" ").contains("All Files Access"))
        assertTrue(setupFiles.warnings.joinToString(" ").contains("not a factory reset"))

        val ownData = guidance(snapshot(24)).path(EnvironmentPathId.OWN_DATA)
        assertEquals(EnvironmentCapabilityState.READY, ownData.state)
        assertEquals("Available now", ownData.possibilityLabel)
        assertEquals(EnvironmentGuideAction.NONE, ownData.action)
        assertTrue(ownData.warnings.joinToString(" ").contains("not a factory reset"))
    }

    @Test
    fun `paths are ordered with device owner first even for shuffled input`() {
        val expectedOrder = listOf(
            EnvironmentPathId.DEVICE_OWNER,
            EnvironmentPathId.LEGACY_ADMIN,
            EnvironmentPathId.DHIZUKU,
            EnvironmentPathId.ROOT,
            EnvironmentPathId.SHIZUKU,
            EnvironmentPathId.MANUAL_FILES,
            EnvironmentPathId.OWN_DATA,
        )
        val evaluation = EnvironmentEvaluator.evaluate(snapshot(34, shizuku = readyShizuku))
        val shuffled = evaluation.copy(paths = evaluation.paths.reversed())
        val result = EnvironmentGuidancePresenter.present(shuffled)

        assertEquals(expectedOrder, result.allPaths.map { it.path })
        assertEquals(EnvironmentPathId.DEVICE_OWNER, result.allPaths.first().path)
        assertEquals(result.allPaths.first(), result.deviceOwner)
        assertEquals(expectedOrder.drop(1), result.otherPaths.map { it.path })
        assertEquals(result.deviceOwner, result.path(EnvironmentPathId.DEVICE_OWNER))
    }

    @Test
    fun `all guidance texts are non empty truthful and avoid destructive call references`() {
        val samples = listOf(
            snapshot(24),
            snapshot(28, shizuku = ShizukuEnvironment(installed = true)),
            snapshot(29, root = RootEnvironment(managerName = "Magisk")),
            snapshot(
                30,
                dhizuku = DhizukuEnvironment(installed = true),
                otherOwner = BlockerState.PRESENT,
            ),
            snapshot(
                33,
                admin = DeviceAdminEnvironment(isDeviceAdminActive = true),
                shizuku = readyShizuku,
            ),
            snapshot(
                34,
                shizuku = readyShizuku,
                root = RootEnvironment(granted = true),
                storage = true,
            ),
            snapshot(
                34,
                admin = DeviceAdminEnvironment(isDeviceOwner = true),
                dhizuku = DhizukuEnvironment(
                    installed = true,
                    initialized = true,
                    permissionGranted = true,
                ),
                shizuku = readyShizuku,
                storage = true,
            ),
            snapshot(
                36,
                admin = DeviceAdminEnvironment(
                    isProfileOwner = true,
                    isOrgOwnedProfileOwner = true,
                ),
            ),
            snapshot(34, admin = DeviceAdminEnvironment(isProfileOwner = true)),
            snapshot(
                34,
                dhizuku = DhizukuEnvironment(
                    installed = true,
                    initialized = true,
                    permissionGranted = false,
                ),
                shizuku = readyShizuku,
            ),
            snapshot(
                34,
                accounts = BlockerState.UNKNOWN,
                managedProfiles = BlockerState.PRESENT,
                otherOwner = BlockerState.UNKNOWN,
            ),
        )
        val forbidden = listOf(
            "wipeData",
            "wipeDevice",
            "hardReset",
            "pm clear",
            "sm fstrim",
            "dumpsys",
            "removeManagedProfile",
            "disablePackage",
            "DeviceOwnerProvisioner",
            "ResetExecutor",
            "WipeOrchestrator",
            "requestPermission",
            "requestRoot",
            ".bind(",
        )
        for (sample in samples) {
            val result = guidance(sample)
            assertTrue(result.advisoryNote.isNotBlank())
            assertTrue(result.advisoryNote.contains("not a wipe veto"))
            assertTrue(result.advisoryNote.contains("never stop the remaining ones"))
            assertEquals(EnvironmentPathId.DEVICE_OWNER, result.allPaths.first().path)
            assertEquals(7, result.allPaths.size)
            val texts = buildList {
                add(result.deviceOwnerCallout)
                add(result.advisoryNote)
                add(EnvironmentGuidancePresenter.DEVICE_OWNER_PREFERRED_NOTE)
                add(EnvironmentGuidancePresenter.deviceOwnerPreconditionMessage(result))
                for (path in result.allPaths) {
                    add(path.title)
                    add(path.stateLabel)
                    add(path.possibilityLabel)
                    add(path.summary)
                    add(path.recommendedAction)
                    path.actionLabel?.let { add(it) }
                    addAll(path.blockers)
                    addAll(path.steps)
                    addAll(path.warnings)
                    add(EnvironmentGuidancePresenter.formatDetails(path))
                }
            }
            for (text in texts) {
                assertTrue("Blank guidance text for ${sample.sdkInt}", text.isNotBlank())
            }
            for (path in result.allPaths) {
                assertTrue(path.steps.isNotEmpty())
                assertTrue(path.warnings.isNotEmpty())
                if (path.action == EnvironmentGuideAction.NONE) {
                    assertNull(path.actionLabel)
                } else {
                    assertNotNull(path.actionLabel)
                    assertFalse(path.actionLabel!!.isBlank())
                }
                if (path.state != EnvironmentCapabilityState.READY) {
                    assertTrue(path.blockers.isNotEmpty())
                }
            }
            val corpus = texts.joinToString("\n")
            for (token in forbidden) {
                assertFalse(
                    "Guidance text must not reference '$token' (sdk ${sample.sdkInt})",
                    corpus.contains(token, ignoreCase = true),
                )
            }
        }
    }

    @Test
    fun `details and prerequisite messages include sections and truthful bridge note`() {
        val result = guidance(
            snapshot(
                34,
                shizuku = readyShizuku,
                accounts = BlockerState.PRESENT,
            ),
        )
        val owner = result.deviceOwner
        val details = EnvironmentGuidancePresenter.formatDetails(owner)
        assertTrue(details.contains(owner.stateLabel))
        assertTrue(details.contains(owner.possibilityLabel))
        assertTrue(details.contains(owner.summary))
        assertTrue(details.contains("Blockers / reasons:"))
        assertTrue(details.contains(owner.blockers.first()))
        assertTrue(details.contains("Recommended steps:"))
        assertTrue(details.contains(owner.steps.first()))
        assertTrue(details.contains("Warnings:"))
        assertTrue(details.contains(owner.warnings.first()))
        assertTrue(details.contains("Recommended action: ${owner.recommendedAction}"))

        val section = EnvironmentGuidancePresenter.formatListSection("Title", listOf("one", "two"))
        assertTrue(section.contains("Title"))
        assertTrue(section.contains("• one"))
        assertTrue(section.contains("• two"))
        assertEquals("", EnvironmentGuidancePresenter.formatListSection("Title", emptyList()))

        val notReady = guidance(snapshot(34))
        val message = EnvironmentGuidancePresenter.deviceOwnerPreconditionMessage(notReady)
        assertTrue(message.contains("requires Shizuku"))
        assertTrue(message.contains("setup bridge"))
        assertTrue(message.contains("DevicePolicyManager directly"))
        assertTrue(message.contains("Android 14+"))
        assertTrue(message.contains("without Shizuku, Dhizuku, or root"))
        assertTrue(message.contains("Current blockers:"))
        assertTrue(message.contains("Steps:"))
    }
}
