package me.lucky.wasted.admin.wipe

import android.content.Context

/**
 * Ordered production backend registry.
 *
 * Backends are fully constructed before execution begins so deleting app data in the final
 * ManualWipeBackend cannot prevent earlier or later backend construction/invocation.
 */
object WipeBackends {
    /** Canonical composition order (Milestone C and later). */
    val ORDER: List<String> = listOf(
        DeviceOwnerWipeBackend.ID,
        LegacyAdminWipeBackend.ID,
        DhizukuWipeBackend.ID,
        RootWipeBackend.ID,
        ShizukuWipeBackend.ID,
        ManualWipeBackend.ID,
    )

    fun create(ctx: Context): List<WipeBackend> = listOf(
        DeviceOwnerWipeBackend.create(ctx),
        LegacyAdminWipeBackend.create(ctx),
        DhizukuWipeBackend.create(ctx),
        RootWipeBackend.create(ctx),
        ShizukuWipeBackend.create(ctx),
        ManualWipeBackend.create(ctx),
    )
}
