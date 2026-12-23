package org.leanbitlab.files2.host

import org.leanbitlab.files2.generated.Errors

interface FileBridge : AutoCloseable {
    suspend fun echo(bytes: ByteArray): BridgeReply
    suspend fun listDir(pathBytes: ByteArray, parentId: Long = 0L, sortMode: Int = 0, filterFlags: Int = 0): Pair<Int, DirSnapshot?>
    suspend fun sortDir(snapshot: DirSnapshot, sortMode: Int, filterFlags: Int = snapshot.flags): Pair<Int, DirSnapshot>
    suspend fun mkdir(pathBytes: ByteArray): Pair<Int, Unit>
    suspend fun rename(srcBytes: ByteArray, dstBytes: ByteArray, flags: Int = 0): Pair<Int, Unit>
    suspend fun deleteEntry(pathBytes: ByteArray, flags: Int = 0): Pair<Int, Unit>
    suspend fun trashEntry(pathBytes: ByteArray, flags: Int = 0, trashDirBytes: ByteArray? = null): Pair<Int, Long>
    suspend fun transfer(
        srcBytes: ByteArray,
        dstBytes: ByteArray,
        modeFlags: Int = 0,
        onProgress: ((cur: Long, total: Long, rate: Long, etaSeconds: Long) -> Unit)? = null,
    ): Pair<Int, Long>

    /** Deletes the part file that a stopped transfer of this pair left behind, if there is one. */
    suspend fun discardPartial(srcBytes: ByteArray, dstBytes: ByteArray): Int = Errors.OK
    suspend fun search(pathBytes: ByteArray, query: String): Pair<Int, DirSnapshot?>
    suspend fun stat(pathBytes: ByteArray): Pair<Int, ByteArray?>
    suspend fun hash(pathBytes: ByteArray): Pair<Int, ByteArray?>
    suspend fun dirSize(pathBytes: ByteArray): Pair<Int, ByteArray?>
    suspend fun archiveList(pathBytes: ByteArray): Pair<Int, ByteArray?>
    suspend fun archiveList(pathBytes: ByteArray, passwordBytes: ByteArray?): Pair<Int, ByteArray?> = archiveList(pathBytes)
    suspend fun archiveExtract(
        archiveBytes: ByteArray,
        destDirBytes: ByteArray,
        onProgress: ((cur: Long, total: Long, rate: Long, etaSeconds: Long, processed: Int) -> Unit)? = null,
        passwordBytes: ByteArray? = null,
    ): Pair<Int, Long>
    suspend fun archiveExtractEntry(
        archiveBytes: ByteArray,
        entryPathBytes: ByteArray,
        destFileBytes: ByteArray,
        passwordBytes: ByteArray? = null,
    ): Pair<Int, Long>
    suspend fun archiveCreate(
        format: Int,
        level: Int,
        destPathBytes: ByteArray,
        items: List<ByteArray>,
        onProgress: ((cur: Long, total: Long, rate: Long, etaSeconds: Long, processed: Int) -> Unit)? = null,
        passwordBytes: ByteArray? = null,
    ): Pair<Int, Long>
    suspend fun parseHtml(input: ByteArray, isRawBytes: Boolean = false, isDocx: Boolean = false): Pair<Int, ByteArray?>
    suspend fun decryptPdf(srcPathBytes: ByteArray, dstPathBytes: ByteArray, passwordBytes: ByteArray): Pair<Int, Long>
}
