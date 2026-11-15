package org.leanbitlab.files2.test

import android.os.Environment
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.leanbitlab.files2.data.db.LeanDatabaseHelper
import org.leanbitlab.files2.data.repo.MetadataRepository
import org.leanbitlab.files2.host.BridgeClient
import org.leanbitlab.files2.ui.state.TrashController
import org.leanbitlab.files2.vfs.TrashSidecarReader
import java.io.File
import java.io.FileInputStream

@RunWith(AndroidJUnit4::class)
class ReleaseTrashUndoInstrumentedTest {

    @Test
    fun release_trash_and_undo_flow_on_device() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val appContext = instrumentation.targetContext
        val pfd = instrumentation.uiAutomation.executeShellCommand("appops set ${appContext.packageName} MANAGE_EXTERNAL_STORAGE allow")
        FileInputStream(pfd.fileDescriptor).use { it.readBytes() }
        pfd.close()
        var waited = 0
        while (!Environment.isExternalStorageManager() && waited < 20) {
            Thread.sleep(100)
            waited++
        }

        val externalRoot = Environment.getExternalStorageDirectory()
        val trashDir = File(externalRoot, ".leanfiles_trash")
        trashDir.mkdirs()

        val bridge = BridgeClient()
        val dbHelper = LeanDatabaseHelper(appContext)
        val repo = MetadataRepository(dbHelper)
        val scope = CoroutineScope(Dispatchers.Default)
        val controller = TrashController(
            bridge = bridge,
            repo = repo,
            scope = scope,
            ioDispatcher = Dispatchers.IO,
            mainDispatcher = Dispatchers.Main,
        )

        val uniqueSuffix = System.nanoTime()
        val originalFile = File(externalRoot, "lf_release_smoke_$uniqueSuffix.txt")
        val payloadContent = "leanfiles-release-r8-smoke-payload-$uniqueSuffix".encodeToByteArray()
        originalFile.writeBytes(payloadContent)

        try {
            assertTrue("Original test file must exist prior to trashing", originalFile.exists())
            val origPathBytes = originalFile.absolutePath.encodeToByteArray()
            val trashDirBytes = trashDir.absolutePath.encodeToByteArray()

            var trashed = false
            controller.trashItem(origPathBytes, trashDirBytes) { success ->
                trashed = success
            }

            var attempts = 0
            while (!trashed && attempts < 50) {
                Thread.sleep(100)
                attempts++
            }
            assertTrue("TrashController.trashItem must succeed", trashed)
            assertFalse("Original file must be removed after trashing", originalFile.exists())

            val undoState = controller.undoState.value
            assertNotNull("Undo state must be active within 5-second window", undoState)
            val trashedId = undoState?.id ?: 0L
            assertTrue("Trashed ID must be a valid non-zero identifier", trashedId != 0L)

            val sidecars = TrashSidecarReader.scanTrashDir(trashDir)
            val matchedSidecar = sidecars.firstOrNull { it.id == trashedId }
            assertNotNull("Sidecar header must exist in trash dir matching ID $trashedId", matchedSidecar)

            val hexId = "%016x".format(trashedId)
            val sidecarFile = File(trashDir, "$hexId.lftrash")
            val payloadFile = File(trashDir, "$hexId.payload")
            assertTrue("Sidecar file $hexId.lftrash must exist on disk", sidecarFile.exists())
            assertTrue("Payload file $hexId.payload must exist on disk", payloadFile.exists())

            val payloadBytes = payloadFile.readBytes()
            assertEquals("Payload file size must match original content", payloadContent.size.toLong(), matchedSidecar?.size)
            assertTrue("Payload file content must match original payload", payloadBytes.contentEquals(payloadContent))
            val sidecarBytes = sidecarFile.readBytes()
            assertEquals("Sidecar CRC32-ISCSI must match parsed sidecar header", matchedSidecar?.crc32c, TrashSidecarReader.crc32c(sidecarBytes, sidecarBytes.size - 4))

            val projectionEntries = repo.getTrashEntries()
            val projectionMatch = projectionEntries.firstOrNull { it.id == trashedId }
            assertNotNull("SQLite projection must contain record for trashed ID $trashedId", projectionMatch)
            assertEquals("SQLite projection path must match original path", originalFile.absolutePath, projectionMatch?.origPath)

            var restored = false
            controller.restoreItem(
                id = trashedId,
                trashDir = trashDir,
                onConflict = { _, resolve -> resolve(org.leanbitlab.files2.ui.state.ConflictResolution.REPLACE) },
                onRestored = { restored = true },
            )

            attempts = 0
            while (!restored && attempts < 50) {
                Thread.sleep(100)
                attempts++
            }
            assertTrue("TrashController.restoreItem must succeed", restored)

            assertTrue("Original file must be fully restored", originalFile.exists())
            val restoredBytes = originalFile.readBytes()
            assertTrue("Restored file bytes must match original content", restoredBytes.contentEquals(payloadContent))

            assertFalse("Sidecar file must be purged after restoration", sidecarFile.exists())
            assertFalse("Payload file must be purged after restoration", payloadFile.exists())

            val remainingProjection = repo.getTrashEntries()
            val remainingMatch = remainingProjection.firstOrNull { it.id == trashedId }
            assertEquals("SQLite projection record must be cleared after restoration", null, remainingMatch)
        } finally {
            if (originalFile.exists()) {
                originalFile.delete()
            }
            dbHelper.close()
            bridge.close()
        }
    }
}
