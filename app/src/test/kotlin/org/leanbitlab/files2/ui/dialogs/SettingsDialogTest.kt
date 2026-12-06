package org.leanbitlab.files2.ui.dialogs

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.leanbitlab.files2.ui.state.SortSpec
import org.leanbitlab.files2.ui.state.ViewMode
import org.leanbitlab.files2.ui.theme.PaperInkTheme
import org.leanbitlab.files2.ui.theme.ThemeChoice
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SettingsDialogTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun themeChoice_evaluatesCorrectly() {
        assertTrue(ThemeChoice.DARK.isDark(false))
        assertTrue(ThemeChoice.DARK.isDark(true))

        assertFalse(ThemeChoice.LIGHT.isDark(false))
        assertFalse(ThemeChoice.LIGHT.isDark(true))

        assertTrue(ThemeChoice.SYSTEM.isDark(true))
        assertFalse(ThemeChoice.SYSTEM.isDark(false))
    }

    @Test
    fun settingsDialog_rendersAndSwitchesTabs() {
        var chosenTheme: ThemeChoice? = null
        var chosenView: ViewMode? = null
        var chosenSort: Int? = null
        var toggledHidden = false
        var toggledDirs = false
        var clearedCache = false
        var dismissed = false

        composeTestRule.setContent {
            PaperInkTheme {
                SettingsDialog(
                    themeChoice = ThemeChoice.SYSTEM,
                    onThemeSelect = { chosenTheme = it },
                    onDismiss = { dismissed = true },
                    generalSettings = GeneralSettingsState(),
                    onSelectViewMode = { chosenView = it },
                    onSelectSortField = { chosenSort = it },
                    onToggleShowHidden = { toggledHidden = true },
                    onToggleDirsFirst = { toggledDirs = true },
                    onClearThumbnailCache = { clearedCache = true },
                )
            }
        }

        composeTestRule.onNodeWithText("SETTINGS").assertExists()
        composeTestRule.onNodeWithText("Follow Android system dark mode").assertDoesNotExist()
        composeTestRule.onNodeWithText("Monochrome ink on deep black").assertDoesNotExist()
        composeTestRule.onNodeWithText("Monochrome ink on clean white").assertDoesNotExist()
        composeTestRule.onNodeWithText("DARK MODE").performClick()
        assertEquals(ThemeChoice.DARK, chosenTheme)

        // Switch to GENERAL tab
        composeTestRule.onNodeWithContentDescription("GENERAL").performClick()
        composeTestRule.onNodeWithText("GRID").performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.onNodeWithText("SIZE").performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.onNodeWithText("Show hidden files").performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.onNodeWithText("Folders first").performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.onNodeWithText("Clear thumbnail cache").performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.waitForIdle()
        assertEquals(ViewMode.GRID, chosenView)
        assertEquals(SortSpec.FIELD_SIZE, chosenSort)
        assertTrue(toggledHidden)
        assertTrue(toggledDirs)
        assertTrue(clearedCache)

        // Switch to ABOUT tab
        composeTestRule.onNodeWithContentDescription("ABOUT").performClick()
        composeTestRule.onNodeWithText("by LeanBitLab").assertExists()

        // Switch to WHAT'S NEW tab
        composeTestRule.onNodeWithContentDescription("WHAT'S NEW").performClick()
        composeTestRule.onNodeWithText("RECENT UPDATES").assertExists()

        // Switch to SUPPORT tab
        composeTestRule.onNodeWithContentDescription("SUPPORT").performClick()
        composeTestRule.onNodeWithText("SUPPORT & PRIVACY").assertExists()
        composeTestRule.onNodeWithText("Open source under the GNU General Public License v3.0 (GPL-3.0).").assertExists()

        // Close button
        composeTestRule.onNodeWithContentDescription("Close settings").performClick()
        assertTrue(dismissed)
    }
}
