package org.leanbitlab.files2.ui.dialogs

import android.content.Context
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.leanbitlab.files2.data.model.DirNode
import org.leanbitlab.files2.data.model.ScanResult
import org.leanbitlab.files2.ui.screen.SelectionActionBar
import org.leanbitlab.files2.ui.state.AnalyzerController
import org.leanbitlab.files2.ui.state.AnalyzerState
import org.leanbitlab.files2.ui.state.AnalyzerTab
import org.leanbitlab.files2.ui.state.PdfViewerController
import org.leanbitlab.files2.ui.theme.PaperInkTheme
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PdfAndAnalyzerUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun pdfController_zoomPanAndDoubleTapBehaveCorrectly() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val controller = PdfViewerController(ctx, scope)

        controller.updateZoomPan(2.5f, Offset(40f, -60f))
        assertEquals(2.5f, controller.state.value.zoom, 0.001f)
        assertEquals(40f, controller.state.value.offsetX, 0.001f)
        assertEquals(-60f, controller.state.value.offsetY, 0.001f)

        controller.updateZoomPan(0.5f, Offset(15f, 15f))
        assertEquals(1.0f, controller.state.value.zoom, 0.001f)
        assertEquals(0f, controller.state.value.offsetX, 0.001f)
        assertEquals(0f, controller.state.value.offsetY, 0.001f)

        controller.toggleDoubleTapZoom(Offset(200f, 300f), 400f, 800f, 400f, 600f, 1f)
        assertEquals(2.2f, controller.state.value.zoom, 0.001f)

        controller.toggleDoubleTapZoom(Offset(200f, 300f), 400f, 800f, 400f, 600f, 1f)
        assertEquals(1.0f, controller.state.value.zoom, 0.001f)
        controller.close()
    }

    @Test
    fun analyzerDefaultsToStorageTabAndExplorerDispatchesActions() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val analyzer = AnalyzerController(scope)
        assertEquals(AnalyzerTab.STORAGE, analyzer.state.value.tab)

        val root = DirNode("0", "/storage/emulated/0", null)
        val downloads = DirNode("Download", "/storage/emulated/0/Download", root)
        downloads.bytes = 11_000_000L
        downloads.fileCount = 3
        root.children.add(downloads)
        root.fileCount = 2
        root.fileBytes = 1_000_000L
        root.bytes = 12_000_000L

        var openedNode: DirNode? = null
        var revealedPath: String? = null
        var rescanned = false

        composeTestRule.setContent {
            PaperInkTheme {
                AnalyzerStorageList(
                    node = root,
                    onOpen = { openedNode = it },
                    onUp = {},
                    onReveal = { revealedPath = it },
                    onRescan = { rescanned = true },
                )
            }
        }

        composeTestRule.onNodeWithText("/storage/emulated/0").assertExists()
        composeTestRule.onNodeWithText("Download").performClick()
        assertEquals(downloads, openedNode)

        composeTestRule.onNodeWithContentDescription("Rescan storage").performClick()
        assertTrue(rescanned)
    }

    @Test
    fun analyzerBottomDockUsesIconsAndRevealsCurrentFolder() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val analyzer = AnalyzerController(scope)
        val root = DirNode("0", "/storage/emulated/0", null).apply { bytes = 12_000_000L }
        val result = ScanResult(root = root, totalBytes = 12_000_000L, totalFiles = 3, skipped = 0, categories = emptyList(), largest = emptyList(), sizeGroups = emptyMap())
        val state = AnalyzerState(rootPath = root.path, result = result, node = root, tab = AnalyzerTab.STORAGE, filesSeen = 3, bytesSeen = 12_000_000L)
        var revealedPath: String? = null

        composeTestRule.setContent {
            PaperInkTheme {
                AnalyzerDialog(
                    state = state,
                    controller = analyzer,
                    onReveal = { revealedPath = it },
                    onDismiss = {},
                )
            }
        }

        composeTestRule.onNodeWithContentDescription("MAP").assertExists()
        composeTestRule.onNodeWithContentDescription("Open folder in manager").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals("/storage/emulated/0", revealedPath)
    }

    @Test
    fun selectionActionBarShowsShareWhenFilesSelected() {
        var shared = false
        composeTestRule.setContent {
            PaperInkTheme {
                SelectionActionBar(
                    selectedCount = 1,
                    onClearSelection = {},
                    onSelectAll = {},
                    onRename = {},
                    onCopy = {},
                    onMove = {},
                    onDelete = {},
                    canShare = true,
                    onShare = { shared = true },
                )
            }
        }
        composeTestRule.onNodeWithContentDescription("Share").performSemanticsAction(SemanticsActions.OnClick)
        assertTrue(shared)
    }

    @Test
    fun darkUiAccentPaletteIsNeutralGray() {
        val pal = org.leanbitlab.files2.ui.theme.FileCategoryColors.uiAccentPalette(isDark = true)
        listOf(pal.bg, pal.border, pal.text).forEach { c ->
            assertEquals(c.red, c.green, 0.001f)
            assertEquals(c.green, c.blue, 0.001f)
        }
    }

    @Test
    fun selectionMenusSwitchSelectionByBackground() {
        var chosenField = -1
        var chosenMode: org.leanbitlab.files2.ui.state.ViewMode? = null
        composeTestRule.setContent {
            PaperInkTheme(darkTheme = true) {
                androidx.compose.foundation.layout.Column {
                    org.leanbitlab.files2.ui.screen.SortMenu(
                        field = org.leanbitlab.files2.ui.state.SortSpec.FIELD_NAME,
                        desc = false,
                        onSelect = { f, _ -> chosenField = f },
                    )
                    org.leanbitlab.files2.ui.screen.ViewModeMenu(
                        current = org.leanbitlab.files2.ui.state.ViewMode.LIST,
                        showHidden = true,
                        onToggleHidden = {},
                        onSelect = { chosenMode = it },
                    )
                }
            }
        }
        composeTestRule.onNode(androidx.compose.ui.test.hasText("SIZE")).performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.onNode(androidx.compose.ui.test.hasText("GRID")).performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(org.leanbitlab.files2.ui.state.SortSpec.FIELD_SIZE, chosenField)
        assertEquals(org.leanbitlab.files2.ui.state.ViewMode.GRID, chosenMode)
    }
}
