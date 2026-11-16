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
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

data class BridgeReply(val status: Int, val payload: ByteArray, val flags: Long)

class DirSnapshot private constructor(
    private val buf: ByteBuffer,
    val generation: Long,
    val count: Int,
    val flags: Int,
    val permRev: Long,
    private val permOverride: IntArray?,
) {
    constructor(b: ByteBuffer) : this(
        b,
        b.getLong(0),
        b.getInt(8),
        b.getInt(12),
        b.getInt(52).toLong() and 0xFFFFFFFFL,
        null,
    )
    constructor(rawBytes: ByteArray) : this(ByteBuffer.wrap(rawBytes).order(ByteOrder.LITTLE_ENDIAN))

    private val idsOff = buf.getInt(16); private val permOff = buf.getInt(20); private val sizesOff = buf.getInt(24)
    private val mtimesOff = buf.getInt(28); private val entryFlagsOff = buf.getInt(32); private val nameOffOff = buf.getInt(36)
    private val nameBlobOff = buf.getInt(40); private val metaOffOff = buf.getInt(44); private val metaBlobOff = buf.getInt(48)

    fun withSortedPerm(newGen: Long, visCount: Int, newPermRev: Long, perm: IntArray, newFlags: Int): DirSnapshot =
        DirSnapshot(buf, newGen, visCount, newFlags, newPermRev, perm)

    fun rawIndex(row: Int): Int = permOverride?.get(row) ?: buf.getInt(permOff + row * 4)
    fun id(row: Int): Long = buf.getLong(idsOff + rawIndex(row) * 8)
    fun size(row: Int): Long = buf.getLong(sizesOff + rawIndex(row) * 8)
    fun mtimeMs(row: Int): Long = buf.getLong(mtimesOff + rawIndex(row) * 8)
    fun entryFlags(row: Int): Int = buf.getInt(entryFlagsOff + rawIndex(row) * 4)

    fun rawNameBytes(row: Int): ByteArray {
        val idx = rawIndex(row)
        val s = buf.getInt(nameOffOff + idx * 4)
        val e = buf.getInt(nameOffOff + (idx + 1) * 4)
        val dst = ByteArray(e - s)
        val dup = buf.duplicate()
        dup.position(nameBlobOff + s)
        dup.get(dst, 0, e - s)
        return dst
    }

    fun displayName(row: Int): String = rawNameBytes(row).decodeToString()

    fun metaString(row: Int): String {
        val idx = rawIndex(row)
        val s = buf.getInt(metaOffOff + idx * 4)
        val e = buf.getInt(metaOffOff + (idx + 1) * 4)
        if (e <= s) return ""
        val dst = ByteArray(e - s)
        val dup = buf.duplicate()
        dup.position(metaBlobOff + s)
        dup.get(dst, 0, e - s)
        return dst.decodeToString()
    }
}

class BridgeClient(private val contentResolver: android.content.ContentResolver? = null) : FileBridge, HostBridge {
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

    private fun ByteBuffer.putPathPair(flags: Int, src: ByteArray, dst: ByteArray) {
        putInt(flags); putInt(src.size); put(src); putInt(dst.size); put(dst)
    }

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

    override suspend fun transfer(srcBytes: ByteArray, dstBytes: ByteArray, modeFlags: Int): Pair<Int, Long> {
        val rep = submit(OpCode.TRANSFER, 0) { it.putPathPair(modeFlags, srcBytes, dstBytes) }
        val b = if (rep.status == Errors.OK && rep.payload.size >= 8) ByteBuffer.wrap(rep.payload).order(ByteOrder.LITTLE_ENDIAN).getLong(0) else 0L
        return rep.status to b
    }

    override suspend fun search(pathBytes: ByteArray, query: String): Pair<Int, DirSnapshot?> {
        val qBytes = query.encodeToByteArray()
        val reply = submit(OpCode.SEARCH, 0) { buf ->
            buf.putInt(pathBytes.size); buf.put(pathBytes); buf.put(qBytes)
        }
        return if (reply.status == Errors.OK && reply.payload.size >= BridgeConstants.SNAPSHOT_HEADER_BYTES) Errors.OK to DirSnapshot(reply.payload) else reply.status to null
    }

