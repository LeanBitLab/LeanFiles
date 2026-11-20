package org.leanbitlab.files2.data.repo

data class Tile(val x: Float, val y: Float, val w: Float, val h: Float) {
    fun contains(px: Float, py: Float): Boolean = px >= x && px < x + w && py >= y && py < y + h
}

/**
 * Squarified treemap (Bruls/Huizing/van Wijk), a direct port of core/src/algo/treemap.zig so the
 * analyzer can lay out on the UI thread without a bridge round trip. Areas are proportional to
 * [values] (sorted descending for best aspect ratios) and tile the rect exactly.
 * Returns an empty list on bad input (no values, a value <= 0, or an empty rect).
 */
object Squarify {
    fun layout(values: List<Double>, x: Float, y: Float, w: Float, h: Float): List<Tile> {
        if (values.isEmpty() || !(w > 0f) || !(h > 0f) || values.any { !(it > 0.0) }) return emptyList()
        val scale = (w.toDouble() * h) / values.sum()
        val out = ArrayList<Tile>(values.size)
        var fx = x.toDouble()
        var fy = y.toDouble()
        var fw = w.toDouble()
        var fh = h.toDouble()
        var i = 0
        while (i < values.size) {
            val short = minOf(fw, fh)
            var s = values[i] * scale
            var j = i + 1
            while (j < values.size) {
                val cur = worst(values, i, j, scale, s, short)
                val nxt = worst(values, i, j + 1, scale, s + values[j] * scale, short)
                if (nxt <= cur) s += values[j] * scale else break
                j++
            }
            val t = s / short
            if (fw <= fh) {
                var cx = fx
                for (k in i until j) {
                    val rw = values[k] * scale / t
                    out.add(Tile(cx.toFloat(), fy.toFloat(), rw.toFloat(), t.toFloat()))
                    cx += rw
                }
                fy += t
                fh -= t
            } else {
                var cy = fy
                for (k in i until j) {
                    val rh = values[k] * scale / t
                    out.add(Tile(fx.toFloat(), cy.toFloat(), t.toFloat(), rh.toFloat()))
                    cy += rh
                }
                fx += t
                fw -= t
            }
            i = j
        }
        return out
    }

    private fun worst(values: List<Double>, from: Int, to: Int, scale: Double, s: Double, w: Double): Double {
        var rmax = values[from] * scale
        var rmin = rmax
        for (k in from until to) {
            val a = values[k] * scale
            rmax = maxOf(rmax, a)
            rmin = minOf(rmin, a)
        }
        return maxOf((w * w * rmax) / (s * s), (s * s) / (w * w * rmin))
    }
}
