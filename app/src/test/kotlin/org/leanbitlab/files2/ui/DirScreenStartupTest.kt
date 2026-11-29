package org.leanbitlab.files2.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.leanbitlab.files2.data.repo.HomeCategory
import org.leanbitlab.files2.data.repo.HomeCategorySummary
import org.leanbitlab.files2.data.repo.HomeOverview
import org.leanbitlab.files2.data.repo.HomeRepository
import org.leanbitlab.files2.test.FakeBridgeClient
import org.leanbitlab.files2.ui.state.DirScreenModel
import org.leanbitlab.files2.ui.state.SortSpec
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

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
}
