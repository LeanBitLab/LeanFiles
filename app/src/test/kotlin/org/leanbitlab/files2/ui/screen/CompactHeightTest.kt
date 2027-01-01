package org.leanbitlab.files2.ui.screen

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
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

    /** How far the top of the icons is below the top of the path, in dp. */
    private fun iconsBelowPath(): Float {
        composeTestRule.setContent {
            PaperInkTheme(darkTheme = false) {
                FloatingBar(path = { Box(Modifier.height(36.dp).semantics { contentDescription = "Path" }) }) {
                    IconAction(label = "Probe", onClick = {}) {}
                }
            }
        }
        fun top(name: String) = composeTestRule.onNodeWithContentDescription(name).getUnclippedBoundsInRoot().top.value
        return top("Probe") - top("Path")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w891dp-h411dp-xhdpi")
    fun sidewaysThePathStandsBesideTheIcons() = assertEquals(0f, iconsBelowPath(), 4f)

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
    fun uprightThePathStandsAboveTheIcons() = assertEquals(42f, iconsBelowPath(), 0.5f)

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h400dp-xhdpi")
    fun aNarrowSplitScreenKeepsThePathAboveTheIcons() = assertEquals(38f, iconsBelowPath(), 0.5f)
}
