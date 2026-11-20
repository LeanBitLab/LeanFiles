package org.leanbitlab.files2.data.repo

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import kotlin.random.Random

class DuplicateFinderTest {
    private lateinit var dir: File

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("lf-dupes").toFile()
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    @Test
    fun funnelDropsHeadTailAndMiddleMismatches() {
        val base = Random(7).nextBytes(20_000)
        val a = put("a", base)
        val b = put("b", base)
        val c = put("c", base.copyOf().also { it[0] = (it[0] + 1).toByte() })
        val d = put("d", base.copyOf().also { it[19_999] = (it[19_999] + 1).toByte() })
        val e = put("e", base.copyOf().also { it[10_000] = (it[10_000] + 1).toByte() })
        val stages = ArrayList<Int>()
        val f = runBlocking { DuplicateFinder.find(mapOf(20_000L to listOf(a, b, c, d, e))) { stages.add(it) } }
        assertEquals(5, f.sameSize)
        assertEquals(4, f.sameHead)
        assertEquals(3, f.sameTail)
        assertEquals(2, f.sameHash)
        assertEquals(listOf(listOf(a, b).sorted()), f.groups.map { it.paths })
        assertEquals(20_000L, f.reclaimable)
        assertEquals(listOf(1, 2, 3), stages)
    }

    @Test
    fun smallFilesAreDecidedByHeadAlone_andMissingFilesDrop() {
        val base = Random(3).nextBytes(3_000)
        val a = put("a", base)
        val b = put("b", base)
        val c = put("c", base.copyOf().also { it[2_999] = (it[2_999] + 1).toByte() })
        val gone = File(dir, "gone").path
        val f = runBlocking { DuplicateFinder.find(mapOf(3_000L to listOf(a, b, c, gone))) }
        assertEquals(4, f.sameSize)
        assertEquals(2, f.sameHash)
        assertEquals(1, f.groups.size)
        assertEquals(3_000L, f.reclaimable)
    }

    @Test
    fun singletonSizesNeverReachTheFunnel() {
        val f = runBlocking { DuplicateFinder.find(mapOf(10L to listOf(put("x", ByteArray(10))))) }
        assertEquals(0, f.sameSize)
        assertEquals(0, f.groups.size)
    }

    private fun put(name: String, bytes: ByteArray): String = File(dir, name).also { it.writeBytes(bytes) }.path
}
