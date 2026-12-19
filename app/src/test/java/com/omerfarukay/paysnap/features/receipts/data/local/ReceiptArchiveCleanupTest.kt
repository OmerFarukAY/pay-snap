package com.omerfarukay.paysnap.features.receipts.data.local

import android.content.Context
import android.content.ContextWrapper
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ReceiptArchiveCleanupTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class TestCacheContext(private val cacheRoot: File) : ContextWrapper(null) {
        override fun getApplicationContext(): Context = this
        override fun getCacheDir(): File = cacheRoot
    }

    @Test
    fun cleanupTransientTempCameraFiles_deletesTempFilesAndPreservesSampleAndKeptFile() {
        val cacheRoot = tempFolder.newFolder("cache")
        val receiptsDir = File(cacheRoot, "receipts").apply { mkdirs() }
        val sampleFile = File(receiptsDir, "sample_receipt.jpg").apply { writeText("sample") }
        val keptFile = File(receiptsDir, "active_scan.jpg").apply { writeText("active") }
        val croppedFile = File(receiptsDir, "crop_123.jpg").apply { writeText("crop") }
        val stitchedFile = File(receiptsDir, "stitched_456.jpg").apply { writeText("stitch") }

        val context = TestCacheContext(cacheRoot)
        ReceiptArchiveRepository.cleanupTransientTempCameraFiles(context, keepFileName = "active_scan.jpg")

        assertTrue(sampleFile.exists())
        assertTrue(keptFile.exists())
        assertFalse(croppedFile.exists())
        assertFalse(stitchedFile.exists())

        // Without keepFileName (e.g. onCleared/onReset), active_scan.jpg is also removed
        ReceiptArchiveRepository.cleanupTransientTempCameraFiles(context)
        assertTrue(sampleFile.exists())
        assertFalse(keptFile.exists())
    }

    @Test
    fun cleanupStaleTempCameraFiles_deletesOnlyFilesOlderThan24Hours() {
        val cacheRoot = tempFolder.newFolder("cache_stale")
        val receiptsDir = File(cacheRoot, "receipts").apply { mkdirs() }
        val nowMs = 1_800_000_000_000L
        val staleMs = nowMs - ReceiptArchiveRepository.TEMP_FILE_MAX_AGE_MS - 1_000L
        val freshMs = nowMs - 60_000L

        val sampleFile = File(receiptsDir, "sample_receipt.jpg").apply {
            writeText("sample")
            setLastModified(staleMs)
        }
        val staleFile = File(receiptsDir, "camera_old.jpg").apply {
            writeText("old")
            setLastModified(staleMs)
        }
        val freshFile = File(receiptsDir, "camera_new.jpg").apply {
            writeText("new")
            setLastModified(freshMs)
        }

        val context = TestCacheContext(cacheRoot)
        ReceiptArchiveRepository.cleanupStaleTempCameraFiles(context, nowMs = nowMs)

        assertTrue(sampleFile.exists())
        assertFalse(staleFile.exists())
        assertTrue(freshFile.exists())
    }
}
