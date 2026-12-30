package me.lucky.wasted.admin.environment

/**
 * Pure, Android-free environment capability model used for UI/status and the in-app setup guide
 * (D16/E1).
 *
 * This model is intentionally separate from [me.lucky.wasted.admin.wipe.WipeSupport] and backend
 * readiness: it describes what is usable now or installable/activatable without pre-formatting,
 * and it must never be consulted to veto a wipe attempt.
 */

/** Tri-state presence of a Device Owner provisioning blocker; UNKNOWN is never treated as absent. */
enum class BlockerState {
    UNKNOWN,
    PRESENT,
    ABSENT,
}

/** Current usability of one backend/setup path. */
enum class EnvironmentCapabilityState {
    READY,
    SETUP_NEEDED,
    UNAVAILABLE,
    UNSUPPORTED_API,
}

/** Whether (and how) a path can be made usable without pre-formatting/wiping the device. */
enum class NoWipePossibility {
    /** Already usable right now with no setup. */
    READY,

    /** Installable/activatable through an explicit setup without a wipe. */
    YES_WITH_SETUP,

    /** Depends on prerequisites that could not be verified or require external setup. */
    CONDITIONAL,

    /** Typically requires a factory reset / bootloader unlock / flash that wipes data. */
    NO_TYPICALLY_REQUIRES_WIPE,

    /** Not supported on this Android API level. */
    NO_UNSUPPORTED_API,
}

/** Stable path identifiers for the environment assessment; E2 UI consumes these keys. */
enum class EnvironmentPathId(val key: String) {
    DEVICE_OWNER("device_owner"),
    LEGACY_ADMIN("legacy_admin"),
    DHIZUKU("dhizuku"),
    ROOT("root"),
    SHIZUKU("shizuku"),
    MANUAL_FILES("manual_files"),
    OWN_DATA("own_data"),
}

/** Pure Android API level -> human-readable version label. */
object AndroidVersion {
    fun describe(sdkInt: Int): String = when (sdkInt) {
        24 -> "Android 7.0 (API 24)"
        25 -> "Android 7.1 (API 25)"
        26 -> "Android 8.0 (API 26)"
        27 -> "Android 8.1 (API 27)"
        28 -> "Android 9 (API 28)"
        29 -> "Android 10 (API 29)"
        30 -> "Android 11 (API 30)"
        31 -> "Android 12 (API 31)"
        32 -> "Android 12L (API 32)"
        33 -> "Android 13 (API 33)"
        34 -> "Android 14 (API 34)"
        35 -> "Android 15 (API 35)"
        36 -> "Android 16 (API 36)"
        else -> if (sdkInt > 36) "Android API $sdkInt (newer)" else "Android API $sdkInt"
    }
}

/** Package names used only for read-only presence/owner checks (no permission or binding). */
object EnvironmentPackages {
    const val SHIZUKU = "moe.shizuku.privileged.api"
    const val DHIZUKU = "com.rosan.dhizuku"

    /**
     * Known root manager packages checked for presence only when already installed. Package
     * visibility is declared in the manifest `<queries>` block; no runtime prompt is involved.
     */
    val ROOT_MANAGERS: List<Pair<String, String>> = listOf(
        "com.topjohnwu.magisk" to "Magisk",
        "me.weishu.kernelsu" to "KernelSU",
        "com.rifsxd.ksunext" to "KernelSU Next",
        "me.bmax.apatch" to "APatch",
    )
}

data class DeviceAdminEnvironment(
    val isDeviceOwner: Boolean = false,
    val isProfileOwner: Boolean = false,
    val isOrgOwnedProfileOwner: Boolean = false,
    val isDeviceAdminActive: Boolean = false,
)

data class ShizukuEnvironment(
    val installed: Boolean = false,
    val running: Boolean = false,
    val permissionGranted: Boolean = false,
    val shellConnected: Boolean = false,
) {
    val isReady: Boolean
        get() = running && permissionGranted && shellConnected
}

data class DhizukuEnvironment(
    val installed: Boolean = false,
    val initialized: Boolean = false,
    val permissionGranted: Boolean = false,
) {
    val isReady: Boolean
        get() = initialized && permissionGranted
}

data class RootEnvironment(
    val granted: Boolean = false,
    val managerName: String? = null,
) {
    val managerInstalled: Boolean
        get() = !managerName.isNullOrBlank()
}

data class EnvironmentSnapshot(
    val sdkInt: Int,
    val admin: DeviceAdminEnvironment = DeviceAdminEnvironment(),
    val otherOwner: BlockerState = BlockerState.UNKNOWN,
    val accounts: BlockerState = BlockerState.UNKNOWN,
    val managedProfiles: BlockerState = BlockerState.UNKNOWN,
    val shizuku: ShizukuEnvironment = ShizukuEnvironment(),
    val dhizuku: DhizukuEnvironment = DhizukuEnvironment(),
    val root: RootEnvironment = RootEnvironment(),
    val hasExternalStorageAccess: Boolean = false,
) {
    val androidVersion: String
        get() = AndroidVersion.describe(sdkInt)
}

data class EnvironmentPathAssessment(
    val path: EnvironmentPathId,
    val state: EnvironmentCapabilityState,
    val noWipePossibility: NoWipePossibility,
    val summary: String,
    val blockers: List<String> = emptyList(),
    val steps: List<String> = emptyList(),
    val warnings: List<String> = emptyList(),
)

data class EnvironmentAssessment(
    val snapshot: EnvironmentSnapshot,
    val paths: List<EnvironmentPathAssessment>,
) {
    fun path(id: EnvironmentPathId): EnvironmentPathAssessment? =
        paths.firstOrNull { it.path == id }
}
