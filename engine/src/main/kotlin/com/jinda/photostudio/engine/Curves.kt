package com.jinda.photostudio.engine

import kotlin.math.sqrt

object Curves {
    /** Monotone cubic (Fritsch-Carlson) curve through [points], sampled into [size] entries. */
    fun lut(points: List<Pt>, size: Int = 256): FloatArray {
        val pts = ArrayList<Pt>()
        for (p in points.sortedBy { it.x }) if (pts.isEmpty() || p.x - pts.last().x > 1e-4f) pts.add(p)
        val out = FloatArray(size)
        if (pts.size < 2) {
            for (i in 0 until size) out[i] = i / (size - 1f)
            return out
        }
        val n = pts.size
        val d = FloatArray(n - 1) { (pts[it + 1].y - pts[it].y) / (pts[it + 1].x - pts[it].x) }
        val m = FloatArray(n)
        m[0] = d[0]; m[n - 1] = d[n - 2]
        for (i in 1 until n - 1) m[i] = if (d[i - 1] * d[i] <= 0f) 0f else (d[i - 1] + d[i]) / 2f
        for (i in 0 until n - 1) {
            if (d[i] == 0f) { m[i] = 0f; m[i + 1] = 0f } else {
                val a = m[i] / d[i]; val b = m[i + 1] / d[i]; val s = a * a + b * b
                if (s > 9f) { val t = 3f / sqrt(s); m[i] = t * a * d[i]; m[i + 1] = t * b * d[i] }
            }
        }
        var seg = 0
        for (k in 0 until size) {
            val x = k / (size - 1f)
            val y = when {
                x <= pts[0].x -> pts[0].y
                x >= pts[n - 1].x -> pts[n - 1].y
                else -> {
                    while (seg < n - 2 && x > pts[seg + 1].x) seg++
                    val h = pts[seg + 1].x - pts[seg].x
                    val t = (x - pts[seg].x) / h
                    val t2 = t * t; val t3 = t2 * t
                    (2 * t3 - 3 * t2 + 1) * pts[seg].y + (t3 - 2 * t2 + t) * h * m[seg] +
                        (-2 * t3 + 3 * t2) * pts[seg + 1].y + (t3 - t2) * h * m[seg + 1]
                }
            }
            out[k] = y.coerceIn(0f, 1f)
        }
        return out
    }

    /** Linear-interpolated lookup, v in 0..1. */
    fun sample(lut: FloatArray, v: Float): Float {
        val f = v.coerceIn(0f, 1f) * (lut.size - 1)
        val i = f.toInt().coerceAtMost(lut.size - 2)
        val t = f - i
        return lut[i] + (lut[i + 1] - lut[i]) * t
    }
}
