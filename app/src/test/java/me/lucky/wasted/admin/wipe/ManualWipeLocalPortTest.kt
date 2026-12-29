package me.lucky.wasted.admin.wipe

import java.io.File
import java.nio.file.Files

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ManualWipeLocalPortTest {

    private val tempDirs = mutableListOf<File>()

    @After
    fun cleanup() {
        tempDirs.forEach { it.deleteRecursively() }
        tempDirs.clear()
    }

    private fun tempDir(prefix: String = "wasted-manual-"): File =
        Files.createTempDirectory(prefix).toFile().also { tempDirs += it }

    private fun writeFile(file: File, content: String = "data") {
        file.parentFile?.mkdirs()
        file.writeText(content)
    }

    private fun item(result: ManualWipeResult, name: String): ManualWipeItemResult =
        result.items.single { it.item == name }

    @Test
    fun `external cleanup clears known directory contents loose root files and unknown entries`() {
        val root = tempDir("external-")
        val downloads = File(root, "Download")
        writeFile(File(downloads, "sub/photo.jpg"))
        val dcim = File(root, "DCIM").apply { mkdirs() }
        val screenshots = File(root, "Screenshots")
        writeFile(File(screenshots, "shot.png"))
        writeFile(File(root, "loose.txt"))
        writeFile(File(root, "Custom/deep/file.txt"))
        writeFile(File(root, "Android/data/other.app/file.bin"))
        assertFalse(File(root, "Documents").exists())

        val port = LocalManualWipePort(
            filesystem = LocalManualWipeFileSystem(),
            externalRoot = root,
            dataDir = tempDir("data-"),
            cacheDir = tempDir("cache-"),
            sdkInt = 29,
            externalStoragePermission = { true },
        )

        val result = port.deleteExternalFiles()

        assertEquals(ManualWipeItemStatus.CLEARED, item(result, "external/Download").status)
        assertEquals(2, item(result, "external/Download").deletedEntries)
        assertTrue(downloads.isDirectory)
        assertEquals(0, downloads.listFiles()?.size)
        assertEquals(ManualWipeItemStatus.EMPTY, item(result, "external/DCIM").status)
        assertTrue(dcim.isDirectory)
        assertEquals(ManualWipeItemStatus.MISSING, item(result, "external/Documents").status)
        assertEquals(ManualWipeItemStatus.CLEARED, item(result, "external/Screenshots").status)
        assertTrue(screenshots.isDirectory)
        assertEquals(0, screenshots.listFiles()?.size)

        val rootItem = item(result, ManualStoragePolicy.EXTERNAL_ROOT_ITEM)
        assertEquals(ManualWipeItemStatus.CLEARED, rootItem.status)
        // loose.txt + Custom + Custom/deep + Custom/deep/file.txt + Android + data + other.app + file.bin
        assertEquals(8, rootItem.deletedEntries)
        assertFalse(File(root, "loose.txt").exists())
        assertFalse(File(root, "Custom").exists())
        assertFalse(File(root, "Android").exists())
        assertTrue(root.isDirectory)
    }

    @Test
    fun `screenshots directory handling follows API level branch`() {
        val root28 = tempDir("external28-")
        writeFile(File(root28, "Screenshots/shot.png"))
        val port28 = LocalManualWipePort(
            filesystem = LocalManualWipeFileSystem(),
            externalRoot = root28,
            dataDir = tempDir("data28-"),
            cacheDir = tempDir("cache28-"),
            sdkInt = 28,
            externalStoragePermission = { true },
        )

        val result28 = port28.deleteExternalFiles()

        assertTrue(result28.items.none { it.item == "external/Screenshots" })
        assertFalse(File(root28, "Screenshots").exists())
        assertEquals(
            ManualWipeItemStatus.CLEARED,
            item(result28, ManualStoragePolicy.EXTERNAL_ROOT_ITEM).status,
        )

        val root29 = tempDir("external29-")
        writeFile(File(root29, "Screenshots/shot.png"))
        val port29 = LocalManualWipePort(
            filesystem = LocalManualWipeFileSystem(),
            externalRoot = root29,
            dataDir = tempDir("data29-"),
            cacheDir = tempDir("cache29-"),
            sdkInt = 29,
            externalStoragePermission = { true },
        )

        val result29 = port29.deleteExternalFiles()

        assertEquals(ManualWipeItemStatus.CLEARED, item(result29, "external/Screenshots").status)
        assertTrue(File(root29, "Screenshots").isDirectory)
        assertEquals(0, File(root29, "Screenshots").listFiles()?.size)
        assertEquals(
            ManualWipeItemStatus.EMPTY,
            item(result29, ManualStoragePolicy.EXTERNAL_ROOT_ITEM).status,
        )
    }

    @Test
    fun `storage policy maps API 29 scoped-storage strategy and directory coverage`() {
        assertEquals(
            ManualStoragePolicy.Strategy.LEGACY_WRITE_PERMISSION,
            ManualStoragePolicy.strategyFor(24),
        )
        assertEquals(
            ManualStoragePolicy.Strategy.LEGACY_WRITE_PERMISSION,
            ManualStoragePolicy.strategyFor(28),
        )
        assertEquals(
            ManualStoragePolicy.Strategy.LEGACY_Q_SCOPED_STORAGE_OPT_OUT,
            ManualStoragePolicy.strategyFor(29),
        )
        assertEquals(
            ManualStoragePolicy.Strategy.MANAGE_EXTERNAL_STORAGE,
            ManualStoragePolicy.strategyFor(30),
        )
        assertEquals(
            ManualStoragePolicy.Strategy.MANAGE_EXTERNAL_STORAGE,
            ManualStoragePolicy.strategyFor(36),
        )
        assertFalse("Screenshots" in ManualStoragePolicy.publicDirectoryNames(28))
        assertTrue("Screenshots" in ManualStoragePolicy.publicDirectoryNames(29))
        assertTrue("Download" in ManualStoragePolicy.publicDirectoryNames(24))
    }

    @Test
    fun `own app data and cache contents are cleared while root directories are preserved`() {
        val dataDir = tempDir("app-data-")
        val cacheDir = File(dataDir, "cache").apply { mkdirs() }
        writeFile(File(dataDir, "files/prefs.xml"))
        writeFile(File(dataDir, "databases/app.db"))
        writeFile(File(dataDir, "cache/cached.bin"))
        val port = LocalManualWipePort(
            filesystem = LocalManualWipeFileSystem(),
            externalRoot = tempDir("external-"),
            dataDir = dataDir,
            cacheDir = cacheDir,
            sdkInt = 34,
            externalStoragePermission = { true },
        )

        val dataResult = port.deleteOwnAppData()

        val dataItem = dataResult.items.single()
        assertEquals("own app data", dataItem.item)
        assertEquals(ManualWipeItemStatus.CLEARED, dataItem.status)
        assertTrue("dataDir root must be preserved", dataDir.isDirectory)
        assertFalse(File(dataDir, "files").exists())
        assertFalse(File(dataDir, "databases").exists())
        assertTrue("cache root must be preserved for its own step", cacheDir.isDirectory)
        assertTrue(File(cacheDir, "cached.bin").exists())

        val cacheResult = port.deleteOwnCache()
        val cacheItem = cacheResult.items.single()
        assertEquals("own cache", cacheItem.item)
        assertEquals(ManualWipeItemStatus.CLEARED, cacheItem.status)
        assertEquals(1, cacheItem.deletedEntries)
        assertTrue("cacheDir root must be preserved", cacheDir.isDirectory)
        assertEquals(0, cacheDir.listFiles()?.size)
    }

    @Test
    fun `missing and empty own directories report truthful statuses`() {
        val root = tempDir("app-roots-")
        val missingData = File(root, "missing-data")
        val missingCache = File(root, "missing-cache")
        val port = LocalManualWipePort(
            filesystem = LocalManualWipeFileSystem(),
            externalRoot = tempDir("external-"),
            dataDir = missingData,
            cacheDir = missingCache,
            sdkInt = 34,
            externalStoragePermission = { true },
        )

        assertEquals(
            ManualWipeItemStatus.MISSING,
            port.deleteOwnAppData().items.single().status,
        )
        assertEquals(
            ManualWipeItemStatus.MISSING,
            port.deleteOwnCache().items.single().status,
        )

        val emptyData = tempDir("empty-data-")
        val emptyCache = tempDir("empty-cache-")
        val emptyPort = LocalManualWipePort(
            filesystem = LocalManualWipeFileSystem(),
            externalRoot = tempDir("external-"),
            dataDir = emptyData,
            cacheDir = emptyCache,
            sdkInt = 34,
            externalStoragePermission = { true },
        )
        assertEquals(
            ManualWipeItemStatus.EMPTY,
            emptyPort.deleteOwnAppData().items.single().status,
        )
        assertEquals(
            ManualWipeItemStatus.EMPTY,
            emptyPort.deleteOwnCache().items.single().status,
        )
        assertTrue(emptyData.isDirectory)
        assertTrue(emptyCache.isDirectory)
    }

    @Test
    fun `partial delete failure is reported with counts while other entries are deleted`() {
        val root = tempDir("external-partial-")
        val bad = File(root, "bad.txt")
        val good = File(root, "good.txt")
        writeFile(bad)
        writeFile(good)
        val filesystem = FailingFileSystem().apply { failDelete.add(bad.absolutePath) }
        val port = LocalManualWipePort(
            filesystem = filesystem,
            externalRoot = root,
            dataDir = tempDir("data-"),
            cacheDir = tempDir("cache-"),
            sdkInt = 30,
            externalStoragePermission = { true },
        )

        val result = port.deleteExternalFiles()
        val rootItem = item(result, ManualStoragePolicy.EXTERNAL_ROOT_ITEM)

        assertEquals(ManualWipeItemStatus.FAILED, rootItem.status)
        assertEquals(1, rootItem.deletedEntries)
        assertEquals(1, rootItem.failedEntries)
        assertTrue(rootItem.detail!!.contains("bad.txt"))
        assertFalse(good.exists())
        assertTrue(bad.exists())
    }

    @Test
    fun `partial filesystem failure through backend reports completed with per-item errors`() {
        val root = tempDir("external-backend-")
        val bad = File(root, "locked.txt")
        writeFile(bad)
        val dataDir = tempDir("data-")
        val cacheDir = tempDir("cache-")
        writeFile(File(cacheDir, "cache.bin"))
        val port = LocalManualWipePort(
            filesystem = FailingFileSystem().apply { failDelete.add(bad.absolutePath) },
            externalRoot = root,
            dataDir = dataDir,
            cacheDir = cacheDir,
            sdkInt = 30,
            externalStoragePermission = { true },
        )

        val result = ManualWipeBackend(port).attempt()

        assertEquals(WipeOutcome.COMPLETED, result.outcome)
        assertTrue(result.message!!.contains("Manual cleanup completed with errors"))
        assertTrue(result.message!!.contains("external root (loose files and other directories): failed"))
        assertTrue(result.message!!.contains("locked.txt"))
        assertTrue(result.message!!.contains("own cache: cleared (deleted=1)"))
    }

    @Test
    fun `directory listing failure is isolated per item`() {
        val root = tempDir("external-list-")
        val downloads = File(root, "Download")
        writeFile(File(downloads, "file.txt"))
        writeFile(File(root, "loose.txt"))
        val filesystem = FailingFileSystem().apply { failList.add(downloads.absolutePath) }
        val port = LocalManualWipePort(
            filesystem = filesystem,
            externalRoot = root,
            dataDir = tempDir("data-"),
            cacheDir = tempDir("cache-"),
            sdkInt = 30,
            externalStoragePermission = { true },
        )

        val result = port.deleteExternalFiles()

        val downloadItem = item(result, "external/Download")
        assertEquals(ManualWipeItemStatus.FAILED, downloadItem.status)
        assertTrue(downloadItem.detail!!.contains("could not list directory"))
        assertEquals(
            ManualWipeItemStatus.CLEARED,
            item(result, ManualStoragePolicy.EXTERNAL_ROOT_ITEM).status,
        )
        assertFalse(File(root, "loose.txt").exists())
        assertTrue(File(downloads, "file.txt").exists())
    }

    @Test
    fun `external permission callback is delegated without prompting`() {
        var permission = false
        val port = LocalManualWipePort(
            filesystem = LocalManualWipeFileSystem(),
            externalRoot = tempDir("external-"),
            dataDir = tempDir("data-"),
            cacheDir = tempDir("cache-"),
            sdkInt = 29,
            externalStoragePermission = { permission },
        )
        assertFalse(port.hasExternalStoragePermission())
        permission = true
        assertTrue(port.hasExternalStoragePermission())
    }

    @Test
    fun `manifest declares API 29 legacy opt out and scoped permission bounds`() {
        val repoRoot = generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "app/src/main/AndroidManifest.xml").isFile }
            ?: error("Could not locate repository root")
        val manifest = File(repoRoot, "app/src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("android:requestLegacyExternalStorage=\"true\""))
        assertTrue(
            Regex(
                """android\.permission\.WRITE_EXTERNAL_STORAGE"\s+android:maxSdkVersion="29"""",
            ).containsMatchIn(manifest),
        )
        assertTrue(
            Regex(
                """android\.permission\.READ_EXTERNAL_STORAGE"\s+android:maxSdkVersion="29"""",
            ).containsMatchIn(manifest),
        )
    }

    private class FailingFileSystem : ManualWipeFileSystem {
        private val delegate = LocalManualWipeFileSystem()
        val failDelete = mutableSetOf<String>()
        val failList = mutableSetOf<String>()

        override fun exists(path: String): Boolean = delegate.exists(path)
        override fun isDirectory(path: String): Boolean = delegate.isDirectory(path)
        override fun listChildren(path: String): List<String>? =
            if (File(path).absolutePath in failList) {
                null
            } else {
                delegate.listChildren(path)
            }

        override fun delete(path: String): Boolean =
            if (File(path).absolutePath in failDelete) false else delegate.delete(path)
    }
}
