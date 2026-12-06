package org.leanbitlab.files2.ui.state

import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import org.junit.After
import org.junit.Before
import org.junit.runner.RunWith
import org.leanbitlab.files2.data.db.LeanDatabaseHelper
import org.leanbitlab.files2.data.repo.TransferStore
import org.leanbitlab.files2.generated.Errors
import org.leanbitlab.files2.host.BridgeReply
import org.leanbitlab.files2.host.DirSnapshot
import org.leanbitlab.files2.host.FileBridge
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
abstract class TransferControllerBase {
    lateinit var dbHelper: LeanDatabaseHelper
    lateinit var store: TransferStore
    val testDispatcher = StandardTestDispatcher()
    val testScope = TestScope(testDispatcher)

    open class FakeFileBridge : FileBridge {
        var lastSrc: String = ""
        var lastDst: String = ""
        var lastMode: Int = 0
        var returnStatus: Int = Errors.OK
        var returnBytes: Long = 100L

        open override suspend fun transfer(
            srcBytes: ByteArray,
            dstBytes: ByteArray,
            modeFlags: Int,
            onProgress: ((Long, Long, Long, Long) -> Unit)?,
        ): Pair<Int, Long> {
            lastSrc = srcBytes.decodeToString()
            lastDst = dstBytes.decodeToString()
            lastMode = modeFlags
            onProgress?.invoke(50L, 100L, 500L, 2L)
            return returnStatus to returnBytes
        }

        override suspend fun echo(bytes: ByteArray): BridgeReply = BridgeReply(0, bytes, 0)
        override suspend fun listDir(pathBytes: ByteArray, parentId: Long, sortMode: Int, filterFlags: Int): Pair<Int, DirSnapshot?> = 0 to null
        override suspend fun sortDir(snapshot: DirSnapshot, sortMode: Int, filterFlags: Int): Pair<Int, DirSnapshot> = 0 to snapshot
        override suspend fun mkdir(pathBytes: ByteArray): Pair<Int, Unit> = 0 to Unit
        override suspend fun rename(srcBytes: ByteArray, dstBytes: ByteArray, flags: Int): Pair<Int, Unit> = 0 to Unit
        override suspend fun deleteEntry(pathBytes: ByteArray, flags: Int): Pair<Int, Unit> = 0 to Unit
        override suspend fun trashEntry(pathBytes: ByteArray, flags: Int, trashDirBytes: ByteArray?): Pair<Int, Long> = 0 to 0L
        override suspend fun search(pathBytes: ByteArray, query: String): Pair<Int, DirSnapshot?> = 0 to null
        override suspend fun stat(pathBytes: ByteArray): Pair<Int, ByteArray?> = 0 to null
        override suspend fun hash(pathBytes: ByteArray): Pair<Int, ByteArray?> = 0 to null
        override suspend fun dirSize(pathBytes: ByteArray): Pair<Int, ByteArray?> = 0 to null
        override suspend fun archiveList(pathBytes: ByteArray): Pair<Int, ByteArray?> = 0 to null
        override suspend fun archiveExtract(
            archiveBytes: ByteArray,
            destDirBytes: ByteArray,
            onProgress: ((Long, Long, Long, Long, Int) -> Unit)?,
            passwordBytes: ByteArray?,
        ): Pair<Int, Long> = 0 to 0L
        override suspend fun archiveExtractEntry(
            archiveBytes: ByteArray,
            entryPathBytes: ByteArray,
            destFileBytes: ByteArray,
            passwordBytes: ByteArray?,
        ): Pair<Int, Long> = 0 to 0L
        override suspend fun archiveCreate(
            format: Int,
            level: Int,
            destPathBytes: ByteArray,
            items: List<ByteArray>,
            onProgress: ((Long, Long, Long, Long, Int) -> Unit)?,
            passwordBytes: ByteArray?,
        ): Pair<Int, Long> = 0 to 0L
        override suspend fun parseHtml(input: ByteArray, isRawBytes: Boolean, isDocx: Boolean): Pair<Int, ByteArray?> = 0 to null
        override suspend fun decryptPdf(srcPathBytes: ByteArray, dstPathBytes: ByteArray, passwordBytes: ByteArray): Pair<Int, Long> = Errors.ERR_UNSUPPORTED to 0L
        override fun close() {}
    }

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        dbHelper = LeanDatabaseHelper(context, "test_transfer_ctrl.db")
        store = TransferStore(dbHelper)
    }

    @After
    fun tearDown() {
        dbHelper.close()
    }
}
