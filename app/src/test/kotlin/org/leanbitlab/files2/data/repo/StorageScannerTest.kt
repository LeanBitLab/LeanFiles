package org.leanbitlab.files2.data.repo

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.leanbitlab.files2.data.model.FileCategory
import java.io.File
import java.nio.file.Files

class StorageScannerTest {
    private lateinit var root: File
    private val probe: (File) -> Boolean? = { Files.isSymbolicLink(it.toPath()) }

    @Before
    fun setUp() {
        root = Files.createTempDirectory("lf-scan").toFile()
        write("a/big.bin", 200_000)
        write("a/x.jpg", 1_000)
        write("b/c/y.mp3", 5_000)
        write("top.txt", 10)
        Files.createSymbolicLink(File(root, "loop").toPath(), File(root, "a").toPath())
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    @Test
    fun buildsSizeTreeSortedBySize_andSkipsSymlinks() {
        val r = runBlocking { StorageScanner(linkProbe = probe).scan(root) }
        assertEquals(4, r.totalFiles)
        assertEquals(206_010L, r.totalBytes)
        assertEquals(206_010L, r.root.bytes)
        assertEquals(listOf("a", "b"), r.root.children.map { it.name })
        assertEquals(201_000L, r.root.children[0].bytes)
        assertEquals(1, r.root.fileCount)
        assertEquals(10L, r.root.fileBytes)
        assertEquals(5_000L, r.root.children[1].children.single().bytes)
        assertEquals(0, r.skipped)
    }

    @Test
    fun largestIsTopNDescending() {
        val r = runBlocking { StorageScanner(topN = 2, linkProbe = probe).scan(root) }
        assertEquals(listOf("big.bin", "y.mp3"), r.largest.map { it.name })
    }

    @Test
    fun categoriesSumToTotal() {
        val r = runBlocking { StorageScanner(linkProbe = probe).scan(root) }
        val byCat = r.categories.associate { it.category to it.bytes }
        assertEquals(200_000L, byCat[FileCategory.OTHER])
        assertEquals(1_000L, byCat[FileCategory.IMAGES])
        assertEquals(5_000L, byCat[FileCategory.AUDIO])
        assertEquals(10L, byCat[FileCategory.CODE])
        assertEquals(r.totalBytes, r.categories.sumOf { it.bytes })
        assertEquals(FileCategory.OTHER, r.categories.first().category)
    }

    @Test
    fun sizeGroupsKeepOnlySharedSizesAboveThreshold() {
        write("d1.bin", 300)
        write("b/d2.bin", 300)
        write("small1", 50)
        write("small2", 50)
        val r = runBlocking { StorageScanner(minDupeBytes = 100, linkProbe = probe).scan(root) }
        assertEquals(setOf(300L), r.sizeGroups.keys)
        assertEquals(2, r.sizeGroups.getValue(300L).size)
    }

    @Test
    fun unstatableEntriesCountAsSkipped() {
        val r = runBlocking { StorageScanner(linkProbe = { if (it.name == "b") null else false }).scan(root) }
        assertEquals(1, r.skipped)
        assertTrue(r.root.children.none { it.name == "b" })
    }

    private fun write(rel: String, size: Int) {
        val f = File(root, rel)
        f.parentFile?.mkdirs()
        f.writeBytes(ByteArray(size) { (it % 251).toByte() })
    }
}
