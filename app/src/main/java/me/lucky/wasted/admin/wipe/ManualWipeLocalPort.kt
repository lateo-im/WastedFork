package me.lucky.wasted.admin.wipe

import java.io.File

import me.lucky.wasted.i18n.AppText

/**
 * Injectable filesystem seam for the manual wipe port. Production uses [LocalManualWipeFileSystem];
 * JVM tests use temporary directories or fake filesystems with injected failures.
 */
interface ManualWipeFileSystem {
    fun exists(path: String): Boolean
    fun isDirectory(path: String): Boolean
    fun listChildren(path: String): List<String>?
    fun delete(path: String): Boolean
}

class LocalManualWipeFileSystem : ManualWipeFileSystem {
    override fun exists(path: String): Boolean = File(path).exists()
    override fun isDirectory(path: String): Boolean = File(path).isDirectory
    override fun listChildren(path: String): List<String>? =
        File(path).listFiles()?.map { it.path }
    override fun delete(path: String): Boolean = File(path).delete()
}

/**
 * API strategy for manual external-storage cleanup within minSdk 24 / compileSdk 36:
 * - API 24-28: legacy storage with WRITE_EXTERNAL_STORAGE.
 * - API 29: scoped storage on Android 10 is handled with
 *   `android:requestLegacyExternalStorage="true"` plus WRITE_EXTERNAL_STORAGE (maxSdk 29).
 * - API 30+: `MANAGE_EXTERNAL_STORAGE` (All Files Access) is required; Android 11+ ignores the
 *   legacy flag.
 */
object ManualStoragePolicy {
    enum class Strategy {
        LEGACY_WRITE_PERMISSION,
        LEGACY_Q_SCOPED_STORAGE_OPT_OUT,
        MANAGE_EXTERNAL_STORAGE,
    }

    val BASE_PUBLIC_DIRECTORIES: List<String> = listOf(
        "Download",
        "DCIM",
        "Documents",
        "Pictures",
        "Movies",
        "Music",
        "Alarms",
        "Notifications",
        "Podcasts",
        "Ringtones",
    )
    const val SCREENSHOTS_DIRECTORY = "Screenshots"
    val EXTERNAL_ROOT_ITEM: String
        get() = AppText.text("wipe_item_external_root")

    fun strategyFor(sdkInt: Int): Strategy = when {
        sdkInt >= 30 -> Strategy.MANAGE_EXTERNAL_STORAGE
        sdkInt == 29 -> Strategy.LEGACY_Q_SCOPED_STORAGE_OPT_OUT
        else -> Strategy.LEGACY_WRITE_PERMISSION
    }

    fun publicDirectoryNames(sdkInt: Int): List<String> = buildList {
        addAll(BASE_PUBLIC_DIRECTORIES)
        if (sdkInt >= 29) add(SCREENSHOTS_DIRECTORY)
    }
}

/**
 * Pure filesystem implementation of [ManualWipePort] shared by Android production wiring and JVM
 * tests. It clears the contents of app data/cache (preserving their root directories and the cache
 * root inside data), clears contents of known public directories, deletes loose files in the
 * external root, and recursively removes other top-level entries (including `Android/` and any
 * OEM-specific directories) when external storage is permitted.
 */
