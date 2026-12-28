package me.lucky.wasted.admin.wipe

import android.content.Context

/**
 * Ordered production backend registry.
 *
 * Backends are fully constructed before execution begins so deleting app data in the final
 * ManualWipeBackend cannot prevent earlier or later backend construction/invocation.
 */
object WipeBackends {
    fun create(ctx: Context): List<WipeBackend> = listOf(
        DeviceOwnerWipeBackend.create(ctx),
        LegacyAdminWipeBackend.create(ctx),
        ShizukuWipeBackend.create(ctx),
        ManualWipeBackend.create(ctx),
    )
}
