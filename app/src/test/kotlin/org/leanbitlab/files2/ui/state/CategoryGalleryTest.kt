package org.leanbitlab.files2.ui.state

import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.leanbitlab.files2.test.FakeBridgeClient
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CategoryGalleryTest {

    @Test
    fun imagesCategoryAllowsSwipingAcrossDifferentFolders() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val root = Files.createTempDirectory("cat_gallery_test").toFile()
        try {
            val dcim = File(root, "DCIM/Camera").apply { mkdirs() }
            val downloads = File(root, "Download").apply { mkdirs() }
            val imgA = File(dcim, "alpha.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            val imgB = File(downloads, "beta.png").apply { writeBytes(byteArrayOf(4, 5, 6)) }
            File(downloads, "notes.txt").apply { writeText("hello") }

            val model = DirScreenModel(
                bridge = FakeBridgeClient(),
                appFilesDir = root,
                externalRootDir = root,
                context = ctx,
            )
            try {
                model.navigateToPath("home:cat/IMAGES")
                repeat(40) {
                    Shadows.shadowOf(Looper.getMainLooper()).idle()
                    if (!model.state.value.isLoading && model.state.value.snapshot != null) return@repeat
                    delay(25)
                }
                val snap = model.state.value.snapshot
                assertNotNull("Category snapshot should be loaded", snap)
                assertEquals(2, snap?.count)

                model.dialogCoordinator.showImageViewerDialog(imgA.absolutePath)
                val viewer = model.imageViewerController ?: error("viewer missing")
                assertEquals(listOf(imgA.absolutePath, imgB.absolutePath), viewer.state.value.items.map { it.path })
                assertEquals(imgA.absolutePath, viewer.state.value.currentItem?.path)

                viewer.next()
                assertEquals(imgB.absolutePath, viewer.state.value.currentItem?.path)

                viewer.previous()
                assertEquals(imgA.absolutePath, viewer.state.value.currentItem?.path)

                // Also verify RECENT category filters out non-images while keeping cross-folder images.
                model.dialogCoordinator.dismissDialog()
                model.navigateToPath("home:cat/RECENT")
                repeat(40) {
                    Shadows.shadowOf(Looper.getMainLooper()).idle()
                    if (model.state.value.currentPathDisplay == "home:cat/RECENT" &&
                        !model.state.value.isLoading &&
                        model.state.value.snapshot != null
                    ) return@repeat
                    delay(25)
                }
                model.dialogCoordinator.showImageViewerDialog(imgA.absolutePath)
                assertEquals(
                    setOf(imgA.absolutePath, imgB.absolutePath),
                    viewer.state.value.items.map { it.path }.toSet(),
                )
            } finally {
                model.close()
            }
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun imageMissingFromTheCategoryListOpensItselfNotTheFirstImage() = runBlocking<Unit> {
        val root = Files.createTempDirectory("category_missing").toFile()
        val model = DirScreenModel(FakeBridgeClient(), root, root, context = ApplicationProvider.getApplicationContext<Context>())
        try {
            File(root, "DCIM").apply { mkdirs() }.let { File(it, "alpha.jpg").writeBytes(byteArrayOf(1)) }
            model.navigateToPath("home:cat/IMAGES")
            repeat(40) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                if (model.state.value.snapshot == null) delay(25)
            }
            assertEquals(1, model.state.value.snapshot?.count)
            // Both arrive after the list was made; the second has no image extension.
            val late = File(root, "late").apply { mkdirs() }
            val newer = File(late, "newer.jpg").apply { writeBytes(byteArrayOf(2)) }
            val plain = File(late, "plain").apply { writeBytes(byteArrayOf(3)) }
            val viewer = model.imageViewerController ?: error("viewer missing")
            for (file in listOf(newer, plain)) {
                model.dialogCoordinator.showImageViewerDialog(file.absolutePath)
                assertEquals(file.absolutePath, viewer.state.value.currentItem?.path)
            }
        } finally {
            model.close()
            root.deleteRecursively()
        }
    }
}
