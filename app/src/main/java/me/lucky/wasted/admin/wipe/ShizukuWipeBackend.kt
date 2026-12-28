package me.lucky.wasted.admin.wipe

import android.content.Context
import android.content.pm.ApplicationInfo

import me.lucky.wasted.Application as WastedApp
import me.lucky.wasted.shizuku.ShizukuManager

data class ShizukuCommandResult(
    val success: Boolean,
    val message: String? = null,
)

interface ShizukuPort {
    fun isRunning(): Boolean
    fun hasPermission(): Boolean
    fun isShellConnected(): Boolean
    fun userPackages(): List<String>
    fun execute(command: String): ShizukuCommandResult
}

/**
 * Best-effort ADB/Shizuku backend.
 *
 * It self-checks Shizuku status at attempt time and never reports silent success: unavailable
 * Shizuku returns NOT_APPLICABLE without shell calls, and command failures are surfaced as
 * FAILED or as partial errors in COMPLETED.
 */
class ShizukuWipeBackend(
    private val port: ShizukuPort,
) : WipeBackend {
    override val id: String = ID
    override val capability: WipeCapability = WipeCapability.BEST_EFFORT

    override fun readiness(): WipeAvailability = try {
        if (isAvailable()) WipeAvailability.READY else WipeAvailability.UNAVAILABLE
    } catch (_: Throwable) {
        WipeAvailability.UNAVAILABLE
    }

    override fun attempt(): WipeAttemptResult {
        val available = try {
            isAvailable()
        } catch (_: Throwable) {
            false
        }
        if (!available) {
            return WipeAttemptResult(
                backendId = id,
                capability = capability,
                outcome = WipeOutcome.NOT_APPLICABLE,
                message = "Shizuku is not running, permitted, or connected",
            )
        }

        val errors = mutableListOf<String>()
        var succeeded = 0

        if (runCommand("sm fstrim", "TRIM", errors)) succeeded++

        val packages = try {
            port.userPackages().filter { it.isNotBlank() }
        } catch (e: Throwable) {
            errors += "package enumeration failed: ${describe(e)}"
            emptyList()
        }
        for (packageName in packages) {
            if (runCommand("pm clear $packageName", "clear $packageName", errors)) succeeded++
        }

        val errorSummary = errors.joinToString("; ")
        return if (succeeded > 0) {
            WipeAttemptResult(
                backendId = id,
                capability = capability,
                outcome = WipeOutcome.COMPLETED,
                message = if (errorSummary.isEmpty()) {
                    "Shizuku best-effort wipe completed"
                } else {
                    "Shizuku best-effort wipe completed with errors: $errorSummary"
                },
            )
        } else {
            WipeAttemptResult(
                backendId = id,
                capability = capability,
                outcome = WipeOutcome.FAILED,
                message = if (errorSummary.isEmpty()) {
                    "Shizuku best-effort wipe failed"
                } else {
                    "Shizuku best-effort wipe failed: $errorSummary"
                },
            )
        }
    }

    private fun isAvailable(): Boolean =
        port.isRunning() && port.hasPermission() && port.isShellConnected()

    private fun runCommand(command: String, label: String, errors: MutableList<String>): Boolean =
        try {
            val result = port.execute(command)
            if (result.success) {
                true
            } else {
                val detail = result.message?.trim()?.takeIf { it.isNotEmpty() }
                errors += if (detail == null) "$label failed" else "$label failed: $detail"
                false
            }
        } catch (e: Throwable) {
            errors += "$label failed: ${describe(e)}"
            false
        }

    private fun describe(error: Throwable): String =
        error.message?.trim()?.takeIf { it.isNotEmpty() } ?: error.javaClass.simpleName

    companion object {
        const val ID = "shizuku"

        fun create(ctx: Context): ShizukuWipeBackend =
            ShizukuWipeBackend(AndroidShizukuPort(ctx))
    }
}

private class AndroidShizukuPort(private val ctx: Context) : ShizukuPort {
    private fun manager(): ShizukuManager? = runCatching<ShizukuManager?> {
        if (ctx.applicationContext is WastedApp) WastedApp.shizuku else null
    }.getOrNull()

    override fun isRunning(): Boolean = manager()?.isRunning() == true
    override fun hasPermission(): Boolean = manager()?.hasPermission() == true
    override fun isShellConnected(): Boolean = manager()?.isConnected() == true

    override fun userPackages(): List<String> {
        val packages = ctx.packageManager.getInstalledPackages(0)
        return packages.filter { pkg ->
            val flags = pkg.applicationInfo?.flags ?: 0
            (flags and ApplicationInfo.FLAG_SYSTEM) == 0 && pkg.packageName != ctx.packageName
        }.map { it.packageName }
    }

    override fun execute(command: String): ShizukuCommandResult {
        val manager = manager() ?: return ShizukuCommandResult(false, "Shizuku manager unavailable")
        val result = manager.execute(commandArgv(command))
        if (!result.isProcessSuccess) {
            return ShizukuCommandResult(false, result.diagnostic.take(DETAIL_LIMIT))
        }
        if (!result.isSuccess) {
            return ShizukuCommandResult(false, result.diagnostic.take(DETAIL_LIMIT))
        }
        if (command.startsWith("pm clear ") &&
            !result.stdout.contains("Success", ignoreCase = true)
        ) {
            val detail = result.stdout.trim().ifBlank {
                result.stderr.trim().ifBlank { "pm clear reported failure" }
            }
            return ShizukuCommandResult(false, detail.take(DETAIL_LIMIT))
        }
        return ShizukuCommandResult(true)
    }

    /**
     * Converts the small fixed command vocabulary emitted by [ShizukuWipeBackend] into an argv
     * list. The shell itself never receives a command string, so arguments are never
     * interpreted by a shell.
     */
    private fun commandArgv(command: String): List<String> = when {
        command == "sm fstrim" -> listOf("sm", "fstrim")
        command.startsWith("pm clear ") -> listOf(
            "pm",
            "clear",
            command.removePrefix("pm clear ").trim(),
        )
        else -> command.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    }

    companion object {
        private const val DETAIL_LIMIT = 200
    }
}
