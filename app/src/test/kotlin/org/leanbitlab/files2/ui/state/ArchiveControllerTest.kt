package org.leanbitlab.files2.ui.state

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.leanbitlab.files2.data.model.ArchiveCompressionLevel
import org.leanbitlab.files2.data.model.ArchiveEntry
import org.leanbitlab.files2.data.model.ArchiveFormat
import org.leanbitlab.files2.data.model.ArchiveListResult
import org.leanbitlab.files2.data.repo.ArchiveRepository
import org.leanbitlab.files2.generated.Errors
import org.leanbitlab.files2.test.FakeBridgeClient
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ArchiveControllerTest {

    private val testDispatcher = StandardTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    private lateinit var context: Context
    private lateinit var fakeBridge: FakeArchiveBridge
    private lateinit var repo: ArchiveRepository
    private lateinit var controller: ArchiveController

    class FakeArchiveBridge : FakeBridgeClient() {
        var createFormat: Int = 0
        var createDest: String = ""
        var createItems: List<String> = emptyList()
        var extractArchive: String = ""
        var extractDest: String = ""
        var extractStatus: Int = Errors.OK

        override suspend fun archiveCreate(
            format: Int,
            level: Int,
            destPathBytes: ByteArray,
            items: List<ByteArray>,
            onProgress: ((Long, Long, Long, Long, Int) -> Unit)?,
            passwordBytes: ByteArray?,
        ): Pair<Int, Long> {
            createFormat = format
            createDest = destPathBytes.decodeToString()
            createItems = items.map { it.decodeToString() }
            onProgress?.invoke(500L, 1000L, 250L, 2L, 1)
            return Errors.OK to 1000L
        }

        override suspend fun archiveExtract(
            archiveBytes: ByteArray,
            destDirBytes: ByteArray,
            onProgress: ((Long, Long, Long, Long, Int) -> Unit)?,
            passwordBytes: ByteArray?,
        ): Pair<Int, Long> {
            extractArchive = archiveBytes.decodeToString()
            extractDest = destDirBytes.decodeToString()
            onProgress?.invoke(300L, 600L, 150L, 2L, 1)
            return extractStatus to if (extractStatus == Errors.OK) 600L else 0L
        }
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        fakeBridge = FakeArchiveBridge()
        repo = ArchiveRepository(fakeBridge, context, null)
        controller = ArchiveController(repo, testScope, testDispatcher)
    }

    @Test
    fun takenArchiveNameIsAskedAboutBeforeAnythingIsWritten() {
        val dir = java.io.File.createTempFile("lf_name", "").apply { delete(); mkdirs() }
        java.io.File(dir, "backup.tar.gz").writeText("old")
        controller.openCreate(listOf("/src/a"), dir.absolutePath)
        controller.selectCreateFormat(org.leanbitlab.files2.data.model.ArchiveFormat.TAR_GZ)
        controller.updateCreateName("backup.tar.gz")

        controller.confirmCreate()
        assertEquals("${dir.absolutePath}/backup.tar.gz", controller.uiState.value.existingDest)
        assertEquals(false, controller.uiState.value.isOperating)

        controller.createKeepingBoth()
        assertEquals("backup (1).tar.gz", controller.uiState.value.createName)
        assertEquals(null, controller.uiState.value.existingDest)
    }

    @Test
    fun openCreate_setsDefaultArchiveNameAndFormat() {
        controller.openCreate(listOf("/storage/f1.txt"), "/storage")
        val state = controller.uiState.value

        assertEquals(ArchiveDialogType.CREATE, state.dialogType)
        assertEquals("f1.zip", state.createName)
        assertEquals(ArchiveFormat.ZIP, state.createFormat)
        assertEquals(ArchiveCompressionLevel.DEFAULT, state.createLevel)
        assertEquals(1, state.createItems.size)
    }

    @Test
    fun selectCreateFormat_updatesExtension() {
        controller.openCreate(listOf("/storage/f1.txt"), "/storage")
        controller.selectCreateFormat(ArchiveFormat.TAR_GZ)

        val state = controller.uiState.value
        assertEquals(ArchiveFormat.TAR_GZ, state.createFormat)
        assertEquals("f1.tar.gz", state.createName)
    }

    @Test
    fun confirmCreate_emptyName_setsError() {
        controller.openCreate(listOf("/storage/f1.txt"), "/storage")
        controller.updateCreateName("   ")
        controller.confirmCreate()

        val state = controller.uiState.value
        assertNotNull(state.errorMessage)
        assertFalse(state.isOperating)
    }

    @Test
    fun confirmCreate_invokesRepositoryAndReportsProgress() = testScope.runTest {
        controller.openCreate(listOf("/storage/f1.txt", "/storage/f2.txt"), "/storage")
        var successCalled = false
        controller.confirmCreate(onSuccess = { successCalled = true })

        advanceUntilIdle()

        assertTrue(successCalled)
        assertEquals(ArchiveDialogType.NONE, controller.uiState.value.dialogType)
        assertEquals(ArchiveFormat.ZIP.code, fakeBridge.createFormat)
        assertEquals("/storage/archive.zip", fakeBridge.createDest)
        assertEquals(2, fakeBridge.createItems.size)
    }

    @Test
    fun openExtract_setsDefaultDestination() {
        controller.openExtract("/storage/archive.zip", "/storage")
        val state = controller.uiState.value

        assertEquals(ArchiveDialogType.EXTRACT, state.dialogType)
        assertEquals("/storage/archive.zip", state.extractArchivePath)
        assertEquals("/storage/archive", state.extractDestDir)
    }

    @Test
    fun openExtract_retainsViewerResultWhenOpeningSameArchive() {
        val dummyEntries = listOf(ArchiveEntry("file.txt", 4096L, 2048L, 0L, false))
        val sampleList = ArchiveListResult(dummyEntries, 4096L, 2048L)
        controller.openViewer("/storage/archive.zip")
        // Simulate viewer loaded
        controller.updateExtractDest("/storage/other")
        val field = ArchiveController::class.java.getDeclaredField("_uiState")
        field.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        val flow = field.get(controller) as kotlinx.coroutines.flow.MutableStateFlow<ArchiveUiState>
        flow.value = flow.value.copy(viewerResult = sampleList)

        controller.openExtract("/storage/archive.zip", "/storage")
        val state = controller.uiState.value
        assertEquals(ArchiveDialogType.EXTRACT, state.dialogType)
        assertNotNull(state.viewerResult)
        assertEquals(4096L, state.viewerResult?.totalUncompressedBytes)
    }

    @Test
    fun confirmExtract_invokesRepositoryAndCloses() = testScope.runTest {
        controller.openExtract("/storage/archive.zip", "/storage")
        var successCalled = false
        controller.confirmExtract(onSuccess = { successCalled = true })

        advanceUntilIdle()

        assertTrue(successCalled)
        assertEquals(ArchiveDialogType.NONE, controller.uiState.value.dialogType)
        assertEquals("/storage/archive.zip", fakeBridge.extractArchive)
        assertEquals("/storage/archive", fakeBridge.extractDest)
    }

    @Test
    fun confirmExtract_suppliesTotalUncompressedBytesToProgress() = testScope.runTest {
        val dummyEntries = listOf(ArchiveEntry("doc.pdf", 8192L, 4096L, 0L, false))
        val sampleList = ArchiveListResult(dummyEntries, 8192L, 4096L)
        controller.openViewer("/storage/archive.zip")
        val field = ArchiveController::class.java.getDeclaredField("_uiState")
        field.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        val flow = field.get(controller) as kotlinx.coroutines.flow.MutableStateFlow<ArchiveUiState>
        flow.value = flow.value.copy(viewerResult = sampleList)

        controller.openExtract("/storage/archive.zip", "/storage")
        var progressReportedTotal = 0L
        controller.confirmExtract()
        // Progress immediately initialized with totalUncompressedBytes
        assertEquals(8192L, controller.uiState.value.progress.totalBytes)

        advanceUntilIdle()
        assertEquals(ArchiveDialogType.NONE, controller.uiState.value.dialogType)
    }

    @Test
    fun confirmExtract_setsErrorMessageAndKeepsDialogOpenOnFailure() = testScope.runTest {
        val tempDest = java.nio.file.Files.createTempDirectory("extract_err_dest").toFile()
        try {
            fakeBridge.extractStatus = Errors.ERR_IO
            controller.openExtract("/storage/archive.zip", tempDest.parentFile?.absolutePath ?: "/storage")
            controller.updateExtractDest(tempDest.absolutePath)
            var successCalled = false
            controller.confirmExtract(onSuccess = { successCalled = true })

            advanceUntilIdle()

            assertFalse(successCalled)
            assertFalse(controller.uiState.value.isOperating)
            assertEquals(ArchiveDialogType.EXTRACT, controller.uiState.value.dialogType)
            val err = controller.uiState.value.errorMessage
            assertNotNull(err)
            assertTrue(err?.contains("Extraction failed") == true)
        } finally {
            tempDest.deleteRecursively()
        }
    }

    @Test
    fun dismiss_cancelsActiveJobAndResetsState() {
        controller.openCreate(listOf("/storage/f1.txt"), "/storage")
        assertEquals(ArchiveDialogType.CREATE, controller.uiState.value.dialogType)

        controller.dismiss()
        assertEquals(ArchiveDialogType.NONE, controller.uiState.value.dialogType)
    }
}
