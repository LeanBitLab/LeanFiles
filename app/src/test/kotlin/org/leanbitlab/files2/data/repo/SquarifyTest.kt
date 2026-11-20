package org.leanbitlab.files2.data.repo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SquarifyTest {
    private val eps = 1e-3f

    @Test
    fun paperVector_matchesZigLayout() {
        val tiles = Squarify.layout(listOf(6.0, 6.0, 4.0, 3.0, 2.0, 2.0, 1.0), 0f, 0f, 6f, 4f)
        assertEquals(7, tiles.size)
        // Width > height, so the first row is a 3-wide column holding the two 6s.
        assertTile(Tile(0f, 0f, 3f, 2f), tiles[0])
        assertTile(Tile(0f, 2f, 3f, 2f), tiles[1])
    }

    @Test
    fun areasAreProportionalAndTilesStayInBounds() {
        val values = listOf(50.0, 20.0, 10.0, 9.0, 5.0, 3.0, 2.0, 1.0)
        val w = 300f
        val h = 170f
        val tiles = Squarify.layout(values, 10f, 20f, w, h)
        assertEquals(values.size, tiles.size)
        val scale = w * h / values.sum()
        var area = 0.0
        tiles.forEachIndexed { i, t ->
            assertEquals(values[i] * scale, (t.w * t.h).toDouble(), 0.5)
            assertTrue(t.x >= 10f - eps && t.y >= 20f - eps)
            assertTrue(t.x + t.w <= 10f + w + eps && t.y + t.h <= 20f + h + eps)
            area += t.w * t.h
        }
        assertEquals((w * h).toDouble(), area, 1.0)
    }

    @Test
    fun badInput_returnsEmpty() {
        assertTrue(Squarify.layout(emptyList(), 0f, 0f, 10f, 10f).isEmpty())
        assertTrue(Squarify.layout(listOf(1.0, 0.0), 0f, 0f, 10f, 10f).isEmpty())
        assertTrue(Squarify.layout(listOf(1.0), 0f, 0f, 0f, 10f).isEmpty())
    }

    @Test
    fun containsUsesHalfOpenEdges() {
        val t = Tile(0f, 0f, 10f, 10f)
        assertTrue(t.contains(0f, 0f))
        assertTrue(!t.contains(10f, 5f))
    }

    private fun assertTile(expected: Tile, actual: Tile) {
        assertEquals(expected.x, actual.x, eps)
        assertEquals(expected.y, actual.y, eps)
        assertEquals(expected.w, actual.w, eps)
        assertEquals(expected.h, actual.h, eps)
    }
}
