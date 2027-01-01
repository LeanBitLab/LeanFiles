package org.leanbitlab.files2.ui.screen

import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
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
@Config(sdk = [34], qualifiers = "w360dp-h1200dp-xhdpi")
class NavigationDrawerTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var dbHelper: LeanDatabaseHelper
    private lateinit var repo: MetadataRepository
    private lateinit var appFilesDir: File
    private lateinit var externalRootDir: File

    private val sampleVolumes = listOf(
        StorageVolume("primary", "PRIMARY STORAGE", "/storage/emulated/0", true),
        StorageVolume("sdcard", "SD CARD", "/storage/1234-5678", false),
        StorageVolume("app_private", "APP PRIVATE", "/data/user/0/app", true),
    )
    private val sampleBookmarks = listOf(
        Bookmark(1, "Documents", "/storage/emulated/0/Documents"),
        Bookmark(2, "Downloads", "/storage/emulated/0/Download"),
    )
    private val sampleTabs = listOf(
        TabItem(1, 0, "/storage/emulated/0", "0"),
        TabItem(2, 1, "/storage/emulated/0/Projects", "Projects"),
    )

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
    fun volumesDetection_listsPrimarySdAndAppPrivate() {
        val controller = NavigationController(repo, appFilesDir, externalRootDir)
        val volumes = controller.volumes.value
        assertEquals(3, volumes.size)
        assertEquals("PRIMARY STORAGE", volumes[0].name)
        assertEquals(externalRootDir.absolutePath, volumes[0].path)
        assertEquals("SD CARD", volumes[1].name)
        assertEquals("APP PRIVATE", volumes[2].name)
        assertEquals(appFilesDir.absolutePath, volumes[2].path)
    }

    @Test
    fun removeBookmark_needsTheTickAndTurnsBack() {
        val removed = ArrayList<String>()
        renderDrawer(onRemoveBookmark = { removed.add(it) })
        fun tap(label: String) = composeTestRule.onNodeWithContentDescription(label).performScrollTo().performClick()
        tap("Remove bookmark Documents")
        tap("Remove bookmark Downloads")
        composeTestRule.onNodeWithContentDescription("Remove bookmark Documents").assertExists()
        composeTestRule.mainClock.advanceTimeBy(4_000)
        composeTestRule.onNodeWithContentDescription("Remove bookmark Downloads").assertExists()
        assertTrue(removed.isEmpty())
        tap("Remove bookmark Downloads")
        tap("Confirm: remove bookmark Downloads")
        assertEquals(listOf("/storage/emulated/0/Download"), removed)
    }

    @Test
    fun onlyAddedFoldersCanBeRemovedAndTheyNeedTheTick() {
        val removed = ArrayList<String>()
        renderDrawer(volumes = sampleVolumes + StorageVolume("saf_1", "Work", WORK, true), onRemoveFolder = { removed.add(it) })
        for (v in sampleVolumes) composeTestRule.onNodeWithContentDescription("Remove folder ${v.name}").assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription("Remove folder Work").performScrollTo().performClick()
        assertTrue(removed.isEmpty())
        composeTestRule.onNodeWithContentDescription("Confirm: remove folder Work").performScrollTo().performClick()
        assertEquals(listOf(WORK), removed)
    }

    @Test
    fun removingTheOpenFolderGoesHomeAndGivesUpItsAccess() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val uris = listOf(WORK, "${WORK}2").map { android.net.Uri.parse(it.removePrefix("saf:")) }
        uris.forEach { context.contentResolver.takePersistableUriPermission(it, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        repo.saveSafRoot(WORK, "Work")
        repo.saveSafRoot("${WORK}2", "Work2")
        org.leanbitlab.files2.ui.state.DirScreenModel(
            org.leanbitlab.files2.test.FakeBridgeClient(), appFilesDir, externalRootDir, repo, context = context,
        ).use { model ->
            model.navigateToPath("$WORK/sub")
            model.removeAddedFolder(WORK)
            assertEquals("home:", model.state.value.currentPathDisplay)
            assertEquals("home:", model.tabsController.activePath())
            assertEquals(listOf("Work2"), model.navigationController.volumes.value.filter { it.id.startsWith("saf_") }.map { it.name })
            assertEquals(listOf(uris[1]), context.contentResolver.persistedUriPermissions.map { it.uri })
        }
    }

    @Test
    fun bookmarksPreseeding_populatesFiveStandardPlaces() {
        val controller = NavigationController(repo, appFilesDir, externalRootDir)
        val bookmarks = controller.bookmarks.value
        val names = bookmarks.map { it.name }
        assertEquals(5, names.size)
        assertTrue(names.contains("Documents"))
        assertTrue(names.contains("Downloads"))
        assertTrue(names.contains("DCIM"))
        assertTrue(names.contains("Pictures"))
        assertTrue(names.contains("Music"))
    }

    @Test
    fun volumeClick_invokesNavigateAndClosesDrawer() {
        var navigatedPath: String? = null
        var drawerClosed = false
        renderDrawer(
            onNavigateToPath = { navigatedPath = it },
            onClose = { drawerClosed = true },
        )
        composeTestRule.onNodeWithText("PRIMARY STORAGE").performClick()
        assertEquals("/storage/emulated/0", navigatedPath)
        assertTrue(drawerClosed)
    }

    @Test
    fun bookmarkClick_invokesNavigateAndClosesDrawer() {
        var navigatedPath: String? = null
        var drawerClosed = false
        renderDrawer(
            onNavigateToPath = { navigatedPath = it },
            onClose = { drawerClosed = true },
        )
        composeTestRule.onNodeWithText("Documents").performScrollTo().performClick()
        assertEquals("/storage/emulated/0/Documents", navigatedPath)
        assertTrue(drawerClosed)
    }

    @Test
    fun tabClick_invokesSelectTabAndClosesDrawer() {
        var selectedTab: Int? = null
        var drawerClosed = false
        renderDrawer(
            onSelectTab = { selectedTab = it },
            onClose = { drawerClosed = true },
        )
        composeTestRule.onNodeWithText("Projects").performScrollTo().performClick()
        assertEquals(1, selectedTab)
        assertTrue(drawerClosed)
    }

    @Test
    fun newTabClick_invokesNewTabAndClosesDrawer() {
        var newTabClicked = false
        var drawerClosed = false
        renderDrawer(
            onNewTab = { newTabClicked = true },
            onClose = { drawerClosed = true },
        )
        composeTestRule.onNodeWithContentDescription("New tab").performScrollTo().performClick()
        assertTrue(newTabClicked)
        assertTrue(drawerClosed)
    }

    @Test
    fun settingsClick_invokesOpenSettingsAndClosesDrawer() {
        var settingsClicked = false
        var drawerClosed = false
        renderDrawer(
            onOpenSettings = { settingsClicked = true },
            onClose = { drawerClosed = true },
        )
        composeTestRule.onNodeWithContentDescription("Settings").performScrollTo().performClick()
        assertTrue(settingsClicked)
        assertTrue(drawerClosed)
    }

    @Test
    fun trashInspectorClick_invokesOpenTrashAndClosesDrawer() {
        var trashClicked = false
        var drawerClosed = false
        renderDrawer(
            onOpenTrash = { trashClicked = true },
            onClose = { drawerClosed = true },
        )
        composeTestRule.onNodeWithContentDescription("Trash inspector").performScrollTo().performClick()
        assertTrue(trashClicked)
        assertTrue(drawerClosed)
    }

    @Test
    fun analyzeStorageClick_invokesAnalyzeAndClosesDrawer() {
        var analyzeClicked = false
        var drawerClosed = false
        renderDrawer(
            onAnalyze = { analyzeClicked = true },
            onClose = { drawerClosed = true },
        )
        composeTestRule.onNodeWithContentDescription("Analyze storage").performScrollTo().performClick()
        assertTrue(analyzeClicked)
        assertTrue(drawerClosed)
    }

    @Test
    fun findInFilesClick_invokesFindInFilesAndClosesDrawer() {
        var findClicked = false
        var drawerClosed = false
        renderDrawer(
            onFindInFiles = { findClicked = true },
            onClose = { drawerClosed = true },
        )
        composeTestRule.onNodeWithContentDescription("Find in files").performScrollTo().performClick()
        assertTrue(findClicked)
        assertTrue(drawerClosed)
    }

    @Test
    fun scrimClick_invokesOnClose() {
        var drawerClosed = false
        renderDrawer(onClose = { drawerClosed = true })
        composeTestRule.onNodeWithContentDescription("Dismiss drawer").performClick()
        assertTrue(drawerClosed)
    }

    @Test
    fun toolsAndSettingsSectionAppearsAboveOpenTabs() {
        renderDrawer()
        val toolsTop = composeTestRule.onNodeWithText("TOOLS & SETTINGS").getBoundsInRoot().top
        val tabsTop = composeTestRule.onNodeWithText("OPEN TABS (2)").getBoundsInRoot().top
        assertTrue("TOOLS & SETTINGS ($toolsTop) must appear above OPEN TABS ($tabsTop)", toolsTop < tabsTop)
    }

    private fun renderDrawer(
        volumes: List<StorageVolume> = sampleVolumes,
        onNavigateToPath: (String) -> Unit = {},
        onSelectTab: (Int) -> Unit = {},
        onCloseTab: (Int) -> Unit = {},
        onNewTab: () -> Unit = {},
        onOpenTrash: () -> Unit = {},
        onAnalyze: () -> Unit = {},
        onFindInFiles: () -> Unit = {},
        onOpenSettings: () -> Unit = {},
        onClose: () -> Unit = {},
        onRemoveBookmark: (String) -> Unit = {},
        onRemoveFolder: (String) -> Unit = {},
    ) {
        composeTestRule.setContent {
            PaperInkTheme {
                NavigationDrawer(
                    volumes = volumes,
                    bookmarks = sampleBookmarks,
                    tabs = sampleTabs,
                    activeTabIndex = 0,
                    currentPath = "/storage/emulated/0",
                    onNavigateToPath = onNavigateToPath,
                    onSelectTab = onSelectTab,
                    onCloseTab = onCloseTab,
                    onNewTab = onNewTab,
                    onOpenTrash = onOpenTrash,
                    onAnalyze = onAnalyze,
                    onFindInFiles = onFindInFiles,
                    onClose = onClose,
                    onOpenSettings = onOpenSettings,
                    onRemoveBookmark = onRemoveBookmark,
                    onRemoveFolder = onRemoveFolder,
                )
            }
        }
    }

    private companion object {
        const val WORK = "saf:content://com.android.externalstorage.documents/tree/primary%3AWork"
    }
}