    suspend fun submit(opCode: Int, flags: Int, writePayload: (ByteBuffer) -> Unit): BridgeReply =
        suspendCoroutine { cont ->
            submitExec.execute {
                if (closed.get()) {
                    cont.resume(BridgeReply(Errors.ERR_CANCELLED, ByteArray(0), 0L))
                    return@execute
                }
                reqArena.clear()
                reqArena.putInt(0, opCode)
                reqArena.putInt(4, flags)
                reqArena.putLong(8, 0L)
                reqArena.position(16)
                writePayload(reqArena)
                val totalLen = reqArena.position()

                val reqId = NativeBridge.nativeSubmit(totalLen)
                if (reqId <= 0L) {
                    cont.resume(BridgeReply(reqId.toInt(), ByteArray(0), 0L))
                    return@execute
                }
                val early = synchronized(handoffLock) {
                    earlyReplies.remove(reqId) ?: run { pending[reqId] = cont; null }
                }
                early?.let { cont.resume(it) }
            }
        }

    override fun onHostCall(callId: Long, kind: Int, offset: Int, len: Int): Int {
        if (kind == SafHost.KIND_SAF_LIST) {
            val resolver = contentResolver
            if (resolver == null) {
                hostExec.execute { bridge.nativeHostComplete(callId, Errors.ERR_UNSUPPORTED, 0) }
                return Errors.OK
            }
            hostExec.execute {
                try {
                    val uriLen = respRegion.getInt(offset)
                    val outOffset = respRegion.getInt(offset + 4)
                    val outMaxLen = respRegion.getInt(offset + 8)
                    val uriBytes = ByteArray(uriLen)
                    val dup = respRegion.duplicate()
                    dup.position(offset + 12)
                    dup.get(uriBytes, 0, uriLen)
                    val raw = uriBytes.decodeToString()
                    val uriStr = if (raw.startsWith("saf:")) raw.removePrefix("saf:") else raw
                    val cursorBytes = SafHost.queryChildren(resolver, android.net.Uri.parse(uriStr))
                    if (cursorBytes.size > outMaxLen) {
                        bridge.nativeHostComplete(callId, Errors.ERR_NOSPC, 0)
                    } else {
                        val outDup = respRegion.duplicate()
                        outDup.position(outOffset)
                        outDup.put(cursorBytes)
                        bridge.nativeHostComplete(callId, Errors.OK, cursorBytes.size)
                    }
                } catch (_: Exception) {
                    bridge.nativeHostComplete(callId, Errors.ERR_IO, 0)
                }
            }
            return Errors.OK
        }
        hostExec.execute { bridge.nativeHostComplete(callId, Errors.ERR_UNSUPPORTED, 0) }
        return Errors.OK
    }

    private fun drainLoop() {
        val wakeBuf = ByteArray(1)
        val ringBase = 192
        val entryBytes = 32
        val slots = BridgeConstants.RING_SLOTS

        while (!closed.get()) {
            try {
                if (Os.read(pipeReadFd, wakeBuf, 0, 1) <= 0) break
            } catch (_: Exception) {
                if (closed.get()) break
                continue
            }

            while (!closed.get()) {
                memoryFence.get()
                val idx = ringHead and (slots - 1)
                val off = ringBase + idx * entryBytes
                val seq = respRegion.getInt(off + 20)
                if (seq != ringHead + 1) break

                val reqId = respRegion.getLong(off)
                val status = respRegion.getInt(off + 8)
                val payloadOff = respRegion.getInt(off + 12)
                val payloadLen = respRegion.getInt(off + 16)
                val flags = respRegion.getLong(off + 24)

                val data = if (payloadLen > 0) {
                    ByteArray(payloadLen).also { dst ->
                        val dup = respRegion.duplicate()
                        dup.position(payloadOff)
                        dup.get(dst, 0, payloadLen)
                    }
                } else {
                    ByteArray(0)
                }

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
        if (closed.compareAndSet(false, true)) {
            drainThread.interrupt()
            runCatching { Os.close(pipeReadFd) }
            submitExec.shutdownNow()
            hostExec.shutdownNow()
        }
    }
}
