package org.leanbitlab.files2.ui.goldens

import org.leanbitlab.files2.host.DirSnapshot
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class FixtureEntry(
    val id: Long,
    val name: String,
    val isDir: Boolean,
    val size: Long,
    val mtime: Long,
    val meta: String,
)

object DeterministicSnapshotFixture {
    fun createSampleEntries(): List<FixtureEntry> = listOf(
        FixtureEntry(101L, "Documents", true, 0L, 1762732800000L, "4 items, Nov 10"),
        FixtureEntry(102L, "Photos", true, 0L, 1762560000000L, "128 items, Nov 08"),
        FixtureEntry(103L, "contract_final.pdf", false, 1048576L, 1762905600000L, "1.0 MB, Nov 12"),
        FixtureEntry(104L, "kernel_log.txt", false, 4096L, 1762905600000L, "4.0 KB, Nov 12"),
        FixtureEntry(105L, "system_image.iso", false, 2147483648L, 1761955200000L, "2.0 GB, Nov 01"),
    )

    fun buildSnapshot(
        entries: List<FixtureEntry> = createSampleEntries(),
        generation: Long = 1L,
        flags: Int = 0,
    ): DirSnapshot {
        val count = entries.size
        val nameBytesList = entries.map { it.name.encodeToByteArray() }
        val metaBytesList = entries.map { it.meta.encodeToByteArray() }

        val totalNameBlob = nameBytesList.sumOf { it.size }
        val totalMetaBlob = metaBytesList.sumOf { it.size }

        var curOff = org.leanbitlab.files2.generated.BridgeConstants.SNAPSHOT_HEADER_BYTES
        val idsOff = curOff; curOff += count * 8
        val permOff = curOff; curOff += count * 4
        val sizesOff = curOff; curOff += count * 8
        val mtimesOff = curOff; curOff += count * 8
        val entryFlagsOff = curOff; curOff += count * 4
        val nameOffOff = curOff; curOff += (count + 1) * 4
        val nameBlobOff = curOff; curOff += totalNameBlob
        val metaOffOff = curOff; curOff += (count + 1) * 4
        val metaBlobOff = curOff; curOff += totalMetaBlob

        val buf = ByteBuffer.allocate(curOff).order(ByteOrder.LITTLE_ENDIAN)
        buf.putLong(0, generation)
        buf.putInt(8, count)
        buf.putInt(12, flags)
        buf.putInt(16, idsOff)
        buf.putInt(20, permOff)
        buf.putInt(24, sizesOff)
        buf.putInt(28, mtimesOff)
        buf.putInt(32, entryFlagsOff)
        buf.putInt(36, nameOffOff)
        buf.putInt(40, nameBlobOff)
        buf.putInt(44, metaOffOff)
        buf.putInt(48, metaBlobOff)
        buf.putInt(52, 1)

        var nameAcc = 0
        var metaAcc = 0

        entries.forEachIndexed { i, e ->
            buf.putLong(idsOff + i * 8, e.id)
            buf.putInt(permOff + i * 4, i)
            buf.putLong(sizesOff + i * 8, e.size)
            buf.putLong(mtimesOff + i * 8, e.mtime)
            buf.putInt(entryFlagsOff + i * 4, if (e.isDir) 1 else 0)

            buf.putInt(nameOffOff + i * 4, nameAcc)
            val nb = nameBytesList[i]
            buf.position(nameBlobOff + nameAcc)
            buf.put(nb)
            nameAcc += nb.size

            buf.putInt(metaOffOff + i * 4, metaAcc)
            val mb = metaBytesList[i]
            buf.position(metaBlobOff + metaAcc)
            buf.put(mb)
            metaAcc += mb.size
        }
        buf.putInt(nameOffOff + count * 4, nameAcc)
        buf.putInt(metaOffOff + count * 4, metaAcc)

        buf.position(0)
        return DirSnapshot(buf)
    }
}
