package org.leanbitlab.files2.ui.state

import org.leanbitlab.files2.data.repo.nameTaken
import org.leanbitlab.files2.data.repo.uniqueTarget
import java.io.File

/** Local file helpers for trash restore and purge. */
internal object TrashFileOps {
    fun payload(trashDir: File, id: Long) = File(trashDir, "%016x.payload".format(id))

    fun sidecar(trashDir: File, id: Long) = File(trashDir, "%016x.lftrash".format(id))

    fun present(file: File): Boolean = nameTaken(file)

    /** [file] itself when its name is free, otherwise the first free numbered name next to it. */
    fun freeName(file: File): File = uniqueTarget(file.absoluteFile.parentFile ?: file, file.name, whole = file.isDirectory)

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
    fun isLink(file: File): Boolean = runCatching {
        val parent = file.parentFile ?: return false
        val inRealParent = File(parent.canonicalFile, file.name)
        inRealParent.canonicalFile != inRealParent.absoluteFile
    }.getOrDefault(true)
}
