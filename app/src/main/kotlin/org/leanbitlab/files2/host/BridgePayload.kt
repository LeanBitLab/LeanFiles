package org.leanbitlab.files2.host

import org.leanbitlab.files2.generated.BridgeConstants
import org.leanbitlab.files2.generated.Errors
import org.leanbitlab.files2.generated.OpCode
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** TransferFlags.DISCARD_PARTIAL in core/src/vfs/ops.zig. */
internal const val DISCARD_PARTIAL = 8

/** Must match isLongOp in core/src/bridge/ring.zig. */
internal val LONG_OPS = setOf(
    OpCode.TRANSFER, OpCode.HASH, OpCode.DIR_SIZE, OpCode.ARCHIVE_EXTRACT, OpCode.ARCHIVE_EXTRACT_ENTRY,
    OpCode.ARCHIVE_CREATE, OpCode.DECRYPT_PDF,
)

/** The request arena that starts at [start]. */
internal fun ByteBuffer.lane(start: Int): ByteBuffer = duplicate()
    .apply { position(start); limit(start + BridgeConstants.REQ_ARENA_BYTES) }.slice().order(ByteOrder.LITTLE_ENDIAN)

internal fun ByteBuffer.putLenBytes(b: ByteArray) { putInt(b.size); put(b) }
internal fun ByteBuffer.putPathPair(flags: Int, src: ByteArray, dst: ByteArray) { putInt(flags); putLenBytes(src); putLenBytes(dst) }
internal fun ByteBuffer.putOptPw(pw: ByteArray?) { if (pw != null && pw.isNotEmpty()) putLenBytes(pw) }

internal fun BridgeReply.firstLong(): Long =
    if (status == Errors.OK && payload.size >= 8) ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN).getLong(0) else 0L

internal fun BridgeReply.snapshot(): Pair<Int, DirSnapshot?> =
    if (status == Errors.OK && payload.size >= BridgeConstants.SNAPSHOT_HEADER_BYTES) Errors.OK to DirSnapshot(payload) else status to null

/** The answer to SORT_DIR: [snapshot] in its new order. */
internal fun BridgeReply.sorted(snapshot: DirSnapshot, filterFlags: Int): Pair<Int, DirSnapshot> {
    if (status != Errors.OK || payload.size < 16) return status to snapshot
    val rBuf = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)
    val newGen = rBuf.getLong(0)
    val visCount = rBuf.getInt(8)
    val permRev = rBuf.getInt(12).toLong() and 0xFFFFFFFFL
    if (payload.size < 16 + visCount * 4) return Errors.ERR_IO to snapshot
    val perm = IntArray(visCount) { i -> rBuf.getInt(16 + i * 4) }
    return Errors.OK to snapshot.withSortedPerm(newGen, visCount, permRev, perm, filterFlags)
}
