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
    fun settingsDialog_opensSectionsFromTheList() {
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
        val headerVersion = appVersionName(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        composeTestRule.onNodeWithText("LeanFiles · v$headerVersion").assertExists()
        // The home of settings is a list: each section is a row with its current value underneath.
        composeTestRule.onNodeWithText("SYSTEM").assertExists()
        composeTestRule.onNodeWithText("THEME").performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.onNodeWithText("Follow Android system dark mode").assertDoesNotExist()
        composeTestRule.onNodeWithText("Monochrome ink on deep black").assertDoesNotExist()
        composeTestRule.onNodeWithText("Monochrome ink on clean white").assertDoesNotExist()
        // Icon chips: only the selected one shows its caption; every chip keeps its label for accessibility.
        composeTestRule.onNodeWithText("SYSTEM").assertExists()
        composeTestRule.onNodeWithText("DARK").assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription("DARK").performClick()
        assertEquals(ThemeChoice.DARK, chosenTheme)

        // Open GENERAL
        composeTestRule.onNodeWithContentDescription("Back to settings").performClick()
        composeTestRule.onNodeWithText("GENERAL").performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.onNodeWithContentDescription("GRID").performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.onNodeWithContentDescription("SIZE").performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.onNodeWithText("Hidden files").performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.onNodeWithText("Folders first").performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.onNodeWithText("Thumbnail cache").performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.waitForIdle()
        assertEquals(ViewMode.GRID, chosenView)
        assertEquals(SortSpec.FIELD_SIZE, chosenSort)
        assertTrue(toggledHidden)
        assertTrue(toggledDirs)
        assertTrue(clearedCache)

        // Open ABOUT
        composeTestRule.onNodeWithContentDescription("Back to settings").performClick()
        composeTestRule.onNodeWithText("ABOUT").performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.onNodeWithText("by LeanBitLab").assertExists()

        // Open WHAT'S NEW
        composeTestRule.onNodeWithContentDescription("Back to settings").performClick()
        composeTestRule.onNodeWithText("WHAT'S NEW").performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.onNodeWithText("RECENT UPDATES").assertExists()

        // Open SUPPORT
        composeTestRule.onNodeWithContentDescription("Back to settings").performClick()
        composeTestRule.onNodeWithText("SUPPORT").performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.onNodeWithText("SUPPORT & PRIVACY").assertExists()
        composeTestRule.onNodeWithText("SPONSOR").assertExists()
        composeTestRule.onNodeWithText("GitHub Sponsors").assertExists()
        composeTestRule.onNodeWithText("Open Collective").assertExists()

        // Close button
        composeTestRule.onNodeWithContentDescription("Close settings").performClick()
        assertTrue(dismissed)
    }

    @Test
    fun aboutShowsRealVersionAndLinkRowsOpenTheBrowser() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val version = appVersionName(context)
        assertTrue("version comes from the build, not a literal", version.isNotBlank() && version != "1.0.0")
        composeTestRule.setContent { PaperInkTheme(darkTheme = false) { AboutSettingsContent() } }
        composeTestRule.onNodeWithText("Version $version").assertExists()
        composeTestRule.onNodeWithText("A small, fast, offline file manager.").assertExists()
        composeTestRule.onNodeWithText("GNU General Public License v3.0").performClick()
        val started = org.robolectric.Shadows.shadowOf(
            androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>(),
        ).nextStartedActivity
        assertEquals(android.content.Intent.ACTION_VIEW, started.action)
        assertEquals(LICENSE_URL, started.dataString)
    }
}
