package me.lucky.wasted.admin.wipe

import android.content.Context
import android.os.Build
import android.os.Environment

import me.lucky.wasted.admin.DeviceAdminManager

enum class ManualWipeItemStatus {
    /** Entries inside the item were deleted. */
    CLEARED,

    /** The item directory exists but had no contents to delete. */
    EMPTY,

    /** The item directory does not exist (nothing to delete). */
    MISSING,

    /** The item was skipped because its permission was not granted. */
    SKIPPED,

    /** Some or all deletions failed; counts/detail describe the partial outcome. */
    FAILED,
}

data class ManualWipeItemResult(
    val item: String,
    val status: ManualWipeItemStatus,
    val deletedEntries: Int = 0,
    val failedEntries: Int = 0,
    val detail: String? = null,
)

data class ManualWipeResult(val items: List<ManualWipeItemResult>)

interface ManualWipePort {
    fun hasExternalStoragePermission(): Boolean
    fun deleteExternalFiles(): ManualWipeResult
    fun deleteOwnAppData(): ManualWipeResult
    fun deleteOwnCache(): ManualWipeResult
}

/**
 * Best-effort cleanup that needs no privilege for own app data.
 *
 * External public files are deleted first when storage permission is present; the contents of own
 * data and cache are deleted last. Individual item failures never abort the remaining items and
 * every returned item is reported truthfully in the attempt message.
 */
class ManualWipeBackend(
    private val port: ManualWipePort,
) : WipeBackend {
    override val id: String = ID
    override val capability: WipeCapability = WipeCapability.BEST_EFFORT

    override fun readiness(): WipeAvailability = WipeAvailability.READY

    override fun attempt(): WipeAttemptResult {
        val items = mutableListOf<ManualWipeItemResult>()

        val externalPermitted = try {
            port.hasExternalStoragePermission()
        } catch (e: Throwable) {
            items += ManualWipeItemResult(
                item = "external storage files",
                status = ManualWipeItemStatus.FAILED,
                detail = "storage permission check failed: ${describe(e)}",
            )
            false
        }

        if (externalPermitted) {
            items += runStep("external storage files") { port.deleteExternalFiles() }
        } else if (items.none { it.item == "external storage files" }) {
            items += ManualWipeItemResult(
                item = "external storage files",
                status = ManualWipeItemStatus.SKIPPED,
                detail = "storage permission not granted",
            )
        }
        items += runStep("own app data") { port.deleteOwnAppData() }
        items += runStep("own cache") { port.deleteOwnCache() }

        val failed = items.filter { it.status == ManualWipeItemStatus.FAILED }
        val succeeded = items.filter {
            it.status == ManualWipeItemStatus.CLEARED ||
                it.status == ManualWipeItemStatus.EMPTY ||
                it.status == ManualWipeItemStatus.MISSING
        }
        val outcome = if (failed.isEmpty() || succeeded.isNotEmpty()) {
            WipeOutcome.COMPLETED
        } else {
            WipeOutcome.FAILED
        }
        val summary = items.joinToString("; ") { summarize(it) }
        val message = when {
            outcome == WipeOutcome.FAILED -> "Manual cleanup failed: $summary"
            failed.isEmpty() -> "Manual cleanup completed: $summary"
            else -> "Manual cleanup completed with errors: $summary"
        }
        return WipeAttemptResult(
            backendId = id,
            capability = capability,
            outcome = outcome,
            message = message,
        )
    }

    private fun runStep(
        label: String,
        delete: () -> ManualWipeResult,
    ): List<ManualWipeItemResult> = try {
        delete().items.ifEmpty {
            listOf(ManualWipeItemResult(label, ManualWipeItemStatus.EMPTY))
        }
    } catch (e: Throwable) {
        listOf(
            ManualWipeItemResult(
                item = label,
                status = ManualWipeItemStatus.FAILED,
                detail = describe(e),
            ),
        )
    }

    private fun summarize(item: ManualWipeItemResult): String {
        val counts = buildString {
            if (item.deletedEntries > 0) append("deleted=${item.deletedEntries}")
            if (item.failedEntries > 0) {
                if (isNotEmpty()) append(", ")
                append("failed=${item.failedEntries}")
            }
        }
        val detail = item.detail?.trim()?.takeIf { it.isNotEmpty() }
        return buildString {
            append(item.item).append(": ").append(item.status.name.lowercase())
            if (counts.isNotEmpty()) append(" (").append(counts).append(")")
            if (detail != null) append(" - ").append(detail)
        }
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
    private val delegate by lazy(LazyThreadSafetyMode.NONE) {
        LocalManualWipePort(
            filesystem = LocalManualWipeFileSystem(),
            externalRoot = Environment.getExternalStorageDirectory()
                ?: java.io.File("/storage/emulated/0"),
            dataDir = ctx.dataDir,
            cacheDir = ctx.cacheDir,
            sdkInt = Build.VERSION.SDK_INT,
            externalStoragePermission = { admin.hasManageExternalStoragePermission() },
        )
    }

    override fun hasExternalStoragePermission(): Boolean =
        delegate.hasExternalStoragePermission()

    override fun deleteExternalFiles(): ManualWipeResult = delegate.deleteExternalFiles()

    override fun deleteOwnAppData(): ManualWipeResult = delegate.deleteOwnAppData()

    override fun deleteOwnCache(): ManualWipeResult = delegate.deleteOwnCache()
}
