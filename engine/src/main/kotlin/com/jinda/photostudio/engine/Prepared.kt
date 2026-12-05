package com.jinda.photostudio.engine

import kotlin.math.abs
import kotlin.math.max

/**
 * Pre-computed per-image data used by the renderer (float channels + blurred copies).
 *
 * The image may be just a horizontal band of a bigger picture ([offsetY] / [fullH]), which is how
 * full-resolution export keeps memory bounded: all position-dependent effects (masks, vignette, grain)
 * use global coordinates.
 */
class Prepared(
    val w: Int,
    val h: Int,
    val argb: IntArray,
    val fullH: Int = h,
    val offsetY: Int = 0,
    val fullW: Int = w,
) {
    val n = w * h
    val maxDim = max(fullW, fullH)
    val r = FloatArray(n)
    val g = FloatArray(n)
    val b = FloatArray(n)
    val lum = FloatArray(n)

    val smallRadius = max(1, (maxDim * 0.0015f).toInt())
    val largeRadius = max(4, (maxDim * 0.012f).toInt())
    val blurRadius = max(3, (maxDim * 0.012f).toInt())

    init {
        for (i in 0 until n) {
            val p = argb[i]
            val rr = ((p shr 16) and 255) / 255f
            val gg = ((p shr 8) and 255) / 255f
            val bb = (p and 255) / 255f
            r[i] = rr; g[i] = gg; b[i] = bb
            lum[i] = 0.2126f * rr + 0.7152f * gg + 0.0722f * bb
        }
    }

    val rS: FloatArray by lazy(LazyThreadSafetyMode.PUBLICATION) { Blur.box(r, w, h, smallRadius) }
    val gS: FloatArray by lazy(LazyThreadSafetyMode.PUBLICATION) { Blur.box(g, w, h, smallRadius) }
    val bS: FloatArray by lazy(LazyThreadSafetyMode.PUBLICATION) { Blur.box(b, w, h, smallRadius) }
    val lumS: FloatArray by lazy(LazyThreadSafetyMode.PUBLICATION) { Blur.box(lum, w, h, smallRadius) }
    val lumL: FloatArray by lazy(LazyThreadSafetyMode.PUBLICATION) { Blur.smooth(lum, w, h, largeRadius) }

    val rB: FloatArray by lazy(LazyThreadSafetyMode.PUBLICATION) { Blur.smooth(r, w, h, blurRadius) }
    val gB: FloatArray by lazy(LazyThreadSafetyMode.PUBLICATION) { Blur.smooth(g, w, h, blurRadius) }
    val bB: FloatArray by lazy(LazyThreadSafetyMode.PUBLICATION) { Blur.smooth(b, w, h, blurRadius) }

    /**
     * Rough depth estimate, 0 = near .. 1 = far. Combines "things lower in the frame are closer" with
     * "out-of-focus areas are farther". It is a heuristic, not a depth sensor.
     */
    val depth: FloatArray by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val grad = FloatArray(n)
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            grad[i] = abs(lum[i + 1] - lum[i - 1]) + abs(lum[i + w] - lum[i - w])
        }
        val energy = Blur.smooth(grad, w, h, max(4, (maxDim * 0.02f).toInt()))
        val out = FloatArray(n)
        for (y in 0 until h) {
            val gy = (y + offsetY) / max(1f, fullH - 1f)
            for (x in 0 until w) {
                val i = y * w + x
                val defocus = 1f - (energy[i] / 0.06f).coerceIn(0f, 1f)
                out[i] = ((1f - gy) * 0.65f + defocus * 0.35f).coerceIn(0f, 1f)
            }
        }
        out
    }
}
