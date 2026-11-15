package org.leanbitlab.files2.vfs

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.leanbitlab.files2.data.db.LeanDatabaseHelper
import org.leanbitlab.files2.data.repo.TrashProjectionStore
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CrossLanguageTrashBoundaryTest {
    private lateinit var dbHelper: LeanDatabaseHelper
    private lateinit var trashStore: TrashProjectionStore

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        dbHelper = LeanDatabaseHelper(context, "test_cross_lang.db")
        trashStore = TrashProjectionStore(dbHelper)
    }

    @Test
    fun testZigProducedSidecarMatchesKotlinParserAndSqliteProjection() {
        val tempDir = File.createTempFile("cross_trash_", ".dir")
        tempDir.delete()
        tempDir.mkdirs()
        try {
            val scStream = javaClass.getResourceAsStream("/fixtures/0000000000000042.lftrash")
            val plStream = javaClass.getResourceAsStream("/fixtures/0000000000000042.payload")
            assertNotNull("Fixture 0000000000000042.lftrash must exist in test resources", scStream)
            assertNotNull("Fixture 0000000000000042.payload must exist in test resources", plStream)

            val scBytes = scStream!!.readBytes()
            val plBytes = plStream!!.readBytes()

            val scFile = File(tempDir, "0000000000000042.lftrash")
            val plFile = File(tempDir, "0000000000000042.payload")
            scFile.writeBytes(scBytes)
            plFile.writeBytes(plBytes)

            // Step 1: Parse with TrashSidecarReader
            val parsedList = TrashSidecarReader.scanTrashDir(tempDir)
            assertEquals("Expected exactly 1 valid sidecar parsed from Zig writer fixture", 1, parsedList.size)

            val sc = parsedList[0]
            assertEquals(0x42L, sc.id)
            assertEquals(1, sc.version)
            assertEquals(0, sc.flags)
            assertEquals("/storage/emulated/0/Documents/budget.xlsx", sc.origPath)
            assertEquals(2048L, sc.size)
            assertEquals(1731500000000L, sc.origMtime)
            assertEquals(1731600000000L, sc.deletedAt)
            assertEquals(12345L, sc.stDev)
            assertEquals(33188, sc.mode) // 0o100644
            assertTrue(sc.crc32c != 0)

            // Step 2: Feed into SQLite projection store
            trashStore.reconcileWithSidecars(parsedList)
            val projected = trashStore.getTrashEntries()
            assertEquals("Expected exactly 1 projected entry in SQLite", 1, projected.size)

            val row = projected[0]
            assertEquals(0x42L, row.id)
            assertEquals("/storage/emulated/0/Documents/budget.xlsx", row.origPath)
            assertEquals(2048L, row.size)
            assertEquals(1731600000000L, row.deletedAt)
            assertEquals(12345L, row.stDev)
            assertEquals(33188, row.mode)
            assertEquals(0, row.status)

            // Step 3: Assert reconcile on empty dir returns 0 rows (proves silent no-match fails)
            val emptyDir = File.createTempFile("empty_trash_", ".dir")
            emptyDir.delete()
            emptyDir.mkdirs()
            val emptyDbHelper = LeanDatabaseHelper(ApplicationProvider.getApplicationContext(), "test_empty_reconcile.db")
            val emptyStore = TrashProjectionStore(emptyDbHelper)
            try {
                val emptyParsed = TrashSidecarReader.scanTrashDir(emptyDir)
                assertEquals(0, emptyParsed.size)
                emptyStore.reconcileWithSidecars(emptyParsed)
                val emptyProjected = emptyStore.getTrashEntries()
                assertEquals(0, emptyProjected.size)
            } finally {
                emptyDir.deleteRecursively()
                emptyDbHelper.close()
            }
        } finally {
            tempDir.deleteRecursively()
            dbHelper.close()
        }
    }
}
