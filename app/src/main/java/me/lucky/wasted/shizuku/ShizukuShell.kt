package me.lucky.wasted.shizuku

import me.lucky.wasted.IRemoteShell
import me.lucky.wasted.admin.privilege.ShellProcessRunner
import me.lucky.wasted.admin.privilege.ShellResult

/**
 * UserService that runs inside the Shizuku (ADB-level) process.
 * Commands executed here have ADB shell privileges — no root required.
 * Shizuku starts this class in its own process (:shizuku) via bindUserService().
 */
class ShizukuShell : IRemoteShell.Stub() {

    override fun execute(argv: Array<out String>?, timeoutMs: Long): ShellResult {
        if (argv == null) {
            return ShellResult(
                exitCode = null,
                processError = "No command arguments supplied",
            )
        }
        return ShellProcessRunner.run(argv.toList(), timeoutMs)
    }
}
