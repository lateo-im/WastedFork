package me.lucky.wasted.admin.environment

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test

class EnvironmentProbeTest {

    private class FakePort(
        var sdk: Int = 34,
        var adminData: AdminProbeData = AdminProbeData(),
        var shizukuData: ShizukuProbeData = ShizukuProbeData(),
        var dhizukuInstalled: Boolean = false,
        var dhizukuStatus: DhizukuStatusProbe = DhizukuStatusProbe.NOT_AVAILABLE,
        var rootData: RootProbeData = RootProbeData(),
        var storage: Boolean = false,
        var unprivileged: BlockerProbeData = BlockerProbeData(),
        var privileged: BlockerProbeData = BlockerProbeData(),
        var throwAll: Boolean = false,
        var throwPrivileged: Boolean = false,
        var throwDhizukuStatus: Boolean = false,
    ) : EnvironmentProbePort {
        var privilegedCalls = 0
        var unprivilegedCalls = 0
        var dhizukuStatusCalls = 0

        override fun sdkInt(): Int = checked { sdk }

        override fun admin(): AdminProbeData = checked { adminData }

        override fun shizuku(): ShizukuProbeData = checked { shizukuData }

        override fun dhizukuInstalled(): Boolean = checked { dhizukuInstalled }

        override fun dhizukuStatus(): DhizukuStatusProbe {
            dhizukuStatusCalls++
            checked { if (throwDhizukuStatus) error("dhizuku status failed") }
            return dhizukuStatus
        }

        override fun root(): RootProbeData = checked { rootData }

        override fun hasExternalStorageAccess(): Boolean = checked { storage }

        override fun unprivilegedBlockers(): BlockerProbeData {
            unprivilegedCalls++
            return checked { unprivileged }
        }

        override fun privilegedBlockers(): BlockerProbeData {
            privilegedCalls++
            checked { if (throwPrivileged) error("privileged blockers failed") }
            return privileged
        }

        private inline fun <T> checked(block: () -> T): T = if (throwAll) {
            error("probe source failed")
        } else {
            block()
        }
    }

    private val readyShizuku = ShizukuProbeData(
        installed = true,
        running = true,
        permissionGranted = true,
        shellConnected = true,
    )

    @Test
    fun `snapshot maps every probe field across supported api levels`() {
        for (sdk in listOf(24, 28, 29, 33, 34, 36)) {
            val port = FakePort(
                sdk = sdk,
                adminData = AdminProbeData(
                    isDeviceOwner = true,
                    isProfileOwner = true,
                    isOrgOwnedProfileOwner = true,
                    isDeviceAdminActive = true,
                ),
                shizukuData = readyShizuku,
                dhizukuInstalled = true,
                dhizukuStatus = DhizukuStatusProbe.READY,
                rootData = RootProbeData(granted = true, managerName = "Magisk"),
                storage = true,
                unprivileged = BlockerProbeData(
                    accounts = BlockerState.UNKNOWN,
                    managedProfiles = BlockerState.UNKNOWN,
                    otherOwner = BlockerState.UNKNOWN,
                ),
                privileged = BlockerProbeData(
                    accounts = BlockerState.PRESENT,
                    managedProfiles = BlockerState.ABSENT,
                    otherOwner = BlockerState.ABSENT,
                ),
            )
            val snapshot = EnvironmentProbe(port).snapshot()

            assertEquals(sdk, snapshot.sdkInt)
            assertEquals(AndroidVersion.describe(sdk), snapshot.androidVersion)
            assertTrue(snapshot.admin.isDeviceOwner)
            assertTrue(snapshot.admin.isProfileOwner)
            assertTrue(snapshot.admin.isOrgOwnedProfileOwner)
            assertTrue(snapshot.admin.isDeviceAdminActive)
            assertEquals(BlockerState.PRESENT, snapshot.accounts)
            assertEquals(BlockerState.ABSENT, snapshot.managedProfiles)
            assertEquals(BlockerState.ABSENT, snapshot.otherOwner)
            assertTrue(snapshot.shizuku.isReady)
            assertTrue(snapshot.dhizuku.installed)
            if (sdk < 26) {
                assertFalse(snapshot.dhizuku.initialized)
                assertFalse(snapshot.dhizuku.permissionGranted)
            } else {
                assertTrue(snapshot.dhizuku.initialized)
                assertTrue(snapshot.dhizuku.permissionGranted)
            }
            assertTrue(snapshot.root.granted)
            assertEquals("Magisk", snapshot.root.managerName)
            assertTrue(snapshot.hasExternalStorageAccess)
            assertEquals(1, port.privilegedCalls)
        }
    }

