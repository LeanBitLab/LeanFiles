package org.leanbitlab.files2.ui.state

import org.leanbitlab.files2.data.model.JobStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.leanbitlab.files2.data.model.ItemStatus
import org.leanbitlab.files2.data.model.TransferItem
import org.leanbitlab.files2.data.repo.FolderPlan
import org.leanbitlab.files2.data.repo.NewTransferItem
import org.leanbitlab.files2.data.repo.TransferStore
import org.leanbitlab.files2.generated.Errors
import org.leanbitlab.files2.host.FileBridge
import org.leanbitlab.files2.host.SafHost
import java.io.File

/**
 * Rows made by expanding a folder carry a prefix on the source path (real paths start with "/"),
 * so the meaning survives restarts and retries.
 */
object TreeRows {
    private const val FILE = "tree-file:"
    private const val CLEANUP = "tree-rmdir:"

    fun file(path: String) = FILE + path
    fun cleanup(path: String) = CLEANUP + path
    fun isFile(src: String) = src.startsWith(FILE)
    fun isCleanup(src: String) = src.startsWith(CLEANUP)
    fun path(src: String) = src.removePrefix(FILE).removePrefix(CLEANUP)
}

/** What to do with one queued item. */
sealed interface TransferStep {
    /** [extraFlags] are added to the transfer mode flags. */
    data class Run(val src: String, val dst: String, val extraFlags: Int = 0) : TransferStep
    data object Skip : TransferStep
    /** A folder item was replaced by the rows for its contents. */
    data object Expanded : TransferStep
    data class Fail(val code: Int) : TransferStep
}

private const val NO_CLOBBER = 2

internal class TransferPreparer(
    private val bridge: FileBridge,
    private val store: TransferStore,
    private val ask: suspend (TransferItem, Boolean) -> TransferConflictResolution,
    private val uniqueName: (String) -> String,
    private val trashExisting: suspend (String) -> Int,
) {
    suspend fun prepare(item: TransferItem): TransferStep {
        if (TreeRows.isFile(item.srcPath)) {
            // Its folder was newly made, so anything in the way arrived since: never overwrite it.
            if (TrashFileOps.present(File(item.dstPath))) return TransferStep.Fail(Errors.ERR_EXISTS)
            return TransferStep.Run(TreeRows.path(item.srcPath), item.dstPath, NO_CLOBBER)
        }
        if (!item.srcPath.startsWith("/")) return TransferStep.Run(item.srcPath, item.dstPath)

        val src = File(item.srcPath)
        val dst = File(item.dstPath)
        val isFolder = FolderPlan.isRealFolder(src)
        val same = FolderPlan.samePlace(src, dst)
        if (!same && isFolder && FolderPlan.isInside(dst, src)) return TransferStep.Fail(Errors.ERR_INVALID_ARG)
        // Listed before any conflict choice, so an unreadable folder changes nothing.
        val plan = if (isFolder) FolderPlan.walk(src) ?: return TransferStep.Fail(Errors.ERR_ACCES) else null

        var target = item.dstPath
        if (same) {
            if (ask(item, false) != TransferConflictResolution.KEEP_BOTH) return TransferStep.Skip
            target = uniqueName(target)
        } else if (TrashFileOps.present(dst)) {
            when (ask(item, true)) {
                TransferConflictResolution.SKIP -> return TransferStep.Skip
                TransferConflictResolution.KEEP_BOTH -> target = uniqueName(target)
                TransferConflictResolution.REPLACE -> {
                    // Replacing a folder that holds the source would take the source with it.
                    if (FolderPlan.isInside(src, dst)) return TransferStep.Fail(Errors.ERR_INVALID_ARG)
                    if (isFolder || FolderPlan.isRealFolder(dst)) {
                        val status = trashExisting(item.dstPath)
                        if (status != Errors.OK) return TransferStep.Fail(status)
                    }
                }
            }
        }
        return if (plan == null) TransferStep.Run(item.srcPath, target) else expand(item, target, plan)
    }

    /** A move within one folder is a no-op and is skipped before anything is asked. */
    fun isNoOpMove(item: TransferItem): Boolean =
        item.srcPath.startsWith("/") && FolderPlan.samePlace(File(item.srcPath), File(item.dstPath))

    private suspend fun expand(item: TransferItem, target: String, plan: FolderPlan): TransferStep {
        for (folder in listOf("") + plan.folders) {
            val path = if (folder.isEmpty()) target else "$target/$folder"
            val (status, _) = bridge.mkdir(path.encodeToByteArray())
            if (status != Errors.OK) return TransferStep.Fail(status)
        }
        val files = plan.files.map { (name, size) ->
            NewTransferItem(TreeRows.file("${item.srcPath}/$name"), "$target/$name", size)
        }
        val links = plan.links.map { name ->
            NewTransferItem(
                TreeRows.file("${item.srcPath}/$name"), "$target/$name", 0L, ItemStatus.FAILED, Errors.ERR_UNSUPPORTED,
            )
        }
        // Source folders, deepest first. A move removes each one only if it ended up empty.
        val cleanups = (plan.folders.asReversed().map { "${item.srcPath}/$it" } + item.srcPath)
            .map { NewTransferItem(TreeRows.cleanup(it), target, 0L) }
        store.expandItem(item, files + links + cleanups, files.size + links.size)
        return TransferStep.Expanded
    }

    /** Deletes the part files cancelled jobs left behind, then the jobs. Also covers a cancel before a restart. */
    suspend fun discardCancelledJobs() {
        for (id in store.cancelledJobIds()) {
            for (item in store.itemsWithPart(id)) {
                val src = TreeRows.path(item.srcPath).encodeToByteArray()
                bridge.discardPartial(src, item.dstPath.encodeToByteArray())
                // Keep both wrote to the first free name, which the item does not record.
                if (!TreeRows.isFile(item.srcPath)) {
                    val free = uniqueName(item.dstPath)
                    if (free != item.dstPath) bridge.discardPartial(src, free.encodeToByteArray())
                }
            }
            store.deleteJob(id)
        }
    }

    /** Non-recursive: anything left in the folder, including files added during the move, keeps it. */
    suspend fun removeIfEmpty(path: String) {
        val folder = File(path)
        if (FolderPlan.isRealFolder(folder) && folder.list()?.isEmpty() == true) {
            bridge.deleteEntry(path.encodeToByteArray(), 0)
        }
    }
}

