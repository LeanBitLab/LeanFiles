package org.leanbitlab.files2.data.repo

import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.leanbitlab.files2.data.model.CategoryTotal
import org.leanbitlab.files2.data.model.DirNode
import org.leanbitlab.files2.data.model.FileCategory
import org.leanbitlab.files2.data.model.ScanResult
import org.leanbitlab.files2.data.model.SizedFile
import java.io.File
import java.util.PriorityQueue

/**
 * Single-pass storage walk: directory size tree, top-N largest files, per-category totals and
 * size groups for the duplicate funnel. Symlinks are never followed (no loops, no double
 * counting). Cancel by cancelling the calling coroutine.
 *
 * [linkProbe] returns true for a symlink, false for a real entry, null when the entry cannot be
 * stat-ed (counted in [ScanResult.skipped]).
 */
class StorageScanner(
    private val topN: Int = 100,
    private val minDupeBytes: Long = 64 * 1024,
    private val linkProbe: (File) -> Boolean? = ::lstatIsLink,
) {
    private class Acc(val onProgress: (Int, Long) -> Unit) {
        val largest = PriorityQueue<SizedFile>(compareBy { it.bytes })
        val catBytes = LongArray(FileCategory.entries.size)
        val catCount = IntArray(FileCategory.entries.size)
        /** size to either a single path (String) or an ArrayList of paths; most sizes are unique. */
        val bySize = HashMap<Long, Any>()
        var files = 0
        var bytes = 0L
        var skipped = 0
    }

    suspend fun scan(root: File, onProgress: (files: Int, bytes: Long) -> Unit = { _, _ -> }): ScanResult {
        val acc = Acc(onProgress)
        val node = DirNode(root.name.ifEmpty { root.path }, root.path, null)
        walk(root, node, acc)
        onProgress(acc.files, acc.bytes)
        @Suppress("UNCHECKED_CAST")
        val groups = acc.bySize.entries
            .filter { it.value is ArrayList<*> }
            .associate { it.key to (it.value as ArrayList<String>) }
        return ScanResult(
            root = node,
            largest = acc.largest.sortedByDescending { it.bytes },
            categories = FileCategory.entries
                .map { CategoryTotal(it, acc.catBytes[it.ordinal], acc.catCount[it.ordinal]) }
                .filter { it.count > 0 }
                .sortedByDescending { it.bytes },
            totalFiles = acc.files,
            totalBytes = acc.bytes,
            skipped = acc.skipped,
            sizeGroups = groups,
        )
    }

    private suspend fun walk(dir: File, node: DirNode, acc: Acc) {
        val entries = dir.listFiles()
        if (entries == null) {
            acc.skipped++
            return
        }
        for (f in entries) {
            when (linkProbe(f)) {
                null -> { acc.skipped++; continue }
                true -> continue
                false -> Unit
            }
            if (f.isDirectory) {
                val child = DirNode(f.name, f.path, node)
                walk(f, child, acc)
                node.children.add(child)
                node.bytes += child.bytes
            } else {
                val len = f.length()
                node.fileBytes += len
                node.fileCount++
                node.bytes += len
                record(f, len, acc)
            }
        }
        node.children.sortByDescending { it.bytes }
    }

    private suspend fun record(f: File, len: Long, acc: Acc) {
        acc.files++
        acc.bytes += len
        val cat = FileCategory.of(f.name).ordinal
        acc.catBytes[cat] += len
        acc.catCount[cat]++
        if (acc.largest.size < topN) acc.largest.add(SizedFile(f.path, len))
        else if (len > (acc.largest.peek()?.bytes ?: Long.MAX_VALUE)) {
            acc.largest.poll()
            acc.largest.add(SizedFile(f.path, len))
        }
        if (len >= minDupeBytes) {
            when (val prev = acc.bySize[len]) {
                null -> acc.bySize[len] = f.path
                is String -> acc.bySize[len] = arrayListOf(prev, f.path)
                is ArrayList<*> -> @Suppress("UNCHECKED_CAST") (prev as ArrayList<String>).add(f.path)
                else -> error("unexpected size bucket ${prev.javaClass}")
            }
        }
        if (acc.files and 0x1FF == 0) {
            currentCoroutineContext().ensureActive()
            acc.onProgress(acc.files, acc.bytes)
        }
    }

    companion object {
        fun lstatIsLink(f: File): Boolean? = try {
            OsConstants.S_ISLNK(Os.lstat(f.path).st_mode)
        } catch (e: ErrnoException) {
            null
        }
    }
}
