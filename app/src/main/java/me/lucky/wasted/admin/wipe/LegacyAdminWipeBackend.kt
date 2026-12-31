package me.lucky.wasted.admin.wipe

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.os.Build

import me.lucky.wasted.admin.DeviceAdminReceiver
import me.lucky.wasted.i18n.AppText

interface LegacyAdminStatus {
    val sdkInt: Int
    val isAdminActive: Boolean
}

interface LegacyAdminWipeApi {
    fun wipeData(flags: Int)
}

/**
 * Full-reset backend for an active legacy Device Admin on Android 13 (API 33) and below.
 * On Android 14+ this API is not allowed for a regular active admin; it must not be replaced
 * with file deletion because this backend represents a full factory reset.
 */
class LegacyAdminWipeBackend(
    private val status: LegacyAdminStatus,
    private val wipeApi: LegacyAdminWipeApi,
) : WipeBackend {
    override val id: String = ID
    override val capability: WipeCapability = WipeCapability.FULL_RESET

    override fun readiness(): WipeAvailability = try {
        if (isAvailable()) WipeAvailability.READY else WipeAvailability.UNAVAILABLE
    } catch (_: Throwable) {
        WipeAvailability.UNAVAILABLE
    }

    override fun attempt(): WipeAttemptResult = try {
        if (status.sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            result(
                WipeOutcome.NOT_APPLICABLE,
                AppText.text("wipe_legacy_not_available"),
            )
        } else if (!status.isAdminActive) {
            result(WipeOutcome.NOT_APPLICABLE, AppText.text("wipe_admin_not_active"))
        } else {
            wipeApi.wipeData(WipeFlags.legacy(status.sdkInt))
            result(WipeOutcome.ACCEPTED, AppText.text("wipe_full_accepted"))
        }
    } catch (e: Throwable) {
        result(
            WipeOutcome.FAILED,
            wipeFailureMessage(e, AppText.text("wipe_legacy_failed")),
        )
    }

    private fun isAvailable(): Boolean =
        status.sdkInt < Build.VERSION_CODES.UPSIDE_DOWN_CAKE && status.isAdminActive

    private fun result(outcome: WipeOutcome, message: String?): WipeAttemptResult =
        WipeAttemptResult(
            backendId = id,
            capability = capability,
            outcome = outcome,
            message = message,
        )

    companion object {
        const val ID = "legacy_admin"

        fun create(ctx: Context): LegacyAdminWipeBackend = LegacyAdminWipeBackend(
            status = AndroidLegacyAdminStatus(ctx),
            wipeApi = AndroidLegacyAdminWipeApi(ctx),
        )
    }
}

private class AndroidLegacyAdminStatus(private val ctx: Context) : LegacyAdminStatus {
    private val dpm: DevicePolicyManager? by lazy {
        runCatching { ctx.getSystemService(DevicePolicyManager::class.java) }.getOrNull()
    }
    private val adminComponent: ComponentName by lazy {
        ComponentName(ctx, DeviceAdminReceiver::class.java)
    }

    override val sdkInt: Int
        get() = Build.VERSION.SDK_INT

    override val isAdminActive: Boolean
        get() = dpm?.isAdminActive(adminComponent) == true
}

private class AndroidLegacyAdminWipeApi(private val ctx: Context) : LegacyAdminWipeApi {
    @Suppress("DEPRECATION")
    override fun wipeData(flags: Int) {
        val dpm = ctx.getSystemService(DevicePolicyManager::class.java)
            ?: throw IllegalStateException("DevicePolicyManager is unavailable")
        dpm.wipeData(flags)
    }
}
