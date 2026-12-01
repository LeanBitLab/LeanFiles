package org.leanbitlab.files2.data.repo

import org.leanbitlab.files2.data.model.ItemStatus
import org.leanbitlab.files2.ui.state.TrashFileOps
import java.io.File

/** What a folder contains, listed before anything is written. Symlinks are listed, never followed. */
class FolderPlan(
    /** Real subfolders relative to the root, parents before children. */
    val folders: List<String>,
    /** Relative paths and sizes of everything else that can be copied. */
    val files: List<Pair<String, Long>>,
    val links: List<String>,
) {
    companion object {
        /** Null if any folder cannot be listed: it must not be treated as empty. */
        fun walk(root: File): FolderPlan? {
            val folders = ArrayList<String>()
            val files = ArrayList<Pair<String, Long>>()
            val links = ArrayList<String>()
            val pending = ArrayDeque(listOf(""))
            while (pending.isNotEmpty()) {
                val relative = pending.removeFirst()
                val names = (if (relative.isEmpty()) root else File(root, relative)).list() ?: return null
                for (name in names.sorted()) {
                    val path = if (relative.isEmpty()) name else "$relative/$name"
                    val entry = File(root, path)
                    when {
                        TrashFileOps.isLink(entry) -> links += path
                        entry.isDirectory -> {
                            folders += path
                            pending.addLast(path)
                        }
                        else -> files += path to entry.length()
                    }
                }
            }
            return FolderPlan(folders, files, links)
        }

        fun isRealFolder(file: File): Boolean = file.isDirectory && !TrashFileOps.isLink(file)

        /** True if both paths name one entry, for example through /sdcard. Native also compares inodes. */
        fun samePlace(a: File, b: File): Boolean = real(a).equals(real(b), ignoreCase = caseless(a))

        /** True if [child] is somewhere below [parent]. */
        fun isInside(child: File, parent: File): Boolean =
            real(child).startsWith(real(parent) + "/", ignoreCase = caseless(parent))

        // Resolves links in the folders above, but keeps the last name as the entry itself.
        private fun real(file: File): String {
            val absolute = file.absoluteFile
            val above = absolute.parentFile ?: return absolute.path
            return runCatching { File(above.canonicalFile, absolute.name).path }.getOrDefault(absolute.path)
        }

        // Shared storage ignores case, so compare that way there; being too strict only refuses.
        private fun caseless(file: File): Boolean = real(file).startsWith("/storage/")
    }
}

/** A row to insert when a folder item is expanded. */
data class NewTransferItem(
    val srcPath: String,
    val dstPath: String,
    val size: Long,
    val status: ItemStatus = ItemStatus.QUEUED,
    val errorCode: Int = 0,
)
