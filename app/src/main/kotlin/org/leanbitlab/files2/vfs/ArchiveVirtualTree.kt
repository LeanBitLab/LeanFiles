package org.leanbitlab.files2.vfs

import org.leanbitlab.files2.data.model.ArchiveEntry
import org.leanbitlab.files2.ui.screen.TransferFormatters

object ArchiveVirtualTree {
    fun parseArchiveEntries(
        archivePath: String,
        innerDir: String,
        entries: List<ArchiveEntry>,
    ): List<VirtualEntry> {
        val normInner = innerDir.trim('/').let { if (it.isEmpty()) "" else "$it/" }
        val dirs = LinkedHashMap<String, VirtualEntry>()
        val files = LinkedHashMap<String, VirtualEntry>()

        for (e in entries) {
            val p = e.path.trim('/')
            if (!p.startsWith(normInner)) continue
            val remainder = p.removePrefix(normInner)
            if (remainder.isEmpty()) continue

            val slashIdx = remainder.indexOf('/')
            if (slashIdx >= 0) {
                val dirName = remainder.substring(0, slashIdx)
                if (!dirs.containsKey(dirName)) {
                    val fullDir = if (normInner.isEmpty()) dirName else "$normInner$dirName"
                    val id = (archivePath + "!" + fullDir).hashCode().toLong()
                    dirs[dirName] = VirtualEntry(
                        id = id,
                        name = dirName,
                        isDir = true,
                        size = 0L,
                        mtime = e.mtimeSec * 1000L,
                        meta = "Folder",
                    )
                }
            } else {
                if (e.isDirectory) {
                    if (!dirs.containsKey(remainder)) {
                        val fullDir = if (normInner.isEmpty()) remainder else "$normInner$remainder"
                        val id = (archivePath + "!" + fullDir).hashCode().toLong()
                        dirs[remainder] = VirtualEntry(
                            id = id,
                            name = remainder,
                            isDir = true,
                            size = 0L,
                            mtime = e.mtimeSec * 1000L,
                            meta = "Folder",
                        )
                    }
                } else {
                    val fullFile = if (normInner.isEmpty()) remainder else "$normInner$remainder"
                    val id = (archivePath + "!" + fullFile).hashCode().toLong()
                    val meta = TransferFormatters.formatBytes(e.size)
                    files[remainder] = VirtualEntry(
                        id = id,
                        name = remainder,
                        isDir = false,
                        size = e.size,
                        mtime = e.mtimeSec * 1000L,
                        meta = meta,
                    )
                }
            }
        }

        val sortedDirs = dirs.values.sortedBy { it.name.lowercase() }
        val sortedFiles = files.values.sortedBy { it.name.lowercase() }
        return sortedDirs + sortedFiles
    }

    /** Parses an archive virtual display path (`zip:...` or `archive:...`) + item name into `(archivePath, entryPath)`. */
    fun resolveArchiveAndEntry(displayPath: String, itemName: String): Pair<String, String> {
        val raw = displayPath.removePrefix("zip:").removePrefix("archive:")
        val archiveFilePath = raw.substringBefore('!')
        val innerDir = if (raw.contains('!')) raw.substringAfter('!').trim('/') else ""
        val cleanName = itemName.trim('/')
        val entryPath = if (innerDir.isEmpty()) cleanName else "$innerDir/$cleanName"
        return archiveFilePath to entryPath
    }
}
