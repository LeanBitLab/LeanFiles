package org.leanbitlab.files2.host

import java.nio.ByteBuffer
import java.nio.ByteOrder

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
