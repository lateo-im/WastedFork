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
        var externalResult: Boolean = true
        var ownDataResult: Boolean = true
        var ownCacheResult: Boolean = true
        var externalFailure: Throwable? = null
        var ownDataFailure: Throwable? = null
        var ownCacheFailure: Throwable? = null

        override fun hasExternalStoragePermission(): Boolean {
            permissionFailure?.let { throw it }
            return permission
        }

        override fun deleteExternalFiles(): Boolean {
            deletions += "external"
            externalFailure?.let { throw it }
            return externalResult
        }

        override fun deleteOwnAppData(): Boolean {
            deletions += "ownData"
            ownDataFailure?.let { throw it }
            return ownDataResult
        }

        override fun deleteOwnCache(): Boolean {
            deletions += "ownCache"
            ownCacheFailure?.let { throw it }
            return ownCacheResult
        }
    }

    @Test
    fun `external files are deleted first and own data and cache last`() {
        val port = FakePort(permission = true)
        val backend = ManualWipeBackend(port)

        assertEquals(WipeAvailability.READY, backend.readiness())
        val result = backend.attempt()

        assertEquals(WipeOutcome.COMPLETED, result.outcome)
        assertEquals(listOf("external", "ownData", "ownCache"), port.deletions)
    }

    @Test
    fun `external storage permission absent skips external deletion but cleans own data and cache`() {
        val port = FakePort(permission = false)
        val backend = ManualWipeBackend(port)

        val result = backend.attempt()

        assertEquals(WipeOutcome.COMPLETED, result.outcome)
        assertEquals(listOf("ownData", "ownCache"), port.deletions)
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
        assertTrue(result.message!!.contains("external storage files"))
        assertTrue(result.message!!.contains("external busy"))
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
        assertTrue(result.message!!.contains("own app data"))
    }

    @Test
    fun `step returning false counts as failure and remaining steps still run`() {
        val port = FakePort(permission = true).apply {
            externalResult = false
        }
        val backend = ManualWipeBackend(port)

        val result = backend.attempt()

        assertEquals(WipeOutcome.COMPLETED, result.outcome)
        assertEquals(listOf("external", "ownData", "ownCache"), port.deletions)
        assertTrue(result.message!!.contains("external storage files deletion failed"))
    }

    @Test
    fun `all deletions failing returns failed without escaping`() {
        val port = FakePort(permission = true).apply {
            externalResult = false
            ownDataFailure = RuntimeException("data failed")
            ownCacheResult = false
        }
        val backend = ManualWipeBackend(port)

        val result = backend.attempt()

        assertEquals(WipeOutcome.FAILED, result.outcome)
        assertEquals(listOf("external", "ownData", "ownCache"), port.deletions)
        assertTrue(result.message!!.contains("Manual cleanup failed"))
        assertTrue(result.message!!.contains("own cache"))
    }
}
