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

        override suspend fun archiveCreate(
            format: Int,
            level: Int,
            destPathBytes: ByteArray,
            items: List<ByteArray>,
            onProgress: ((Long, Long, Long, Long, Int) -> Unit)?,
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
        ): Pair<Int, Long> {
            extractArchive = archiveBytes.decodeToString()
            extractDest = destDirBytes.decodeToString()
            onProgress?.invoke(300L, 600L, 150L, 2L, 1)
            return Errors.OK to 600L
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
    fun dismiss_cancelsActiveJobAndResetsState() {
        controller.openCreate(listOf("/storage/f1.txt"), "/storage")
        assertEquals(ArchiveDialogType.CREATE, controller.uiState.value.dialogType)

        controller.dismiss()
        assertEquals(ArchiveDialogType.NONE, controller.uiState.value.dialogType)
    }
}
