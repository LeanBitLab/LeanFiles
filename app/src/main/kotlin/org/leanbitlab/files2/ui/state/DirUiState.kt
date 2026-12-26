package org.leanbitlab.files2.ui.state

import androidx.compose.runtime.Immutable
import org.leanbitlab.files2.data.model.FileCategory
import org.leanbitlab.files2.data.repo.RenameSource
import org.leanbitlab.files2.generated.StorageMode
import org.leanbitlab.files2.host.DirSnapshot

object EntryFlag {
    const val IS_DIR: Int = 1 shl 0
    const val IS_SYMLINK: Int = 1 shl 1
    const val IS_HIDDEN: Int = 1 shl 2
}

object SortSpec {
    const val FIELD_NAME: Int = 1
    const val FIELD_SIZE: Int = 2
    const val FIELD_MTIME: Int = 3
    const val FIELD_EXT: Int = 4
    const val FLAG_DESC: Int = 0x10
    const val FLAG_DIRS_FIRST: Int = 0x20

    fun labelFor(field: Int, desc: Boolean): String {
        val base = when (field) {
            FIELD_SIZE -> "SIZE"
            FIELD_MTIME -> "DATE"
            FIELD_EXT -> "TYPE"
            else -> "NAME"
        }
        return if (desc) "$base v" else "$base ^"
    }
}

/** Ordered from largest to densest: pinch-in steps toward DENSE, pinch-out toward GRID. */
enum class ViewMode { GRID, LIST, COMPACT, DENSE }

@Immutable
data class PathCrumb(
    val label: String,
    val pathBytes: ByteArray,
) {
    override fun equals(other: Any?): Boolean =
        other is PathCrumb && label == other.label && pathBytes.contentEquals(other.pathBytes)

    override fun hashCode(): Int = 31 * label.hashCode() + pathBytes.contentHashCode()
}

@Immutable
data class DecodedRow(
    val id: Long,
    val name: String,
    val extTag: String,
    val meta: String,
    val isDir: Boolean,
    val isSymlink: Boolean,
    val isHidden: Boolean,
    val category: FileCategory = FileCategory.OTHER,
    /** Size and modification time: changes when the file's content is replaced. */
    val stamp: String = "",
)

sealed interface ActiveDialog {
    data object NewFolder : ActiveDialog
    data class Rename(val id: Long, val currentName: String) : ActiveDialog
    /** Plain class: identity equality keeps StateFlow from comparing large name sets. */
    class BatchRename(val sources: List<RenameSource>, val existingLower: Set<String>) : ActiveDialog
    /** [onConfirm] replaces the default action, deleting the selection. */
    data class Delete(val count: Int, val onConfirm: (() -> Unit)? = null) : ActiveDialog
    /** Items that cannot be moved to trash; [failed] of [total] already failed for other reasons. */
    class CrossVolumeDelete(val items: List<Pair<ByteArray, Boolean>>, val failed: Int, val total: Int, val lastError: Int) : ActiveDialog
    data object TrashInspector : ActiveDialog
    data object TransferQueue : ActiveDialog
    data object Properties : ActiveDialog
    data object ArchiveCreate : ActiveDialog
    data object ArchiveExtract : ActiveDialog
    data object ArchiveViewer : ActiveDialog
    data class ArchiveEntryPassword(
        val archiveName: String,
        val itemName: String,
        val errorMessage: String? = null,
        val onOpen: (java.io.File) -> Unit,
    ) : ActiveDialog
    data class ImageViewer(val path: String) : ActiveDialog
    data class VideoViewer(val path: String) : ActiveDialog
    data class AudioPlayer(val path: String) : ActiveDialog
    data class TextViewer(val path: String) : ActiveDialog
    data class HtmlViewer(val path: String) : ActiveDialog
    data class PdfViewer(val path: String) : ActiveDialog
    data object Analyzer : ActiveDialog
    data object Grep : ActiveDialog
    data object Settings : ActiveDialog
    data class Conflict(
        val existingPath: String,
        val onReplace: () -> Unit,
        val onKeepBoth: () -> Unit,
        val onCancel: () -> Unit,
    ) : ActiveDialog
}

@Immutable
data class Clipboard(
    val isCut: Boolean,
    val items: List<Pair<String, ByteArray>>,
    val itemSizes: List<Long> = emptyList(),
)

@Immutable
data class DirUiState(
    val currentPathDisplay: String = "",
    val breadcrumbs: List<PathCrumb> = emptyList(),
    val snapshot: DirSnapshot? = null,
    /** The rows on screen still belong to the previous folder, so they must not be acted on. */
    val rowsStale: Boolean = false,
    val storageMode: StorageMode = StorageMode.APP_SCOPED,
    val hasAllFilesAccess: Boolean = false,
    val showHidden: Boolean = false,
    val sortField: Int = SortSpec.FIELD_NAME,
    val sortDesc: Boolean = false,
    val dirsFirst: Boolean = true,
    val viewMode: ViewMode = ViewMode.LIST,
    val isLoading: Boolean = true,
    val errorCode: Int? = null,
    val errorMessage: String? = null,
    val selectedIds: Set<Long> = emptySet(),
    val clipboard: Clipboard? = null,
    /** Archive waiting for the user to browse to a destination. */
    val pendingExtract: String? = null,
    val activeDialog: ActiveDialog? = null,
    val isSearchActive: Boolean = false,
    val searchQuery: String = "",
    val transientNotice: String? = null,
) {
    val isArchive: Boolean get() = currentPathDisplay.startsWith("zip:") || currentPathDisplay.startsWith("archive:")
    val isTrash: Boolean get() = currentPathDisplay == "trash:" || currentPathDisplay.startsWith("trash:/")
    val isHome: Boolean get() = currentPathDisplay == "home:"
    val isHomeCategory: Boolean get() = currentPathDisplay.startsWith("home:cat/")
    val isVirtual: Boolean get() = isArchive || isTrash || isHome || isHomeCategory
    val canExtractHere: Boolean get() = pendingExtract != null && !isVirtual

    /** Shows a loaded listing. Selected items that are gone leave the selection, and with the last one its open prompt. */
    fun withListing(snap: DirSnapshot): DirUiState {
        val selected = if (selectedIds.isEmpty()) selectedIds else selectedIds intersect (0 until snap.count).map { snap.id(it) }.toSet()
        val promptIsVoid = selectedIds.isNotEmpty() && selected.isEmpty() &&
            (activeDialog is ActiveDialog.Delete || activeDialog is ActiveDialog.Rename || activeDialog is ActiveDialog.BatchRename)
        return copy(
            snapshot = snap, rowsStale = false, selectedIds = selected, activeDialog = if (promptIsVoid) null else activeDialog,
            isLoading = false, errorCode = null, errorMessage = null,
        )
    }
}

/** The row's real path. A Home category is not a folder, so there the id is looked up. */
internal fun DirUiState.rowPath(snap: DirSnapshot, row: Int, resolveVirtualPath: (Long) -> String?): String? {
    if (isHomeCategory) return resolveVirtualPath(snap.id(row))
    val cur = currentPathDisplay
    return if (cur == "/") "/${snap.displayName(row)}" else "$cur/${snap.displayName(row)}"
}
