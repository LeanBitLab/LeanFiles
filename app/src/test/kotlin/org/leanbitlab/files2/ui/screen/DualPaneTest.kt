package org.leanbitlab.files2.ui.screen

import android.content.Context
import android.os.Looper
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.leanbitlab.files2.generated.Errors
import org.leanbitlab.files2.host.DirSnapshot
import org.leanbitlab.files2.test.FakeBridgeClient
import org.leanbitlab.files2.ui.state.DirScreenModel
import org.leanbitlab.files2.ui.state.SortSpec
import org.leanbitlab.files2.ui.theme.PaperInkTheme
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w840dp-h600dp-xhdpi")
class DualPaneTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun dualModeDefaultsToSecondTabWhenAlreadyOpen() = runBlocking<Unit> {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val root = Files.createTempDirectory("dual_pane_tabs").toFile()
        try {
            val dirA = File(root, "alpha").apply { mkdirs() }
            val dirB = File(root, "beta").apply { mkdirs() }
            val model = DirScreenModel(FakeBridgeClient(), root, root, context = ctx)
            try {
                model.navigateToPath(dirA.absolutePath)
                model.tabsController.openTab(dirB.absolutePath, activate = false)
                assertEquals(0, model.tabsController.activeTabIndex.value)

                model.setDualPane(true)
                Shadows.shadowOf(Looper.getMainLooper()).idle()

                assertEquals(dirB.absolutePath, model.dualPane.pane.value.pathBytes.decodeToString())
                assertEquals(0, model.tabsController.activeTabIndex.value)
                assertNull(model.dualPane.pane.value.errorMessage)
            } finally {
                model.close()
            }
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun dualModeOpensBackgroundHomeTabWithoutErrorWhenSingleTabOpen() = runBlocking<Unit> {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val root = Files.createTempDirectory("dual_pane_home").toFile()
        try {
            val dirA = File(root, "alpha").apply { mkdirs() }
            val model = DirScreenModel(FakeBridgeClient(), root, root, context = ctx)
            try {
                model.navigateToPath(dirA.absolutePath)
                assertEquals(1, model.tabsController.tabs.value.size)

                model.setDualPane(true)
                repeat(10) {
                    Shadows.shadowOf(Looper.getMainLooper()).idle()
                    delay(10)
                }

                assertEquals(2, model.tabsController.tabs.value.size)
                assertEquals(0, model.tabsController.activeTabIndex.value)
                assertEquals("home:", model.tabsController.tabs.value[1].path)
                assertEquals("home:", model.dualPane.pane.value.pathBytes.decodeToString())
                assertNull(model.dualPane.pane.value.errorMessage)

                composeTestRule.setContent {
                    PaperInkTheme {
                        DirectoryScreen(model = model, onRequestStorageAccess = {})
                    }
                }
                composeTestRule.onNodeWithText("CATEGORIES").assertExists()
                composeTestRule.onAllNodesWithText("Home").assertCountEquals(2)
            } finally {
                model.close()
            }
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun dragStateDropsOntoOppositePaneAndDropDialogInvokesTransfer() = runBlocking<Unit> {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val root = Files.createTempDirectory("dual_pane_drag").toFile()
        try {
            val dirA = File(root, "left").apply { mkdirs() }
            val dirB = File(root, "right").apply { mkdirs() }
            val bridge = FakeBridgeClient()
            val model = DirScreenModel(bridge, root, root, context = ctx)
            try {
                model.navigateToPath(dirA.absolutePath)
                model.tabsController.openTab(dirB.absolutePath, activate = false)
                model.setDualPane(true)
                Shadows.shadowOf(Looper.getMainLooper()).idle()

                val drag = DualPaneDragState().apply {
                    activeOnLeft = true
                    activePath = dirA.absolutePath
                    passivePath = dirB.absolutePath
                    leftBounds = Rect(0f, 0f, 400f, 600f)
                    rightBounds = Rect(412f, 0f, 800f, 600f)
                }
                val fileSrc = File(dirA, "doc.txt").absolutePath.encodeToByteArray()
                drag.startDrag(fromActivePane = true, items = listOf("doc.txt" to fileSrc), sizes = listOf(128L), pointerInRoot = Offset(100f, 200f))
                assertFalse(drag.isTargetHighlighted(isLeftPane = false))

                drag.updatePointer(Offset(600f, 250f))
                assertTrue(drag.isTargetHighlighted(isLeftPane = false))
                assertTrue(drag.canDropOn(isLeftPane = false))

                drag.finishDrag()
                val drop = drag.pendingDrop
                assertNotNull(drop)
                assertEquals(listOf(File(dirA, "doc.txt").absolutePath to File(dirB, "doc.txt").absolutePath), drop?.pairs)

                var copied = false
                var moved = false
                composeTestRule.setContent {
                    PaperInkTheme {
                        DualPaneDropDialog(
                            drop = drop!!,
                            onCopy = { copied = true },
                            onMove = { moved = true },
                            onDismiss = {},
                        )
                    }
                }
                composeTestRule.onNodeWithText("MOVE").performSemanticsAction(SemanticsActions.OnClick)
                composeTestRule.waitForIdle()
                assertTrue(moved)
                assertFalse(copied)
            } finally {
                model.close()
            }
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun eachPaneKeepsItsOwnBackHistory() = runBlocking<Unit> {
        val root = Files.createTempDirectory("dual_pane_back").toFile()
        val model = DirScreenModel(FakeBridgeClient(), root, root, context = ApplicationProvider.getApplicationContext<Context>())
        fun shown() = model.state.value.currentPathDisplay
        try {
            val (a1, a2, b1, b2, b3) = listOf("a1", "a2", "b1", "b2", "b3").map { File(root, it).apply { mkdirs() }.absolutePath }
            model.navigateToPath(a1)
            model.navigateToPath(a2)
            model.tabsController.openTab(b1, activate = false)
            model.setDualPane(true)

            model.focusOtherPane()
            assertEquals(b1, shown())
            model.navigateToPath(b2)
            // Opening a folder in the unfocused pane is a step in that pane.
            model.focusOtherPane()
            assertEquals(a2, shown())
            model.focusOtherPane { model.dualPane.load(b3.encodeToByteArray()) }
            assertEquals(b3, shown())
            model.navigateUp()
            assertEquals(b2, shown())
            model.navigateUp()
            assertEquals(b1, shown())

            model.focusOtherPane()
            assertEquals(a2, shown())
            model.navigateUp()
            assertEquals(a1, shown())
        } finally {
            model.close()
            root.deleteRecursively()
        }
    }

    @Test
    fun unfocusedPaneKeepsItsOwnOrderWhileRecentIsActive() = runBlocking<Unit> {
        val root = Files.createTempDirectory("dual_pane_sort").toFile()
        val sorts = HashMap<String, Int>()
        val bridge = object : FakeBridgeClient() {
            override suspend fun listDir(pathBytes: ByteArray, parentId: Long, sortMode: Int, filterFlags: Int): Pair<Int, DirSnapshot?> {
                sorts[pathBytes.decodeToString()] = sortMode
                return Errors.OK to null
            }
        }
        val model = DirScreenModel(bridge, root, root)
        try {
            val other = File(root, "other").apply { mkdirs() }.absolutePath
            model.navigateToPath("home:cat/RECENT")
            model.tabsController.openTab(other, activate = false)
            model.setDualPane(true)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertEquals(SortSpec.FIELD_NAME or SortSpec.FLAG_DIRS_FIRST, sorts[other])
        } finally {
            model.close()
            root.deleteRecursively()
        }
    }
}
