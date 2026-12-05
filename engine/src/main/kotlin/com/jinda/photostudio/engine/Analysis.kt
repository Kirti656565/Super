package com.jinda.photostudio.engine

import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

class HistogramData(
    val r: IntArray, val g: IntArray, val b: IntArray, val luma: IntArray,
    /** Fraction of pixels with any channel at 0 / 255. */
    val clipShadows: Float, val clipHighlights: Float,
) {
    val peak: Int get() = max(1, max(luma.max(), max(r.max(), max(g.max(), b.max()))))
}

object Analysis {
    fun histogram(argb: IntArray, step: Int = 1): HistogramData {
        val r = IntArray(256); val g = IntArray(256); val b = IntArray(256); val l = IntArray(256)
        var lo = 0; var hi = 0; var n = 0
        var i = 0
        while (i < argb.size) {
            val p = argb[i]
            val rr = (p shr 16) and 255; val gg = (p shr 8) and 255; val bb = p and 255
            r[rr]++; g[gg]++; b[bb]++
            l[((0.2126f * rr + 0.7152f * gg + 0.0722f * bb) + 0.5f).toInt().coerceIn(0, 255)]++
            if (rr == 0 || gg == 0 || bb == 0) lo++
            if (rr == 255 || gg == 255 || bb == 255) hi++
            n++; i += step
        }
        val d = max(1, n).toFloat()
        return HistogramData(r, g, b, l, lo / d, hi / d)
    }

    /** Copy of [argb] where blown highlights are painted red and crushed shadows blue. */
    fun clippingOverlay(argb: IntArray): IntArray {
        val out = IntArray(argb.size)
        for (i in argb.indices) {
            val p = argb[i]
            val rr = (p shr 16) and 255; val gg = (p shr 8) and 255; val bb = p and 255
            out[i] = when {
                rr >= 254 || gg >= 254 || bb >= 254 -> 0xFFFF2020.toInt()
                rr <= 1 && gg <= 1 && bb <= 1 -> 0xFF2040FF.toInt()
                else -> p
            }
        }
        return out
    }

    /** One-tap "Auto": exposure, whites/blacks, a little contrast and vibrance, from the luminance histogram. */
    fun autoEnhance(argb: IntArray): Look {
        val h = histogram(argb, max(1, argb.size / 200_000)).luma
        val total = h.sum().toFloat()
        fun percentile(q: Float): Float {
            var acc = 0f
            for (i in 0..255) { acc += h[i]; if (acc >= q * total) return i / 255f }
            return 1f
        }
        val p1 = percentile(0.01f); val med = percentile(0.5f); val p99 = percentile(0.99f)
        val ev = (2f * (ln(0.46f / max(med, 0.04f)) / ln(2f)) * 0.7f).coerceIn(-1.5f, 1.5f)
        val whites = if (p99 < 0.95f) min(60f, (0.95f - p99) * 150f) else 0f
        val blacks = if (p1 > 0.03f) -min(50f, (p1 - 0.03f) * 200f) else 0f
        return Look(adj = Adj(exposure = ev, contrast = 10f, whites = whites, blacks = blacks, vibrance = 20f, clarity = 8f))
    }

    /** Unsharp mask for a finished (e.g. upscaled) image. */
    fun unsharp(argb: IntArray, w: Int, h: Int, amount: Float, radius: Int): IntArray {
        val ch = Array(3) { c -> FloatArray(w * h) { ((argb[it] shr (16 - 8 * c)) and 255).toFloat() } }
        val out = IntArray(w * h)
        val blurred = Array(3) { Blur.box(ch[it], w, h, radius) }
        for (i in 0 until w * h) {
            val a = (argb[i] ushr 24)
            var packed = a shl 24
            for (c in 0..2) {
                val v = (ch[c][i] + (ch[c][i] - blurred[c][i]) * amount).toInt().coerceIn(0, 255)
                packed = packed or (v shl (16 - 8 * c))
            }
            out[i] = packed
        }
        return out
    }
}
