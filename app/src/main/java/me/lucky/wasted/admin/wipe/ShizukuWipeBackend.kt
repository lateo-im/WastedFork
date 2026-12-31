package me.lucky.wasted.admin.wipe

import android.content.Context
import android.os.Build

import me.lucky.wasted.Application as WastedApp
import me.lucky.wasted.admin.privilege.PrivilegedShell
import me.lucky.wasted.admin.privilege.ShellReadiness
import me.lucky.wasted.admin.privilege.ShellResult
import me.lucky.wasted.admin.privilege.WipeShellCommands
import me.lucky.wasted.i18n.AppText
import me.lucky.wasted.shizuku.ShizukuManager

/**
 * Best-effort ADB/Shizuku backend.
 *
 * Uses the structured [PrivilegedShell] contract: readiness never prompts, unavailable
 * Shizuku returns NOT_APPLICABLE with zero commands, TRIM is awaited (no background `&`),
 * and commands are argv-safe with explicit exit codes and timeouts. Individual failures are
 * reported and never stop later packages.
 */
class ShizukuWipeBackend(
    private val shell: PrivilegedShell,
    private val ownPackageName: String = "",
    private val currentUserId: Int = 0,
    private val sdkInt: Int = Build.VERSION.SDK_INT,
) : WipeBackend {
    override val id: String = ID
    override val capability: WipeCapability = WipeCapability.BEST_EFFORT

    override fun readiness(): WipeAvailability = try {
        if (shell.readiness() == ShellReadiness.READY) {
            WipeAvailability.READY
        } else {
            WipeAvailability.UNAVAILABLE
        }
    } catch (_: Throwable) {
        WipeAvailability.UNAVAILABLE
    }

    override fun attempt(): WipeAttemptResult {
        val available = try {
            shell.readiness() == ShellReadiness.READY
        } catch (_: Throwable) {
            false
        }
        if (!available) {
            return result(
                WipeOutcome.NOT_APPLICABLE,
                AppText.text("wipe_shizuku_unavailable"),
            )
        }

        val runner = ShellWipeOperationRunner(
            ownPackageName = ownPackageName,
            currentUserId = currentUserId,
            sdkInt = sdkInt,
            includeExternalStorage = false,
        )
        val summary = runner.run { argv, timeoutMs -> shell.execute(argv, timeoutMs) }
        val errorSummary = summary.errorSummary
        return if (summary.succeeded > 0) {
            result(
                WipeOutcome.COMPLETED,
                if (errorSummary.isEmpty()) {
                    AppText.text("wipe_shizuku_completed")
                } else {
                    AppText.text("wipe_shizuku_completed_errors", errorSummary)
                },
            )
        } else {
            result(
                WipeOutcome.FAILED,
                if (errorSummary.isEmpty()) {
                    AppText.text("wipe_shizuku_failed")
                } else {
                    AppText.text("wipe_shizuku_failed_errors", errorSummary)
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
        const val ID = "shizuku"

        fun create(ctx: Context): ShizukuWipeBackend {
            val appContext = ctx.applicationContext ?: ctx
            val shizuku = runCatching<ShizukuManager?> {
                if (appContext is WastedApp) WastedApp.shizuku else null
            }.getOrNull()
            return ShizukuWipeBackend(
                shell = shizuku ?: UnavailableShell,
                ownPackageName = ctx.packageName,
                currentUserId = WipeShellCommands.currentUserId(),
                sdkInt = Build.VERSION.SDK_INT,
            )
        }
    }
}

private object UnavailableShell : PrivilegedShell {
    override fun readiness(): ShellReadiness = ShellReadiness.UNAVAILABLE

    override fun execute(argv: List<String>, timeoutMs: Long): ShellResult =
        ShellResult(exitCode = null, processError = AppText.text("shizuku_shell_unavailable"))
}
