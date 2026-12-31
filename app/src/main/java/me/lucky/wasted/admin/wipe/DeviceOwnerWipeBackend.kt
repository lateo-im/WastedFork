package me.lucky.wasted.admin.wipe

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.os.Build

import me.lucky.wasted.Preferences
import me.lucky.wasted.i18n.AppText

interface DeviceOwnerStatus {
    val sdkInt: Int
    val isDeviceOwner: Boolean
    val isProfileOwner: Boolean
    val isOrganizationOwnedDeviceWithManagedProfile: Boolean
}

interface DeviceOwnerWipeApi {
    fun wipeDevice(flags: Int)
    fun wipeData(flags: Int)
}

/**
 * Full-reset backend for Device Owner and organization-owned profile owner.
 *
 * Ownership status from DPM is sufficient: an active Device Admin registration is not required.
 * Organization-owned profile owner full wipe is only available on API 34+.
 */
class DeviceOwnerWipeBackend(
    private val status: DeviceOwnerStatus,
    private val wipeApi: DeviceOwnerWipeApi,
    private val isWipeEmbeddedSimEnabled: () -> Boolean = { false },
) : WipeBackend {
    override val id: String = ID
    override val capability: WipeCapability = WipeCapability.FULL_RESET

    override fun readiness(): WipeAvailability = try {
        if (isEligible()) WipeAvailability.READY else WipeAvailability.UNAVAILABLE
    } catch (_: Throwable) {
        WipeAvailability.UNAVAILABLE
    }

    override fun attempt(): WipeAttemptResult = try {
        if (!isEligible()) {
            result(
                WipeOutcome.NOT_APPLICABLE,
                AppText.text("wipe_do_unavailable"),
            )
        } else {
            val sdkInt = status.sdkInt
            val deviceOwner = status.isDeviceOwner
            when {
                sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
                    wipeApi.wipeDevice(
                        WipeFlags.wipeDevice(sdkInt, isWipeEmbeddedSimEnabled()),
                    )
                }
                deviceOwner && sdkInt >= Build.VERSION_CODES.Q -> {
                    wipeApi.wipeData(
                        WipeFlags.legacy(sdkInt) or
                            DevicePolicyManager.WIPE_RESET_PROTECTION_DATA,
                    )
                }
                else -> {
                    wipeApi.wipeData(0)
                }
            }
            result(WipeOutcome.ACCEPTED, AppText.text("wipe_full_accepted"))
        }
    } catch (e: Throwable) {
        result(
            WipeOutcome.FAILED,
            wipeFailureMessage(e, AppText.text("wipe_do_failed")),
        )
    }

    private fun isEligible(): Boolean {
        if (status.isDeviceOwner) return true
        return status.sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            status.isProfileOwner &&
            status.isOrganizationOwnedDeviceWithManagedProfile
    }

    private fun result(outcome: WipeOutcome, message: String?): WipeAttemptResult =
        WipeAttemptResult(
            backendId = id,
            capability = capability,
            outcome = outcome,
            message = message,
        )

    companion object {
        const val ID = "device_owner"

        fun create(ctx: Context): DeviceOwnerWipeBackend {
            val prefs by lazy { Preferences.new(ctx) }
            return DeviceOwnerWipeBackend(
                status = AndroidDeviceOwnerStatus(ctx),
                wipeApi = AndroidDeviceOwnerWipeApi(ctx),
                isWipeEmbeddedSimEnabled = { prefs.isWipeEmbeddedSim },
            )
        }
    }
}

private class AndroidDeviceOwnerStatus(private val ctx: Context) : DeviceOwnerStatus {
    private val dpm: DevicePolicyManager? by lazy {
        runCatching { ctx.getSystemService(DevicePolicyManager::class.java) }.getOrNull()
    }

    override val sdkInt: Int
        get() = Build.VERSION.SDK_INT

    override val isDeviceOwner: Boolean
        get() = dpm?.isDeviceOwnerApp(ctx.packageName) == true

    override val isProfileOwner: Boolean
        get() = dpm?.isProfileOwnerApp(ctx.packageName) == true

    override val isOrganizationOwnedDeviceWithManagedProfile: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            dpm?.isOrganizationOwnedDeviceWithManagedProfile == true
}

private class AndroidDeviceOwnerWipeApi(private val ctx: Context) : DeviceOwnerWipeApi {
    private fun dpm(): DevicePolicyManager =
        ctx.getSystemService(DevicePolicyManager::class.java)
            ?: throw IllegalStateException("DevicePolicyManager is unavailable")

    override fun wipeDevice(flags: Int) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            throw UnsupportedOperationException("wipeDevice requires Android 14+")
        }
        dpm().wipeDevice(flags)
    }

    @Suppress("DEPRECATION")
    override fun wipeData(flags: Int) {
        dpm().wipeData(flags)
    }
}
