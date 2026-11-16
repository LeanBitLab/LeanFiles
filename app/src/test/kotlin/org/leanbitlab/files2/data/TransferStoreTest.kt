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
import org.leanbitlab.files2.data.model.ItemStatus
import org.leanbitlab.files2.data.model.JobOpType
import org.leanbitlab.files2.data.model.JobStatus
import org.leanbitlab.files2.data.repo.TransferStore
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TransferStoreTest {

    private lateinit var dbHelper: LeanDatabaseHelper
    private lateinit var store: TransferStore

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        dbHelper = LeanDatabaseHelper(context, "test_transfer.db")
        store = TransferStore(dbHelper)
    }

    @After
    fun tearDown() {
        dbHelper.close()
    }

    @Test
    fun createJob_persistsJobAndSequentialItems() {
        val items = listOf(
            "/src/a.txt" to "/dst/a.txt",
            "/src/b.txt" to "/dst/b.txt",
            "/src/c.txt" to "/dst/c.txt",
        )
        val sizes = listOf(100L, 200L, 300L)

        val job = store.createJob(JobOpType.COPY, items, sizes)
        assertTrue(job.id > 0)
        assertEquals(JobOpType.COPY, job.opType)
        assertEquals(JobStatus.QUEUED, job.status)
        assertEquals(600L, job.totalBytes)
        assertEquals(3, job.totalItems)

        val jobItems = store.getJobItems(job.id)
        assertEquals(3, jobItems.size)
        assertEquals(0, jobItems[0].displayOrder)
        assertEquals(1, jobItems[1].displayOrder)
        assertEquals(2, jobItems[2].displayOrder)
        assertEquals("/src/a.txt", jobItems[0].srcPath)
        assertEquals(100L, jobItems[0].size)
    }

    @Test
    fun getNextPendingItem_returnsStrictFifoOrder() {
        val items1 = listOf("/src/1.txt" to "/dst/1.txt")
        val items2 = listOf("/src/2.txt" to "/dst/2.txt")

        val job1 = store.createJob(JobOpType.COPY, items1, listOf(10L))
        val job2 = store.createJob(JobOpType.MOVE, items2, listOf(20L))

        val next1 = store.getNextPendingItem()
        assertNotNull(next1)
        assertEquals(job1.id, next1!!.jobId)
        assertEquals("/src/1.txt", next1.srcPath)

        store.updateItemStatus(next1.id, ItemStatus.COMPLETED)

        val next2 = store.getNextPendingItem()
        assertNotNull(next2)
        assertEquals(job2.id, next2!!.jobId)
        assertEquals("/src/2.txt", next2.srcPath)

        store.updateItemStatus(next2.id, ItemStatus.COMPLETED)
        assertNull(store.getNextPendingItem())
    }

    @Test
    fun updateProgressAndStatus_updatesJobRecord() {
        val job = store.createJob(JobOpType.COPY, listOf("/a" to "/b"), listOf(500L))
        store.updateJobProgress(job.id, 250L, 0, JobStatus.RUNNING)

        val active = store.getActiveJobs()
        val found = active.firstOrNull { it.id == job.id }
        assertNotNull(found)
        assertEquals(250L, found!!.transferredBytes)
        assertEquals(JobStatus.RUNNING, found.status)

        store.setJobStatus(job.id, JobStatus.PAUSED)
        val paused = store.getActiveJobs().firstOrNull { it.id == job.id }
        assertNotNull(paused)
        assertEquals(JobStatus.PAUSED, paused!!.status)
    }

    @Test
    fun reorderItem_altersExecutionOrder() {
        val items = listOf(
            "/src/first.txt" to "/dst/first.txt",
            "/src/second.txt" to "/dst/second.txt",
        )
        val job = store.createJob(JobOpType.COPY, items, listOf(10L, 20L))
        val jobItems = store.getJobItems(job.id)

        // Move second item to front by setting displayOrder to -1
        store.reorderItem(jobItems[1].id, -1)

        val next = store.getNextPendingItem()
        assertNotNull(next)
        assertEquals("/src/second.txt", next!!.srcPath)
    }

    @Test
    fun recoverInterruptedJobs_resetsRunningStates() {
        val job = store.createJob(JobOpType.COPY, listOf("/a" to "/b"), listOf(100L))
        val item = store.getNextPendingItem()!!

        store.setJobStatus(job.id, JobStatus.RUNNING)
        store.updateItemStatus(item.id, ItemStatus.RUNNING)

        store.recoverInterruptedJobs()

        val recoveredJob = store.getActiveJobs().firstOrNull { it.id == job.id }
        assertNotNull(recoveredJob)
        assertEquals(JobStatus.PAUSED, recoveredJob!!.status)

        val recoveredItem = store.getJobItems(job.id).first()
        assertEquals(ItemStatus.QUEUED, recoveredItem.status)
    }
}
