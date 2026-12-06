package org.leanbitlab.files2.ui.state

import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import org.junit.After
import org.junit.Before
import org.junit.runner.RunWith
import org.leanbitlab.files2.data.db.LeanDatabaseHelper
import org.leanbitlab.files2.data.model.JobOpType
import org.leanbitlab.files2.data.repo.TransferStore
import org.leanbitlab.files2.generated.Errors
import org.leanbitlab.files2.test.FakeBridgeClient
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
abstract class FolderTransferBase {
    val dispatcher = StandardTestDispatcher()
    val scope = TestScope(dispatcher)
    lateinit var helper: LeanDatabaseHelper
    lateinit var store: TransferStore
    lateinit var root: File
    lateinit var controller: TransferController
    val bridge = DiskBridge()
    val notices = mutableListOf<String>()

    /** Behaves like the native ops on real files, including rejecting a directory transfer. */
    class DiskBridge : FakeBridgeClient() {
        val transfers = mutableListOf<String>()
        var failName: String? = null
        var beforeTransfer: (String) -> Unit = {}

        override suspend fun transfer(
            srcBytes: ByteArray,
            dstBytes: ByteArray,
            modeFlags: Int,
            onProgress: ((Long, Long, Long, Long) -> Unit)?,
        ): Pair<Int, Long> {
            val src = File(srcBytes.decodeToString())
            val dst = File(dstBytes.decodeToString())
            beforeTransfer(src.path)
            transfers += src.path
            if (src.name == failName) return Errors.ERR_IO to 0L
            if (!src.isFile) return Errors.ERR_INVALID_ARG to 0L
            if (modeFlags and 2 != 0 && dst.exists()) return Errors.ERR_EXISTS to 0L
            val bytes = src.readBytes()
            dst.writeBytes(bytes)
            if (modeFlags and 1 != 0) src.delete()
            return Errors.OK to bytes.size.toLong()
        }

        override suspend fun mkdir(pathBytes: ByteArray): Pair<Int, Unit> {
            val dir = File(pathBytes.decodeToString())
            return (if (dir.mkdir()) Errors.OK else Errors.ERR_EXISTS) to Unit
        }

        override suspend fun deleteEntry(pathBytes: ByteArray, flags: Int): Pair<Int, Unit> {
            check(flags == 0) { "a move must never delete recursively" }
            return (if (File(pathBytes.decodeToString()).delete()) Errors.OK else Errors.ERR_IO) to Unit
        }
    }

    @Before
    fun setUp() {
        helper = LeanDatabaseHelper(ApplicationProvider.getApplicationContext(), "test_folder_transfer.db")
        helper.writableDatabase.execSQL("DELETE FROM jobs")
        helper.writableDatabase.execSQL("DELETE FROM job_items")
        store = TransferStore(helper)
        root = Files.createTempDirectory("folder_transfer").toFile()
        controller = newController()
    }

    @After
    fun tearDown() {
        controller.close()
        helper.close()
    }

    fun newController() = TransferController(bridge, store, scope, dispatcher).also {
        it.onNotice = { text -> notices += text }
        it.trashExisting = { path ->
            val trash = File(root, "trash").apply { mkdirs() }
            val from = File(path)
            if (from.renameTo(File(trash, from.name))) Errors.OK else Errors.ERR_IO
        }
    }

    fun run() = dispatcher.scheduler.advanceUntilIdle()
    fun file(path: String, text: String) = File(root, path).apply { parentFile?.mkdirs(); writeText(text) }
    fun dir(path: String) = File(root, path).apply { mkdirs() }
    fun at(path: String) = File(root, path)

    fun tree(base: String): List<String> =
        at(base).walkTopDown().drop(1).map { it.relativeTo(at(base)).path + if (it.isDirectory) "/" else "" }.sorted().toList()

    fun sourceTree() {
        file("src/folder/a.txt", "TOP")
        file("src/folder/.hidden", "HID")
        file("src/folder/sub/b.txt", "DEEP!")
        dir("src/folder/empty")
        dir("dest")
    }

    val full = listOf(".hidden", "a.txt", "empty/", "sub/", "sub/b.txt")

    fun start(op: JobOpType, src: String, dst: String): Long {
        val id = controller.enqueueTransfer(op, listOf(at(src).path to at(dst).path), listOf(0L))
        run()
        return id
    }

    fun answer(choice: TransferConflictResolution) {
        controller.resolveConflict(choice, false)
        run()
    }

    fun jobStatus(id: Long) = store.getActiveJobs().firstOrNull { it.id == id }?.status
}
