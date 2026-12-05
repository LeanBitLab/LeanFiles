package org.leanbitlab.files2.ui.screen

import android.content.Context
import android.os.Looper
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.leanbitlab.files2.data.model.StorageVolume
import org.leanbitlab.files2.data.repo.HomeCategory
import org.leanbitlab.files2.data.repo.HomeRepository
import org.leanbitlab.files2.test.FakeBridgeClient
import org.leanbitlab.files2.ui.state.DirScreenModel
import org.leanbitlab.files2.ui.state.DirUiState
import org.leanbitlab.files2.ui.theme.PaperInkTheme
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HomeMultiVolumeTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun homeRepositoryCountsFilesAcrossPrimaryAndSdVolumes() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val tempBase = Files.createTempDirectory("home_multi_vol").toFile()
        try {
            val internal = File(tempBase, "internal").apply { mkdirs() }
            val sdCard = File(tempBase, "sdcard").apply { mkdirs() }
            val appPriv = File(tempBase, "app_priv").apply { mkdirs() }
            val img1 = File(internal, "internal_pic.jpg").apply { writeBytes(ByteArray(120)) }
            val img2 = File(sdCard, "sd_pic.png").apply { writeBytes(ByteArray(240)) }
            File(appPriv, "ignored_private.jpg").apply { writeBytes(ByteArray(50)) }

            val volumes = listOf(
                StorageVolume("primary", "PRIMARY", internal.absolutePath, isAvailable = true),
                StorageVolume("sdcard", "SD CARD", sdCard.absolutePath, isAvailable = true),
                StorageVolume("app_private", "APP PRIVATE", appPriv.absolutePath, isAvailable = true),
                StorageVolume("saf_1", "USB", "saf:content://tree/1", isAvailable = true),
            )
            val roots = HomeRepository.posixRoots(volumes, internal)
            assertEquals(listOf(internal.absolutePath, sdCard.absolutePath), roots.map { it.absolutePath })

            val model = DirScreenModel(
                bridge = FakeBridgeClient(),
                appFilesDir = appPriv,
                externalRootDir = internal,
                volumeProvider = { volumes },
                context = ctx,
            )
            try {
                model.refreshHome(force = true)
                repeat(40) {
                    Shadows.shadowOf(Looper.getMainLooper()).idle()
                    val imgs = model.homeRepository.overview.value.categories.firstOrNull { it.category == HomeCategory.IMAGES }
                    if (imgs != null && imgs.count == 2) return@repeat
                    delay(25)
                }
                val imgs = model.homeRepository.overview.value.categories.first { it.category == HomeCategory.IMAGES }
                assertEquals(2, imgs.count)
                assertEquals(360L, imgs.bytes)

                val entries = model.homeRepository.loadCategoryEntries("home:cat/IMAGES", roots)
                val resolved = entries.mapNotNull { model.homeRepository.resolvePath(it.id) }.toSet()
                assertEquals(setOf(img1.absolutePath, img2.absolutePath), resolved)
            } finally {
                model.close()
            }
        } finally {
            tempBase.deleteRecursively()
        }
    }

    @Test
    fun homeBottomBarReplacesRefreshWithSettingsAndReordersActions() {
        var settingsOpened = false
        var analyzed = false
        composeTestRule.setContent {
            PaperInkTheme {
                BottomActionBar(
                    state = DirUiState(currentPathDisplay = "home:", hasAllFilesAccess = true),
                    onOpenDrawer = {},
                    onToggleHidden = {},
                    onOpenSearch = {},
                    onSetSort = { _, _ -> },
                    onSetViewMode = {},
                    onNewFolder = {},
                    onAnalyzeHome = { analyzed = true },
                    onOpenSettings = { settingsOpened = true },
                )
            }
        }
        composeTestRule.onNodeWithContentDescription("Rescan").assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription("Sort").assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription("New folder").assertDoesNotExist()

        val menuLeft = composeTestRule.onNodeWithContentDescription("Menu").getBoundsInRoot().left
        val searchLeft = composeTestRule.onNodeWithContentDescription("Search").getBoundsInRoot().left
        val analyzeLeft = composeTestRule.onNodeWithContentDescription("Analyze").getBoundsInRoot().left
        val viewLeft = composeTestRule.onNodeWithContentDescription("View mode").getBoundsInRoot().left
        val settingsLeft = composeTestRule.onNodeWithContentDescription("Settings").getBoundsInRoot().left
        val closeLeft = composeTestRule.onNodeWithContentDescription("Close tab").getBoundsInRoot().left
        assertTrue(menuLeft < searchLeft)
        assertTrue(searchLeft < analyzeLeft)
        assertTrue(analyzeLeft < viewLeft)
        assertTrue(viewLeft < settingsLeft)
        assertTrue(settingsLeft < closeLeft)

        composeTestRule.onNodeWithContentDescription("Analyze").performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.onNodeWithContentDescription("Settings").performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.waitForIdle()
        assertTrue(analyzed)
        assertTrue(settingsOpened)
    }

    @Test
    fun homeCategoryBottomBarOmitsNewFolderAndKeepsFiveActions() {
        composeTestRule.setContent {
            PaperInkTheme {
                BottomActionBar(
                    state = DirUiState(currentPathDisplay = "home:cat/IMAGES", hasAllFilesAccess = true),
                    onOpenDrawer = {},
                    onToggleHidden = {},
                    onOpenSearch = {},
                    onSetSort = { _, _ -> },
                    onSetViewMode = {},
                    onNewFolder = {},
                )
            }
        }
        composeTestRule.onNodeWithContentDescription("New folder").assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription("Analyze").assertDoesNotExist()
        val menuLeft = composeTestRule.onNodeWithContentDescription("Menu").getBoundsInRoot().left
        val searchLeft = composeTestRule.onNodeWithContentDescription("Search").getBoundsInRoot().left
        val sortLeft = composeTestRule.onNodeWithContentDescription("Sort").getBoundsInRoot().left
        val viewLeft = composeTestRule.onNodeWithContentDescription("View mode").getBoundsInRoot().left
        val closeLeft = composeTestRule.onNodeWithContentDescription("Close tab").getBoundsInRoot().left
        assertTrue(menuLeft < searchLeft)
        assertTrue(searchLeft < sortLeft)
        assertTrue(sortLeft < viewLeft)
        assertTrue(viewLeft < closeLeft)
    }
}
