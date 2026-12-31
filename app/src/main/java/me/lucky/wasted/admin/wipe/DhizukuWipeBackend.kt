package me.lucky.wasted.admin.wipe

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder

import com.rosan.dhizuku.api.Dhizuku
import com.rosan.dhizuku.api.DhizukuRequestPermissionListener

import me.lucky.wasted.Preferences
import me.lucky.wasted.admin.privilege.DpmBinderReflection
import me.lucky.wasted.admin.privilege.HiddenApiExemptionFailedException
import me.lucky.wasted.admin.privilege.HiddenApiExemptionUnsupportedException
import me.lucky.wasted.admin.privilege.HiddenApiExemptions
import me.lucky.wasted.i18n.AppText

interface DhizukuStatus {
    val sdkInt: Int
    val isReady: Boolean
}

interface DhizukuWipeApi {
    fun wipeDevice(flags: Int)
    fun wipeData(flags: Int, reason: String)
    fun wipeData(flags: Int)
}

/**
 * Client-only Dhizuku full-reset backend.
 *
 * Readiness is non-prompting: `Dhizuku.init(ctx)` and `isPermissionGranted()` must already
 * succeed; otherwise the backend is NOT_APPLICABLE with zero binder wipe calls. There is no
 * Dhizuku server mode and no permission request from the wipe path.
 */
class DhizukuWipeBackend(
    private val status: DhizukuStatus,
    private val wipeApi: DhizukuWipeApi,
    private val isWipeEmbeddedSimEnabled: () -> Boolean = { false },
) : WipeBackend {
    override val id: String = ID
    override val capability: WipeCapability = WipeCapability.FULL_RESET

    override fun readiness(): WipeAvailability = try {
        if (status.isReady) WipeAvailability.READY else WipeAvailability.UNAVAILABLE
    } catch (_: Throwable) {
        WipeAvailability.UNAVAILABLE
    }

    override fun attempt(): WipeAttemptResult {
        val ready = try {
            status.isReady
        } catch (_: Throwable) {
            false
        }
        if (!ready) {
            return result(
                WipeOutcome.NOT_APPLICABLE,
                AppText.text("wipe_dhizuku_unavailable"),
            )
        }
        return try {
            val sdkInt = status.sdkInt
            when {
                sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
                    wipeApi.wipeDevice(
                        WipeFlags.wipeDevice(sdkInt, isWipeEmbeddedSimEnabled()),
                    )
                }
                sdkInt >= Build.VERSION_CODES.P -> {
                    wipeApi.wipeData(WipeFlags.legacy(sdkInt), WIPE_REASON)
                }
                else -> {
                    wipeApi.wipeData(WipeFlags.legacy(sdkInt))
                }
            }
            result(WipeOutcome.ACCEPTED, AppText.text("wipe_full_accepted_dhizuku"))
        } catch (e: Throwable) {
            result(
                WipeOutcome.FAILED,
                wipeFailureMessage(e, AppText.text("wipe_dhizuku_failed")),
            )
        }
    }

    private fun result(outcome: WipeOutcome, message: String): WipeAttemptResult =
        WipeAttemptResult(
            backendId = id,
            capability = capability,
            outcome = outcome,
            message = message,
        )

    companion object {
        const val ID = "dhizuku"
        val WIPE_REASON: String
            get() = AppText.text("wipe_reason_dhizuku")

        fun create(ctx: Context): DhizukuWipeBackend {
            val prefs by lazy { Preferences.new(ctx) }
            return DhizukuWipeBackend(
                status = AndroidDhizukuStatus(ctx),
                wipeApi = AndroidDhizukuWipeApi(ctx),
                isWipeEmbeddedSimEnabled = { prefs.isWipeEmbeddedSim },
            )
        }
    }
}

/** Explicit setup UI helper for Dhizuku. Never invoked by the wipe path or readiness checks. */
object DhizukuSetup {
    enum class Status {
        READY,
        PERMISSION_MISSING,
        NOT_AVAILABLE,
        UNSUPPORTED,
    }

    fun status(ctx: Context): Status {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return Status.UNSUPPORTED
        return try {
            when {
                !Dhizuku.init(ctx) -> Status.NOT_AVAILABLE
                Dhizuku.isPermissionGranted() -> Status.READY
                else -> Status.PERMISSION_MISSING
            }
        } catch (_: Throwable) {
            Status.NOT_AVAILABLE
        }
    }

