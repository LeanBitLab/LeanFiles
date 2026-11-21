package org.leanbitlab.files2.ui.dialogs

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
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
        var dismissed = false

        composeTestRule.setContent {
            PaperInkTheme {
                SettingsDialog(
                    themeChoice = ThemeChoice.SYSTEM,
                    onThemeSelect = { chosenTheme = it },
                    onDismiss = { dismissed = true },
                )
            }
        }

        composeTestRule.onNodeWithText("SETTINGS").assertExists()
        composeTestRule.onNodeWithText("DARK MODE").performClick()
        assertEquals(ThemeChoice.DARK, chosenTheme)

        // Switch to ABOUT tab
        composeTestRule.onNodeWithText("ABOUT").performClick()
        composeTestRule.onNodeWithText("by LeanBitLab").assertExists()

        // Switch to WHAT'S NEW tab
        composeTestRule.onNodeWithText("WHAT'S NEW").performClick()
        composeTestRule.onNodeWithText("RECENT UPDATES").assertExists()

        // Switch to SUPPORT tab
        composeTestRule.onNodeWithText("SUPPORT").performClick()
        composeTestRule.onNodeWithText("SUPPORT & PRIVACY").assertExists()

        // Close button
        composeTestRule.onNodeWithContentDescription("Close settings").performClick()
        assertTrue(dismissed)
    }
}
