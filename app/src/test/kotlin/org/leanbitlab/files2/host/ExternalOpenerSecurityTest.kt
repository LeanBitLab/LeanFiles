package org.leanbitlab.files2.host

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.leanbitlab.files2.MainActivity
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExternalOpenerSecurityTest {

    @Test
    fun blocksPrivateAppDataAndAllowsFilesAndArchivePreview() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val dataRoot = requireNotNull(ctx.filesDir.parentFile)
        val dbFile = File(dataRoot, "databases/leanfiles2_meta.db").apply { parentFile?.mkdirs(); writeText("db") }
        val prefsFile = File(dataRoot, "shared_prefs/lf_ui.xml").apply { parentFile?.mkdirs(); writeText("xml") }
        val unlockFile = File(ctx.cacheDir, "pdf_unlock/secret.pdf").apply { parentFile?.mkdirs(); writeText("pdf") }

        assertFalse(ExternalOpener.isAllowedPath(ctx, dbFile.absolutePath))
        assertFalse(ExternalOpener.isAllowedPath(ctx, prefsFile.absolutePath))
        assertFalse(ExternalOpener.isAllowedPath(ctx, unlockFile.absolutePath))
        assertFalse(ExternalOpener.open(ctx, dbFile.absolutePath))
        assertFalse(ExternalOpener.open(ctx, "/etc/hosts"))

        val userFile = File(ctx.filesDir, "notes.txt").apply { writeText("ok") }
        val previewFile = File(ctx.cacheDir, "archive_preview/item.txt").apply { parentFile?.mkdirs(); writeText("ok") }
        assertTrue(ExternalOpener.isAllowedPath(ctx, userFile.absolutePath))
        assertTrue(ExternalOpener.isAllowedPath(ctx, previewFile.absolutePath))
        assertTrue(ExternalOpener.isAllowedPath(ctx, "/storage/emulated/0/Download/doc.pdf"))

        val authority = ExternalOpener.authority(ctx)
        var dbRejected = false
        try {
            FileProvider.getUriForFile(ctx, authority, dbFile)
        } catch (_: IllegalArgumentException) {
            dbRejected = true
        }
        assertTrue("FileProvider must reject databases/", dbRejected)
        assertNotNull(FileProvider.getUriForFile(ctx, authority, userFile))
        assertNotNull(FileProvider.getUriForFile(ctx, authority, previewFile))

        val link = File(ctx.filesDir, "db_link")
        link.delete()
        Files.createSymbolicLink(link.toPath(), dbFile.toPath())
        assertFalse(ExternalOpener.isAllowedPath(ctx, link.absolutePath))
        link.delete()
    }

    @Test
    fun blocksOwnProviderUrisAndAllowsForeignContentUris() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val pkg = ctx.packageName
        assertFalse(ExternalOpener.isAllowedPath(ctx, "content://$pkg.files/root/db"))
        assertFalse(ExternalOpener.isAllowedPath(ctx, "saf:content://$pkg.documents/tree/x"))
        assertFalse(ExternalOpener.isAllowedPath(ctx, "content://0@$pkg.files/app_files/x"))
        assertFalse(ExternalOpener.isAllowedPath(ctx, "saf:content://0@$pkg.documents/tree/x"))
        assertFalse(ExternalOpener.isAllowedPath(ctx, "content://${pkg.uppercase()}.files/x"))
        assertTrue(ExternalOpener.isAllowedPath(ctx, "content://com.example.docs/file/1"))
        assertTrue(ExternalOpener.isAllowedPath(ctx, "saf:content://com.android.externalstorage.documents/tree/primary%3ADownload"))
    }

    @Test
    fun mainActivityGatesStaleOrHistoryIntents() {
        val freshIntent = Intent(Intent.ACTION_VIEW)
        assertTrue(MainActivity.shouldHandleIntent(freshIntent, fresh = true))
        assertFalse(MainActivity.shouldHandleIntent(freshIntent, fresh = false))
        assertFalse(MainActivity.shouldHandleIntent(null, fresh = true))

        val historyIntent = Intent(Intent.ACTION_VIEW).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        assertFalse(MainActivity.shouldHandleIntent(historyIntent, fresh = true))
    }
}
