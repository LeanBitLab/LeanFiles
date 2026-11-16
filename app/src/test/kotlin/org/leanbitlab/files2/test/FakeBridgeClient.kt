package org.leanbitlab.files2.test

import org.leanbitlab.files2.generated.Errors
import org.leanbitlab.files2.host.BridgeReply
import org.leanbitlab.files2.host.DirSnapshot
import org.leanbitlab.files2.host.FileBridge

class FakeBridgeClient : FileBridge {
    override suspend fun echo(bytes: ByteArray): BridgeReply = BridgeReply(Errors.OK, bytes, 0L)
    override suspend fun listDir(pathBytes: ByteArray, parentId: Long, sortMode: Int, filterFlags: Int): Pair<Int, DirSnapshot?> = Errors.OK to null
    override suspend fun sortDir(snapshot: DirSnapshot, sortMode: Int, filterFlags: Int): Pair<Int, DirSnapshot> = Errors.OK to snapshot
    override suspend fun mkdir(pathBytes: ByteArray): Pair<Int, Unit> = Errors.OK to Unit
    override suspend fun rename(srcBytes: ByteArray, dstBytes: ByteArray, flags: Int): Pair<Int, Unit> = Errors.OK to Unit
    override suspend fun deleteEntry(pathBytes: ByteArray, flags: Int): Pair<Int, Unit> = Errors.OK to Unit
    override suspend fun trashEntry(pathBytes: ByteArray, flags: Int, trashDirBytes: ByteArray?): Pair<Int, Long> = Errors.OK to 1L
    override suspend fun transfer(
        srcBytes: ByteArray,
        dstBytes: ByteArray,
        modeFlags: Int,
        onProgress: ((Long, Long, Long, Long) -> Unit)?,
    ): Pair<Int, Long> = Errors.OK to 0L
    override suspend fun search(pathBytes: ByteArray, query: String): Pair<Int, DirSnapshot?> = Errors.OK to null
    override fun close() {}
}