    @Test
    fun `privileged blockers are inspected only when shizuku is already ready`() {
        val notReadyStates = listOf(
            ShizukuProbeData(),
            ShizukuProbeData(installed = true),
            ShizukuProbeData(installed = true, running = true),
            ShizukuProbeData(
                installed = true,
                running = true,
                permissionGranted = true,
                shellConnected = false,
            ),
        )
        for (shizuku in notReadyStates) {
            val port = FakePort(
                shizukuData = shizuku,
                unprivileged = BlockerProbeData(otherOwner = BlockerState.PRESENT),
                privileged = BlockerProbeData(
                    accounts = BlockerState.ABSENT,
                    managedProfiles = BlockerState.ABSENT,
                    otherOwner = BlockerState.PRESENT,
                ),
            )
            val snapshot = EnvironmentProbe(port).snapshot()
            assertEquals(0, port.privilegedCalls)
            assertEquals(BlockerState.UNKNOWN, snapshot.accounts)
            assertEquals(BlockerState.UNKNOWN, snapshot.managedProfiles)
            assertEquals(BlockerState.PRESENT, snapshot.otherOwner)
        }

        val readyPort = FakePort(
            shizukuData = readyShizuku,
            unprivileged = BlockerProbeData(otherOwner = BlockerState.PRESENT),
            privileged = BlockerProbeData(
                accounts = BlockerState.ABSENT,
                managedProfiles = BlockerState.PRESENT,
                otherOwner = BlockerState.PRESENT,
            ),
        )
        val readySnapshot = EnvironmentProbe(readyPort).snapshot()
        assertEquals(1, readyPort.privilegedCalls)
        assertEquals(BlockerState.ABSENT, readySnapshot.accounts)
        assertEquals(BlockerState.PRESENT, readySnapshot.managedProfiles)
        assertEquals(BlockerState.PRESENT, readySnapshot.otherOwner)
    }

    @Test
    fun `blocker merging keeps present and reliable absence conservatively`() {
        val merged = EnvironmentProbe.mergeBlockers(
            BlockerProbeData(
                accounts = BlockerState.UNKNOWN,
                managedProfiles = BlockerState.ABSENT,
                otherOwner = BlockerState.PRESENT,
            ),
            BlockerProbeData(
                accounts = BlockerState.ABSENT,
                managedProfiles = BlockerState.PRESENT,
                otherOwner = BlockerState.ABSENT,
            ),
        )
        assertEquals(BlockerState.ABSENT, merged.accounts)
        assertEquals(BlockerState.PRESENT, merged.managedProfiles)
        assertEquals(BlockerState.PRESENT, merged.otherOwner)

        val unknown = EnvironmentProbe.mergeBlockers(
            BlockerProbeData(),
            BlockerProbeData(),
        )
        assertEquals(BlockerState.UNKNOWN, unknown.accounts)
        assertEquals(BlockerState.UNKNOWN, unknown.managedProfiles)
        assertEquals(BlockerState.UNKNOWN, unknown.otherOwner)
    }

    @Test
    fun `dhizuku probe statuses map to snapshot flags`() {
        val cases = listOf(
            Triple(DhizukuStatusProbe.READY, true, true),
            Triple(DhizukuStatusProbe.PERMISSION_MISSING, true, false),
            Triple(DhizukuStatusProbe.NOT_AVAILABLE, false, false),
            Triple(DhizukuStatusProbe.UNSUPPORTED, false, false),
        )
        for ((status, initialized, granted) in cases) {
            val port = FakePort(
                sdk = 34,
                dhizukuInstalled = true,
                dhizukuStatus = status,
            )
            val snapshot = EnvironmentProbe(port).snapshot()
            assertTrue(snapshot.dhizuku.installed)
            assertEquals(initialized, snapshot.dhizuku.initialized)
            assertEquals(granted, snapshot.dhizuku.permissionGranted)
            assertEquals(1, port.dhizukuStatusCalls)
        }
    }

