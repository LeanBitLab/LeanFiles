package org.leanbitlab.files2.host

import android.os.ParcelFileDescriptor
import android.system.Os
import org.leanbitlab.files2.generated.BridgeConstants
import org.leanbitlab.files2.generated.Errors
import org.leanbitlab.files2.generated.HostBridge
import org.leanbitlab.files2.generated.NativeBridge
import org.leanbitlab.files2.generated.OpCode
import java.io.FileDescriptor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

data class BridgeReply(val status: Int, val payload: ByteArray, val flags: Long)

class BridgeClient(
    private val contentResolver: android.content.ContentResolver? = null,
    onLongOpBusy: (Boolean) -> Unit = {},
) : FileBridge, HostBridge {
    private val reqArena: ByteBuffer = ByteBuffer.allocateDirect(BridgeConstants.REQ_ARENA_BYTES).order(ByteOrder.LITTLE_ENDIAN)
    private val respRegion: ByteBuffer = ByteBuffer.allocateDirect(BridgeConstants.RESP_REGION_BYTES).order(ByteOrder.LITTLE_ENDIAN)
    private val pipeFds: Array<FileDescriptor> = Os.pipe()
    private val pipeReadFd: FileDescriptor = pipeFds[0]
    private val nativeWriteFd: Int

    private val bridge: NativeBridge = NativeBridge()
    private val submitExec = Executors.newSingleThreadExecutor { Thread(it, "lf-bridge-submit").apply { isDaemon = true } }
    private val hostExec = Executors.newFixedThreadPool(8) { Thread(it, "lf-host-upcall").apply { isDaemon = true } }
    private val handoffLock = Any()
    private val pending = HashMap<Long, Continuation<BridgeReply>>()
    private val earlyReplies = HashMap<Long, BridgeReply>()
    private val closed = AtomicBoolean(false)
    private val memoryFence = AtomicInteger(0)
    private var ringHead: Int = 0
    private val drainThread: Thread

    init {
        val dupPfd = ParcelFileDescriptor.dup(pipeFds[1])
        nativeWriteFd = dupPfd.detachFd()
        runCatching { Os.close(pipeFds[1]) }
        val ctx = bridge.nativeInit(
            reqArena,
            respRegion,
            nativeWriteFd,
            this,
            BridgeConstants.SNAPSHOT_HEADER_VERSION,
            BridgeConstants.SNAPSHOT_HEADER_BYTES,
        )
        check(ctx != 0L && ctx != -1L) { "NativeBridge.nativeInit failed: ctx=$ctx" }
        drainThread = Thread(::drainLoop, "lf-bridge-drain").apply { isDaemon = true; start() }
    }

    override suspend fun echo(bytes: ByteArray): BridgeReply = submit(OpCode.ECHO, 0) { it.put(bytes) }
    suspend fun stats(): BridgeReply = submit(OpCode.STATS, 0) { }

    override suspend fun listDir(pathBytes: ByteArray, parentId: Long, sortMode: Int, filterFlags: Int): Pair<Int, DirSnapshot?> {
        val reply = submit(OpCode.LIST_DIR, 0) { buf ->
            buf.putLong(parentId); buf.putInt(sortMode); buf.putInt(filterFlags); buf.put(pathBytes)
        }
        return if (reply.status == Errors.OK && reply.payload.size >= BridgeConstants.SNAPSHOT_HEADER_BYTES) Errors.OK to DirSnapshot(reply.payload) else reply.status to null
    }

    override suspend fun sortDir(snapshot: DirSnapshot, sortMode: Int, filterFlags: Int): Pair<Int, DirSnapshot> {
        val reply = submit(OpCode.SORT_DIR, 0) { buf ->
            buf.putLong(snapshot.generation); buf.putInt(sortMode); buf.putInt(filterFlags)
        }
        if (reply.status != Errors.OK || reply.payload.size < 16) return reply.status to snapshot
        val rBuf = ByteBuffer.wrap(reply.payload).order(ByteOrder.LITTLE_ENDIAN)
        val newGen = rBuf.getLong(0)
        val visCount = rBuf.getInt(8)
        val permRev = rBuf.getInt(12).toLong() and 0xFFFFFFFFL
        if (reply.payload.size < 16 + visCount * 4) return Errors.ERR_IO to snapshot
        val perm = IntArray(visCount) { i -> rBuf.getInt(16 + i * 4) }
        return Errors.OK to snapshot.withSortedPerm(newGen, visCount, permRev, perm, filterFlags)
    }

    private fun ByteBuffer.putLenBytes(b: ByteArray) { putInt(b.size); put(b) }
    private fun ByteBuffer.putPathPair(flags: Int, src: ByteArray, dst: ByteArray) { putInt(flags); putLenBytes(src); putLenBytes(dst) }
    private fun ByteBuffer.putOptPw(pw: ByteArray?) { if (pw != null && pw.isNotEmpty()) putLenBytes(pw) }

    override suspend fun mkdir(pathBytes: ByteArray): Pair<Int, Unit> =
        submit(OpCode.MKDIR, 0) { it.put(pathBytes) }.let { it.status to Unit }

    override suspend fun rename(srcBytes: ByteArray, dstBytes: ByteArray, flags: Int): Pair<Int, Unit> =
        submit(OpCode.RENAME, 0) { it.putPathPair(flags, srcBytes, dstBytes) }.let { it.status to Unit }

    override suspend fun deleteEntry(pathBytes: ByteArray, flags: Int): Pair<Int, Unit> =
        submit(OpCode.DELETE_ENTRY, 0) { it.putInt(flags); it.put(pathBytes) }.let { it.status to Unit }

    override suspend fun trashEntry(pathBytes: ByteArray, flags: Int, trashDirBytes: ByteArray?): Pair<Int, Long> {
        val rep = submit(OpCode.TRASH_ENTRY, 0) { buf ->
            buf.putInt(flags); buf.putInt(pathBytes.size); buf.put(pathBytes)
            if (trashDirBytes != null) { buf.putInt(trashDirBytes.size); buf.put(trashDirBytes) }
        }
        val id = if (rep.status == Errors.OK && rep.payload.size >= 8) ByteBuffer.wrap(rep.payload).order(ByteOrder.LITTLE_ENDIAN).getLong(0) else 0L
        return rep.status to id
    }

    @Volatile private var activeOpReqId: Long = 0L
    private val poller = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "lf-op-poll").apply { isDaemon = true } }
    private val cancels = NativeCancel({ respRegion.getLong(8) }, NativeBridge::nativeCancel)

    fun readProgress(reqId: Long = 0L): LongArray? {
        val activeId = if (reqId > 0L) reqId else respRegion.getLong(8)
        val slot = if (activeId > 0L) (activeId and 63L).toInt() else respRegion.getInt(4)
        if (slot < 0 || slot >= BridgeConstants.RING_SLOTS) return null
        val slabOff = 4096 + slot * 8192
        val cur = respRegion.getLong(slabOff)
        val total = respRegion.getLong(slabOff + 8)
        val rate = respRegion.getLong(slabOff + 16)
        val eta = respRegion.getInt(slabOff + 24).toLong() and 0xFFFFFFFFL
        val status = respRegion.getInt(slabOff + 28).toLong()
        val processed = respRegion.getInt(slabOff + 32).toLong()
        return longArrayOf(cur, total, rate, eta, status, processed)
    }

    override suspend fun transfer(
        srcBytes: ByteArray,
        dstBytes: ByteArray,
        modeFlags: Int,
        onProgress: ((cur: Long, total: Long, rate: Long, etaSeconds: Long) -> Unit)?,
    ): Pair<Int, Long> = submitWithProgress(OpCode.TRANSFER, { it.putPathPair(modeFlags, srcBytes, dstBytes) },
        if (onProgress != null) { c, t, r, e, _ -> onProgress(c, t, r, e) } else null)

    override suspend fun archiveList(pathBytes: ByteArray): Pair<Int, ByteArray?> = archiveList(pathBytes, null)
    override suspend fun archiveList(pathBytes: ByteArray, passwordBytes: ByteArray?): Pair<Int, ByteArray?> = submit(OpCode.ARCHIVE_LIST, 0) {
        val pw = passwordBytes?.takeIf { it.isNotEmpty() }
        it.putInt(if (pw != null) 1 else 0); it.putLenBytes(pathBytes); it.putOptPw(pw)
    }.let { if (it.status == Errors.OK) it.status to it.payload else it.status to null }

    override suspend fun parseHtml(input: ByteArray, isRawBytes: Boolean, isDocx: Boolean): Pair<Int, ByteArray?> {
        val mode = (if (isDocx) 2 else 0) + (if (isRawBytes) 1 else 0)
        return submit(OpCode.PARSE_HTML, 0) { it.putInt(mode); it.put(input) }
            .let { if (it.status == Errors.OK) it.status to it.payload else it.status to null }
    }

    override suspend fun archiveExtract(
        archiveBytes: ByteArray, destDirBytes: ByteArray,
        onProgress: ((cur: Long, total: Long, rate: Long, etaSeconds: Long, processed: Int) -> Unit)?, passwordBytes: ByteArray?,
    ): Pair<Int, Long> = submitWithProgress(OpCode.ARCHIVE_EXTRACT, { b ->
        val pw = passwordBytes?.takeIf { it.isNotEmpty() }
        b.putPathPair(if (pw != null) 1 else 0, archiveBytes, destDirBytes); b.putOptPw(pw)
    }, onProgress)

    override suspend fun archiveExtractEntry(
        archiveBytes: ByteArray, entryPathBytes: ByteArray, destFileBytes: ByteArray, passwordBytes: ByteArray?,
    ): Pair<Int, Long> = submitWithProgress(OpCode.ARCHIVE_EXTRACT_ENTRY, { b ->
        val pw = passwordBytes?.takeIf { it.isNotEmpty() }
        b.putPathPair(if (pw != null) 1 else 0, archiveBytes, entryPathBytes); b.putLenBytes(destFileBytes); b.putOptPw(pw)
    }, null)

    override suspend fun archiveCreate(
        format: Int, level: Int, destPathBytes: ByteArray, items: List<ByteArray>,
        onProgress: ((cur: Long, total: Long, rate: Long, etaSeconds: Long, processed: Int) -> Unit)?, passwordBytes: ByteArray?,
    ): Pair<Int, Long> = submitWithProgress(OpCode.ARCHIVE_CREATE, { buf ->
        val pw = passwordBytes?.takeIf { it.isNotEmpty() }
        buf.putInt(if (pw != null) format or 0x100 else format); buf.putInt(level)
        buf.putLenBytes(destPathBytes); buf.putInt(items.size); items.forEach { buf.putLenBytes(it) }; buf.putOptPw(pw)
    }, onProgress)

    private val longOps = ActiveOps(onLongOpBusy)

    private suspend fun submitWithProgress(
        opCode: Int,
        writePayload: (ByteBuffer) -> Unit,
        onProgress: ((cur: Long, total: Long, rate: Long, etaSeconds: Long, processed: Int) -> Unit)?,
    ): Pair<Int, Long> {
        val poll = onProgress?.let { cb ->
            poller.scheduleWithFixedDelay({
                val p = readProgress(activeOpReqId)
                if (p != null && (p[1] > 0 || p[0] > 0)) cb(p[0], p[1], p[2], OperationProgress.eta(p[3]), p[5].toInt())
            }, 50, 50, TimeUnit.MILLISECONDS)
        }
        longOps.begin()
        try {
            val rep = cancels.run { submit(opCode, 0, it, writePayload) }
            val b = if (rep.status == Errors.OK && rep.payload.size >= 8) ByteBuffer.wrap(rep.payload).order(ByteOrder.LITTLE_ENDIAN).getLong(0) else 0L
            return rep.status to b
        } finally {
            poll?.cancel(false)
            activeOpReqId = 0L
            longOps.end()
        }
    }

    override suspend fun search(pathBytes: ByteArray, query: String): Pair<Int, DirSnapshot?> {
        val qBytes = query.encodeToByteArray()
        val reply = submit(OpCode.SEARCH, 0) { buf ->
            buf.putInt(pathBytes.size); buf.put(pathBytes); buf.put(qBytes)
        }
        return if (reply.status == Errors.OK && reply.payload.size >= BridgeConstants.SNAPSHOT_HEADER_BYTES) Errors.OK to DirSnapshot(reply.payload) else reply.status to null
    }

    override suspend fun stat(pathBytes: ByteArray): Pair<Int, ByteArray?> =
        submit(OpCode.STAT, 0) { it.put(pathBytes) }.let { if (it.status == Errors.OK) it.status to it.payload else it.status to null }

    override suspend fun hash(pathBytes: ByteArray): Pair<Int, ByteArray?> =
        submit(OpCode.HASH, 0) { it.put(pathBytes) }.let { if (it.status == Errors.OK) it.status to it.payload else it.status to null }

    override suspend fun dirSize(pathBytes: ByteArray): Pair<Int, ByteArray?> =
        submit(OpCode.DIR_SIZE, 0) { it.put(pathBytes) }.let { if (it.status == Errors.OK) it.status to it.payload else it.status to null }

    override suspend fun decryptPdf(srcPathBytes: ByteArray, dstPathBytes: ByteArray, passwordBytes: ByteArray): Pair<Int, Long> =
        submit(OpCode.DECRYPT_PDF, 0) { b ->
            b.putInt(srcPathBytes.size); b.put(srcPathBytes); b.putInt(dstPathBytes.size); b.put(dstPathBytes); b.putInt(passwordBytes.size); b.put(passwordBytes)
        }.let { it.status to if (it.status == Errors.OK && it.payload.size >= 8) ByteBuffer.wrap(it.payload).order(ByteOrder.LITTLE_ENDIAN).getLong(0) else 0L }

    suspend fun submit(opCode: Int, flags: Int, ticket: NativeCancel.Ticket? = null, writePayload: (ByteBuffer) -> Unit): BridgeReply =
        suspendCoroutine { cont ->
            // A queued UI callback can still submit after close() shut the executor down: answer as cancelled.
            val accepted = submitExec.tryExecute {
                if (closed.get()) {
                    cont.resume(BridgeReply(Errors.ERR_CANCELLED, ByteArray(0), 0L))
                    return@tryExecute
                }
                reqArena.clear()
                reqArena.putInt(0, opCode)
                reqArena.putInt(4, flags)
                reqArena.putLong(8, 0L)
                reqArena.position(16)
                try { writePayload(reqArena) } catch (e: java.nio.BufferOverflowException) { cont.resume(BridgeReply(Errors.ERR_INVALID_ARG, ByteArray(0), 0L)); return@tryExecute }
                val totalLen = reqArena.position()

                val reqId = cancels.submit(ticket) { NativeBridge.nativeSubmit(totalLen) }
                if (reqId <= 0L) { cont.resume(BridgeReply(reqId.toInt(), ByteArray(0), 0L)); return@tryExecute }
                if (opCode == OpCode.TRANSFER || opCode == OpCode.ARCHIVE_EXTRACT || opCode == OpCode.ARCHIVE_CREATE) activeOpReqId = reqId
                val early = synchronized(handoffLock) { earlyReplies.remove(reqId) ?: run { pending[reqId] = cont; null } }
                early?.let { cont.resume(it) }
            }
            if (!accepted) cont.resume(BridgeReply(Errors.ERR_CANCELLED, ByteArray(0), 0L))
        }

    override fun onHostCall(callId: Long, kind: Int, offset: Int, len: Int): Int {
        if (kind != SafHost.KIND_SAF_LIST || contentResolver == null) {
            return if (hostExec.tryExecute { bridge.nativeHostComplete(callId, Errors.ERR_UNSUPPORTED, 0) }) Errors.OK else Errors.ERR_CANCELLED
        }
        val accepted = hostExec.tryExecute {
            try {
                val uriLen = respRegion.getInt(offset); val outOff = respRegion.getInt(offset + 4); val maxLen = respRegion.getInt(offset + 8)
                val uriBytes = ByteArray(uriLen)
                respRegion.duplicate().apply { position(offset + 12); get(uriBytes, 0, uriLen) }
                val uriStr = uriBytes.decodeToString().removePrefix("saf:")
                val folder = SafHost.resolve(contentResolver, uriStr)
                val cursor = folder?.let { SafHost.queryChildren(contentResolver, it.first, it.second) } ?: SafHost.createErrorBuffer()
                if (cursor.size > maxLen) {
                    bridge.nativeHostComplete(callId, Errors.ERR_NOSPC, 0)
                } else {
                    respRegion.duplicate().apply { position(outOff); put(cursor) }
                    bridge.nativeHostComplete(callId, Errors.OK, cursor.size)
                }
            } catch (_: Exception) {
                bridge.nativeHostComplete(callId, Errors.ERR_IO, 0)
            }
        }
        return if (accepted) Errors.OK else Errors.ERR_CANCELLED
    }

    private fun drainLoop() {
        val wakeBuf = ByteArray(1)
        val ringBase = 192; val entryBytes = 32; val slots = BridgeConstants.RING_SLOTS
        while (!closed.get()) {
            try { if (Os.read(pipeReadFd, wakeBuf, 0, 1) <= 0) break } catch (_: Exception) { if (closed.get()) break; continue }
            while (!closed.get()) {
                memoryFence.get()
                val idx = ringHead and (slots - 1)
                val off = ringBase + idx * entryBytes
                if (respRegion.getInt(off + 20) != ringHead + 1) break

                val reqId = respRegion.getLong(off)
                val status = respRegion.getInt(off + 8)
                val pOff = respRegion.getInt(off + 12)
                val pLen = respRegion.getInt(off + 16)
                val flags = respRegion.getLong(off + 24)
                val data = if (pLen > 0) ByteArray(pLen).also { dst ->
                    respRegion.duplicate().apply { position(pOff); get(dst, 0, pLen) }
                } else ByteArray(0)

                NativeBridge.nativeRelease(reqId)
                ringHead += 1

                val reply = BridgeReply(status, data, flags)
                val cont = synchronized(handoffLock) {
                    pending.remove(reqId) ?: run { earlyReplies[reqId] = reply; null }
                }
                cont?.resume(reply)
            }
        }
    }

    override fun close() {
        cancels.close()
        if (closed.compareAndSet(false, true)) {
            drainThread.interrupt()
            runCatching { Os.close(pipeReadFd) }
            submitExec.shutdownNow()
            hostExec.shutdownNow()
        }
    }
}
