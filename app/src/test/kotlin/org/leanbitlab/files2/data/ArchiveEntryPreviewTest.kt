package org.leanbitlab.files2.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.leanbitlab.files2.data.repo.ArchiveOperationException
import org.leanbitlab.files2.data.repo.ArchiveRepository
import org.leanbitlab.files2.generated.Errors
import org.leanbitlab.files2.test.FakeBridgeClient
import org.leanbitlab.files2.ui.state.ActiveDialog
import org.leanbitlab.files2.ui.state.DirScreenModel
import org.leanbitlab.files2.ui.state.DirUiState
import org.leanbitlab.files2.vfs.ArchiveVirtualTree
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ArchiveEntryPreviewTest {

    private lateinit var context: Context
    private lateinit var bridge: TestEntryBridge
    private lateinit var repo: ArchiveRepository

    private class TestEntryBridge : FakeBridgeClient() {
        var status: Int = Errors.OK
        var payloadText: String = "hello from archive"
        var lastArchive: String = ""
        var lastEntry: String = ""
        var lastDest: String = ""

        override suspend fun archiveExtractEntry(
            archiveBytes: ByteArray,
            entryPathBytes: ByteArray,
            destFileBytes: ByteArray,
            passwordBytes: ByteArray?,
        ): Pair<Int, Long> {
            lastArchive = archiveBytes.decodeToString()
            lastEntry = entryPathBytes.decodeToString()
            lastDest = destFileBytes.decodeToString()
            if (status == Errors.OK) {
                File(lastDest).writeText(payloadText)
                return Errors.OK to payloadText.length.toLong()
            }
            return status to 0L
        }
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        bridge = TestEntryBridge()
        repo = ArchiveRepository(bridge, context, null)
        repo.clearPreviewCache()
    }

    @After
    fun tearDown() {
        repo.clearPreviewCache()
    }

    @Test
    fun resolveArchiveAndEntry_parsesRootAndNestedPaths() {
        assertEquals("/tmp/a.zip" to "notes.txt", ArchiveVirtualTree.resolveArchiveAndEntry("zip:/tmp/a.zip", "notes.txt"))
        assertEquals("/tmp/a.zip" to "docs/sub/notes.txt", ArchiveVirtualTree.resolveArchiveAndEntry("zip:/tmp/a.zip!docs/sub/", "notes.txt"))
        assertEquals("/tmp/b.tar.gz" to "src/main.zig", ArchiveVirtualTree.resolveArchiveAndEntry("archive:/tmp/b.tar.gz!src", "main.zig"))
    }

    @Test
    fun extractEntryToTemp_createsTempFileAndClearRemovesIt() = runBlocking {
        val result = repo.extractEntryToTemp("/tmp/demo.zip", "docs/readme.txt")
        assertTrue(result.isSuccess)
        val file = result.getOrThrow()
        assertEquals("readme.txt", file.name)
        assertTrue(file.exists())
        assertEquals("hello from archive", file.readText())
        assertTrue(file.absolutePath.contains("archive_preview"))
        assertEquals("/tmp/demo.zip", bridge.lastArchive)
        assertEquals("docs/readme.txt", bridge.lastEntry)

        repo.clearPreviewCache()
        assertFalse(file.exists())
    }

    @Test
    fun extractEntryToTemp_cleansUpPreviewDirOnError() = runBlocking {
        bridge.status = Errors.ERR_NOENT
        val result = repo.extractEntryToTemp("/tmp/demo.zip", "missing.txt")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is ArchiveOperationException)
        val previewRoot = File(context.cacheDir, "archive_preview")
        assertEquals(0, previewRoot.listFiles()?.size ?: 0)
    }

    @Test
    fun openArchiveEntry_tracksPreviewAndDeletesWhenDialogDismissed() {
        val model = DirScreenModel(
            bridge = bridge,
            appFilesDir = context.filesDir,
            externalRootDir = null,
            archiveRepo = repo,
            context = context,
        )
        try {
            model.setTestState(DirUiState(currentPathDisplay = "zip:/tmp/demo.zip!docs"))
            var openedFile: File? = null
            model.openArchiveEntry("notes.txt") { tempFile ->
                openedFile = tempFile
                model.dialogCoordinator.trackPreviewFile(tempFile)
                model.dialogCoordinator.showTextViewerDialog(tempFile.absolutePath)
            }
            val file = checkNotNull(openedFile)
            assertEquals("docs/notes.txt", bridge.lastEntry)
            assertTrue(file.exists())
            assertEquals(ActiveDialog.TextViewer(file.absolutePath), model.state.value.activeDialog)

            model.dialogCoordinator.dismissDialog()
            assertFalse(file.exists())
            assertFalse(checkNotNull(file.parentFile).exists())
            assertNull(model.state.value.activeDialog)
        } finally {
            model.close()
        }
    }
}