    @Test
    fun `dhizuku status is not queried below api 26`() {
        val port = FakePort(
            sdk = 24,
            dhizukuInstalled = true,
            dhizukuStatus = DhizukuStatusProbe.READY,
        )
        val snapshot = EnvironmentProbe(port).snapshot()
        assertTrue(snapshot.dhizuku.installed)
        assertFalse(snapshot.dhizuku.initialized)
        assertFalse(snapshot.dhizuku.permissionGranted)
        assertEquals(0, port.dhizukuStatusCalls)
    }

    @Test
    fun `probe exceptions map to unknown or unavailable defaults without crashing`() {
        val port = FakePort(throwAll = true)
        val snapshot = EnvironmentProbe(port).snapshot()
        assertEquals(24, snapshot.sdkInt)
        assertEquals(DeviceAdminEnvironment(), snapshot.admin)
        assertEquals(ShizukuEnvironment(), snapshot.shizuku)
        assertEquals(DhizukuEnvironment(), snapshot.dhizuku)
        assertEquals(RootEnvironment(), snapshot.root)
        assertFalse(snapshot.hasExternalStorageAccess)
        assertEquals(BlockerState.UNKNOWN, snapshot.accounts)
        assertEquals(BlockerState.UNKNOWN, snapshot.managedProfiles)
        assertEquals(BlockerState.UNKNOWN, snapshot.otherOwner)
        assertEquals(1, port.unprivilegedCalls)
        assertEquals(0, port.privilegedCalls)
    }

    @Test
    fun `privileged and dhizuku failures degrade to unknown or not available`() {
        val privilegedFailure = FakePort(
            shizukuData = readyShizuku,
            unprivileged = BlockerProbeData(
                accounts = BlockerState.UNKNOWN,
                managedProfiles = BlockerState.UNKNOWN,
                otherOwner = BlockerState.UNKNOWN,
            ),
            throwPrivileged = true,
        )
        val first = EnvironmentProbe(privilegedFailure).snapshot()
        assertEquals(BlockerState.UNKNOWN, first.accounts)
        assertEquals(BlockerState.UNKNOWN, first.managedProfiles)
        assertEquals(BlockerState.UNKNOWN, first.otherOwner)

        val dhizukuFailure = FakePort(sdk = 34, throwDhizukuStatus = true)
        val second = EnvironmentProbe(dhizukuFailure).snapshot()
        assertFalse(second.dhizuku.initialized)
        assertFalse(second.dhizuku.permissionGranted)
    }

    @Test
    fun `load runs off the caller thread on the injected io dispatcher`() {
        val callerThread = Thread.currentThread()
        val ioExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "environment-io").apply { isDaemon = true }
        }
        val ioDispatcher = ioExecutor.asCoroutineDispatcher()
        try {
            var probeThread: Thread? = null
            val port = object : EnvironmentProbePort by FakePort(sdk = 33) {
                override fun admin(): AdminProbeData {
                    probeThread = Thread.currentThread()
                    return AdminProbeData(isDeviceAdminActive = true)
                }
            }
            val probe = EnvironmentProbe(port, ioDispatcher)
            val snapshot = runBlocking { probe.load() }

            assertNotSame(callerThread, probeThread)
            val name = probeThread!!.name
            assertTrue("expected environment-io thread, got $name", name.startsWith("environment-io"))
            assertEquals(33, snapshot.sdkInt)
        } finally {
            ioDispatcher.close()
            ioExecutor.shutdownNow()
        }
    }

    @Test
    fun `load completes even when a source blocks until released`() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val ioExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "environment-slow").apply { isDaemon = true }
        }
        val ioDispatcher = ioExecutor.asCoroutineDispatcher()
        try {
            val port = object : EnvironmentProbePort by FakePort(sdk = 34) {
                override fun admin(): AdminProbeData {
                    started.countDown()
                    release.await(5, TimeUnit.SECONDS)
                    return AdminProbeData()
                }
            }
            val probe = EnvironmentProbe(port, ioDispatcher)
            val worker = Thread { runBlocking { probe.load() } }.apply { start() }
            assertTrue(started.await(5, TimeUnit.SECONDS))
            release.countDown()
            worker.join(5_000)
            assertFalse(worker.isAlive)
        } finally {
            ioDispatcher.close()
            ioExecutor.shutdownNow()
        }
    }
}
