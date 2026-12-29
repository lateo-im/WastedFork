package me.lucky.wasted.admin.privilege

import android.os.Build

import org.lsposed.hiddenapibypass.HiddenApiBypass

/**
 * Isolated hidden-API exemptions used by the Dhizuku and Device Owner DPM binder bridges.
 *
 * The bridges reflect on `android.app.admin.DevicePolicyManager.mService`, the
 * `android.app.admin.IDevicePolicyManager` interface, and the nested
 * `IDevicePolicyManager$Stub`/`$Stub$Proxy` classes. A package-scoped prefix is used so nested
 * binder classes are covered too (an exact `...;` class prefix does not match `$Stub`).
 *
 * Exemptions are only marked applied after [HiddenApiBypass.addHiddenApiExemptions] reports
 * success; a false result or throwable leaves the controller unapplied and surfaces an explicit
 * [Result.Failed]/[Result.Unsupported] to the bridge. Any failure is never silently treated as
 * applied.
 */
internal object HiddenApiExemptions {
    sealed class Result {
        /** Android below 9 does not enforce hidden-API restrictions; nothing to apply. */
        data object NotRequired : Result()

        /** Exemptions were accepted by the platform. */
        data object Applied : Result()

        /** The exemption mechanism itself is unavailable on this runtime. */
        data class Unsupported(val reason: String) : Result()

        /** Applying exemptions failed; the platform rejected or threw. */
        data class Failed(val reason: String) : Result()
    }

    fun interface Applier {
        /** Returns true only when the platform accepted all [prefixes]. */
        fun apply(prefixes: List<String>): Boolean
    }

    const val ADMIN_PACKAGE = "android.app.admin"

    /** `Landroid/app/admin/` covers DPM, the DPM interface, and nested `$Stub`/`$Stub$Proxy`. */
    fun packageScopePrefix(packageName: String): String =
        "L${packageName.replace('.', '/')}/"

    val ADMIN_PREFIXES: List<String> = listOf(packageScopePrefix(ADMIN_PACKAGE))

    /** Pure prefix check mirroring HiddenApiBypass signature-prefix matching. */
    internal fun coversClass(prefixes: List<String>, className: String): Boolean {
        val descriptor = "L${className.replace('.', '/')};"
        return prefixes.any { descriptor.startsWith(it) }
    }

    class Controller(
        private val sdkInt: Int,
        private val applier: Applier,
    ) {
        @Volatile
        private var applied = false

        fun ensureAdminExemptions(): Result {
            if (sdkInt < Build.VERSION_CODES.P) return Result.NotRequired
            if (applied) return Result.Applied
            synchronized(this) {
                if (applied) return Result.Applied
                val result = try {
                    if (applier.apply(ADMIN_PREFIXES)) {
                        Result.Applied
                    } else {
                        Result.Failed("addHiddenApiExemptions returned false")
                    }
                } catch (e: NoClassDefFoundError) {
                    Result.Unsupported(e.describe())
                } catch (e: NoSuchMethodError) {
                    Result.Unsupported(e.describe())
                } catch (t: Throwable) {
                    Result.Failed(t.describe())
                }
                if (result is Result.Applied) applied = true
                return result
            }
        }
    }

    private val production: Controller by lazy {
        Controller(
            sdkInt = Build.VERSION.SDK_INT,
            applier = Applier { prefixes ->
                HiddenApiBypass.addHiddenApiExemptions(*prefixes.toTypedArray())
            },
        )
    }

    fun ensureAdminExemptions(): Result = production.ensureAdminExemptions()

    private fun Throwable.describe(): String =
        message?.trim()?.takeIf { it.isNotEmpty() } ?: javaClass.simpleName
}

internal class HiddenApiExemptionUnsupportedException(reason: String) :
    UnsupportedOperationException("Hidden API exemption unsupported: $reason")

internal class HiddenApiExemptionFailedException(reason: String) :
    IllegalStateException("Hidden API exemption failed: $reason")
