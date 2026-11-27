package org.leanbitlab.files2.ui.state

import org.leanbitlab.files2.data.repo.ArchiveRepository
import org.leanbitlab.files2.data.repo.HomeRepository
import org.leanbitlab.files2.host.DirSnapshot
import org.leanbitlab.files2.vfs.ArchiveVirtualTree
import org.leanbitlab.files2.vfs.TrashVirtualTree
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
    ): Result<DirSnapshot>? {
        if (displayPath.startsWith("home:cat/") && homeRepo != null && homeRootDir != null) {
            return Result.success(homeRepo.loadCategorySnapshot(displayPath, homeRootDir))
        }
        if (displayPath == "trash:" || displayPath.startsWith("trash:/")) {
            return Result.success(loadTrashSnapshot(trashController, trashDirs))
        }
        if (displayPath.startsWith("zip:") || displayPath.startsWith("archive:")) {
            return loadArchiveSnapshot(archiveRepo, displayPath)
        }
        return null
    }

    suspend fun loadTrashSnapshot(
        trashController: TrashController,
        trashDirs: List<File> = emptyList(),
    ): DirSnapshot {
        for (dir in trashDirs) {
            if (dir.exists()) trashController.reconcileWithDisk(dir)
        }
        trashController.loadTrashProjection()
        val items = trashController.trashItems.value
        val entries = TrashVirtualTree.parseTrashEntries(items)
        return VirtualSnapshotBuilder.buildSnapshot(entries)
    }

    suspend fun loadArchiveSnapshot(
        archiveRepo: ArchiveRepository?,
        displayPath: String,
    ): Result<DirSnapshot> {
        if (archiveRepo == null) return Result.failure(IllegalStateException("Archive repository unavailable"))
        val prefix = if (displayPath.startsWith("zip:")) "zip:" else "archive:"
        val raw = displayPath.removePrefix(prefix)
        val archiveFilePath = raw.substringBefore('!')
        val innerDir = if (raw.contains('!')) raw.substringAfter('!') else ""

        return archiveRepo.listArchive(archiveFilePath).map { listResult ->
            val entries = ArchiveVirtualTree.parseArchiveEntries(archiveFilePath, innerDir, listResult.entries)
            VirtualSnapshotBuilder.buildSnapshot(entries)
        }
    }
}
