package me.lucky.wasted.admin.wipe

import android.content.Context
import android.os.Build
import android.os.Environment

import me.lucky.wasted.admin.DeviceAdminManager

interface ManualWipePort {
    fun hasExternalStoragePermission(): Boolean
    fun deleteExternalFiles(): Boolean
    fun deleteOwnAppData(): Boolean
    fun deleteOwnCache(): Boolean
}

/**
 * Best-effort cleanup that needs no privilege for own app data.
 * External public files are deleted first when storage permission is present; own data and cache
 * are deleted last. Individual step failures never abort the remaining steps.
 */
class ManualWipeBackend(
    private val port: ManualWipePort,
) : WipeBackend {
    override val id: String = ID
    override val capability: WipeCapability = WipeCapability.BEST_EFFORT

    override fun readiness(): WipeAvailability = WipeAvailability.READY

    override fun attempt(): WipeAttemptResult {
        val errors = mutableListOf<String>()
        var succeeded = 0

        val externalPermitted = try {
            port.hasExternalStoragePermission()
        } catch (e: Throwable) {
            errors += "storage permission check failed: ${describe(e)}"
            false
        }

        if (externalPermitted) {
            if (runDeletion("external storage files", errors) { port.deleteExternalFiles() }) {
                succeeded++
            }
        }
        if (runDeletion("own app data", errors) { port.deleteOwnAppData() }) {
            succeeded++
        }
        if (runDeletion("own cache", errors) { port.deleteOwnCache() }) {
            succeeded++
        }

        val errorSummary = errors.joinToString("; ")
        return if (succeeded > 0) {
            WipeAttemptResult(
                backendId = id,
                capability = capability,
                outcome = WipeOutcome.COMPLETED,
                message = if (errorSummary.isEmpty()) {
                    "Manual cleanup completed"
                } else {
                    "Manual cleanup completed with errors: $errorSummary"
                },
            )
        } else {
            WipeAttemptResult(
                backendId = id,
                capability = capability,
                outcome = WipeOutcome.FAILED,
                message = if (errorSummary.isEmpty()) {
                    "Manual cleanup failed"
                } else {
                    "Manual cleanup failed: $errorSummary"
                },
            )
        }
    }

    private fun runDeletion(
        label: String,
        errors: MutableList<String>,
        delete: () -> Boolean,
    ): Boolean = try {
        val ok = delete()
        if (!ok) errors += "$label deletion failed"
        ok
    } catch (e: Throwable) {
        errors += "$label deletion failed: ${describe(e)}"
        false
    }

    private fun describe(error: Throwable): String =
        error.message?.trim()?.takeIf { it.isNotEmpty() } ?: error.javaClass.simpleName

    companion object {
        const val ID = "manual"

        fun create(ctx: Context): ManualWipeBackend =
            ManualWipeBackend(AndroidManualWipePort(ctx))
    }
}

private class AndroidManualWipePort(private val ctx: Context) : ManualWipePort {
    private val admin by lazy { DeviceAdminManager(ctx) }

    override fun hasExternalStoragePermission(): Boolean =
        admin.hasManageExternalStoragePermission()

    override fun deleteExternalFiles(): Boolean {
        val dirs = mutableListOf(
            Environment.DIRECTORY_DOWNLOADS,
            Environment.DIRECTORY_DCIM,
            Environment.DIRECTORY_DOCUMENTS,
            Environment.DIRECTORY_PICTURES,
            Environment.DIRECTORY_MOVIES,
            Environment.DIRECTORY_MUSIC,
            Environment.DIRECTORY_ALARMS,
            Environment.DIRECTORY_NOTIFICATIONS,
            Environment.DIRECTORY_PODCASTS,
            Environment.DIRECTORY_RINGTONES,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            dirs.add(Environment.DIRECTORY_SCREENSHOTS)
        }

        var allDeleted = true
        for (dirName in dirs) {
            try {
                val dir = Environment.getExternalStoragePublicDirectory(dirName)
                if (dir.exists() && !dir.deleteRecursively()) allDeleted = false
            } catch (_: Exception) {
                allDeleted = false
            }
        }
        try {
            Environment.getExternalStorageDirectory()?.listFiles()?.forEach { child ->
                if (child.isDirectory && dirs.none { child.name.equals(it, ignoreCase = true) }) {
                    if (!child.deleteRecursively()) allDeleted = false
                }
            }
        } catch (_: Exception) {
            allDeleted = false
        }
        return allDeleted
    }

    override fun deleteOwnAppData(): Boolean = try {
        ctx.dataDir.deleteRecursively()
    } catch (_: Exception) {
        false
    }

    override fun deleteOwnCache(): Boolean = try {
        ctx.cacheDir.deleteRecursively()
    } catch (_: Exception) {
        false
    }
}
