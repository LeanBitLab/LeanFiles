package org.leanbitlab.files2.ui

import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.leanbitlab.files2.data.db.LeanDatabaseHelper
import org.leanbitlab.files2.data.repo.MetadataRepository
import org.leanbitlab.files2.generated.Errors
import org.leanbitlab.files2.test.FakeBridgeClient
import org.leanbitlab.files2.ui.state.ConflictResolution
import org.leanbitlab.files2.ui.state.TrashController
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TrashUndoControllerTest {
    private lateinit var dbHelper: LeanDatabaseHelper
    private lateinit var repo: MetadataRepository
    private lateinit var bridge: FakeBridgeClient
    private lateinit var testDir: File
    private lateinit var trashDir: File

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        dbHelper = LeanDatabaseHelper(context, "test_trash_ctrl.db")
        repo = MetadataRepository(dbHelper)
        bridge = FakeBridgeClient()

        testDir = File.createTempFile("test_trash_ctrl_", ".dir")
        testDir.delete()
        testDir.mkdirs()
        trashDir = File(testDir, ".leanfiles_trash")
        trashDir.mkdirs()
    }

    @Test
    fun testUndoSnackbarExpiresAfterFiveSeconds() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val customScope = TestScope(testDispatcher)
        val controller = TrashController(bridge, repo, customScope, testDispatcher, testDispatcher)

        // Seed an active sidecar in trash
        val payload = File(trashDir, "0000000000000001.payload")
        payload.writeText("hello payload")
        val sidecar = File(trashDir, "0000000000000001.lftrash")
        val scStream = javaClass.getResourceAsStream("/fixtures/0000000000000042.lftrash")!!
        sidecar.writeBytes(scStream.readBytes())

        controller.loadTrashProjection()
        assertNull(controller.undoState.value)

        val origFile = File(testDir, "test.txt")
        origFile.writeText("sample")
        controller.triggerUndo(1L, origFile.absolutePath)
        testDispatcher.scheduler.runCurrent()

        val activeUndo = controller.undoState.value
        assertNotNull(activeUndo)

        // Advance 4900ms: still active
        testDispatcher.scheduler.advanceTimeBy(4900L)
        testDispatcher.scheduler.runCurrent()
        assertNotNull(controller.undoState.value)

        // Advance past 5000ms: expires
        testDispatcher.scheduler.advanceTimeBy(200L)
        testDispatcher.scheduler.runCurrent()
        assertNull(controller.undoState.value)
    }

    @Test
    fun testRestoreConflictResolutionKeepBoth() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val customScope = TestScope(testDispatcher)
        val controller = TrashController(bridge, repo, customScope, testDispatcher, testDispatcher)

        val targetFile = File(testDir, "budget.xlsx")
        targetFile.writeText("existing version")

        val payload = File(trashDir, "0000000000000042.payload")
        payload.writeText("trashed version")
        val scStream = javaClass.getResourceAsStream("/fixtures/0000000000000042.lftrash")!!
        val sidecar = File(trashDir, "0000000000000042.lftrash")
        sidecar.writeBytes(scStream.readBytes())

        controller.reconcileWithDisk(trashDir)
        testDispatcher.scheduler.advanceUntilIdle()

        var conflictEncountered = false
        controller.restoreItem(
            id = 0x42L,
            trashDir = trashDir,
            targetPathOverride = targetFile.absolutePath,
            onConflict = { conflictPath, resolve ->
                conflictEncountered = true
                resolve(ConflictResolution.KEEP_BOTH)
            },
            onRestored = {}
        )
        testDispatcher.scheduler.advanceUntilIdle()

        assertTrue(conflictEncountered)
        assertTrue(targetFile.exists())
        assertEquals("existing version", targetFile.readText())

        val keepBothFile = File(testDir, "budget (1).xlsx")
        assertTrue(keepBothFile.exists())
        assertEquals("trashed version", keepBothFile.readText())
        assertFalse(sidecar.exists())
    }

    @Test
    fun testPurgeAndEmptyTrash() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val customScope = TestScope(testDispatcher)
        val controller = TrashController(bridge, repo, customScope, testDispatcher, testDispatcher)

        val pl1 = File(trashDir, "0000000000000001.payload")
        pl1.writeText("p1")
        val sc1 = File(trashDir, "0000000000000001.lftrash")
        sc1.writeText("s1")

        val pl2 = File(trashDir, "0000000000000002.payload")
        pl2.writeText("p2")
        val sc2 = File(trashDir, "0000000000000002.lftrash")
        sc2.writeText("s2")

        val nomedia = File(trashDir, ".nomedia")
        nomedia.createNewFile()

        controller.purgeItem(1L, trashDir)
        testDispatcher.scheduler.advanceUntilIdle()

        assertFalse(pl1.exists())
        assertFalse(sc1.exists())
        assertTrue(pl2.exists())
        assertTrue(sc2.exists())

        controller.emptyTrash(trashDir)
        testDispatcher.scheduler.advanceUntilIdle()

        assertFalse(pl2.exists())
        assertFalse(sc2.exists())
        assertTrue(nomedia.exists())
    }

    @Test
    fun oneUndoCoversEveryFileOfADelete() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var next = 0L
        val batch = object : FakeBridgeClient() {
            override suspend fun trashEntry(pathBytes: ByteArray, flags: Int, trashDirBytes: ByteArray?): Pair<Int, Long> =
                if (pathBytes.decodeToString().endsWith("bad")) Errors.ERR_ACCES to 0L else Errors.OK to ++next
        }
        val controller = TrashController(batch, repo, TestScope(dispatcher), dispatcher, dispatcher)

        val statuses = controller.moveAllToTrash(listOf("/t/a", "/t/bad", "/t/b").map { it.encodeToByteArray() }) { null }

        assertEquals(listOf(Errors.OK, Errors.ERR_ACCES, Errors.OK), statuses)
        assertEquals(listOf(1L, 2L), controller.undoState.value?.ids)

        // Nothing moved: the earlier undo must stay available.
        controller.moveAllToTrash(listOf("/t/bad".encodeToByteArray())) { null }
        assertEquals(listOf(1L, 2L), controller.undoState.value?.ids)
    }
}
