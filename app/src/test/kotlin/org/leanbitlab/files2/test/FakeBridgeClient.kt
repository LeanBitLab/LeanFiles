package org.leanbitlab.files2.test

import org.leanbitlab.files2.generated.Errors
import org.leanbitlab.files2.host.BridgeReply
import org.leanbitlab.files2.host.DirSnapshot
import org.leanbitlab.files2.host.FileBridge

open class FakeBridgeClient : FileBridge {
    open override suspend fun echo(bytes: ByteArray): BridgeReply = BridgeReply(Errors.OK, bytes, 0L)
    open override suspend fun listDir(pathBytes: ByteArray, parentId: Long, sortMode: Int, filterFlags: Int): Pair<Int, DirSnapshot?> = Errors.OK to null
    open override suspend fun sortDir(snapshot: DirSnapshot, sortMode: Int, filterFlags: Int): Pair<Int, DirSnapshot> = Errors.OK to snapshot
    open override suspend fun mkdir(pathBytes: ByteArray): Pair<Int, Unit> = Errors.OK to Unit
    open override suspend fun rename(srcBytes: ByteArray, dstBytes: ByteArray, flags: Int): Pair<Int, Unit> = Errors.OK to Unit
    open override suspend fun deleteEntry(pathBytes: ByteArray, flags: Int): Pair<Int, Unit> = Errors.OK to Unit
    open override suspend fun trashEntry(pathBytes: ByteArray, flags: Int, trashDirBytes: ByteArray?): Pair<Int, Long> = Errors.OK to 1L
    open override suspend fun transfer(
        srcBytes: ByteArray,
        dstBytes: ByteArray,
        modeFlags: Int,
        onProgress: ((Long, Long, Long, Long) -> Unit)?,
    ): Pair<Int, Long> = Errors.OK to 0L
    open override suspend fun search(pathBytes: ByteArray, query: String): Pair<Int, DirSnapshot?> = Errors.OK to null
    open override suspend fun stat(pathBytes: ByteArray): Pair<Int, ByteArray?> = Errors.OK to null
    open override suspend fun hash(pathBytes: ByteArray): Pair<Int, ByteArray?> = Errors.OK to null
    open override suspend fun dirSize(pathBytes: ByteArray): Pair<Int, ByteArray?> = Errors.OK to null
    open override suspend fun archiveList(pathBytes: ByteArray): Pair<Int, ByteArray?> = Errors.OK to null
    open override suspend fun archiveExtract(
        archiveBytes: ByteArray,
        destDirBytes: ByteArray,
        onProgress: ((Long, Long, Long, Long, Int) -> Unit)?,
        passwordBytes: ByteArray?,
    ): Pair<Int, Long> = Errors.OK to 0L
    open override suspend fun archiveExtractEntry(
        archiveBytes: ByteArray,
        entryPathBytes: ByteArray,
        destFileBytes: ByteArray,
        passwordBytes: ByteArray?,
    ): Pair<Int, Long> = Errors.OK to 0L
    open override suspend fun archiveCreate(
        format: Int,
        level: Int,
        destPathBytes: ByteArray,
        items: List<ByteArray>,
        onProgress: ((Long, Long, Long, Long, Int) -> Unit)?,
        passwordBytes: ByteArray?,
    ): Pair<Int, Long> = Errors.OK to 0L
    open override suspend fun parseHtml(input: ByteArray, isRawBytes: Boolean, isDocx: Boolean): Pair<Int, ByteArray?> = Errors.OK to null
    open override suspend fun decryptPdf(srcPathBytes: ByteArray, dstPathBytes: ByteArray, passwordBytes: ByteArray): Pair<Int, Long> = Errors.ERR_UNSUPPORTED to 0L
    open override fun close() {}
}
