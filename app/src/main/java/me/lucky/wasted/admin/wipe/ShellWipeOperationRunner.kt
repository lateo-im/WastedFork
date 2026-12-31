package me.lucky.wasted.admin.wipe

import me.lucky.wasted.admin.privilege.ShellResult
import me.lucky.wasted.admin.privilege.WipeShellCommands
import me.lucky.wasted.i18n.AppText

internal data class ShellWipeSummary(
    val succeeded: Int,
    val errors: List<String>,
) {
    val errorSummary: String
        get() = errors.joinToString("; ")
}

/**
 * Shared bounded best-effort command sequence for the ADB/Shizuku and root backends:
 * awaited TRIM, per-user/package `pm clear`, and (for root) bounded external storage deletion.
 *
 * Every operation uses an argv list with a timeout; failures are recorded and never stop later
 * operations. Enumeration commands are not counted as successful destructive work.
 */
internal class ShellWipeOperationRunner(
    private val ownPackageName: String,
    private val currentUserId: Int,
    private val sdkInt: Int,
    private val includeExternalStorage: Boolean,
) {
    fun run(execute: (List<String>, Long) -> ShellResult): ShellWipeSummary {
        val errors = mutableListOf<String>()
        var succeeded = 0

        fun runCommand(
            argv: List<String>,
            label: String,
            timeoutMs: Long,
            countsAsWork: Boolean,
        ): ShellResult? = try {
            val result = execute(argv, timeoutMs)
            if (result.isSuccess) {
                if (countsAsWork) succeeded++
            } else {
                val diagnostic = result.diagnostic.ifBlank {
                    AppText.text("shell_op_command_failed")
                }
                errors += AppText.text("shell_op_failed", label, diagnostic)
            }
            result
        } catch (e: Throwable) {
            errors += AppText.text("shell_op_failed", label, e.describe())
            null
        }

        runCommand(
            argv = WipeShellCommands.trim(),
            label = "TRIM",
            timeoutMs = WipeShellCommands.TRIM_TIMEOUT_MS,
            countsAsWork = true,
        )

        val usersResult = runCommand(
            argv = WipeShellCommands.listUsers(),
            label = AppText.text("shell_op_list_users"),
            timeoutMs = WipeShellCommands.LIST_TIMEOUT_MS,
            countsAsWork = false,
        )
        val parsedUsers = usersResult
            ?.takeIf { it.isSuccess }
            ?.let { WipeShellCommands.parseUserIds(it.stdout) }
            .orEmpty()
        val users = parsedUsers.ifEmpty { listOf(currentUserId) }

        for (userId in users) {
            val packagesResult = runCommand(
                argv = WipeShellCommands.listPackages(userId),
                label = AppText.text("shell_op_list_packages", userId),
                timeoutMs = WipeShellCommands.LIST_TIMEOUT_MS,
                countsAsWork = false,
            )
            val packages = packagesResult
                ?.takeIf { it.isSuccess }
                ?.let { WipeShellCommands.parsePackageNames(it.stdout) }
                .orEmpty()
                .filter { it != ownPackageName }
            for (packageName in packages) {
                runCommand(
                    argv = WipeShellCommands.clearPackage(userId, packageName),
                    label = AppText.text("shell_op_clear_package", packageName, userId),
                    timeoutMs = WipeShellCommands.CLEAR_TIMEOUT_MS,
                    countsAsWork = true,
                )
            }
            if (includeExternalStorage) {
                runCommand(
                    argv = WipeShellCommands.deleteExternalStorage(userId, sdkInt),
                    label = AppText.text("shell_op_external_storage", userId),
                    timeoutMs = WipeShellCommands.EXTERNAL_STORAGE_TIMEOUT_MS,
                    countsAsWork = true,
                )
            }
        }

        return ShellWipeSummary(succeeded = succeeded, errors = errors.toList())
    }
}

private fun Throwable.describe(): String =
    message?.trim()?.takeIf { it.isNotEmpty() } ?: javaClass.simpleName
