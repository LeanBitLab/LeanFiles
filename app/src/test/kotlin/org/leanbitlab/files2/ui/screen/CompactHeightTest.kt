package org.leanbitlab.files2.ui.screen

import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.height
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.leanbitlab.files2.ui.theme.PaperInkTheme
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class CompactHeightTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private fun actionButtonHeight(): Float {
        composeTestRule.setContent { PaperInkTheme(darkTheme = false) { IconAction(label = "Probe", onClick = {}) {} } }
        return composeTestRule.onNodeWithContentDescription("Probe").getUnclippedBoundsInRoot().height.value
    }

    @Test
    @Config(sdk = [34], qualifiers = "w891dp-h411dp-xhdpi")
    fun actionButtonsShrinkWhenTheWindowIsShort() = assertEquals(36f, actionButtonHeight(), 0.5f)

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
    fun actionButtonsKeepTheirSizeOnATallWindow() = assertEquals(40f, actionButtonHeight(), 0.5f)

    @Test
    @Config(sdk = [34], qualifiers = "w900dp-h1200dp-xhdpi")
    fun aTabletInPortraitIsNotCompact() = assertEquals(40f, actionButtonHeight(), 0.5f)
}
