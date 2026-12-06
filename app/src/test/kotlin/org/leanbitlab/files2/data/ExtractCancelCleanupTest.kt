package org.leanbitlab.files2.data

import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.leanbitlab.files2.data.repo.ArchiveRepository
import org.leanbitlab.files2.generated.Errors
import org.leanbitlab.files2.test.FakeBridgeClient
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

/** BUG-CANCEL-001: AC-CN-03. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExtractCancelCleanupTest {
    private val root: File = Files.createTempDirectory("extract_cancel").toFile()
    private val dest = File(root, "photos")
    private val outside = File(root, "outside.txt").apply { writeText("keep") }

    /** Writes partial output the way native would, then reports [status]. */
    private fun extract(status: Int) = runBlocking {
        val bridge = object : FakeBridgeClient() {
            override suspend fun archiveExtract(
                archiveBytes: ByteArray,
                destDirBytes: ByteArray,
                onProgress: ((Long, Long, Long, Long, Int) -> Unit)?,
                passwordBytes: ByteArray?,
            ): Pair<Int, Long> {
                File(dest, "sub").mkdirs()
                File(dest, "sub/partial.bin").writeText("partial")
                val link = File(dest, "link").toPath()
                if (!Files.isSymbolicLink(link)) Files.createSymbolicLink(link, outside.toPath())
                return status to 0L
            }
        }
        ArchiveRepository(bridge, ApplicationProvider.getApplicationContext(), null)
            .extractArchive(File(root, "photos.zip").path, dest.path)
    }

    @Test
    fun cancelledExtractionRemovesItsNewFolder() {
        assertTrue(extract(Errors.ERR_CANCELLED).isFailure)
        assertTrue(!dest.exists())
        assertEquals("keep", outside.readText())
    }

    @Test
    fun existingFolderIsNeverRemoved() {
        dest.mkdirs()
        File(dest, "mine.txt").writeText("mine")
        extract(Errors.ERR_CANCELLED)
        assertEquals("mine", File(dest, "mine.txt").readText())
    }

    @Test
    fun failedAndSucceededOutputIsKept() {
        extract(Errors.ERR_IO)
        assertTrue(File(dest, "sub/partial.bin").exists())
        dest.deleteRecursivelyWithoutLinks()
        extract(Errors.OK)
        assertTrue(File(dest, "sub/partial.bin").exists())
    }

    private fun File.deleteRecursivelyWithoutLinks() {
        File(this, "link").delete()
        deleteRecursively()
    }
}
