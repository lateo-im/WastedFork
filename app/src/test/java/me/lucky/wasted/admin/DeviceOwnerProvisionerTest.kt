package me.lucky.wasted.admin

import me.lucky.wasted.admin.privilege.PrivilegedShell
import me.lucky.wasted.admin.privilege.ShellReadiness
import me.lucky.wasted.admin.privilege.ShellResult
import me.lucky.wasted.admin.wipe.DeviceOwnerStatus
import me.lucky.wasted.testing.InMemorySharedPreferences

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceOwnerProvisionerTest {

    private class FakeStatus(
        var owner: Boolean = false,
    ) : DeviceOwnerStatus {
        override val sdkInt: Int = 34
        override val isDeviceOwner: Boolean get() = owner
        override val isProfileOwner: Boolean = false
        override val isOrganizationOwnedDeviceWithManagedProfile: Boolean = false
    }

    private class FakeShell(
        var readiness: ShellReadiness = ShellReadiness.READY,
    ) : PrivilegedShell {
        var readinessFailure: Throwable? = null
        var executeFailure: Throwable? = null
        var handler: (List<String>, Long) -> ShellResult = { _, _ -> ShellResult(exitCode = 0) }
        val commands = mutableListOf<List<String>>()
        val timeouts = mutableListOf<Long>()

        override fun readiness(): ShellReadiness {
            readinessFailure?.let { throw it }
            return readiness
        }

        override fun execute(argv: List<String>, timeoutMs: Long): ShellResult {
            commands += argv
            timeouts += timeoutMs
            executeFailure?.let { throw it }
            return handler(argv, timeoutMs)
        }
    }

    private class FakeBinder : DeviceOwnerBinder {
        var outcome: BinderProvisioningOutcome = BinderProvisioningOutcome.Success
        var provisionFailure: Throwable? = null
        var onProvision: (() -> Unit)? = null
        var forceUpdateFailure: Throwable? = null
        val provisionCalls = mutableListOf<List<Any>>()
        val forceUpdateCalls = mutableListOf<Int>()

        override fun setActiveAdminAndDeviceOwner(
            packageName: String,
            receiverClassName: String,
            userId: Int,
        ): BinderProvisioningOutcome {
            provisionCalls += listOf(packageName, receiverClassName, userId)
            provisionFailure?.let { throw it }
            onProvision?.invoke()
            return outcome
        }

        override fun forceUpdateUserSetupComplete(userId: Int) {
            forceUpdateCalls += userId
            forceUpdateFailure?.let { throw it }
        }
    }

    private class FakeSetupState : DeviceOwnerSetupState {
        var readResult: SetupStateRead = SetupStateRead.Value("1")
        var writeResult: SetupStateWrite = SetupStateWrite.Ok
        var restoreResult: SetupStateWrite = SetupStateWrite.Ok
        var readFailure: Throwable? = null
        var writeFailure: Throwable? = null
        var restoreFailure: Throwable? = null
        var readCalls = 0
        val writes = mutableListOf<String>()
        val restores = mutableListOf<String>()
        var writeHook: ((String) -> Unit)? = null
        var restoreHook: ((String) -> Unit)? = null

        override fun read(): SetupStateRead {
            readCalls++
            readFailure?.let { throw it }
            return readResult
        }

        override fun write(value: String): SetupStateWrite {
            writes += value
            writeHook?.invoke(value)
            writeFailure?.let { throw it }
            return writeResult
        }

        override fun restore(rawValue: String): SetupStateWrite {
            restores += rawValue
            restoreHook?.invoke(rawValue)
            restoreFailure?.let { throw it }
            return restoreResult
        }
    }

    private class FakePendingSnapshotStore : PendingSetupSnapshotStore {
        var value: String? = null
        var readFailure: Throwable? = null
        var saveFailure: Throwable? = null
        var clearFailure: Throwable? = null
        var readResult: PendingSetupSnapshotRead? = null
        var saveResult: PendingSetupSnapshotWrite = PendingSetupSnapshotWrite.Ok
        var clearResult: PendingSetupSnapshotWrite = PendingSetupSnapshotWrite.Ok
        val saves = mutableListOf<String>()
        var clears = 0
        val events = mutableListOf<String>()

        override fun read(): PendingSetupSnapshotRead {
            readFailure?.let { throw it }
            readResult?.let { return it }
            return value?.let { PendingSetupSnapshotRead.Pending(it) }
                ?: PendingSetupSnapshotRead.None
        }

        override fun save(rawValue: String): PendingSetupSnapshotWrite {
            saves += rawValue
            events += "pending-save:$rawValue"
            saveFailure?.let { throw it }
            if (saveResult == PendingSetupSnapshotWrite.Ok) value = rawValue
            return saveResult
        }

        override fun clear(): PendingSetupSnapshotWrite {
            clears++
            events += "pending-clear"
            clearFailure?.let { throw it }
            if (clearResult == PendingSetupSnapshotWrite.Ok) value = null
            return clearResult
        }
    }

    private data class Fixture(
        val status: FakeStatus = FakeStatus(),
        val shell: FakeShell = FakeShell(),
        val binder: FakeBinder = FakeBinder(),
        val setup: FakeSetupState = FakeSetupState(),
        val pending: FakePendingSnapshotStore = FakePendingSnapshotStore(),
    ) {
        fun provisioner() = DeviceOwnerProvisioner(
            status = status,
            shell = shell,
            binder = binder,
            setupState = setup,
            pendingSnapshots = pending,
            userId = 7,
        )
    }

    private val cliComponent = "me.lucky.wasted/.admin.DeviceAdminReceiver"

    @Test
    fun `already device owner returns immediately with zero side effects`() {
        val f = Fixture(status = FakeStatus(owner = true))

        val result = f.provisioner().provision()

        assertSame(ProvisioningResult.AlreadyDeviceOwner, result)
        assertTrue(f.shell.commands.isEmpty())
        assertEquals(0, f.setup.readCalls)
        assertTrue(f.setup.writes.isEmpty())
        assertTrue(f.setup.restores.isEmpty())
        assertTrue(f.binder.provisionCalls.isEmpty())
        assertTrue(f.binder.forceUpdateCalls.isEmpty())
    }

    @Test
    fun `unavailable shell readiness fails before reading or mutating setup state`() {
        val cases = listOf(
            ShellReadiness.SHIZUKU_NOT_RUNNING to ProvisioningResult.FailureReason.SHIZUKU_NOT_RUNNING,
            ShellReadiness.SHIZUKU_PERMISSION_MISSING to
                ProvisioningResult.FailureReason.SHIZUKU_PERMISSION_MISSING,
            ShellReadiness.SHELL_NOT_CONNECTED to
                ProvisioningResult.FailureReason.SHELL_NOT_CONNECTED,
            ShellReadiness.UNAVAILABLE to ProvisioningResult.FailureReason.SHELL_UNAVAILABLE,
        )
        for ((readiness, expectedReason) in cases) {
            val f = Fixture(shell = FakeShell(readiness = readiness))

            val result = f.provisioner().provision()

            assertTrue(result is ProvisioningResult.Failed)
            assertEquals(expectedReason, (result as ProvisioningResult.Failed).reason)
            assertTrue(f.shell.commands.isEmpty())
            assertEquals(0, f.setup.readCalls)
            assertTrue(f.setup.writes.isEmpty())
            assertTrue(f.setup.restores.isEmpty())
            assertTrue(f.binder.provisionCalls.isEmpty())
            assertTrue(f.binder.forceUpdateCalls.isEmpty())
        }
    }

    @Test
    fun `readiness exception fails closed without mutations`() {
        val f = Fixture()
        f.shell.readinessFailure = IllegalStateException("binder died")

        val result = f.provisioner().provision()

        assertTrue(result is ProvisioningResult.Failed)
        assertEquals(
            ProvisioningResult.FailureReason.SHELL_UNAVAILABLE,
            (result as ProvisioningResult.Failed).reason,
        )
        assertEquals(0, f.setup.readCalls)
        assertTrue(f.setup.writes.isEmpty())
        assertTrue(f.setup.restores.isEmpty())
    }

    @Test
    fun `snapshot read failure makes zero mutations`() {
        val f = Fixture()
        f.setup.readResult = SetupStateRead.Failed("permission denied")

        val result = f.provisioner().provision()

        assertTrue(result is ProvisioningResult.Failed)
        val failed = result as ProvisioningResult.Failed
        assertEquals(ProvisioningResult.FailureReason.SETUP_STATE_READ_FAILED, failed.reason)
        assertTrue(failed.message.contains("permission denied"))
        assertTrue(f.setup.writes.isEmpty())
        assertTrue(f.setup.restores.isEmpty())
        assertTrue(f.shell.commands.isEmpty())
        assertTrue(f.binder.provisionCalls.isEmpty())
        assertTrue(f.binder.forceUpdateCalls.isEmpty())
    }

    @Test
    fun `snapshot read exception makes zero mutations`() {
        val f = Fixture()
        f.setup.readFailure = RuntimeException("settings unavailable")

        val result = f.provisioner().provision()

        assertTrue(result is ProvisioningResult.Failed)
        assertEquals(
            ProvisioningResult.FailureReason.SETUP_STATE_READ_FAILED,
            (result as ProvisioningResult.Failed).reason,
        )
        assertTrue(f.setup.writes.isEmpty())
        assertTrue(f.setup.restores.isEmpty())
        assertTrue(f.binder.provisionCalls.isEmpty())
    }

    @Test
    fun `binder success verified by dpm skips cli fallback and restores snapshot`() {
        val f = Fixture()
        f.binder.onProvision = { f.status.owner = true }

        val result = f.provisioner().provision()

        assertTrue(result is ProvisioningResult.Provisioned)
        val provisioned = result as ProvisioningResult.Provisioned
        assertEquals(ProvisioningResult.Method.PRIVILEGED_BINDER, provisioned.method)
        assertEquals(1, f.binder.provisionCalls.size)
        assertEquals(
            listOf("me.lucky.wasted", "me.lucky.wasted.admin.DeviceAdminReceiver", 7),
            f.binder.provisionCalls.single(),
        )
        assertTrue("CLI fallback must not run after verified binder success", f.shell.commands.isEmpty())
        assertEquals(listOf("0"), f.setup.writes)
        assertEquals(listOf("1"), f.setup.restores)
        assertEquals(listOf(7), f.binder.forceUpdateCalls)
    }

    @Test
    fun `binder unsupported falls back to structured cli and verifies ownership with dpm`() {
        val f = Fixture()
        f.binder.outcome = BinderProvisioningOutcome.Unsupported("hidden API unavailable")
        f.shell.handler = { argv, _ ->
            if (argv == listOf("dpm", "set-device-owner", cliComponent)) {
                f.status.owner = true
                ShellResult(exitCode = 0, stdout = "Success\n")
            } else {
                ShellResult(exitCode = 1, stderr = "unexpected command")
            }
        }

        val result = f.provisioner().provision()

        assertTrue(result is ProvisioningResult.Provisioned)
        val provisioned = result as ProvisioningResult.Provisioned
        assertEquals(ProvisioningResult.Method.CLI_FALLBACK, provisioned.method)
        assertEquals(listOf(listOf("dpm", "set-device-owner", cliComponent)), f.shell.commands)
        assertEquals(listOf(30_000L), f.shell.timeouts)
        assertEquals(listOf("0"), f.setup.writes)
        assertEquals(listOf("1"), f.setup.restores)
        assertEquals(listOf(7), f.binder.forceUpdateCalls)
    }

    @Test
    fun `binder failed falls back to cli fallback`() {
        val f = Fixture()
        f.binder.outcome = BinderProvisioningOutcome.Failed("setDeviceOwner rejected")
        f.shell.handler = { argv, _ ->
            if (argv == listOf("dpm", "set-device-owner", cliComponent)) {
                f.status.owner = true
                ShellResult(exitCode = 0)
            } else {
                ShellResult(exitCode = 1)
            }
        }

        val result = f.provisioner().provision()

        assertTrue(result is ProvisioningResult.Provisioned)
        assertEquals(
            ProvisioningResult.Method.CLI_FALLBACK,
            (result as ProvisioningResult.Provisioned).method,
        )
        assertEquals(listOf(listOf("dpm", "set-device-owner", cliComponent)), f.shell.commands)
    }

    @Test
    fun `binder hidden api exemption failure still falls back to cli`() {
        val f = Fixture()
        f.binder.outcome = BinderProvisioningOutcome.Failed(
            "Hidden API exemption failed: addHiddenApiExemptions returned false",
        )
        f.shell.handler = { argv, _ ->
            if (argv == listOf("dpm", "set-device-owner", cliComponent)) {
                f.status.owner = true
                ShellResult(exitCode = 0)
            } else {
                ShellResult(exitCode = 1)
            }
        }

        val result = f.provisioner().provision()

        assertTrue(result is ProvisioningResult.Provisioned)
        assertEquals(
            ProvisioningResult.Method.CLI_FALLBACK,
            (result as ProvisioningResult.Provisioned).method,
        )
        assertEquals(listOf(listOf("dpm", "set-device-owner", cliComponent)), f.shell.commands)
        assertEquals(listOf("1"), f.setup.restores)
    }

    @Test
    fun `binder exception falls back to cli fallback and restores snapshot`() {
        val f = Fixture()
        f.binder.provisionFailure = RuntimeException("binder transport died")
        f.shell.handler = { argv, _ ->
            if (argv == listOf("dpm", "set-device-owner", cliComponent)) {
                f.status.owner = true
                ShellResult(exitCode = 0)
            } else {
                ShellResult(exitCode = 1)
            }
        }

        val result = f.provisioner().provision()

        assertTrue(result is ProvisioningResult.Provisioned)
        assertEquals(
            ProvisioningResult.Method.CLI_FALLBACK,
            (result as ProvisioningResult.Provisioned).method,
        )
        assertEquals(listOf(listOf("dpm", "set-device-owner", cliComponent)), f.shell.commands)
        assertEquals(listOf("1"), f.setup.restores)
    }

    @Test
    fun `binder apparent success without dpm ownership still runs cli fallback`() {
        val f = Fixture()
        // Binder reports Success but DPM still says not owner.
        f.binder.outcome = BinderProvisioningOutcome.Success
        f.shell.handler = { argv, _ ->
            if (argv == listOf("dpm", "set-device-owner", cliComponent)) {
                f.status.owner = true
                ShellResult(exitCode = 0)
            } else {
                ShellResult(exitCode = 1)
            }
        }

        val result = f.provisioner().provision()

        assertTrue(result is ProvisioningResult.Provisioned)
        assertEquals(
            ProvisioningResult.Method.CLI_FALLBACK,
            (result as ProvisioningResult.Provisioned).method,
        )
        assertEquals(listOf(listOf("dpm", "set-device-owner", cliComponent)), f.shell.commands)
    }

    @Test
    fun `cli success output is ignored when dpm does not confirm ownership`() {
        val f = Fixture()
        f.binder.outcome = BinderProvisioningOutcome.Unsupported("not available")
        f.shell.handler = { _, _ -> ShellResult(exitCode = 0, stdout = "Success\n") }

        val result = f.provisioner().provision()

        assertTrue(result is ProvisioningResult.Failed)
        val failed = result as ProvisioningResult.Failed
        assertEquals(ProvisioningResult.FailureReason.OWNERSHIP_NOT_CONFIRMED, failed.reason)
        assertTrue(failed.message.contains("does not confirm", ignoreCase = true))
        assertEquals(listOf("1"), f.setup.restores)
        assertEquals(listOf(7), f.binder.forceUpdateCalls)
    }

    @Test
    fun `dpm ownership is authoritative even when cli reports non-zero exit`() {
        val f = Fixture()
        f.binder.outcome = BinderProvisioningOutcome.Unsupported("not available")
        f.shell.handler = { argv, _ ->
            if (argv == listOf("dpm", "set-device-owner", cliComponent)) {
                f.status.owner = true
                ShellResult(exitCode = 1, stderr = "diagnostic only")
            } else {
                ShellResult(exitCode = 1)
            }
        }

        val result = f.provisioner().provision()

        assertTrue(result is ProvisioningResult.Provisioned)
        val provisioned = result as ProvisioningResult.Provisioned
        assertEquals(ProvisioningResult.Method.CLI_FALLBACK, provisioned.method)
        assertTrue(provisioned.message.contains("diagnostic only"))
        assertEquals(listOf("1"), f.setup.restores)
    }

    @Test
    fun `cli failure returns diagnostics and restores snapshot`() {
        val f = Fixture()
        f.binder.outcome = BinderProvisioningOutcome.Unsupported("not available")
        f.shell.handler = { _, _ ->
            ShellResult(exitCode = 1, stderr = "Unknown error while setting device owner")
        }

        val result = f.provisioner().provision()

        assertTrue(result is ProvisioningResult.Failed)
        val failed = result as ProvisioningResult.Failed
        assertEquals(ProvisioningResult.FailureReason.CLI_FAILED, failed.reason)
        assertTrue(failed.message.contains("Unknown error"))
        assertEquals(listOf("0"), f.setup.writes)
        assertEquals(listOf("1"), f.setup.restores)
        assertEquals(listOf(7), f.binder.forceUpdateCalls)
    }

    @Test
    fun `cli account and profile errors map to actionable user-readable messages`() {
        val accountFixture = Fixture()
        accountFixture.binder.outcome = BinderProvisioningOutcome.Unsupported("not available")
        accountFixture.shell.handler = { _, _ ->
            ShellResult(exitCode = 1, stderr = "Error: There are accounts on the device")
        }
        val accountResult = accountFixture.provisioner().provision()
        assertTrue(accountResult is ProvisioningResult.Failed)
        val accountMessage = (accountResult as ProvisioningResult.Failed).message
        assertTrue(accountMessage.contains("accounts", ignoreCase = true))
        assertTrue(accountMessage.contains("Settings", ignoreCase = true))
        assertTrue(accountMessage.contains("Remove", ignoreCase = true))

        val profileFixture = Fixture()
        profileFixture.binder.outcome = BinderProvisioningOutcome.Unsupported("not available")
        profileFixture.shell.handler = { _, _ ->
            ShellResult(exitCode = 1, stderr = "Error: managed profile exists")
        }
        val profileResult = profileFixture.provisioner().provision()
        assertTrue(profileResult is ProvisioningResult.Failed)
        val profileMessage = (profileResult as ProvisioningResult.Failed).message
        assertTrue(profileMessage.contains("managed profile", ignoreCase = true))
        assertTrue(profileMessage.contains("Remove", ignoreCase = true))

        val ownerFixture = Fixture()
        ownerFixture.binder.outcome = BinderProvisioningOutcome.Unsupported("not available")
        ownerFixture.shell.handler = { _, _ ->
            ShellResult(exitCode = 1, stderr = "Error: already a device owner")
        }
        val ownerResult = ownerFixture.provisioner().provision()
        assertTrue(ownerResult is ProvisioningResult.Failed)
        val ownerMessage = (ownerResult as ProvisioningResult.Failed).message
        assertTrue(ownerMessage.contains("factory reset", ignoreCase = true))
    }

    @Test
    fun `setup state write failure stops before binder and still restores snapshot`() {
        val f = Fixture()
        f.setup.writeResult = SetupStateWrite.Failed("read-only settings")

        val result = f.provisioner().provision()

        assertTrue(result is ProvisioningResult.Failed)
        assertEquals(
            ProvisioningResult.FailureReason.SETUP_STATE_WRITE_FAILED,
            (result as ProvisioningResult.Failed).reason,
        )
        assertEquals(listOf("0"), f.setup.writes)
        assertEquals(listOf("1"), f.setup.restores)
        assertTrue(f.shell.commands.isEmpty())
        assertTrue(f.binder.provisionCalls.isEmpty())
        assertEquals(listOf(7), f.binder.forceUpdateCalls)
    }

    @Test
    fun `setup state write exception still restores snapshot`() {
        val f = Fixture()
        f.setup.writeFailure = RuntimeException("settings crashed")

        val result = f.provisioner().provision()

        assertTrue(result is ProvisioningResult.Failed)
        assertEquals(
            ProvisioningResult.FailureReason.SETUP_STATE_WRITE_FAILED,
            (result as ProvisioningResult.Failed).reason,
        )
        assertTrue(f.binder.provisionCalls.isEmpty())
        assertEquals(listOf("1"), f.setup.restores)
        assertEquals(listOf(7), f.binder.forceUpdateCalls)
    }

    @Test
    fun `shell exception during cli fallback still restores snapshot`() {
        val f = Fixture()
        f.binder.outcome = BinderProvisioningOutcome.Unsupported("not available")
        f.shell.executeFailure = RuntimeException("shell died")

        val result = f.provisioner().provision()

        assertTrue(result is ProvisioningResult.Failed)
        assertEquals(
            ProvisioningResult.FailureReason.CLI_FAILED,
            (result as ProvisioningResult.Failed).reason,
        )
        assertEquals(listOf("1"), f.setup.restores)
        assertEquals(listOf(7), f.binder.forceUpdateCalls)
    }

    @Test
    fun `restore failure is surfaced on successful provisioning`() {
        val f = Fixture()
        f.binder.onProvision = { f.status.owner = true }
        f.setup.restoreResult = SetupStateWrite.Failed("permission denied")

        val result = f.provisioner().provision()

        assertTrue(result is ProvisioningResult.Provisioned)
        val provisioned = result as ProvisioningResult.Provisioned
        assertTrue(provisioned.message.contains("Warning", ignoreCase = true))
        assertTrue(provisioned.message.contains("restore", ignoreCase = true))
        assertTrue(provisioned.message.contains("permission denied"))
        assertEquals(listOf(7), f.binder.forceUpdateCalls)
    }

    @Test
    fun `restore failure is surfaced on failed provisioning and exception`() {
        val f = Fixture()
        f.setup.restoreFailure = RuntimeException("settings unavailable")

        val result = f.provisioner().provision()

        assertTrue(result is ProvisioningResult.Failed)
        val message = (result as ProvisioningResult.Failed).message
        assertTrue(message.contains("Warning", ignoreCase = true))
        assertTrue(message.contains("restore", ignoreCase = true))
        assertTrue(message.contains("settings unavailable"))
    }

    @Test
    fun `force update failure is swallowed after restore`() {
        val f = Fixture()
        f.binder.onProvision = { f.status.owner = true }
        f.binder.forceUpdateFailure = RuntimeException("bridge unavailable")

        val result = f.provisioner().provision()

        assertTrue(result is ProvisioningResult.Provisioned)
        assertEquals(listOf("1"), f.setup.restores)
        assertEquals(listOf(7), f.binder.forceUpdateCalls)
    }

    @Test
    fun `no account profile or package cleanup commands are issued`() {
        val f = Fixture()
        f.binder.outcome = BinderProvisioningOutcome.Unsupported("not available")
        f.shell.handler = { argv, _ ->
            if (argv == listOf("dpm", "set-device-owner", cliComponent)) {
                f.status.owner = false
                ShellResult(exitCode = 1, stderr = "Error occurred")
            } else {
                ShellResult(exitCode = 1)
            }
        }

        f.provisioner().provision()

        val allTokens = f.shell.commands.flatten().map { it.lowercase() }
        val forbidden = listOf(
            "remove-user",
            "pm remove",
            "uninstall",
            "pm clear",
            "remove-active-admin",
            "delete",
            "account",
            "profile",
        )
        assertTrue(
            "Unexpected cleanup command issued: $allTokens",
            allTokens.none { token -> forbidden.any { token.contains(it) } },
        )
        assertEquals(listOf(listOf("dpm", "set-device-owner", cliComponent)), f.shell.commands)
        // The only setup-state operations are the snapshot write and restore via the store.
        assertEquals(listOf("0"), f.setup.writes)
        assertEquals(listOf("1"), f.setup.restores)
    }

    @Test
    fun `pending snapshot marker is persisted before setup write and cleared after verified restore`() {
        val f = Fixture()
        f.binder.onProvision = { f.status.owner = true }
        f.setup.writeHook = { f.pending.events += "setup-write:$it" }
        f.setup.restoreHook = { f.pending.events += "setup-restore:$it" }

        val result = f.provisioner().provision()

        assertTrue(result is ProvisioningResult.Provisioned)
        assertEquals(listOf("1"), f.pending.saves)
        assertEquals(1, f.pending.clears)
        val saveIndex = f.pending.events.indexOf("pending-save:1")
        val writeIndex = f.pending.events.indexOf("setup-write:0")
        val restoreIndex = f.pending.events.indexOf("setup-restore:1")
        val clearIndex = f.pending.events.indexOf("pending-clear")
        assertTrue("save marker must happen before write: ${f.pending.events}", saveIndex in 0 until writeIndex)
        assertTrue("restore must happen before clear: ${f.pending.events}", restoreIndex in 0 until clearIndex)
        assertEquals(null, f.pending.value)
    }

    @Test
    fun `simulated process death between write and restore is recovered by a new provisioner instance`() {
        val f = Fixture(status = FakeStatus(owner = true))
        // State left behind by a process that died after writing user_setup_complete=0.
        f.pending.value = "1"
        f.setup.readResult = SetupStateRead.Value("1")

        val result = f.provisioner().provision()

        assertSame(ProvisioningResult.AlreadyDeviceOwner, result)
        assertEquals(listOf("1"), f.setup.restores)
        assertEquals(1, f.setup.readCalls) // verification read-back only
        assertTrue(f.setup.writes.isEmpty())
        assertTrue(f.pending.saves.isEmpty())
        assertEquals(1, f.pending.clears)
        assertEquals(null, f.pending.value)
        assertTrue(f.binder.provisionCalls.isEmpty())
        assertEquals(listOf(7), f.binder.forceUpdateCalls)
    }

    @Test
    fun `recovered pending snapshot then continues provisioning on a new instance`() {
        val f = Fixture()
        f.pending.value = "1"
        f.setup.readResult = SetupStateRead.Value("1")
        f.binder.onProvision = { f.status.owner = true }

        val result = f.provisioner().provision()

        assertTrue(result is ProvisioningResult.Provisioned)
        assertEquals(listOf("1", "1"), f.setup.restores)
        assertEquals(listOf("0"), f.setup.writes)
        assertEquals(listOf("1"), f.pending.saves)
        assertEquals(2, f.pending.clears)
        assertEquals(1, f.binder.provisionCalls.size)
    }

    @Test
    fun `recovery restore failure is surfaced and keeps the pending marker`() {
        val f = Fixture(status = FakeStatus(owner = true))
        f.pending.value = "1"
        f.setup.restoreResult = SetupStateWrite.Failed("permission denied")

        val result = f.provisioner().provision()

        assertTrue(result is ProvisioningResult.Failed)
        val failed = result as ProvisioningResult.Failed
        assertEquals(ProvisioningResult.FailureReason.SETUP_STATE_RESTORE_FAILED, failed.reason)
        assertTrue(failed.message.contains("restore", ignoreCase = true))
        assertTrue(failed.message.contains("permission denied"))
        assertEquals("1", f.pending.value)
        assertEquals(0, f.pending.clears)
        assertTrue(f.setup.writes.isEmpty())
        assertTrue(f.binder.provisionCalls.isEmpty())
    }

    @Test
    fun `recovery restore verification mismatch keeps marker and surfaces failure`() {
        val f = Fixture(status = FakeStatus(owner = true))
        f.pending.value = "1"
        f.setup.readResult = SetupStateRead.Value("0")

        val result = f.provisioner().provision()

        assertTrue(result is ProvisioningResult.Failed)
        val failed = result as ProvisioningResult.Failed
        assertEquals(ProvisioningResult.FailureReason.SETUP_STATE_RESTORE_FAILED, failed.reason)
        assertTrue(failed.message.contains("verification", ignoreCase = true))
        assertEquals("1", f.pending.value)
        assertEquals(0, f.pending.clears)
        assertEquals(listOf("1"), f.setup.restores)
    }

    @Test
    fun `pending marker persistence failure aborts before any setup state mutation`() {
        val f = Fixture()
        f.pending.saveResult = PendingSetupSnapshotWrite.Failed("disk full")

        val result = f.provisioner().provision()

        assertTrue(result is ProvisioningResult.Failed)
        val failed = result as ProvisioningResult.Failed
        assertEquals(
            ProvisioningResult.FailureReason.SETUP_STATE_SNAPSHOT_FAILED,
            failed.reason,
        )
        assertTrue(failed.message.contains("disk full"))
        assertTrue(f.setup.writes.isEmpty())
        assertTrue(f.setup.restores.isEmpty())
        assertTrue(f.binder.provisionCalls.isEmpty())
        assertTrue(f.binder.forceUpdateCalls.isEmpty())
    }

    @Test
    fun `pending marker read failure aborts before any setup state mutation`() {
        val f = Fixture()
        f.pending.readFailure = IllegalStateException("store unavailable")

        val result = f.provisioner().provision()

        assertTrue(result is ProvisioningResult.Failed)
        assertEquals(
            ProvisioningResult.FailureReason.SETUP_STATE_SNAPSHOT_FAILED,
            (result as ProvisioningResult.Failed).reason,
        )
        assertTrue(f.setup.writes.isEmpty())
        assertTrue(f.setup.restores.isEmpty())
        assertTrue(f.binder.provisionCalls.isEmpty())
    }

    @Test
    fun `restore verification failure surfaces warning and keeps pending marker`() {
        val f = Fixture()
        f.binder.onProvision = { f.status.owner = true }
        f.setup.readResult = SetupStateRead.Value("1")
        // Make the read-back after restore disagree with the snapshot.
        f.setup.restoreHook = { f.setup.readResult = SetupStateRead.Value("0") }

        val result = f.provisioner().provision()

        assertTrue(result is ProvisioningResult.Provisioned)
        val message = (result as ProvisioningResult.Provisioned).message
        assertTrue(message.contains("Warning", ignoreCase = true))
        assertTrue(message.contains("verification", ignoreCase = true))
        assertEquals("1", f.pending.value)
        assertEquals(0, f.pending.clears)
    }

    @Test
    fun `null setup snapshot is persisted and restored through the verified path`() {
        val f = Fixture()
        f.binder.onProvision = { f.status.owner = true }
        f.setup.readResult = SetupStateRead.Value("null")

        val result = f.provisioner().provision()

        assertTrue(result is ProvisioningResult.Provisioned)
        assertEquals(listOf("null"), f.pending.saves)
        assertEquals(listOf("0"), f.setup.writes)
        assertEquals(listOf("null"), f.setup.restores)
        assertEquals(1, f.pending.clears)
        assertEquals(null, f.pending.value)
    }

    @Test
    fun `production pending snapshot store persists verifies and surfaces commit failures`() {
        val prefs = InMemorySharedPreferences()
        val store = SharedPrefsPendingSetupSnapshotStore(prefs)

        assertEquals(PendingSetupSnapshotRead.None, store.read())
        assertEquals(PendingSetupSnapshotWrite.Ok, store.save("1"))
        assertEquals(PendingSetupSnapshotRead.Pending("1"), store.read())
        prefs.commitResult = false
        val saveFailed = store.save("0")
        assertTrue(saveFailed is PendingSetupSnapshotWrite.Failed)
        assertEquals(PendingSetupSnapshotRead.Pending("1"), store.read())
        val clearFailed = store.clear()
        assertTrue(clearFailed is PendingSetupSnapshotWrite.Failed)
        assertEquals(PendingSetupSnapshotRead.Pending("1"), store.read())

        prefs.commitResult = true
        prefs.commitThrows = IllegalStateException("disk error")
        assertTrue(store.save("0") is PendingSetupSnapshotWrite.Failed)
        assertTrue(store.clear() is PendingSetupSnapshotWrite.Failed)
        prefs.commitThrows = null
        assertEquals(PendingSetupSnapshotWrite.Ok, store.clear())
        assertEquals(PendingSetupSnapshotRead.None, store.read())

        prefs.readThrows = IllegalStateException("read failed")
        val readFailed = store.read()
        assertTrue(readFailed is PendingSetupSnapshotRead.Failed)
        assertFalse((readFailed as PendingSetupSnapshotRead.Failed).detail.isBlank())
    }

    @Test
    fun `production setup state store uses argv safe settings commands`() {
        val shell = FakeShell()
        val state = ShellDeviceOwnerSetupState(shell, userId = 10)

        shell.handler = { _, _ -> ShellResult(exitCode = 0, stdout = "1\n") }
        assertEquals(SetupStateRead.Value("1"), state.read())
        assertEquals(
            listOf(
                "settings",
                "--user",
                "10",
                "get",
                "secure",
                "user_setup_complete",
            ),
            shell.commands.last(),
        )
        assertEquals(10_000L, shell.timeouts.last())

        shell.handler = { _, _ -> ShellResult(exitCode = 0) }
        assertEquals(SetupStateWrite.Ok, state.write("0"))
        assertEquals(
            listOf(
                "settings",
                "--user",
                "10",
                "put",
                "secure",
                "user_setup_complete",
                "0",
            ),
            shell.commands.last(),
        )

        assertEquals(SetupStateWrite.Ok, state.restore("1"))
        assertEquals(
            listOf(
                "settings",
                "--user",
                "10",
                "put",
                "secure",
                "user_setup_complete",
                "1",
            ),
            shell.commands.last(),
        )

        assertEquals(SetupStateWrite.Ok, state.restore("null"))
        assertEquals(
            listOf(
                "settings",
                "--user",
                "10",
                "delete",
                "secure",
                "user_setup_complete",
            ),
            shell.commands.last(),
        )
    }

    @Test
    fun `production setup state store surfaces read write and restore failures`() {
        val shell = FakeShell()
        val state = ShellDeviceOwnerSetupState(shell, userId = 0)

        shell.handler = { _, _ -> ShellResult(exitCode = 1, stderr = "denied") }
        val readFailed = state.read()
        assertTrue(readFailed is SetupStateRead.Failed)
        assertTrue((readFailed as SetupStateRead.Failed).detail.contains("denied"))

        shell.handler = { _, _ -> ShellResult(exitCode = 0, stdout = "   ") }
        assertTrue(state.read() is SetupStateRead.Failed)

        shell.handler = { _, _ -> ShellResult(exitCode = null, timedOut = true) }
        assertTrue(state.read() is SetupStateRead.Failed)
        assertTrue(state.write("0") is SetupStateWrite.Failed)

        shell.handler = { _, _ -> ShellResult(exitCode = null, processError = "binder died") }
        val writeFailed = state.write("0")
        assertTrue(writeFailed is SetupStateWrite.Failed)
        assertTrue((writeFailed as SetupStateWrite.Failed).detail.contains("binder died"))
        assertTrue(state.restore("1") is SetupStateWrite.Failed)

        shell.executeFailure = RuntimeException("boom")
        val exceptionResult = state.restore("1")
        assertTrue(exceptionResult is SetupStateWrite.Failed)
        assertTrue((exceptionResult as SetupStateWrite.Failed).detail.contains("boom"))
    }
}
