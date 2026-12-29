package me.lucky.wasted.admin.wipe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ManualWipeBackendTest {

    private class FakePort(
        var permission: Boolean = true,
    ) : ManualWipePort {
        val deletions = mutableListOf<String>()
        var permissionFailure: Throwable? = null
        var externalResult: ManualWipeResult = ManualWipeResult(
            listOf(
                ManualWipeItemResult(
                    item = "external/Download",
                    status = ManualWipeItemStatus.CLEARED,
                    deletedEntries = 2,
                ),
            ),
        )
        var ownDataResult: ManualWipeResult = ManualWipeResult(
            listOf(
                ManualWipeItemResult(
                    item = "own app data",
                    status = ManualWipeItemStatus.CLEARED,
                    deletedEntries = 3,
                ),
            ),
        )
        var ownCacheResult: ManualWipeResult = ManualWipeResult(
            listOf(
                ManualWipeItemResult(
                    item = "own cache",
                    status = ManualWipeItemStatus.CLEARED,
                    deletedEntries = 1,
                ),
            ),
        )
        var externalFailure: Throwable? = null
        var ownDataFailure: Throwable? = null
        var ownCacheFailure: Throwable? = null

        override fun hasExternalStoragePermission(): Boolean {
            permissionFailure?.let { throw it }
            return permission
        }

        override fun deleteExternalFiles(): ManualWipeResult {
            deletions += "external"
            externalFailure?.let { throw it }
            return externalResult
        }

        override fun deleteOwnAppData(): ManualWipeResult {
            deletions += "ownData"
            ownDataFailure?.let { throw it }
            return ownDataResult
        }

        override fun deleteOwnCache(): ManualWipeResult {
            deletions += "ownCache"
            ownCacheFailure?.let { throw it }
            return ownCacheResult
        }
    }

    @Test
    fun `external files are deleted first and own data and cache last with per-item report`() {
        val port = FakePort(permission = true)
        val backend = ManualWipeBackend(port)

        assertEquals(WipeAvailability.READY, backend.readiness())
        val result = backend.attempt()

        assertEquals(WipeOutcome.COMPLETED, result.outcome)
        assertEquals(listOf("external", "ownData", "ownCache"), port.deletions)
        assertTrue(result.message!!.contains("external/Download: cleared (deleted=2)"))
        assertTrue(result.message!!.contains("own app data: cleared (deleted=3)"))
        assertTrue(result.message!!.contains("own cache: cleared (deleted=1)"))
    }

    @Test
    fun `external storage permission absent skips external deletion but cleans own data and cache`() {
        val port = FakePort(permission = false)
        val backend = ManualWipeBackend(port)

        val result = backend.attempt()

        assertEquals(WipeOutcome.COMPLETED, result.outcome)
        assertEquals(listOf("ownData", "ownCache"), port.deletions)
        assertTrue(result.message!!.contains("external storage files: skipped"))
        assertEquals(WipeAvailability.READY, backend.readiness())
    }

    @Test
    fun `permission check exception still attempts own data and cache`() {
        val port = FakePort().apply {
            permissionFailure = SecurityException("permission service died")
        }
        val backend = ManualWipeBackend(port)

        val result = backend.attempt()

        assertEquals(WipeOutcome.COMPLETED, result.outcome)
        assertEquals(listOf("ownData", "ownCache"), port.deletions)
        assertTrue(result.message!!.contains("permission"))
        assertTrue(result.message!!.contains("permission service died"))
    }

    @Test
    fun `external deletion error continues to own data and cache and reports partial error`() {
        val port = FakePort(permission = true).apply {
            externalFailure = RuntimeException("external busy")
        }
        val backend = ManualWipeBackend(port)

        val result = backend.attempt()

        assertEquals(WipeOutcome.COMPLETED, result.outcome)
        assertEquals(listOf("external", "ownData", "ownCache"), port.deletions)
        assertTrue(result.message!!.contains("Manual cleanup completed with errors"))
        assertTrue(result.message!!.contains("external storage files: failed"))
        assertTrue(result.message!!.contains("external busy"))
    }

    @Test
    fun `partial item failure is reported truthfully with counts and detail`() {
        val port = FakePort(permission = true).apply {
            externalResult = ManualWipeResult(
                listOf(
                    ManualWipeItemResult(
                        item = "external/Download",
                        status = ManualWipeItemStatus.CLEARED,
                        deletedEntries = 3,
                    ),
                    ManualWipeItemResult(
                        item = "external/DCIM",
                        status = ManualWipeItemStatus.FAILED,
                        deletedEntries = 1,
                        failedEntries = 2,
                        detail = "/storage/emulated/0/DCIM/photo.jpg (delete failed)",
                    ),
                    ManualWipeItemResult(
                        item = "external/Documents",
                        status = ManualWipeItemStatus.MISSING,
                    ),
                ),
            )
        }
        val backend = ManualWipeBackend(port)

        val result = backend.attempt()

        assertEquals(WipeOutcome.COMPLETED, result.outcome)
        val message = result.message!!
        assertTrue(message.contains("external/Download: cleared (deleted=3)"))
        assertTrue(message.contains("external/DCIM: failed (deleted=1, failed=2)"))
        assertTrue(message.contains("photo.jpg"))
        assertTrue(message.contains("external/Documents: missing"))
        assertEquals(listOf("external", "ownData", "ownCache"), port.deletions)
    }

    @Test
    fun `own data error continues to own cache`() {
        val port = FakePort(permission = false).apply {
            ownDataFailure = RuntimeException("data locked")
        }
        val backend = ManualWipeBackend(port)

        val result = backend.attempt()

        assertEquals(WipeOutcome.COMPLETED, result.outcome)
        assertEquals(listOf("ownData", "ownCache"), port.deletions)
        assertTrue(result.message!!.contains("own app data: failed"))
        assertTrue(result.message!!.contains("data locked"))
    }

    @Test
    fun `empty and missing items still count as completed with truthful status`() {
        val port = FakePort(permission = true).apply {
            externalResult = ManualWipeResult(
                listOf(
                    ManualWipeItemResult("external/Download", ManualWipeItemStatus.MISSING),
                    ManualWipeItemResult("external/DCIM", ManualWipeItemStatus.EMPTY),
                ),
            )
            ownDataResult = ManualWipeResult(
                listOf(ManualWipeItemResult("own app data", ManualWipeItemStatus.EMPTY)),
            )
            ownCacheResult = ManualWipeResult(
                listOf(ManualWipeItemResult("own cache", ManualWipeItemStatus.MISSING)),
            )
        }
        val backend = ManualWipeBackend(port)

        val result = backend.attempt()

        assertEquals(WipeOutcome.COMPLETED, result.outcome)
        assertTrue(result.message!!.contains("external/Download: missing"))
        assertTrue(result.message!!.contains("external/DCIM: empty"))
        assertTrue(result.message!!.contains("own app data: empty"))
        assertTrue(result.message!!.contains("own cache: missing"))
    }

    @Test
    fun `all item failures return failed without escaping`() {
        val port = FakePort(permission = true).apply {
            externalResult = ManualWipeResult(
                listOf(
                    ManualWipeItemResult(
                        item = "external storage files",
                        status = ManualWipeItemStatus.FAILED,
                        failedEntries = 1,
                        detail = "denied",
                    ),
                ),
            )
            ownDataResult = ManualWipeResult(
                listOf(
                    ManualWipeItemResult(
                        item = "own app data",
                        status = ManualWipeItemStatus.FAILED,
                        failedEntries = 1,
                        detail = "data failed",
                    ),
                ),
            )
            ownCacheResult = ManualWipeResult(
                listOf(
                    ManualWipeItemResult(
                        item = "own cache",
                        status = ManualWipeItemStatus.FAILED,
                        failedEntries = 1,
                        detail = "cache failed",
                    ),
                ),
            )
        }
        val backend = ManualWipeBackend(port)

        val result = backend.attempt()

        assertEquals(WipeOutcome.FAILED, result.outcome)
        assertEquals(listOf("external", "ownData", "ownCache"), port.deletions)
        assertTrue(result.message!!.contains("Manual cleanup failed"))
        assertTrue(result.message!!.contains("own cache"))
        assertTrue(result.message!!.contains("cache failed"))
    }
}
