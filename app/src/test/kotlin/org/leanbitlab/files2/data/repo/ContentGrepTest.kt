package org.leanbitlab.files2.data.repo

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ContentGrepTest {
    private lateinit var dir: File
    private val grep = make()

    private fun make(maxHits: Int = 1000, maxLine: Int = 16 * 1024) =
        ContentGrep(maxHits = maxHits, maxLine = maxLine, linkProbe = { Files.isSymbolicLink(it.toPath()) })

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("lf-grep").toFile()
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun put(rel: String, text: String): File =
        File(dir, rel).also { it.parentFile?.mkdirs(); it.writeText(text) }

    private fun run(g: ContentGrep, query: String, regex: Boolean = false, case: Boolean = false, scope: GrepScope = GrepScope.TEXT): Pair<List<GrepHit>, GrepSummary> {
        val hits = ArrayList<GrepHit>()
        val s = runBlocking { g.search(dir, ContentGrep.compile(query, regex, case), scope, { hits.add(it) }) }
        return hits to s
    }

    @Test
    fun literalSearchReportsLineOffsetAndMatchRange() {
        put("a.txt", "alpha\r\nbeta Gamma\nlast gamma")
        val (hits, s) = run(grep, "gamma")
        assertEquals(1, s.filesScanned)
        assertEquals(listOf(2, 3), hits.map { it.line })
        assertEquals(listOf(7L, 18L), hits.map { it.offset })
        val h = hits[0]
        assertEquals("beta Gamma", h.snippet)
        assertEquals("Gamma", h.snippet.substring(h.matchStart, h.matchEnd))
    }

    @Test
    fun matchCaseAndRegexAndLiteralEscaping() {
        put("a.kt", "val x = 1\nfun f(a.b) = 2\nVAL y")
        assertEquals(1, run(grep, "val", case = true).first.size)
        assertEquals(2, run(grep, "val").first.size)
        assertEquals(listOf(2), run(grep, "a.b").first.map { it.line })
        assertEquals(listOf(1, 2), run(grep, "\\b[xf]\\b", regex = true).first.map { it.line })
    }

    @Test
    fun scopeSkipsBinaryAndUnknownTypes() {
        put("notes.txt", "needle")
        put("data.bin", "needle")
        File(dir, "blob").writeBytes(byteArrayOf(0, 1, 2) + "needle".toByteArray())
        put("photo.jpg", "needle")
        assertEquals(listOf("notes.txt"), run(grep, "needle").first.map { File(it.path).name })
        val any = run(grep, "needle", scope = GrepScope.ANY).first.map { File(it.path).name }.sorted()
        assertEquals(listOf("data.bin", "notes.txt"), any)
    }

    @Test
    fun walksSubdirsSkipsSymlinksAndCapsHits() {
        put("sub/deep/x.md", "hit\nhit\nhit")
        Files.createSymbolicLink(File(dir, "loop").toPath(), dir.toPath())
        val (hits, _) = run(grep, "hit")
        assertEquals(3, hits.size)
        val (h2, s2) = run(make(maxHits = 2), "hit")
        assertEquals(2, h2.size)
        assertTrue(s2.truncated)
    }

    @Test
    fun longLinesAcrossChunksKeepLineNumbers() {
        val big = "x".repeat(70_000)
        put("big.log", "$big\n${big}needle\nend needle")
        val (hits, _) = run(make(maxLine = 128 * 1024), "needle")
        assertEquals(listOf(2, 3), hits.map { it.line })
        assertEquals(listOf(70_001L, 140_008L), hits.map { it.offset })
        val h = hits[0]
        assertEquals("needle", h.snippet.substring(h.matchStart, h.matchEnd))
    }

    @Test
    fun cancellationStopsAtTheNextChunkOrFile() = runBlocking {
        repeat(20) { put("f$it.txt", "line\n".repeat(100)) }
        var seen = 0
        lateinit var job: Deferred<GrepSummary>
        job = async(start = CoroutineStart.LAZY) {
            grep.search(dir, ContentGrep.compile("line", false, false), GrepScope.TEXT, { if (seen++ == 0) job.cancel() })
        }
        val cancelled = try { job.await(); false } catch (e: CancellationException) { true }
        assertTrue(cancelled)
        // Only the rest of the first file's chunk (capped at 50 hits per file); no later file is read.
        assertEquals(50, seen)
    }
}
