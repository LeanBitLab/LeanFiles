package org.leanbitlab.files2.vfs

import org.leanbitlab.files2.data.model.TrashProjectionEntry
import org.leanbitlab.files2.ui.screen.TransferFormatters

object TrashVirtualTree {
    fun parseTrashEntries(items: List<TrashProjectionEntry>): List<VirtualEntry> {
        return items.map { entry ->
            val name = entry.origPath.substringAfterLast('/').ifEmpty { entry.origPath }
            val isDir = (entry.mode and 0xF000) == 0x4000 || (entry.mode == 0 && entry.origPath.endsWith('/'))
            val sizeStr = TransferFormatters.formatBytes(entry.size)
            val meta = if (isDir) "Folder · Trashed" else "$sizeStr · Trashed"
            VirtualEntry(
                id = entry.id,
                name = name,
                isDir = isDir,
                size = entry.size,
                mtime = entry.deletedAt,
                meta = meta,
            )
        }.sortedWith(compareBy({ !it.isDir }, { it.name.lowercase() }))
    }
}
