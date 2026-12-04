package org.leanbitlab.files2.ui.state

import org.leanbitlab.files2.data.repo.ArchiveRepository
import org.leanbitlab.files2.data.repo.HomeRepository
import org.leanbitlab.files2.host.DirSnapshot
import org.leanbitlab.files2.vfs.ArchiveVirtualTree
import org.leanbitlab.files2.vfs.TrashVirtualTree
import org.leanbitlab.files2.vfs.VirtualEntry
import org.leanbitlab.files2.vfs.VirtualSnapshotBuilder
import java.io.File

object VirtualDirectoryHandler {
    suspend fun loadVirtualSnapshot(
        displayPath: String,
        trashDirs: List<File>,
        trashController: TrashController,
        archiveRepo: ArchiveRepository?,
        homeRepo: HomeRepository? = null,
        homeRootDir: File? = null,
        sortMode: Int = SortSpec.FIELD_NAME or SortSpec.FLAG_DIRS_FIRST,
        filterFlags: Int = 1,
        homeRootDirs: List<File> = listOfNotNull(homeRootDir),
    ): Result<DirSnapshot>? {
        if (displayPath.startsWith("home:cat/") && homeRepo != null && homeRootDirs.isNotEmpty()) {
            val entries = homeRepo.loadCategoryEntries(displayPath, homeRootDirs)
            return Result.success(VirtualSnapshotBuilder.buildSnapshot(sortEntries(entries, sortMode, filterFlags)))
        }
        if (displayPath == "trash:" || displayPath.startsWith("trash:/")) {
            return Result.success(loadTrashSnapshot(trashController, trashDirs, sortMode, filterFlags))
        }
        if (displayPath.startsWith("zip:") || displayPath.startsWith("archive:")) {
            return loadArchiveSnapshot(archiveRepo, displayPath, sortMode, filterFlags)
        }
        return null
    }

    suspend fun loadTrashSnapshot(
        trashController: TrashController,
        trashDirs: List<File> = emptyList(),
        sortMode: Int = SortSpec.FIELD_NAME or SortSpec.FLAG_DIRS_FIRST,
        filterFlags: Int = 1,
    ): DirSnapshot {
        for (dir in trashDirs) {
            trashController.reconcile(dir)
        }
        trashController.loadTrashProjection()
        val items = trashController.trashItems.value
        val entries = TrashVirtualTree.parseTrashEntries(items)
        return VirtualSnapshotBuilder.buildSnapshot(sortEntries(entries, sortMode, filterFlags))
    }

    suspend fun loadArchiveSnapshot(
        archiveRepo: ArchiveRepository?,
        displayPath: String,
        sortMode: Int = SortSpec.FIELD_NAME or SortSpec.FLAG_DIRS_FIRST,
        filterFlags: Int = 1,
    ): Result<DirSnapshot> {
        if (archiveRepo == null) return Result.failure(IllegalStateException("Archive repository unavailable"))
        val prefix = if (displayPath.startsWith("zip:")) "zip:" else "archive:"
        val raw = displayPath.removePrefix(prefix)
        val archiveFilePath = raw.substringBefore('!')
        val innerDir = if (raw.contains('!')) raw.substringAfter('!') else ""

        return archiveRepo.listArchive(archiveFilePath).map { listResult ->
            val entries = ArchiveVirtualTree.parseArchiveEntries(archiveFilePath, innerDir, listResult.entries)
            VirtualSnapshotBuilder.buildSnapshot(sortEntries(entries, sortMode, filterFlags))
        }
    }

    fun sortEntries(entries: List<VirtualEntry>, sortMode: Int, filterFlags: Int): List<VirtualEntry> {
        val filtered = if ((filterFlags and 1) != 0) entries.filterNot { it.name.startsWith(".") } else entries
        val field = sortMode and 0x0F
        val desc = (sortMode and SortSpec.FLAG_DESC) != 0
        val dirsFirst = (sortMode and SortSpec.FLAG_DIRS_FIRST) != 0
        val comparator = Comparator<VirtualEntry> { a, b ->
            if (dirsFirst && a.isDir != b.isDir) return@Comparator if (a.isDir) -1 else 1
            val cmp = when (field) {
                SortSpec.FIELD_SIZE -> a.size.compareTo(b.size)
                SortSpec.FIELD_MTIME -> a.mtime.compareTo(b.mtime)
                SortSpec.FIELD_EXT -> extOf(a.name).compareTo(extOf(b.name), ignoreCase = true)
                else -> a.name.compareTo(b.name, ignoreCase = true)
            }
            val directed = if (desc) -cmp else cmp
            if (directed != 0) directed else a.name.compareTo(b.name, ignoreCase = true)
        }
        return filtered.sortedWith(comparator)
    }

    private fun extOf(name: String): String {
        val dot = name.lastIndexOf('.')
        return if (dot <= 0 || dot == name.lastIndex) "" else name.substring(dot + 1)
    }
}