class LocalManualWipePort(
    private val filesystem: ManualWipeFileSystem,
    private val externalRoot: File,
    private val dataDir: File,
    private val cacheDir: File,
    private val sdkInt: Int,
    private val externalStoragePermission: () -> Boolean,
) : ManualWipePort {
    override fun hasExternalStoragePermission(): Boolean = externalStoragePermission()

    override fun deleteExternalFiles(): ManualWipeResult {
        val items = mutableListOf<ManualWipeItemResult>()
        val knownDirectories = ManualStoragePolicy.publicDirectoryNames(sdkInt)
        val knownNames = knownDirectories.map { it.lowercase() }.toSet()
        for (name in knownDirectories) {
            items += clearContents(
                path = File(externalRoot, name).path,
                item = "external/$name",
                excludedChildPath = null,
            )
        }

        val rootPath = externalRoot.path
        if (!safeExists(rootPath)) {
            items += ManualWipeItemResult(
                item = ManualStoragePolicy.EXTERNAL_ROOT_ITEM,
                status = ManualWipeItemStatus.MISSING,
            )
        } else if (!safeIsDirectory(rootPath)) {
            items += ManualWipeItemResult(
                item = ManualStoragePolicy.EXTERNAL_ROOT_ITEM,
                status = ManualWipeItemStatus.FAILED,
                detail = AppText.text("wipe_detail_root_not_directory"),
            )
        } else {
            val children = listChildren(rootPath)
            if (children == null) {
                items += ManualWipeItemResult(
                    item = ManualStoragePolicy.EXTERNAL_ROOT_ITEM,
                    status = ManualWipeItemStatus.FAILED,
                    detail = AppText.text("wipe_detail_could_not_list_root"),
                )
            } else {
                val loose = children.filterNot { child ->
                    File(child).name.lowercase() in knownNames
                }
                if (loose.isEmpty()) {
                    items += ManualWipeItemResult(
                        item = ManualStoragePolicy.EXTERNAL_ROOT_ITEM,
                        status = ManualWipeItemStatus.EMPTY,
                    )
                } else {
                    val stats = ClearStats()
                    for (child in loose) deleteRecursively(child, stats)
                    items += stats.toItem(ManualStoragePolicy.EXTERNAL_ROOT_ITEM)
                }
            }
        }
        return ManualWipeResult(items)
    }

    override fun deleteOwnAppData(): ManualWipeResult {
        val item = clearContents(
            path = dataDir.path,
            item = AppText.text("wipe_item_own_app_data"),
            excludedChildPath = cacheDir.path,
        )
        return ManualWipeResult(listOf(item))
    }

    override fun deleteOwnCache(): ManualWipeResult {
        val item = clearContents(
            path = cacheDir.path,
            item = AppText.text("wipe_item_own_cache"),
            excludedChildPath = null,
        )
        return ManualWipeResult(listOf(item))
    }

    private fun clearContents(
        path: String,
        item: String,
        excludedChildPath: String?,
    ): ManualWipeItemResult {
        if (!safeExists(path)) return ManualWipeItemResult(item, ManualWipeItemStatus.MISSING)
        if (!safeIsDirectory(path)) {
            return ManualWipeItemResult(
                item = item,
                status = ManualWipeItemStatus.FAILED,
                detail = AppText.text("wipe_detail_not_a_directory"),
            )
        }
        val children = listChildren(path)
            ?: return ManualWipeItemResult(
                item = item,
                status = ManualWipeItemStatus.FAILED,
                detail = AppText.text("wipe_detail_could_not_list_dir"),
            )
        val excluded = excludedChildPath?.let { normalizePath(it) }
        val targets = children.filterNot { child ->
            excluded != null && normalizePath(child) == excluded
        }
        if (targets.isEmpty()) return ManualWipeItemResult(item, ManualWipeItemStatus.EMPTY)

        val stats = ClearStats()
        for (child in targets) deleteRecursively(child, stats)
        if (stats.deleted == 0 && stats.failed == 0) {
            return ManualWipeItemResult(item, ManualWipeItemStatus.EMPTY)
        }
        return stats.toItem(item)
    }

    private fun deleteRecursively(path: String, stats: ClearStats): Boolean {
        if (!safeExists(path)) return true
        if (safeIsDirectory(path)) {
            val children = listChildren(path)
            if (children == null) {
                stats.recordFailure(path, AppText.text("wipe_detail_could_not_list_dir"))
                return false
            }
            var allChildrenDeleted = true
            for (child in children) {
                if (!deleteRecursively(child, stats)) allChildrenDeleted = false
            }
            if (!allChildrenDeleted) return false
        }
        val deleted = try {
            filesystem.delete(path)
        } catch (_: Throwable) {
            false
        }
        if (deleted) {
            stats.deleted++
            return true
        }
        stats.recordFailure(path, AppText.text("wipe_detail_delete_failed"))
        return false
    }

    private fun safeExists(path: String): Boolean = try {
        filesystem.exists(path)
    } catch (_: Throwable) {
        false
    }

    private fun safeIsDirectory(path: String): Boolean = try {
        filesystem.isDirectory(path)
    } catch (_: Throwable) {
        false
    }

    private fun listChildren(path: String): List<String>? = try {
        filesystem.listChildren(path)
    } catch (_: Throwable) {
        null
    }

    private fun normalizePath(path: String): String = try {
        File(path).absoluteFile.normalize().path
    } catch (_: Throwable) {
        path
    }

    private class ClearStats {
        var deleted = 0
        var failed = 0
        val failures = mutableListOf<String>()

        fun recordFailure(path: String, reason: String) {
            failed++
            if (failures.size < MAX_FAILURE_DETAILS) failures += "$path ($reason)"
        }

        fun toItem(item: String): ManualWipeItemResult = when {
            failed > 0 -> ManualWipeItemResult(
                item = item,
                status = ManualWipeItemStatus.FAILED,
                deletedEntries = deleted,
                failedEntries = failed,
                detail = if (failures.isEmpty()) null else failures.joinToString(", "),
            )
            deleted > 0 -> ManualWipeItemResult(
                item = item,
                status = ManualWipeItemStatus.CLEARED,
                deletedEntries = deleted,
            )
            else -> ManualWipeItemResult(item, ManualWipeItemStatus.EMPTY)
        }

        companion object {
            const val MAX_FAILURE_DETAILS = 4
        }
    }
}