    /** Explicit UI action only: opens the Dhizuku permission flow. */
    fun requestPermission(ctx: Context, onResult: (Boolean) -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            onResult(false)
            return
        }
        try {
            if (!Dhizuku.init(ctx)) {
                onResult(false)
                return
            }
            if (Dhizuku.isPermissionGranted()) {
                onResult(true)
                return
            }
            Dhizuku.requestPermission(
                object : DhizukuRequestPermissionListener() {
                    override fun onRequestPermission(grantResult: Int) {
                        onResult(grantResult == PackageManager.PERMISSION_GRANTED)
                    }
                },
            )
        } catch (_: Throwable) {
            onResult(false)
        }
    }
}

private class AndroidDhizukuStatus(private val ctx: Context) : DhizukuStatus {
    override val sdkInt: Int
        get() = Build.VERSION.SDK_INT

    override val isReady: Boolean
        get() = try {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                Dhizuku.init(ctx) &&
                Dhizuku.isPermissionGranted()
        } catch (_: Throwable) {
            false
        }
}

internal object DhizukuOwnerDpmFactory {
    fun create(
        sdkInt: Int,
        exemptionProvider: () -> HiddenApiExemptions.Result,
        ownerManagerProvider: () -> DevicePolicyManager?,
        wrapBinder: (IBinder) -> IBinder?,
    ): DevicePolicyManager {
        if (sdkInt < Build.VERSION_CODES.O) {
            throw UnsupportedOperationException("Dhizuku requires Android 8.0+")
        }
        when (val exemption = exemptionProvider()) {
            HiddenApiExemptions.Result.Applied,
            HiddenApiExemptions.Result.NotRequired,
            -> Unit
            is HiddenApiExemptions.Result.Unsupported ->
                throw HiddenApiExemptionUnsupportedException(exemption.reason)
            is HiddenApiExemptions.Result.Failed ->
                throw HiddenApiExemptionFailedException(exemption.reason)
        }
        val manager = ownerManagerProvider()
            ?: throw IllegalStateException("DevicePolicyManager is unavailable")
        DpmBinderReflection.replaceService(
            manager = manager,
            managerClass = DevicePolicyManager::class.java,
            interfaceClassName = DpmBinderReflection.DEVICE_POLICY_INTERFACE,
            wrapBinder = { raw ->
                wrapBinder(raw)
                    ?: throw IllegalStateException("Dhizuku binder wrapper failed")
            },
        ) ?: throw IllegalStateException("DevicePolicyManager proxy is unavailable")
        return manager
    }
}

private class AndroidDhizukuWipeApi(private val ctx: Context) : DhizukuWipeApi {
    private val appContext = ctx.applicationContext ?: ctx
    private val wrappedDpm: DevicePolicyManager by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        createWrappedOwnerDpm()
    }

    override fun wipeDevice(flags: Int) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            throw UnsupportedOperationException("wipeDevice requires Android 14+")
        }
        wrappedDpm.wipeDevice(flags)
    }

    override fun wipeData(flags: Int, reason: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            throw UnsupportedOperationException("wipeData(flags, reason) requires Android 9+")
        }
        wrappedDpm.wipeData(flags, reason)
    }

    @Suppress("DEPRECATION")
    override fun wipeData(flags: Int) {
        wrappedDpm.wipeData(flags)
    }

    private fun createWrappedOwnerDpm(): DevicePolicyManager {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            throw UnsupportedOperationException("Dhizuku requires Android 8.0+")
        }
        return DhizukuOwnerDpmFactory.create(
            sdkInt = Build.VERSION.SDK_INT,
            exemptionProvider = { HiddenApiExemptions.ensureAdminExemptions() },
            ownerManagerProvider = {
                val owner: ComponentName? = Dhizuku.getOwnerComponent()
                val resolvedOwner = owner
                    ?: throw IllegalStateException("Dhizuku owner component is unavailable")
                val ownerContext = appContext.createPackageContext(
                    resolvedOwner.packageName,
                    Context.CONTEXT_IGNORE_SECURITY,
                )
                ownerContext.getSystemService(DevicePolicyManager::class.java)
            },
            wrapBinder = { raw -> Dhizuku.binderWrapper(raw) },
        )
    }
}
