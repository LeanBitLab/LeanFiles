package org.leanbitlab.files2.data.repo

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ShareImporterNamesTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun sanitizeNameStripsSeparatorsAndDotNames() {
        assertEquals("a_b.txt", sanitizeName("a/b.txt"))
        assertEquals("shared", sanitizeName(".."))
        assertEquals("shared", sanitizeName("  "))
    }

    @Test
    fun uniqueTargetAddsCounterBeforeExtension() {
        val dir = tmp.root
        assertEquals("p.jpg", uniqueTarget(dir, "p.jpg").name)
        dir.resolve("p.jpg").writeText("x")
        assertEquals("p (1).jpg", uniqueTarget(dir, "p.jpg").name)
        dir.resolve("p (1).jpg").writeText("x")
        assertEquals("p (2).jpg", uniqueTarget(dir, "p.jpg").name)
        dir.resolve(".rc").writeText("x")
        assertEquals(".rc (1)", uniqueTarget(dir, ".rc").name)
    }

    @Test
    fun createUniqueFileNeverReturnsAnExistingFile() {
        val first = createUniqueFile(tmp.root, "p.jpg")
        first.writeText("keep")
        val second = createUniqueFile(tmp.root, "p.jpg")
        assertEquals("p (1).jpg", second.name)
        assertEquals("keep", first.readText())
    }
}
