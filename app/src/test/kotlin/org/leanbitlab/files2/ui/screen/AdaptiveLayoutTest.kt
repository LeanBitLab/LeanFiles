package org.leanbitlab.files2.ui.screen

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.leanbitlab.files2.data.model.StorageVolume
import org.leanbitlab.files2.data.repo.HomeCategory
import org.leanbitlab.files2.data.repo.HomeCategorySummary
import org.leanbitlab.files2.data.repo.HomeOverview
import org.leanbitlab.files2.ui.dialogs.PaperInkModal
import org.leanbitlab.files2.ui.state.DirUiState
import org.leanbitlab.files2.ui.theme.PaperInkTheme
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1024dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AdaptiveLayoutTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val overview = HomeOverview(
        totalBytes = 1000L,
        freeBytes = 400L,
        categories = HomeCategory.entries.map { HomeCategorySummary(it, 5, 500L) },
    )
    private val volumes = listOf(StorageVolume("primary", "INTERNAL", "/storage/emulated/0", true))

    @Test
    fun homePageAdaptsColumnsAcrossNarrowAndTabletWidths() {
        composeTestRule.setContent {
            PaperInkTheme {
                Box(Modifier.width(220.dp).height(600.dp)) {
                    HomePage(overview, volumes, emptyList(), "/storage/emulated/0", {}, {})
                }
            }
        }
        val imgTopNarrow = composeTestRule.onNodeWithText("Images").getBoundsInRoot().top
        val vidTopNarrow = composeTestRule.onNodeWithText("Video").getBoundsInRoot().top
        assertTrue("Under 240dp Images ($imgTopNarrow) and Video ($vidTopNarrow) must stack vertically", vidTopNarrow > imgTopNarrow)
    }

    @Test
    fun homePageUsesFourColumnsOnWideTablet() {
        composeTestRule.setContent {
            PaperInkTheme {
                Box(Modifier.width(840.dp).height(600.dp)) {
                    HomePage(overview, volumes, emptyList(), "/storage/emulated/0", {}, {})
                }
            }
        }
        val imgTop = composeTestRule.onNodeWithText("Images").getBoundsInRoot().top
        val docTop = composeTestRule.onNodeWithText("Documents").getBoundsInRoot().top
        assertTrue("At 840dp first 4 categories share row (Images=$imgTop, Documents=$docTop)", kotlin.math.abs(docTop.value - imgTop.value) <= 2f)
    }

    @Test
    fun modalDialogWidthIsConstrainedOnLargeScreensAndNarrowBarRemainsAccessible() {
        composeTestRule.setContent {
            PaperInkTheme {
                PaperInkModal(onDismiss = {}) {
                    Box(Modifier.fillMaxWidth()) { BasicText("MODAL BODY") }
                }
                Box(Modifier.width(220.dp)) {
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
        }
        val modalWidth = composeTestRule.onNodeWithText("MODAL BODY").getBoundsInRoot().width
        assertTrue("Modal width ($modalWidth) must be <= 460dp on 1024dp screen", modalWidth <= 460.dp)
        composeTestRule.onNodeWithContentDescription("Menu").assertExists()
        composeTestRule.onNodeWithContentDescription("Home").assertExists()
    }

    @Test
    fun tappingInsideAModalDoesNotDismissIt() {
        var dismissed = false
        composeTestRule.setContent {
            PaperInkTheme {
                PaperInkModal(onDismiss = { dismissed = true }) {
                    Box(Modifier.fillMaxWidth()) { BasicText("MODAL BODY") }
                }
            }
        }
        composeTestRule.onNodeWithText("MODAL BODY").performTouchInput { click() }
        composeTestRule.waitForIdle()
        assertTrue("a tap on the dialog body dismissed it", !dismissed)
    }
}
