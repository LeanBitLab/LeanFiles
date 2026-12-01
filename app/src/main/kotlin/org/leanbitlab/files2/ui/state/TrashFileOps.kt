package org.leanbitlab.files2.ui.state

import java.io.File

/** Local file helpers for trash restore and purge. */
internal object TrashFileOps {
    fun payload(trashDir: File, id: Long) = File(trashDir, "%016x.payload".format(id))

    fun sidecar(trashDir: File, id: Long) = File(trashDir, "%016x.lftrash".format(id))

    /** True if the name is taken, including by a dangling symlink. */
    fun present(file: File): Boolean = file.exists() || file.parentFile?.list()?.contains(file.name) == true

    /** Moves [source] to [target]. Never overwrites an existing entry. */
    fun move(source: File, target: File): Boolean {
        if (present(target)) return false
        val parent = target.parentFile
        if (parent != null && !parent.isDirectory && !parent.mkdirs()) return false
        return source.renameTo(target)
    }

    /**
     * Removes [file] and its contents without following symlinks: delete() unlinks a link itself,
     * and a link that cannot be unlinked is never listed. Returns false if anything remains.
     */
    fun deleteTree(file: File): Boolean {
        if (file.delete() || !present(file)) return true
        if (isLink(file)) return false
        val children = file.listFiles() ?: return false
        children.forEach { deleteTree(it) }
        return file.delete()
    }

    /** java.nio.file needs API 26, so compare canonical paths. Errors count as a link (do not descend). */
    private fun isLink(file: File): Boolean = runCatching {
        val parent = file.parentFile ?: return false
        val inRealParent = File(parent.canonicalFile, file.name)
        inRealParent.canonicalFile != inRealParent.absoluteFile
    }.getOrDefault(true)
}
