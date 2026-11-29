package org.leanbitlab.files2.ui.state

import org.leanbitlab.files2.data.model.FileCategory
import org.leanbitlab.files2.host.DirSnapshot

object RowDecoder {
    fun decode(row: Int, snap: DirSnapshot): DecodedRow {
        val id = snap.id(row)
        val flags = snap.entryFlags(row)
        val isDir = (flags and EntryFlag.IS_DIR) != 0
        val name = snap.displayName(row)
        return DecodedRow(
            id = id,
            name = name,
            extTag = if (isDir) "" else extractExtTag(name),
            meta = snap.metaString(row),
            isDir = isDir,
            isSymlink = (flags and EntryFlag.IS_SYMLINK) != 0,
            isHidden = (flags and EntryFlag.IS_HIDDEN) != 0,
            category = if (isDir) FileCategory.OTHER else FileCategory.of(name),
            stamp = "${snap.size(row)}:${snap.mtimeMs(row)}",
        )
    }

    fun extractExtTag(name: String): String {
        val dot = name.lastIndexOf('.')
        return if (dot > 0 && dot + 1 < name.length) {
            name.substring(dot + 1).take(3).uppercase()
        } else {
            ""
        }
    }
}
