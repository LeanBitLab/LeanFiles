package org.leanbitlab.files2.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.leanbitlab.files2.data.model.ArchiveCompressionLevel
import org.leanbitlab.files2.data.model.ArchiveFormat
import org.leanbitlab.files2.data.repo.ArchiveOperationException
import org.leanbitlab.files2.data.repo.ArchiveRepository
import org.leanbitlab.files2.generated.Errors
import org.leanbitlab.files2.test.FakeBridgeClient
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ArchiveRepositoryTest {

    private lateinit var context: Context
    private lateinit var fakeBridge: TestArchiveBridge
    private lateinit var repo: ArchiveRepository

    class TestArchiveBridge : FakeBridgeClient() {
        var listPayload: ByteArray? = null
        var listStatus: Int = Errors.OK
        var extractStatus: Int = Errors.OK
        var extractBytes: Long = 1024L
        var createStatus: Int = Errors.OK
        var createBytes: Long = 2048L

        var lastListPath: String = ""
        var lastExtractArchive: String = ""
        var lastExtractDest: String = ""
        var lastCreateFormat: Int = 0
        var lastCreateDest: String = ""
        var lastCreateItems: List<String> = emptyList()

        override suspend fun archiveList(pathBytes: ByteArray): Pair<Int, ByteArray?> {
            lastListPath = pathBytes.decodeToString()
            return listStatus to listPayload
        }

        override suspend fun archiveExtract(
            archiveBytes: ByteArray,
            destDirBytes: ByteArray,
            onProgress: ((Long, Long, Long, Long, Int) -> Unit)?,
            passwordBytes: ByteArray?,
        ): Pair<Int, Long> {
            lastExtractArchive = archiveBytes.decodeToString()
            lastExtractDest = destDirBytes.decodeToString()
            return extractStatus to extractBytes
        }

        override suspend fun archiveCreate(
            format: Int,
            level: Int,
            destPathBytes: ByteArray,
            items: List<ByteArray>,
            onProgress: ((Long, Long, Long, Long, Int) -> Unit)?,
            passwordBytes: ByteArray?,
        ): Pair<Int, Long> {
            lastCreateFormat = format
            lastCreateDest = destPathBytes.decodeToString()
            lastCreateItems = items.map { it.decodeToString() }
            return createStatus to createBytes
        }
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        fakeBridge = TestArchiveBridge()
        repo = ArchiveRepository(fakeBridge, context, null)
    }

    @Test
    fun listArchive_posixSuccess_returnsParsedEntries() = runBlocking {
        val entryName = "file.txt"
        val nameBytes = entryName.toByteArray(Charsets.UTF_8)
        val buf = ByteBuffer.allocate(24 + 30 + nameBytes.size).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(org.leanbitlab.files2.data.model.ArchiveWireParser.MAGIC_ARCL)
        buf.putInt(1) // format = ZIP
        buf.putInt(1) // count
        buf.putInt(0) // reserved
        buf.putLong(100L) // totalUncomp
        buf.putShort(nameBytes.size.toShort())
        buf.put(nameBytes)
        buf.putLong(100L) // size
        buf.putLong(50L) // compSize
        buf.putLong(1763300000L) // mtime
        buf.putInt(0) // flags (isDir = false)

        fakeBridge.listPayload = buf.array()
        fakeBridge.listStatus = Errors.OK

        val res = repo.listArchive("/storage/test.zip")
        assertTrue(res.isSuccess)
        val list = res.getOrThrow()
        assertEquals(1, list.entries.size)
        assertEquals("file.txt", list.entries[0].path)
        assertEquals("/storage/test.zip", fakeBridge.lastListPath)
    }

    @Test
    fun listArchive_bridgeError_returnsFailure() = runBlocking {
        fakeBridge.listStatus = Errors.ERR_NOENT
        fakeBridge.listPayload = null

        val res = repo.listArchive("/nonexistent.zip")
        assertTrue(res.isFailure)
        val ex = res.exceptionOrNull() as ArchiveOperationException
        assertEquals(Errors.ERR_NOENT, ex.code)
    }

    @Test
    fun createArchive_tarXzUnsupported_failsEarly() = runBlocking {
        val res = repo.createArchive(
            ArchiveFormat.TAR_XZ,
            ArchiveCompressionLevel.DEFAULT,
            "/storage/out.tar.xz",
            listOf("/storage/f1.txt"),
        )
        assertTrue(res.isFailure)
        val ex = res.exceptionOrNull() as ArchiveOperationException
        assertEquals(Errors.ERR_UNSUPPORTED, ex.code)
    }

    @Test
    fun createArchive_posixSuccess_invokesBridgeAndReturnsBytes() = runBlocking {
        val res = repo.createArchive(
            ArchiveFormat.ZIP,
            ArchiveCompressionLevel.FAST,
            "/storage/out.zip",
            listOf("/storage/f1.txt", "/storage/f2.txt"),
        )
        assertTrue(res.isSuccess)
        assertEquals(2048L, res.getOrThrow())
        assertEquals(ArchiveFormat.ZIP.code, fakeBridge.lastCreateFormat)
        assertEquals("/storage/out.zip", fakeBridge.lastCreateDest)
        assertEquals(2, fakeBridge.lastCreateItems.size)
    }

    @Test
    fun extractArchive_posixSuccess_invokesBridgeAndReturnsBytes() = runBlocking {
        val res = repo.extractArchive(
            "/storage/in.tar.gz",
            "/storage/out_dir",
        )
        assertTrue(res.isSuccess)
        assertEquals(1024L, res.getOrThrow())
        assertEquals("/storage/in.tar.gz", fakeBridge.lastExtractArchive)
        assertEquals("/storage/out_dir", fakeBridge.lastExtractDest)
    }

    @Test
    fun stagingDirectory_cleanedUp_afterOperation() = runBlocking {
        val archivesDir = File(context.cacheDir, "archives")
        archivesDir.deleteRecursively()

        // Test with non-existent SAF path without resolver (should clean up or not leak)
        val res = repo.listArchive("saf:content://tree/test.zip")
        assertTrue(res.isFailure)

        // Ensure no lingering sessions
        val children = archivesDir.listFiles() ?: emptyArray()
        assertTrue(children.isEmpty())
    }

    @Test
    fun createArchive_sevenZ_returnsUnsupported() = runBlocking {
        val res = repo.createArchive(
            ArchiveFormat.SEVEN_Z,
            ArchiveCompressionLevel.DEFAULT,
            "/storage/out.7z",
            listOf("/storage/f1.txt"),
        )
        assertTrue(res.isFailure)
        val ex = res.exceptionOrNull() as ArchiveOperationException
        assertEquals(Errors.ERR_UNSUPPORTED, ex.code)
        assertEquals(0, fakeBridge.lastCreateFormat)
    }

    @Test
    fun extractArchive_sevenZ_invokesBridgeAndReturnsBytes() = runBlocking {
        val res = repo.extractArchive("/storage/in.7z", "/storage/out_7z", password = "pw")
        assertTrue(res.isSuccess)
        assertEquals(1024L, res.getOrThrow())
        assertEquals("/storage/in.7z", fakeBridge.lastExtractArchive)
        assertEquals("/storage/out_7z", fakeBridge.lastExtractDest)
    }

    @Test
    fun extractArchive_folderThatCannotBeWritten_isNotReportedAsMissingPassword() = runBlocking<Unit> {
        val dest = File(context.cacheDir, "extract_dest").apply { mkdirs() }
        fakeBridge.extractStatus = Errors.ERR_ACCES
        fun code(r: Result<Long>) = (r.exceptionOrNull() as ArchiveOperationException).code
        assertEquals(Errors.ERR_ACCES, code(repo.extractArchive("/storage/in.zip", "${dest.path}/new")))
        assertTrue(dest.setWritable(false))
        try {
            assertEquals(Errors.ERR_IO, code(repo.extractArchive("/storage/in.zip", "${dest.path}/other")))
        } finally {
            dest.setWritable(true)
        }
    }
}
