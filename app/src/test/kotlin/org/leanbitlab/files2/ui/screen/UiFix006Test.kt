package org.leanbitlab.files2.ui.screen

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.leanbitlab.files2.data.model.FileCategory
import org.leanbitlab.files2.data.model.TabItem
import org.leanbitlab.files2.ui.state.DecodedRow
import org.leanbitlab.files2.ui.state.DirUiState
import org.leanbitlab.files2.ui.state.ViewMode
import org.leanbitlab.files2.ui.theme.FileCategoryColors
import org.leanbitlab.files2.ui.theme.PaperInkTheme
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UiFix006Test {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun selectedAndUnselectedRowsHaveIdenticalHeightAcrossAllListModes() {
        val sample = DecodedRow(
            id = 42L,
            name = "report_final.pdf",
            extTag = "PDF",
            meta = "1.2 MB · Today",
            isDir = false,
            isSymlink = false,
            isHidden = false,
            category = FileCategory.DOCUMENTS,
        )
        composeTestRule.setContent {
            PaperInkTheme(darkTheme = true) {
                Column {
                    for (mode in listOf(ViewMode.LIST, ViewMode.COMPACT, ViewMode.DENSE)) {
                        Column(Modifier.testTag("unselected_${mode.name}")) {
                            DirectoryRow(sample, 1L, isSelected = false, onClick = {}, onLongClick = {}, mode = mode)
                        }
                        Column(Modifier.testTag("selected_${mode.name}")) {
                            DirectoryRow(sample, 1L, isSelected = true, onClick = {}, onLongClick = {}, mode = mode)
                        }
                    }
                }
            }
        }
        for (mode in listOf(ViewMode.LIST, ViewMode.COMPACT, ViewMode.DENSE)) {
            val unselHeight = composeTestRule.onNodeWithTag("unselected_${mode.name}").getBoundsInRoot().height
            val selHeight = composeTestRule.onNodeWithTag("selected_${mode.name}").getBoundsInRoot().height
            assertEquals("Height changed on selection in mode $mode", unselHeight.value, selHeight.value, 0.5f)
        }
    }

    @Test
    fun bottomActionBarPlacesSortBeforeViewModeAndNewFolderAfter() {
        composeTestRule.setContent {
            PaperInkTheme {
                BottomActionBar(
                    state = DirUiState(currentPathDisplay = "/storage/emulated/0", hasAllFilesAccess = true),
                    onOpenDrawer = {},
                    onToggleHidden = {},
                    onOpenSearch = {},
                    onSetSort = { _, _ -> },
                    onSetViewMode = {},
                    onNewFolder = {},
                )
            }
        }
        val sortLeft = composeTestRule.onNodeWithContentDescription("Sort").getBoundsInRoot().left
        val viewLeft = composeTestRule.onNodeWithContentDescription("View mode").getBoundsInRoot().left
        val newFolderLeft = composeTestRule.onNodeWithContentDescription("New folder").getBoundsInRoot().left
        assertTrue("Sort ($sortLeft) must precede View mode ($viewLeft)", sortLeft < viewLeft)
        assertTrue("View mode ($viewLeft) must precede New folder ($newFolderLeft)", viewLeft < newFolderLeft)
    }

    @Test
    fun topTabNewButtonMatchesTabChipHeight() {
        composeTestRule.setContent {
            PaperInkTheme {
                TopLocationHeader(
                    state = DirUiState(currentPathDisplay = "home:", hasAllFilesAccess = true),
                    onRequestStorageAccess = {},
                    tabs = listOf(TabItem(tabIndex = 0, path = "home:", displayName = "Home")),
                    activeTabIndex = 0,
                )
            }
        }
        val tabChipHeight = composeTestRule.onNodeWithText("Home").getBoundsInRoot().height
        val plusHeight = composeTestRule.onNodeWithContentDescription("New tab").getBoundsInRoot().height
        println("TAB_HEIGHTS tabChip=$tabChipHeight plus=$plusHeight")
        assertTrue(
            "New tab height ($plusHeight) should match tab chip height ($tabChipHeight)",
            kotlin.math.abs(plusHeight.value - tabChipHeight.value) <= 2.5f,
        )
    }

    @Test
    fun darkSelectionAccentHasLighterContrast() {
        val darkAccent = FileCategoryColors.uiAccentPalette(isDark = true)
        assertTrue("Dark accent bg luminance must be raised for contrast", darkAccent.bg.red >= 0.2f)
        assertTrue("Dark accent border must be bright enough for contrast", darkAccent.border.red >= 0.45f)
    }
}
