package me.lucky.wasted.shizuku

import me.lucky.wasted.admin.privilege.ShellReadiness

/**
 * Pure non-prompting readiness resolver for the Shizuku transport.
 *
 * [resolve] only inspects the supplied checks in order (running, permission, shell connection)
 * and never requests permission, binds the user service, or executes a command. Any exception is
 * mapped to [ShellReadiness.UNAVAILABLE] so a dead binder cannot crash status/readiness callers.
 */
object ShizukuReadiness {
    fun resolve(
        isRunning: () -> Boolean,
        hasPermission: () -> Boolean,
        isConnected: () -> Boolean,
    ): ShellReadiness = try {
        when {
            !isRunning() -> ShellReadiness.SHIZUKU_NOT_RUNNING
            !hasPermission() -> ShellReadiness.SHIZUKU_PERMISSION_MISSING
            !isConnected() -> ShellReadiness.SHELL_NOT_CONNECTED
            else -> ShellReadiness.READY
        }
    } catch (_: Throwable) {
        ShellReadiness.UNAVAILABLE
    }
}
