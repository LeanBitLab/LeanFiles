package org.leanbitlab.files2.ui.goldens

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.dropbox.differ.SimpleImageComparator
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.leanbitlab.files2.test.FakeBridgeClient
import org.leanbitlab.files2.ui.screen.DirectoryScreen
import org.leanbitlab.files2.ui.state.ActiveDialog
import org.leanbitlab.files2.ui.state.Clipboard
import org.leanbitlab.files2.ui.state.DirScreenModel
import org.leanbitlab.files2.ui.state.DirUiState
import org.leanbitlab.files2.ui.state.PathCrumb
import org.leanbitlab.files2.ui.state.SortSpec
import org.leanbitlab.files2.ui.theme.PaperInkTheme
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PaperInkGoldensTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val sampleSnapshot = DeterministicSnapshotFixture.buildSnapshot()
    private val crumbs = listOf(
        PathCrumb("storage", "/storage".encodeToByteArray()),
        PathCrumb("emulated", "/storage/emulated".encodeToByteArray()),
        PathCrumb("0", "/storage/emulated/0".encodeToByteArray()),
        PathCrumb("Documents", "/storage/emulated/0/Documents".encodeToByteArray()),
    )

    private val restingState = DirUiState(
        currentPathDisplay = "/storage/emulated/0/Documents",
        breadcrumbs = crumbs,
        snapshot = sampleSnapshot,
        selectedIds = emptySet(),
        clipboard = null,
        isLoading = false,
        hasAllFilesAccess = true,
    )

    private val selectionState = restingState.copy(
        selectedIds = setOf(103L, 104L),
    )

    private val clipboardState = restingState.copy(
        clipboard = Clipboard(
            isCut = false,
            items = listOf("contract_final.pdf" to "/storage/emulated/0/Documents/contract_final.pdf".encodeToByteArray()),
        ),
    )

    private val emptyState = restingState.copy(
        snapshot = null,
        isLoading = false,
    )

    private val tabsSortState = restingState.copy(
        sortField = SortSpec.FIELD_SIZE,
        sortDesc = true,
    )

    private val trashDialogState = restingState.copy(
        activeDialog = ActiveDialog.TrashInspector,
    )

    private val conflictDialogState = restingState.copy(
        activeDialog = ActiveDialog.Conflict(
            existingPath = "/storage/emulated/0/Documents/report.pdf",
            onReplace = {},
            onKeepBoth = {},
            onCancel = {},
        ),
    )

    private val safTreeState = restingState.copy(
        storageMode = org.leanbitlab.files2.generated.StorageMode.SAF_TREE,
        currentPathDisplay = "saf:content://com.android.externalstorage.documents/tree/primary%3ADocuments",
    )

    private fun renderAndCapture(
        fileName: String,
        state: DirUiState,
        isDark: Boolean = false,
        fontScale: Float = 1.0f,
        isRtl: Boolean = false,
        setupModel: (DirScreenModel) -> Unit = {},
    ) {
        val tempDir = File("/tmp/leanfiles_test_goldens").apply { mkdirs() }
        val model = DirScreenModel(FakeBridgeClient(), tempDir, tempDir)
        model.setTestState(state)
        setupModel(model)

        composeTestRule.setContent {
            val density = Density(density = 2.0f, fontScale = fontScale)
            val layoutDirection = if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
            CompositionLocalProvider(
                LocalDensity provides density,
                LocalLayoutDirection provides layoutDirection,
            ) {
                PaperInkTheme(darkTheme = isDark) {
                    DirectoryScreen(model = model, onRequestStorageAccess = {})
                }
            }
        }

        composeTestRule.onRoot().captureRoboImage(
            filePath = "src/test/snapshots/$fileName.png",
            roborazziOptions = RoborazziOptions(
                compareOptions = RoborazziOptions.CompareOptions(
                    changeThreshold = 0.0f,
                    imageComparator = SimpleImageComparator(maxDistance = 0.0f),
                ),
            ),
        )
    }

    // 1. Resting Screen Variants
    @Test fun directory_resting_light() = renderAndCapture("directory_screen_resting_light", restingState)
    @Test fun directory_resting_dark() = renderAndCapture("directory_screen_resting_dark", restingState, isDark = true)
    @Test fun directory_resting_font200() = renderAndCapture("directory_screen_resting_font200", restingState, fontScale = 2.0f)
    @Test fun directory_resting_rtl() = renderAndCapture("directory_screen_resting_rtl", restingState, isRtl = true)

    // 2. Selection Mode Variants
    @Test fun directory_selection_light() = renderAndCapture("directory_screen_selection_light", selectionState)
    @Test fun directory_selection_dark() = renderAndCapture("directory_screen_selection_dark", selectionState, isDark = true)
    @Test fun directory_selection_font200() = renderAndCapture("directory_screen_selection_font200", selectionState, fontScale = 2.0f)
    @Test fun directory_selection_rtl() = renderAndCapture("directory_screen_selection_rtl", selectionState, isRtl = true)

    // 3. Clipboard Mode Variants
    @Test fun directory_clipboard_light() = renderAndCapture("directory_screen_clipboard_light", clipboardState)
    @Test fun directory_clipboard_dark() = renderAndCapture("directory_screen_clipboard_dark", clipboardState, isDark = true)
    @Test fun directory_clipboard_font200() = renderAndCapture("directory_screen_clipboard_font200", clipboardState, fontScale = 2.0f)
    @Test fun directory_clipboard_rtl() = renderAndCapture("directory_screen_clipboard_rtl", clipboardState, isRtl = true)

    // 4. Empty Directory State Variants
    @Test fun directory_empty_light() = renderAndCapture("directory_screen_empty_light", emptyState)
    @Test fun directory_empty_dark() = renderAndCapture("directory_screen_empty_dark", emptyState, isDark = true)
    @Test fun directory_empty_font200() = renderAndCapture("directory_screen_empty_font200", emptyState, fontScale = 2.0f)
    @Test fun directory_empty_rtl() = renderAndCapture("directory_screen_empty_rtl", emptyState, isRtl = true)

    // 5. Multi-Tab & Sort Header Variants
    private val setupTabs: (DirScreenModel) -> Unit = { it.tabsController.openTab("/storage/emulated/0/Download") }
    @Test fun directory_tabs_sort_light() = renderAndCapture("directory_screen_tabs_sort_light", tabsSortState, setupModel = setupTabs)
    @Test fun directory_tabs_sort_dark() = renderAndCapture("directory_screen_tabs_sort_dark", tabsSortState, isDark = true, setupModel = setupTabs)
    @Test fun directory_tabs_sort_font200() = renderAndCapture("directory_screen_tabs_sort_font200", tabsSortState, fontScale = 2.0f, setupModel = setupTabs)
    @Test fun directory_tabs_sort_rtl() = renderAndCapture("directory_screen_tabs_sort_rtl", tabsSortState, isRtl = true, setupModel = setupTabs)

    // 6. Navigation Drawer Variants
    private val setupDrawer: (DirScreenModel) -> Unit = { it.openDrawer() }
    @Test fun directory_drawer_light() = renderAndCapture("directory_screen_drawer_light", restingState, setupModel = setupDrawer)
    @Test fun directory_drawer_dark() = renderAndCapture("directory_screen_drawer_dark", restingState, isDark = true, setupModel = setupDrawer)
    @Test fun directory_drawer_font200() = renderAndCapture("directory_screen_drawer_font200", restingState, fontScale = 2.0f, setupModel = setupDrawer)
    @Test fun directory_drawer_rtl() = renderAndCapture("directory_screen_drawer_rtl", restingState, isRtl = true, setupModel = setupDrawer)

    // 7. Trash Dialog Inspector Variants
    @Test fun directory_trash_dialog_light() = renderAndCapture("directory_screen_trash_dialog_light", trashDialogState)
    @Test fun directory_trash_dialog_dark() = renderAndCapture("directory_screen_trash_dialog_dark", trashDialogState, isDark = true)
    @Test fun directory_trash_dialog_font200() = renderAndCapture("directory_screen_trash_dialog_font200", trashDialogState, fontScale = 2.0f)
    @Test fun directory_trash_dialog_rtl() = renderAndCapture("directory_screen_trash_dialog_rtl", trashDialogState, isRtl = true)

    // 8. Conflict Dialog Variants
    @Test fun directory_conflict_dialog_light() = renderAndCapture("directory_screen_conflict_dialog_light", conflictDialogState)
    @Test fun directory_conflict_dialog_dark() = renderAndCapture("directory_screen_conflict_dialog_dark", conflictDialogState, isDark = true)
    @Test fun directory_conflict_dialog_font200() = renderAndCapture("directory_screen_conflict_dialog_font200", conflictDialogState, fontScale = 2.0f)
    @Test fun directory_conflict_dialog_rtl() = renderAndCapture("directory_screen_conflict_dialog_rtl", conflictDialogState, isRtl = true)

    // 9. Undo Snackbar Variants
    private val setupUndo: (DirScreenModel) -> Unit = { it.trashController.triggerUndo(42L, "report.pdf") }
    @Test fun directory_undo_snackbar_light() = renderAndCapture("directory_screen_undo_snackbar_light", restingState, setupModel = setupUndo)
    @Test fun directory_undo_snackbar_dark() = renderAndCapture("directory_screen_undo_snackbar_dark", restingState, isDark = true, setupModel = setupUndo)
    @Test fun directory_undo_snackbar_font200() = renderAndCapture("directory_screen_undo_snackbar_font200", restingState, fontScale = 2.0f, setupModel = setupUndo)
    @Test fun directory_undo_snackbar_rtl() = renderAndCapture("directory_screen_undo_snackbar_rtl", restingState, isRtl = true, setupModel = setupUndo)

    // 10. SAF Tree Mode Variants
    @Test fun directory_saf_tree_light() = renderAndCapture("directory_screen_saf_tree_light", safTreeState)
    @Test fun directory_saf_tree_dark() = renderAndCapture("directory_screen_saf_tree_dark", safTreeState, isDark = true)
}
