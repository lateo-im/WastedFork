package me.lucky.wasted.admin.environment

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Injectable read-only data sources for the environment probe (JVM tests use fakes). */
enum class DhizukuStatusProbe {
    READY,
    PERMISSION_MISSING,
    NOT_AVAILABLE,
    UNSUPPORTED,
}

data class AdminProbeData(
    val isDeviceOwner: Boolean = false,
    val isProfileOwner: Boolean = false,
    val isOrgOwnedProfileOwner: Boolean = false,
    val isDeviceAdminActive: Boolean = false,
)

data class ShizukuProbeData(
    val installed: Boolean = false,
    val running: Boolean = false,
    val permissionGranted: Boolean = false,
    val shellConnected: Boolean = false,
)

data class RootProbeData(
    val granted: Boolean = false,
    val managerName: String? = null,
)

data class BlockerProbeData(
    val accounts: BlockerState = BlockerState.UNKNOWN,
    val managedProfiles: BlockerState = BlockerState.UNKNOWN,
    val otherOwner: BlockerState = BlockerState.UNKNOWN,
)

/**
 * Read-only, non-prompting environment sources. Implementations must not start services, attach
 * user services, request permissions/root, or perform destructive work from any method here.
 */
interface EnvironmentProbePort {
    fun sdkInt(): Int

    fun admin(): AdminProbeData

    fun shizuku(): ShizukuProbeData

    fun dhizukuInstalled(): Boolean

    fun dhizukuStatus(): DhizukuStatusProbe

    fun root(): RootProbeData

    fun hasExternalStorageAccess(): Boolean

    /** Signals obtainable without privileges (accounts/profiles should stay UNKNOWN). */
    fun unprivilegedBlockers(): BlockerProbeData

    /** Read-only Shizuku diagnostics; called only when Shizuku is already ready. */
    fun privilegedBlockers(): BlockerProbeData
}

/**
 * Builds an [EnvironmentSnapshot] from an injectable [EnvironmentProbePort].
 *
 * Every source is exception-isolated: a failing query maps to an unavailable/UNKNOWN default and
 * never crashes the caller. [load] runs the probe on the IO dispatcher, so neither UI nor tile
 * callers perform shell/package/IPC work on the main thread.
 */
class EnvironmentProbe(
    private val port: EnvironmentProbePort,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    fun snapshot(): EnvironmentSnapshot {
        val sdkInt = safe(DEFAULT_SDK_INT) { port.sdkInt() }
        val adminData = safe(AdminProbeData()) { port.admin() }
        val shizukuData = safe(ShizukuProbeData()) { port.shizuku() }
        val shizuku = ShizukuEnvironment(
            installed = shizukuData.installed,
            running = shizukuData.running,
            permissionGranted = shizukuData.permissionGranted,
            shellConnected = shizukuData.shellConnected,
        )
        val dhizukuInstalled = safe(false) { port.dhizukuInstalled() }
        val dhizukuStatus = if (sdkInt < ANDROID_8) {
            DhizukuStatusProbe.UNSUPPORTED
        } else {
            safe(DhizukuStatusProbe.NOT_AVAILABLE) { port.dhizukuStatus() }
        }
        val dhizuku = when (dhizukuStatus) {
            DhizukuStatusProbe.READY -> DhizukuEnvironment(
                installed = dhizukuInstalled,
                initialized = true,
                permissionGranted = true,
            )
            DhizukuStatusProbe.PERMISSION_MISSING -> DhizukuEnvironment(
                installed = dhizukuInstalled,
                initialized = true,
                permissionGranted = false,
            )
            DhizukuStatusProbe.NOT_AVAILABLE,
            DhizukuStatusProbe.UNSUPPORTED,
            -> DhizukuEnvironment(
                installed = dhizukuInstalled,
                initialized = false,
                permissionGranted = false,
            )
        }
        val rootData = safe(RootProbeData()) { port.root() }
        val root = RootEnvironment(
            granted = rootData.granted,
            managerName = rootData.managerName,
        )
        val storage = safe(false) { port.hasExternalStorageAccess() }
        val unprivileged = safe(BlockerProbeData()) { port.unprivilegedBlockers() }
        val blockers = if (shizuku.isReady) {
            mergeBlockers(unprivileged, safe(BlockerProbeData()) { port.privilegedBlockers() })
        } else {
            unprivileged
        }
        return EnvironmentSnapshot(
            sdkInt = sdkInt,
            admin = DeviceAdminEnvironment(
                isDeviceOwner = adminData.isDeviceOwner,
                isProfileOwner = adminData.isProfileOwner,
                isOrgOwnedProfileOwner = adminData.isOrgOwnedProfileOwner,
                isDeviceAdminActive = adminData.isDeviceAdminActive,
            ),
            otherOwner = blockers.otherOwner,
            accounts = blockers.accounts,
            managedProfiles = blockers.managedProfiles,
            shizuku = shizuku,
            dhizuku = dhizuku,
            root = root,
            hasExternalStorageAccess = storage,
        )
    }

    suspend fun load(): EnvironmentSnapshot = withContext(ioDispatcher) { snapshot() }

    private inline fun <T> safe(default: T, block: () -> T): T = try {
        block()
    } catch (_: Throwable) {
        default
    }

    companion object {
        private const val ANDROID_8 = 26
        private const val DEFAULT_SDK_INT = 24

        /**
         * Presence wins over absence; a reliable absence from either source beats UNKNOWN. This
         * keeps blocker reporting conservative without discarding a proven privileged result.
         */
        internal fun mergeBlockers(
            unprivileged: BlockerProbeData,
            privileged: BlockerProbeData,
        ): BlockerProbeData = BlockerProbeData(
            accounts = mergeState(unprivileged.accounts, privileged.accounts),
            managedProfiles = mergeState(unprivileged.managedProfiles, privileged.managedProfiles),
            otherOwner = mergeState(unprivileged.otherOwner, privileged.otherOwner),
        )

        private fun mergeState(first: BlockerState, second: BlockerState): BlockerState = when {
            first == BlockerState.PRESENT || second == BlockerState.PRESENT -> BlockerState.PRESENT
            first == BlockerState.ABSENT || second == BlockerState.ABSENT -> BlockerState.ABSENT
            else -> BlockerState.UNKNOWN
        }
    }
}
