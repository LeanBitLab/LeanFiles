package org.leanbitlab.files2.ui.state

import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.leanbitlab.files2.data.db.LeanDatabaseHelper
import org.leanbitlab.files2.data.model.DirectoryStats
import org.leanbitlab.files2.data.model.FileProperties
import org.leanbitlab.files2.data.repo.HashStore
import org.leanbitlab.files2.data.repo.PropertiesRepository
import org.leanbitlab.files2.generated.Errors
import org.leanbitlab.files2.test.FakeBridgeClient
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.ByteBuffer
import java.nio.ByteOrder

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PropertiesControllerTest {

    private lateinit var dbHelper: LeanDatabaseHelper
    private lateinit var hashStore: HashStore

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        context.deleteDatabase("test_prop_ctrl.db")
        dbHelper = LeanDatabaseHelper(context, "test_prop_ctrl.db")
        hashStore = HashStore(dbHelper)
    }

    @After
    fun tearDown() {
        dbHelper.close()
    }

    private fun createStatPayload(isDir: Boolean, size: Long = 1024L): ByteArray {
        val mode = if (isDir) "0755" else "0644"
        val symlink = ""
        val mime = if (isDir) "inode/directory" else "text/plain"
        val mBytes = mode.toByteArray(Charsets.UTF_8)
        val sBytes = symlink.toByteArray(Charsets.UTF_8)
        val miBytes = mime.toByteArray(Charsets.UTF_8)

        val total = 56 + 2 + mBytes.size + 2 + sBytes.size + 2 + miBytes.size
        val payload = ByteArray(total)
        val buf = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(0x53544154) // Magic
        buf.putInt(if (isDir) 2 else 0) // Flags: is_dir = bit 1
        buf.putLong(size)
        buf.putLong(size)
        buf.putInt(1000)
        buf.putInt(1000)
        buf.putLong(1763300000L)
        buf.putLong(1763300000L)
        buf.putLong(1763300000L)

        buf.putShort(mBytes.size.toShort()); buf.put(mBytes)
        buf.putShort(sBytes.size.toShort()); buf.put(sBytes)
        buf.putShort(miBytes.size.toShort()); buf.put(miBytes)
        return payload
    }

    @Test
    fun loadFileProperties_computesHashAndUpdatesState() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)

        val bridge = object : FakeBridgeClient() {
            override suspend fun stat(pathBytes: ByteArray): Pair<Int, ByteArray?> {
                return Errors.OK to createStatPayload(isDir = false, size = 2048L)
            }
            override suspend fun hash(pathBytes: ByteArray): Pair<Int, ByteArray?> {
                return Errors.OK to ByteArray(32) { 0xAA.toByte() }
            }
        }

        val repo = PropertiesRepository(bridge, hashStore)
        val controller = PropertiesController(repo, testScope, testDispatcher)

        controller.load("/storage/sample.txt")
        testDispatcher.scheduler.advanceUntilIdle()

        val state = controller.uiState.value
        assertFalse(state.isLoading)
        assertFalse(state.isHashLoading)
        assertNotNull(state.properties)
        assertEquals("sample.txt", state.properties?.displayName)
        assertEquals(2048L, state.properties?.sizeBytes)
        assertNotNull(state.hash)
        assertTrue(state.hash!!.startsWith("aaaa"))
    }

    @Test
    fun loadDirectoryProperties_calculatesDirSizeAndUpdatesState() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)

        val bridge = object : FakeBridgeClient() {
            override suspend fun stat(pathBytes: ByteArray): Pair<Int, ByteArray?> {
                return Errors.OK to createStatPayload(isDir = true, size = 4096L)
            }
            override suspend fun dirSize(pathBytes: ByteArray): Pair<Int, ByteArray?> {
                val stats = ByteArray(24)
                val buf = ByteBuffer.wrap(stats).order(ByteOrder.LITTLE_ENDIAN)
                buf.putLong(50000L)
                buf.putLong(10L)
                buf.putLong(3L)
                return Errors.OK to stats
            }
        }

        val repo = PropertiesRepository(bridge, hashStore)
        val controller = PropertiesController(repo, testScope, testDispatcher)

        controller.load("/storage/sample_dir")
        testDispatcher.scheduler.advanceUntilIdle()

        val state = controller.uiState.value
        assertFalse(state.isLoading)
        assertFalse(state.isDirStatsLoading)
        assertNotNull(state.properties)
        assertTrue(state.properties!!.isDir)
        assertNotNull(state.dirStats)
        assertEquals(50000L, state.dirStats?.totalBytes)
        assertEquals(10L, state.dirStats?.fileCount)
        assertEquals(3L, state.dirStats?.dirCount)
        assertNull(state.hash)
    }

    @Test
    fun dismiss_resetsStateAndCancelsJobs() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)

        val bridge = FakeBridgeClient()
        val repo = PropertiesRepository(bridge, hashStore)
        val controller = PropertiesController(repo, testScope, testDispatcher)

        controller.load("/storage/foo")
        controller.dismiss()

        val state = controller.uiState.value
        assertFalse(state.isLoading)
        assertNull(state.properties)
        assertNull(state.hash)
        assertNull(state.dirStats)
    }

    @Test
    fun lateHashOfThePreviousFileIsDropped() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val gate = CompletableDeferred<Unit>()
        val bridge = object : FakeBridgeClient() {
            override suspend fun stat(pathBytes: ByteArray): Pair<Int, ByteArray?> = Errors.OK to createStatPayload(isDir = false)
            override suspend fun hash(pathBytes: ByteArray): Pair<Int, ByteArray?> {
                if (!pathBytes.decodeToString().endsWith("first.txt")) return Errors.OK to ByteArray(32) { 0xBB.toByte() }
                // The native call does not stop at once on cancel, so it returns late.
                withContext(NonCancellable) { gate.await() }
                return Errors.OK to ByteArray(32) { 0xAA.toByte() }
            }
        }
        val controller = PropertiesController(PropertiesRepository(bridge, hashStore), TestScope(testDispatcher), testDispatcher)
        controller.load("/storage/first.txt")
        testDispatcher.scheduler.advanceUntilIdle()
        assertTrue(controller.uiState.value.isHashLoading)
        controller.load("/storage/second.txt")
        testDispatcher.scheduler.advanceUntilIdle()
        gate.complete(Unit)
        testDispatcher.scheduler.advanceUntilIdle()
        assertTrue(controller.uiState.value.hash.orEmpty().startsWith("bbbb"))
    }
}