/** Native code copies plain paths only, so items in added folders go by theirs. Null when one has none it can use. */
internal fun plainPairs(items: List<Pair<String, String>>): List<Pair<String, String>>? = items.map { (src, dst) ->
    val from = SafHost.plainPath(src) ?: return null
    val to = SafHost.plainPath(dst) ?: return null
    if (from != src && File(from).parentFile?.canRead() != true) return null
    if (to != dst && File(to).parentFile?.canWrite() != true) return null
    from to to
}

/** Replace goes through the app trash; notices are posted on the UI [scope]. */
fun TransferController.connect(
    trash: TrashController,
    mutations: FileMutationsController,
    scope: CoroutineScope,
    notice: (String) -> Unit,
) {
    trashExisting = { path ->
        val dir = mutations.resolveCurrentTrashDir(path)
        trash.moveToTrash(path.encodeToByteArray(), dir?.absolutePath?.encodeToByteArray())
    }
    onNotice = { text -> scope.launch { notice(text) } }
}

/** A job left paused (by a restart) as progress, so the strip and queue offer to resume it. */
internal fun TransferStore.pausedProgress(): ActiveTransferProgress? =
    getActiveJobs().firstOrNull { it.status == JobStatus.PAUSED }?.let {
        ActiveTransferProgress(
            jobId = it.id, totalItems = it.totalItems, transferredBytes = it.transferredBytes,
            totalBytes = it.totalBytes, isPaused = true,
        )
    }

internal fun TransferStore.requeuePaused() =
    getActiveJobs().filter { it.status == JobStatus.PAUSED }.forEach { setJobStatus(it.id, JobStatus.QUEUED) }

internal fun TransferStore.pauseUnfinished() =
    getActiveJobs().filter { it.status != JobStatus.PAUSED && hasUnfinished(it.id) }.forEach { setJobStatus(it.id, JobStatus.PAUSED) }
