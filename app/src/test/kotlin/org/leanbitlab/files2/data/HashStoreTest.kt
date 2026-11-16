package org.leanbitlab.files2.data

import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.leanbitlab.files2.data.db.LeanDatabaseHelper
import org.leanbitlab.files2.data.repo.HashStore
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HashStoreTest {

    private lateinit var dbHelper: LeanDatabaseHelper
    private lateinit var store: HashStore

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        context.deleteDatabase("test_hashes.db")
        dbHelper = LeanDatabaseHelper(context, "test_hashes.db")
        store = HashStore(dbHelper)
    }

    @After
    fun tearDown() {
        dbHelper.close()
    }

    @Test
    fun putAndGetHash_returnsCachedValue() {
        val path = "/sdcard/test.bin"
        val mtime = 1763300000L
        val size = 1048576L
        val hex = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"

        val inserted = store.putHash(path, mtime, size, hex)
        assertTrue(inserted)

        val cached = store.getHash(path, mtime, size)
        assertNotNull(cached)
        assertEquals(hex, cached)
    }

    @Test
    fun getHash_missesOnMtimeOrSizeChange() {
        val path = "/sdcard/doc.pdf"
        val mtime = 1763300000L
        val size = 524288L
        val hex = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"

        store.putHash(path, mtime, size, hex)

        // Modified mtime: cache miss
        assertNull(store.getHash(path, mtime + 1, size))
        // Modified size: cache miss
        assertNull(store.getHash(path, mtime, size + 10))
        // Modified path: cache miss
        assertNull(store.getHash("/sdcard/other.pdf", mtime, size))
    }

    @Test
    fun deleteAndClear_removesEntries() {
        val path = "/sdcard/tmp.dat"
        store.putHash(path, 100L, 200L, "deadbeef")
        assertEquals("deadbeef", store.getHash(path, 100L, 200L))

        assertTrue(store.deleteHash(path))
        assertNull(store.getHash(path, 100L, 200L))

        store.putHash("/sdcard/a.txt", 1L, 1L, "hash_a")
        store.putHash("/sdcard/b.txt", 2L, 2L, "hash_b")
        val cleared = store.clearCache()
        assertTrue(cleared >= 2)
        assertNull(store.getHash("/sdcard/a.txt", 1L, 1L))
    }
}
