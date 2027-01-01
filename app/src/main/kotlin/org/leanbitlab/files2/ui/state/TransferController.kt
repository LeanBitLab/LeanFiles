package org.leanbitlab.files2.ui.state

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.leanbitlab.files2.data.model.ItemStatus
import org.leanbitlab.files2.data.model.JobOpType
import org.leanbitlab.files2.data.model.JobStatus
import org.leanbitlab.files2.data.model.TransferItem
import org.leanbitlab.files2.data.repo.TransferStore
import org.leanbitlab.files2.generated.Errors
import org.leanbitlab.files2.host.FileBridge
import org.leanbitlab.files2.host.OperationProgress
import java.io.File

class TransferController(
    private val bridge: FileBridge,
    private val store: TransferStore,
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : AutoCloseable {
    private val _progress = MutableStateFlow(ActiveTransferProgress())
    val progress: StateFlow<ActiveTransferProgress> = _progress.asStateFlow()

    private val _conflictPrompt = MutableStateFlow<ConflictPrompt?>(null)
    val conflictPrompt: StateFlow<ConflictPrompt?> = _conflictPrompt.asStateFlow()

    var onQueueCompleted: (() -> Unit)? = null

    /** Moves an item that Replace would remove to trash. The default refuses, so nothing is lost. */
    var trashExisting: suspend (String) -> Int = { Errors.ERR_UNSUPPORTED }
    var onNotice: (String) -> Unit = {}

    private val preparer = TransferPreparer(
        bridge, store, ::resolveFor, { TrashFileOps.freeName(File(it)).path }, { trashExisting(it) },
    )

    @Volatile private var isQueuePaused = false

    /** Job, display order and position of the item last shown, so the next position is not counted from the start. */
    private var shown = Triple(0L, -1, 0)
    private val applyToAllByJob = HashMap<Long, TransferConflictResolution>()
    private val triggerChannel = Channel<Unit>(Channel.CONFLATED)
    private var dispatcherJob: Job? = null
    private var callStopped = false
    @Volatile private var activeTransfer: Pair<Long, Job>? = null

    init { startDispatcher() }

    private fun startDispatcher() {
        val startedAt = System.currentTimeMillis()
        dispatcherJob = scope.launch(dispatcher) {
            delay(500)
            store.recoverInterruptedJobs(startedAt)
            store.pausedProgress()?.let { _progress.value = it }
            preparer.discardCancelledJobs()
            for (trigger in triggerChannel) {
                runQueueLoop()
                preparer.discardCancelledJobs()
                if (!isQueuePaused) store.pausedProgress()?.let { _progress.value = it }
            }
        }
    }

    private suspend fun runQueueLoop() {
        while (!isQueuePaused) {
            val item = store.getNextPendingItem() ?: break
            val currentJob = store.getActiveJobs().firstOrNull { it.id == item.jobId } ?: break
            if (currentJob.status == JobStatus.PAUSED) break

            store.setJobStatus(item.jobId, JobStatus.RUNNING)
            store.updateItemStatus(item.id, ItemStatus.RUNNING)

            if (TreeRows.isCleanup(item.srcPath)) {
                if (currentJob.opType == JobOpType.MOVE) preparer.removeIfEmpty(TreeRows.path(item.srcPath))
                store.updateItemStatus(item.id, ItemStatus.COMPLETED)
                finishIfDone(item.jobId)
                continue
            }
            val totalItems = currentJob.totalItems
            _progress.value = _progress.value.copy(
                jobId = item.jobId,
                activeItemIndex = positionOf(item),
                totalItems = totalItems,
                currentFileName = item.srcPath.substringAfterLast('/'),
                totalBytes = currentJob.totalBytes,
                // Within one job the shown bytes carry over; a new job starts from its own count.
                transferredBytes = if (_progress.value.jobId == item.jobId) {
                    maxOf(_progress.value.transferredBytes, currentJob.transferredBytes)
                } else currentJob.transferredBytes,
                isRunning = true,
                isPaused = false,
            )

            val step = if (currentJob.opType == JobOpType.MOVE && preparer.isNoOpMove(item)) {
                TransferStep.Skip
            } else {
                preparer.prepare(item)
            }
            // A folder that was just expanded continues with its rows; the job may have none.
            if (step == TransferStep.Expanded) {
                finishIfDone(item.jobId)
                continue
            }
            if (step !is TransferStep.Run) {
                if (step is TransferStep.Fail) store.updateItemStatus(item.id, ItemStatus.FAILED, step.code)
                else store.updateItemStatus(item.id, ItemStatus.SKIPPED)
                finishIfDone(item.jobId)
                continue
            }

            val modeFlags = (if (currentJob.opType == JobOpType.MOVE) 1 else 0) or 4 or step.extraFlags // 4 = KEEP_PARTIAL
            val (status, transferred) = cancellableTransfer(item.jobId) {
                bridge.transfer(
                    srcBytes = step.src.encodeToByteArray(),
                    dstBytes = step.dst.encodeToByteArray(),
                    modeFlags = modeFlags,
                    onProgress = { cur, total, rate, eta ->
                        val job = OperationProgress.job(
                            currentJob.transferredBytes, currentJob.totalBytes, totalItems,
                            cur, total, rate, _progress.value.transferredBytes,
                        )
                        // A one file job keeps the native estimate; it is already the job estimate.
                        _progress.value = _progress.value.copy(
                            transferredBytes = job.bytes,
                            totalBytes = job.total,
                            speedBytesPerSec = rate,
                            etaSeconds = if (totalItems == 1) OperationProgress.eta(eta) else job.eta,
                        )
                    },
                )
            }
            if (jobCancelled(item.jobId)) {
                // A call that finished first keeps its file; the job itself stays cancelled.
                preparer.discardCancelledJobs()
                continue
            }

            // Paused: the item runs again on resume, from its part file.
            if (status == Errors.ERR_CANCELLED && callStopped) {
                store.updateItemStatus(item.id, ItemStatus.QUEUED)
                _progress.value = _progress.value.copy(speedBytesPerSec = 0L, etaSeconds = -1L)
                continue
            }

            if (status == Errors.OK) {
                store.updateItemStatus(item.id, ItemStatus.COMPLETED)
                val newJobTransferred = currentJob.transferredBytes + transferred
                store.updateJobProgress(item.jobId, newJobTransferred, currentJob.completedItems + 1, if (isQueuePaused) JobStatus.PAUSED else JobStatus.RUNNING)
                finishIfDone(item.jobId)
            } else if (status == Errors.ERR_NOSPC) {
                // Still queued, so Resume tries this file again once there is room.
                store.updateItemStatus(item.id, ItemStatus.QUEUED)
                isQueuePaused = true
                store.setJobStatus(item.jobId, JobStatus.PAUSED)
                _progress.value = _progress.value.copy(isPaused = true)
                onNotice("TRANSFER PAUSED · ${Errors.nameOf(status)}")
                break
            } else {
                store.updateItemStatus(item.id, ItemStatus.FAILED, status)
                finishIfDone(item.jobId)
            }
        }

        val hasMore = store.getNextPendingItem() != null
        if (!hasMore && !isQueuePaused) {
            val total = _progress.value.totalBytes
            _progress.value = _progress.value.copy(
                transferredBytes = total,
                isRunning = true,
                etaSeconds = 0L,
            )
            delay(350)
            _progress.value = _progress.value.copy(isRunning = false)
            onQueueCompleted?.invoke()
        } else {
            _progress.value = _progress.value.copy(isRunning = hasMore && !isQueuePaused)
        }
    }

    private fun positionOf(item: TransferItem): Int {
        val (job, order, position) = shown
        val follows = job == item.jobId && order < item.displayOrder
        val now = if (follows) position + store.countItems(item.jobId, order, item.displayOrder)
        else store.countItems(item.jobId, -1, item.displayOrder)
        shown = Triple(item.jobId, item.displayOrder, now)
        return now
    }

    /** Runs [call] as a child job so cancelJob and pauseQueue can stop it without stopping the queue. */
    private suspend fun cancellableTransfer(jobId: Long, call: suspend () -> Pair<Int, Long>): Pair<Int, Long> =
        coroutineScope {
            var result = Errors.ERR_CANCELLED to 0L
            val job = launch(start = CoroutineStart.LAZY) { result = call() }
            activeTransfer = jobId to job
            if (isQueuePaused || jobCancelled(jobId)) job.cancel()
            job.join()
            activeTransfer = null
            callStopped = job.isCancelled
            result
        }

    private fun jobCancelled(jobId: Long): Boolean =
        store.getActiveJobs().none { it.id == jobId }

    /** A job with a failed item is never recorded as completed; it stays so the item can be retried. */
    private fun finishIfDone(jobId: Long) {
        if (store.hasUnfinished(jobId)) return
        val job = store.getActiveJobs().firstOrNull { it.id == jobId } ?: return
        val failed = store.countFailed(jobId)
        if (failed == 0) {
            store.setJobStatus(jobId, JobStatus.COMPLETED)
        } else {
            onNotice("TRANSFER FAILED · $failed OF ${job.totalItems} · ${Errors.nameOf(store.lastError(jobId))}")
        }
    }

    private suspend fun resolveFor(item: TransferItem, allowReplace: Boolean): TransferConflictResolution {
        val remembered = applyToAllByJob[item.jobId]?.takeIf { allowReplace || it != TransferConflictResolution.REPLACE }
        val choice = remembered ?: awaitConflictResolution(item, allowReplace)
        // An answer that arrives after the job was cancelled must not trash or create anything.
        return if (jobCancelled(item.jobId)) TransferConflictResolution.SKIP else choice
    }

    private suspend fun awaitConflictResolution(item: TransferItem, allowReplace: Boolean): TransferConflictResolution =
        kotlinx.coroutines.suspendCancellableCoroutine { cont ->
            _conflictPrompt.value = ConflictPrompt(item, allowReplace) { resolution, applyToAll ->
                if (applyToAll) applyToAllByJob[item.jobId] = resolution
                _conflictPrompt.value = null
                cont.resume(resolution) {}
            }
        }

    fun enqueueTransfer(opType: JobOpType, items: List<Pair<String, String>>, itemSizes: List<Long>): Long {
        val plain = plainPairs(items) ?: return -1L.also { onNotice("TRANSFER FAILED · FOLDER NOT SUPPORTED") }
        return store.createJob(opType, plain, itemSizes).id.also { triggerChannel.trySend(Unit) }
    }

    fun pauseQueue() {
        isQueuePaused = true
        val cur = _progress.value
        if (cur.jobId > 0) store.setJobStatus(cur.jobId, JobStatus.PAUSED)
        activeTransfer?.second?.cancel()
        _progress.value = cur.copy(isPaused = true, isRunning = false)
    }

    fun resumeQueue() {
        isQueuePaused = false
        store.requeuePaused()
        _progress.value = _progress.value.copy(isPaused = false)
        triggerChannel.trySend(Unit)
    }

    fun cancelJob(jobId: Long) {
        store.setJobStatus(jobId, JobStatus.CANCELLED)
        activeTransfer?.takeIf { it.first == jobId }?.second?.cancel()
        if (_progress.value.jobId == jobId) {
            // The pause ends with the shown job. The others wait as paused, so Resume is offered for them.
            if (isQueuePaused) { store.pauseUnfinished(); isQueuePaused = false }
            _progress.value = ActiveTransferProgress()
        }
        triggerChannel.trySend(Unit)
    }

    fun retryFailedItem(itemId: Long) {
        store.requeue(itemId)
        resumeQueue()
    }

    fun getAllActiveItems(): List<TransferItem> {
        val jobs = store.getActiveJobs()
        val allItems = mutableListOf<TransferItem>()
        for (job in jobs) {
            allItems += store.getJobItems(job.id)
                .filterNot { TreeRows.isCleanup(it.srcPath) }
                .map { it.copy(srcPath = TreeRows.path(it.srcPath)) }
        }
        return allItems
    }

    fun resolveConflict(resolution: TransferConflictResolution, applyToAll: Boolean) {
        val prompt = _conflictPrompt.value ?: return
        prompt.onResolve(resolution, applyToAll)
    }

    override fun close() {
        triggerChannel.close()
        dispatcherJob?.cancel()
    }
}
