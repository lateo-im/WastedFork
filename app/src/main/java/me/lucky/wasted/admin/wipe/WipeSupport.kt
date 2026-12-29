package me.lucky.wasted.admin.wipe

data class WipeSupportStatus(
    val isSupported: Boolean,
    val tier: Int,
    val userMessage: String,
)

/**
 * Single read-only support+tier snapshot source. Constructs the backends once and reads each
 * backend readiness once; callers reuse the returned snapshot instead of querying support and
 * tier separately.
 */
class WipeStatusProvider(
    private val createBackends: () -> List<WipeBackend>,
    private val hasExternalStoragePermission: () -> Boolean,
) {
    fun snapshot(): WipeSupportStatus =
        WipeSupport.evaluate(createBackends(), hasExternalStoragePermission())
}

/** Pure presentation rules shared by Home and the Quick Settings tile for one snapshot. */
object WipeStatusPresentation {
    fun showProtectionCard(isWipeData: Boolean, status: WipeSupportStatus?): Boolean =
        isWipeData && status?.isSupported == true

    fun tileAvailable(isEnabled: Boolean, status: WipeSupportStatus?): Boolean =
        isEnabled && status?.isSupported == true

    fun protectionTier(status: WipeSupportStatus?): Int =
        status?.tier ?: WipeSupport.TIER_OWN_DATA_ONLY
}

/**
 * Read-only support/tier evaluation over backend readiness. It never attempts a wipe and never
 * gates a wipe attempt; it exists only for UI and status reporting.
 */
object WipeSupport {
    const val TIER_FULL_RESET = 1
    const val TIER_STRONG_BEST_EFFORT = 2
    const val TIER_PARTIAL_FILE_WIPE = 3
    const val TIER_OWN_DATA_ONLY = 4

    fun evaluate(
        backends: List<WipeBackend>,
        hasExternalStoragePermission: Boolean,
    ): WipeSupportStatus {
        val ready = mutableListOf<Pair<WipeBackend, WipeCapability>>()
        for (backend in backends) {
            val availability = try {
                backend.readiness()
            } catch (_: Throwable) {
                WipeAvailability.UNAVAILABLE
            }
            if (availability == WipeAvailability.READY) {
                val capability = try {
                    backend.capability
                } catch (_: Throwable) {
                    null
                }
                if (capability != null) ready += backend to capability
            }
        }

        val fullResetBackend = ready
            .firstOrNull { it.second == WipeCapability.FULL_RESET }
            ?.first
        val fullResetReady = fullResetBackend != null
        val strongBestEffortReady = ready.any { (backend, capability) ->
            capability == WipeCapability.BEST_EFFORT && backend.id != ManualWipeBackend.ID
        }
        val manualReady = ready.any { (backend, capability) ->
            capability == WipeCapability.BEST_EFFORT && backend.id == ManualWipeBackend.ID
        }
        val isSupported = ready.isNotEmpty()

        val tier = when {
            fullResetReady -> TIER_FULL_RESET
            strongBestEffortReady -> TIER_STRONG_BEST_EFFORT
            manualReady && hasExternalStoragePermission -> TIER_PARTIAL_FILE_WIPE
            else -> TIER_OWN_DATA_ONLY
        }
        val message = when {
            !isSupported -> "No wipe backend is available on this device."
            fullResetReady -> fullResetMessage(fullResetBackend)
            strongBestEffortReady ->
                "Strong wipe armed: root/Shizuku TRIM + app data clear + file deletion on trigger."
            tier == TIER_PARTIAL_FILE_WIPE ->
                "Partial wipe armed: photos and files deleted. Enable root or Shizuku for stronger protection."
            else ->
                "Minimal wipe: only Wasted data cleared. Grant All Files Access and enable root or Shizuku."
        }
        return WipeSupportStatus(
            isSupported = isSupported,
            tier = tier,
            userMessage = message,
        )
    }

    private fun fullResetMessage(backend: WipeBackend?): String = when (backend?.id) {
        DeviceOwnerWipeBackend.ID ->
            "Full factory reset armed — Device Owner mode active."
        LegacyAdminWipeBackend.ID ->
            "Full factory reset available (Android 13 or earlier)."
        DhizukuWipeBackend.ID ->
            "Full factory reset armed — Dhizuku owner mode active."
        else -> "Full factory reset armed."
    }
}
