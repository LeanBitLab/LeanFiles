package org.leanbitlab.files2.ui.screen

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.leanbitlab.files2.data.db.LeanDatabaseHelper
import org.leanbitlab.files2.data.model.Bookmark
import org.leanbitlab.files2.data.model.StorageVolume
import org.leanbitlab.files2.data.model.TabItem
import org.leanbitlab.files2.data.repo.MetadataRepository
import org.leanbitlab.files2.ui.state.NavigationController
import org.leanbitlab.files2.ui.theme.PaperInkTheme
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NavigationDrawerTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var dbHelper: LeanDatabaseHelper
    private lateinit var repo: MetadataRepository
    private lateinit var appFilesDir: File
    private lateinit var externalRootDir: File

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        dbHelper = LeanDatabaseHelper(context, "test_nav_drawer.db")
        repo = MetadataRepository(dbHelper)

        appFilesDir = File.createTempFile("test_app_files_", ".dir").apply {
            delete()
            mkdirs()
        }
        externalRootDir = File.createTempFile("test_ext_root_", ".dir").apply {
            delete()
            mkdirs()
        }
    }

    @Test
    fun testNavigationControllerDetectsVolumesAndPreseedsBookmarks() {
        val controller = NavigationController(repo, appFilesDir, externalRootDir)
        val volumes = controller.volumes.value
        assertEquals(3, volumes.size)
        assertEquals("PRIMARY STORAGE", volumes[0].name)
        assertEquals(externalRootDir.absolutePath, volumes[0].path)
        assertEquals("SD CARD", volumes[1].name)
        assertEquals("APP PRIVATE", volumes[2].name)
        assertEquals(appFilesDir.absolutePath, volumes[2].path)

        val bookmarks = controller.bookmarks.value
        assertTrue(bookmarks.isNotEmpty())
        val names = bookmarks.map { it.name }
        assertTrue(names.contains("Documents"))
        assertTrue(names.contains("Downloads"))
        assertTrue(names.contains("DCIM"))
        assertTrue(names.contains("Pictures"))
        assertTrue(names.contains("Music"))
    }

    @Test
    fun testNavigationDrawerDisplaysAllSectionsAndHandlesClicks() {
        val volumes = listOf(
            StorageVolume("primary", "PRIMARY STORAGE", "/storage/emulated/0", true),
            StorageVolume("sdcard", "SD CARD", "/storage/1234-5678", false),
            StorageVolume("app_private", "APP PRIVATE", "/data/user/0/app", true),
        )
        val bookmarks = listOf(
            Bookmark(1, "Documents", "/storage/emulated/0/Documents"),
            Bookmark(2, "Downloads", "/storage/emulated/0/Download"),
        )
        val tabs = listOf(
            TabItem(1, 0, "/storage/emulated/0", "0"),
            TabItem(2, 1, "/storage/emulated/0/Documents", "Documents"),
        )

        var navigatedPath: String? = null
        var selectedTab: Int? = null
        var closedTab: Int? = null
        var newTabClicked = false
        var trashClicked = false
        var drawerClosed = false

        composeTestRule.setContent {
            PaperInkTheme {
                NavigationDrawer(
                    volumes = volumes,
                    bookmarks = bookmarks,
                    tabs = tabs,
                    activeTabIndex = 0,
                    currentPath = "/storage/emulated/0",
                    onNavigateToPath = { navigatedPath = it },
                    onSelectTab = { selectedTab = it },
                    onCloseTab = { closedTab = it },
                    onNewTab = { newTabClicked = true },
                    onOpenTrash = { trashClicked = true },
                    onClose = { drawerClosed = true },
                )
            }
        }

        // Verify headers
        composeTestRule.onNodeWithText("STORAGE & PLACES").assertExists()
        composeTestRule.onNodeWithText("STORAGE VOLUMES").assertExists()
        composeTestRule.onNodeWithText("BOOKMARKS").assertExists()
        composeTestRule.onNodeWithText("OPEN TABS (2)").assertExists()
        composeTestRule.onNodeWithText("TRASH INSPECTOR").assertExists()

        // Test volume click
        composeTestRule.onNodeWithText("PRIMARY STORAGE").performClick()
        assertEquals("/storage/emulated/0", navigatedPath)
        assertTrue(drawerClosed)

        // Reset and test bookmark click
        drawerClosed = false
        composeTestRule.onNodeWithText("Documents").performScrollTo().performClick()
        assertEquals("/storage/emulated/0/Documents", navigatedPath)
        assertTrue(drawerClosed)

        // Reset and test tab click
        drawerClosed = false
        composeTestRule.onNodeWithText("TAB 2 · Documents").performScrollTo().performClick()
        assertEquals(1, selectedTab)
        assertTrue(drawerClosed)

        // Reset and test new tab
        drawerClosed = false
        composeTestRule.onNodeWithText("+ NEW").performScrollTo().performClick()
        assertTrue(newTabClicked)
        assertTrue(drawerClosed)

        // Reset and test trash click
        drawerClosed = false
        composeTestRule.onNodeWithText("TRASH INSPECTOR").performScrollTo().performClick()
        assertTrue(trashClicked)
        assertTrue(drawerClosed)
    }
}
