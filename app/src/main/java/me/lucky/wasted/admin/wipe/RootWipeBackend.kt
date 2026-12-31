package me.lucky.wasted.admin.wipe

import android.content.Context
import android.os.Build

import me.lucky.wasted.admin.privilege.RootPort
import me.lucky.wasted.admin.privilege.RootReadiness
import me.lucky.wasted.admin.privilege.RootShellClient
import me.lucky.wasted.admin.privilege.WipeShellCommands
import me.lucky.wasted.i18n.AppText

/**
 * Best-effort root backend.
 *
 * Readiness and attempt both use the non-prompting root grant check in the port; an
 * ungranted root returns NOT_APPLICABLE with zero calls. A root service that is not UID 0
 * is rejected as FAILED. The operation set is bounded to app data/cache clears, external
 * storage deletion, and awaited TRIM; no partition/recovery/bootloader/FRP commands exist.
 */
class RootWipeBackend(
    private val port: RootPort,
    private val ownPackageName: String = "",
    private val currentUserId: Int = 0,
    private val sdkInt: Int = Build.VERSION.SDK_INT,
) : WipeBackend {
    override val id: String = ID
    override val capability: WipeCapability = WipeCapability.BEST_EFFORT

    override fun readiness(): WipeAvailability = try {
        if (port.rootReadiness() == RootReadiness.READY) {
            WipeAvailability.READY
        } else {
            WipeAvailability.UNAVAILABLE
        }
    } catch (_: Throwable) {
        WipeAvailability.UNAVAILABLE
    }

    override fun attempt(): WipeAttemptResult = try {
        val readiness = try {
            port.rootReadiness()
        } catch (e: Throwable) {
            return result(
                WipeOutcome.NOT_APPLICABLE,
                AppText.text("wipe_root_readiness_failed", e.describe()),
            )
        }
        when (readiness) {
            RootReadiness.NOT_GRANTED -> result(
                WipeOutcome.NOT_APPLICABLE,
                AppText.text("wipe_root_not_granted"),
            )
            RootReadiness.NOT_ROOT -> result(
                WipeOutcome.FAILED,
                AppText.text("wipe_root_not_uid0"),
            )
            RootReadiness.UNAVAILABLE -> result(
                WipeOutcome.FAILED,
                AppText.text("wipe_root_unavailable"),
            )
            RootReadiness.READY -> runOperations()
        }
    } catch (e: Throwable) {
        result(WipeOutcome.FAILED, AppText.text("wipe_root_failed", e.describe()))
    }

    private fun runOperations(): WipeAttemptResult {
        val runner = ShellWipeOperationRunner(
            ownPackageName = ownPackageName,
            currentUserId = currentUserId,
            sdkInt = sdkInt,
            includeExternalStorage = true,
        )
        val summary = try {
            runner.run { argv, timeoutMs -> port.execute(argv, timeoutMs) }
        } finally {
            try {
                port.close()
            } catch (_: Throwable) {
            }
        }
        val errorSummary = summary.errorSummary
        return if (summary.succeeded > 0) {
            result(
                WipeOutcome.COMPLETED,
                if (errorSummary.isEmpty()) {
                    AppText.text("wipe_root_completed")
                } else {
                    AppText.text("wipe_root_completed_errors", errorSummary)
                },
            )
        } else {
            result(
                WipeOutcome.FAILED,
                if (errorSummary.isEmpty()) {
                    AppText.text("wipe_root_failed_plain")
                } else {
                    AppText.text("wipe_root_failed_errors", errorSummary)
                },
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
        const val ID = "root"

        fun create(ctx: Context): RootWipeBackend = RootWipeBackend(
            port = RootShellClient(ctx),
            ownPackageName = ctx.packageName,
            currentUserId = WipeShellCommands.currentUserId(),
            sdkInt = Build.VERSION.SDK_INT,
        )
    }
}

private fun Throwable.describe(): String =
    message?.trim()?.takeIf { it.isNotEmpty() } ?: javaClass.simpleName
