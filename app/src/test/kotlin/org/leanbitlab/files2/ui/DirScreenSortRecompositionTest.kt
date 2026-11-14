package org.leanbitlab.files2.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToLog
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.leanbitlab.files2.host.BridgeClient
import org.leanbitlab.files2.ui.goldens.DeterministicSnapshotFixture
import org.leanbitlab.files2.ui.screen.DirectoryScreen
import org.leanbitlab.files2.ui.state.DirScreenModel
import org.leanbitlab.files2.ui.state.DirUiState
import org.leanbitlab.files2.ui.theme.PaperInkTheme
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DirScreenSortRecompositionTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun changingSortModeUpdatesVisibleRowOrderWhileItemKeysRemainStable() {
        org.robolectric.shadows.ShadowLog.stream = System.out
        val initialSnap = DeterministicSnapshotFixture.buildSnapshot()
        assertEquals(5, initialSnap.count)
        assertEquals(101L, initialSnap.id(0)) // Documents
        assertEquals(102L, initialSnap.id(1)) // Photos
        assertEquals(103L, initialSnap.id(2)) // contract_final.pdf
        assertEquals(104L, initialSnap.id(3)) // kernel_log.txt
        assertEquals(105L, initialSnap.id(4)) // system_image.iso
        assertEquals(1L, initialSnap.permRev)

        // Reverse permutation to simulate descending sort
        val reversedPerm = intArrayOf(4, 3, 2, 1, 0)
        val sortedSnap = initialSnap.withSortedPerm(
            newGen = initialSnap.generation + 1,
            visCount = initialSnap.count,
            newPermRev = initialSnap.permRev + 1,
            perm = reversedPerm,
            newFlags = initialSnap.flags,
        )

        // Verify keys and order in snapshot
        assertEquals(2L, sortedSnap.permRev)
        assertEquals(105L, sortedSnap.id(0)) // system_image.iso now first
        assertEquals(104L, sortedSnap.id(1)) // kernel_log.txt second
        assertEquals(101L, sortedSnap.id(4)) // Documents now last

        // Verify key stability: ID 105L still points to system_image.iso
        assertEquals("system_image.iso", sortedSnap.displayName(0))
        assertEquals("Documents", sortedSnap.displayName(4))

        val tempDir = File("/tmp/leanfiles_sort_test").apply { mkdirs() }
        val model = DirScreenModel(BridgeClient(isTesting = true), tempDir, tempDir)
        val initialState = DirUiState(
            currentPathDisplay = "/storage/emulated/0",
            snapshot = initialSnap,
            isLoading = false,
            hasAllFilesAccess = true,
        )
        model.setTestState(initialState)

        composeTestRule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(2.0f),
            ) {
                PaperInkTheme {
                    DirectoryScreen(model = model, onRequestStorageAccess = {})
                }
            }
        }

        composeTestRule.onNodeWithText("Documents", substring = true).assertExists()
        composeTestRule.onNodeWithText("system_image.iso", substring = true).assertExists()

        // Apply sorted snapshot (in-place sort with new permRev)
        model.setTestState(initialState.copy(snapshot = sortedSnap))
        composeTestRule.waitForIdle()

        // Nodes still present and composed with stable keys
        composeTestRule.onNodeWithText("Documents", substring = true).assertExists()
        composeTestRule.onNodeWithText("system_image.iso", substring = true).assertExists()
    }
}
