package me.lucky.wasted.admin.wipe

import me.lucky.wasted.i18n.AppText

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
            !isSupported -> AppText.text("wipe_support_no_backend")
            fullResetReady -> fullResetMessage(fullResetBackend)
            strongBestEffortReady ->
                AppText.text("wipe_support_strong_armed")
            tier == TIER_PARTIAL_FILE_WIPE ->
                AppText.text("wipe_support_partial_armed")
            else ->
                AppText.text("wipe_support_minimal")
        }
        return WipeSupportStatus(
            isSupported = isSupported,
            tier = tier,
            userMessage = message,
        )
    }

    private fun fullResetMessage(backend: WipeBackend?): String = when (backend?.id) {
        DeviceOwnerWipeBackend.ID ->
            AppText.text("wipe_support_full_device_owner")
        LegacyAdminWipeBackend.ID ->
            AppText.text("wipe_support_full_legacy_admin")
        DhizukuWipeBackend.ID ->
            AppText.text("wipe_support_full_dhizuku")
        else -> AppText.text("wipe_support_full_armed")
    }
}
