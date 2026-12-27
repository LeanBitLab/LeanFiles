package org.leanbitlab.files2.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.leanbitlab.files2.data.db.LeanDatabaseHelper
import org.leanbitlab.files2.data.model.TabItem
import org.leanbitlab.files2.data.repo.HomeCategory
import org.leanbitlab.files2.data.repo.HomeCategorySummary
import org.leanbitlab.files2.data.repo.HomeOverview
import org.leanbitlab.files2.data.repo.HomeRepository
import org.leanbitlab.files2.data.repo.MetadataRepository
import org.leanbitlab.files2.test.FakeBridgeClient
import org.leanbitlab.files2.ui.state.DirScreenModel
import org.leanbitlab.files2.ui.state.SortSpec
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DirScreenStartupTest {

    @Test
    fun initialRefreshAccessAndLoadOpensHomePageFirst() {
        val tempDir = File("/tmp/leanfiles_startup_test").apply { mkdirs() }
        val model = DirScreenModel(FakeBridgeClient(), tempDir, tempDir)
        model.refreshAccessAndLoad(hasAllFiles = true)

        assertTrue(model.state.value.isHome)
        assertFalse(model.homeRepository.overview.value.scanning)
        assertEquals("home:", model.state.value.currentPathDisplay)
        assertEquals("home:", model.tabsController.tabs.value.first().path)
        assertEquals("Home", model.tabsController.tabs.value.first().displayName)
        model.close()
    }

    @Test
    fun homeRepositoryPersistsCachedOverviewAndSortsCategorySnapshots() = runBlocking<Unit> {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val prefs = ctx.getSharedPreferences("lf_home_test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val cached = HomeOverview(
            totalBytes = 1000L,
            freeBytes = 400L,
            categories = listOf(HomeCategorySummary(HomeCategory.IMAGES, count = 4, bytes = 2048L)),
            scanning = false,
        )
        HomeRepository.saveCachedOverview(prefs, cached)
        val restoredRepo = HomeRepository(prefs)
        assertFalse(restoredRepo.overview.value.scanning)
        assertEquals(4, restoredRepo.overview.value.categories.first { it.category == HomeCategory.IMAGES }.count)

        val tempDir = File("/tmp/leanfiles_cat_sort_${System.nanoTime()}").apply { mkdirs() }
        val small = File(tempDir, "a_small.jpg").apply { writeBytes(ByteArray(10)) }
        val big = File(tempDir, "z_big.jpg").apply { writeBytes(ByteArray(200)) }
        val model = DirScreenModel(FakeBridgeClient(), tempDir, tempDir, context = ctx)
        model.navigateToPath("home:cat/IMAGES")
        repeat(20) {
            if (model.state.value.snapshot != null) return@repeat
            delay(10)
        }
        model.setSort(SortSpec.FIELD_SIZE, desc = true)
        repeat(20) {
            val s = model.state.value.snapshot
            if (s != null && s.displayName(0) == "z_big.jpg") return@repeat
            delay(10)
        }
        val snap = requireNotNull(model.state.value.snapshot)
        assertEquals("z_big.jpg", snap.displayName(0))
        assertEquals("a_small.jpg", snap.displayName(1))
        assertEquals(big.absolutePath, model.homeRepository.resolvePath(snap.id(0)))
        assertEquals(small.absolutePath, model.homeRepository.resolvePath(snap.id(1)))
        model.close()
        tempDir.deleteRecursively()
    }

    @Test
    fun savedTabKeepsItsFolderWhenThereIsNoHomeTab() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val root = java.nio.file.Files.createTempDirectory("restored_tab").toFile()
        val saved = File(root, "saved").apply { mkdirs() }.absolutePath
        LeanDatabaseHelper(ctx, "restored_tab.db").use { db ->
            val repo = MetadataRepository(db)
            repo.saveTab(TabItem(tabIndex = 0, path = saved, displayName = "saved"))
            // The app folder differs from the storage root, as on a phone.
            val model = DirScreenModel(FakeBridgeClient(), File(root, "app").apply { mkdirs() }, root, repo)
            model.refreshAccessAndLoad(hasAllFiles = true)
            assertEquals(saved, model.state.value.currentPathDisplay)
            assertEquals(saved, repo.getTabs().single().path)
            // A folder that really failed to load still falls back to the root.
            model.setTestState(model.state.value.copy(snapshot = null, isLoading = false))
            model.refreshAccessAndLoad(hasAllFiles = true)
            assertEquals(root.absolutePath, model.state.value.currentPathDisplay)
            model.close()
        }
        root.deleteRecursively()
    }

    @Test
    fun recentDateOrderDoesNotCarryIntoOtherFolders() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ctx.getSharedPreferences("lf_ui", Context.MODE_PRIVATE).edit().clear().commit()
        val root = java.nio.file.Files.createTempDirectory("sort_default").toFile()
        val (a, b, c) = listOf("a", "b", "c").map { File(root, it).apply { mkdirs() }.absolutePath }
        fun DirScreenModel.order() = state.value.sortField to state.value.sortDesc
        val model = DirScreenModel(FakeBridgeClient(), root, root, context = ctx)
        model.navigateToPath("home:cat/RECENT")
        assertEquals(SortSpec.FIELD_MTIME to true, model.order())
        model.navigateToPath(a)
        assertEquals(SortSpec.FIELD_NAME to false, model.order())
        model.setSort(SortSpec.FIELD_SIZE, desc = true)
        model.navigateToPath("home:cat/RECENT")
        model.setSort(SortSpec.FIELD_EXT, desc = false)
        model.navigateToPath(b)
        assertEquals(SortSpec.FIELD_SIZE to true, model.order())
        model.close()

        val restarted = DirScreenModel(FakeBridgeClient(), root, root, context = ctx)
        restarted.navigateToPath(c)
        assertEquals(SortSpec.FIELD_SIZE to true, restarted.order())
        restarted.close()
        ctx.getSharedPreferences("lf_ui", Context.MODE_PRIVATE).edit().clear().commit()
        root.deleteRecursively()
    }
}
