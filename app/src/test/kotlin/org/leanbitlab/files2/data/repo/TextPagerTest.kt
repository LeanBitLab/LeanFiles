package org.leanbitlab.files2.data.repo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.leanbitlab.files2.data.model.TextFormats
import org.leanbitlab.files2.data.model.TextLine
import java.io.File
import java.io.FileInputStream

class TextPagerTest {

    private fun lines(s: String, first: Int = 1, atStart: Boolean = true): List<TextLine> {
        val b = s.toByteArray(Charsets.UTF_8)
        return TextPager.toLines(b, b.size, first, atStart)
    }

    @Test
    fun splitsLfAndCrlfWithoutTrailingEmptyLine() {
        assertEquals(listOf(TextLine(1, "a"), TextLine(2, "b"), TextLine(3, "")), lines("a\r\nb\n\n"))
        assertEquals(listOf(TextLine(5, "x")), lines("x", first = 5))
        assertEquals(listOf(TextLine(1, "")), lines(""))
    }

    @Test
    fun stripsBomOnlyAtFileStart() {
        val bom = "﻿hi"
        assertEquals("hi", lines(bom).single().text)
        assertEquals(bom, lines(bom, atStart = false).single().text)
    }

    @Test
    fun chunksLongLinesWithoutSplittingSurrogates() {
        val emoji = "😀"
        val s = "a".repeat(999) + emoji + "b".repeat(1500)
        val out = lines(s)
        assertEquals(1, out.first().number)
        assertTrue(out.drop(1).all { it.number == null })
        assertEquals(s, out.joinToString("") { it.text })
        assertEquals(999, out.first().text.length)
    }

    @Test
    fun alignEndCutsAtLastNewlineThenUtf8Boundary() {
        val b = "ab\ncd".toByteArray()
        assertEquals(3, TextPager.alignEnd(b, b.size, atEof = false))
        assertEquals(b.size, TextPager.alignEnd(b, b.size, atEof = true))
        val e = "aé".toByteArray(Charsets.UTF_8) // 61 C3 A9
        assertEquals(1, TextPager.alignEnd(e, 2, atEof = false))
        assertEquals(3, TextPager.alignEnd(e, 3, atEof = false))
    }

    @Test
    fun detectsBinaryContent() {
        val text = "plain text\twith tabs\n".toByteArray()
        assertFalse(TextPager.isBinary(text, text.size))
        assertTrue(TextPager.isBinary(byteArrayOf(0x50, 0x4B, 0x00, 0x01), 4))
        assertFalse(TextPager.isBinary(ByteArray(0), 0))
        val ctl = ByteArray(100) { if (it < 20) 0x01 else 0x41 }
        assertTrue(TextPager.isBinary(ctl, ctl.size))
    }

    @Test
    fun formatsHexRows() {
        val b = "ABCDEFGHIJ\n".toByteArray()
        assertEquals(
            "00000010  41 42 43 44 45 46 47 48  ABCDEFGH",
            TextPager.hexRow(b, b.size, 0, 8, baseOffset = 16L),
        )
        assertEquals(
            "00000018  49 4A 0A" + " ".repeat(17) + "IJ.",
            TextPager.hexRow(b, b.size, 1, 8, baseOffset = 16L),
        )
        val wide = ByteArray(16) { (0x30 + it).toByte() }
        assertEquals(
            "00000000  30 31 32 33 34 35 36 37  38 39 3A 3B 3C 3D 3E 3F  0123456789:;<=>?",
            TextPager.hexRow(wide, wide.size, 0, 16, baseOffset = 0L),
        )
        assertEquals(2, TextPager.hexRowCount(b.size, 8))
        assertEquals(1, TextPager.hexRowCount(b.size, 16))
    }

    @Test
    fun pagingReconstructsFileAndContinuesLineNumbers() {
        val content = (1..400).joinToString("\n") { "line $it é ünïcode ${"x".repeat(it % 37)}" } + "\n"
        val f = File.createTempFile("pager", ".txt").apply { writeText(content) }
        try {
            val rebuilt = StringBuilder()
            val numbered = ArrayList<Int>()
            var offset = 0L
            var line = 1
            FileInputStream(f).channel.use { ch ->
                val total = ch.size()
                while (offset < total) {
                    val (buf, n) = TextPager.read(ch, offset, 1000)
                    val len = TextPager.alignEnd(buf, n, atEof = offset + n >= total)
                    assertTrue(len > 0)
                    rebuilt.append(String(buf, 0, len, Charsets.UTF_8))
                    TextPager.toLines(buf, len, line, offset == 0L).mapNotNullTo(numbered) { it.number }
                    line += TextPager.countNewlines(buf, len)
                    offset += len
                }
            }
            assertEquals(content, rebuilt.toString())
            assertEquals((1..400).toList(), numbered)
        } finally {
            f.delete()
        }
    }

    @Test
    fun recognisesTextFilenames() {
        assertTrue(TextFormats.isTextFilename("notes.TXT"))
        assertTrue(TextFormats.isTextFilename("README"))
        assertTrue(TextFormats.isTextFilename(".gitignore"))
        assertFalse(TextFormats.isTextFilename("photo.jpg"))
        assertFalse(TextFormats.isTextFilename("trailing."))
    }
}
