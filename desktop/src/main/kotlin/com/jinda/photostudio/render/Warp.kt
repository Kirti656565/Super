package com.jinda.photostudio.render

import com.jinda.photostudio.data.Imaging
import java.awt.image.BufferedImage
import java.util.stream.IntStream
import kotlin.math.abs
import kotlin.math.floor

/** 3x3 homogeneous matrices (row-major DoubleArray(9)) for rotate / keystone geometry. */
object Mat3 {
    val identity get() = doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0)

    fun mul(a: DoubleArray, b: DoubleArray): DoubleArray {
        val r = DoubleArray(9)
        for (i in 0..2) for (j in 0..2) { var s = 0.0; for (k in 0..2) s += a[i * 3 + k] * b[k * 3 + j]; r[i * 3 + j] = s }
        return r
    }

    fun translate(x: Double, y: Double) = doubleArrayOf(1.0, 0.0, x, 0.0, 1.0, y, 0.0, 0.0, 1.0)
    fun scale(s: Double) = doubleArrayOf(s, 0.0, 0.0, 0.0, s, 0.0, 0.0, 0.0, 1.0)
    fun rotate(deg: Double): DoubleArray {
        val a = Math.toRadians(deg); val c = Math.cos(a); val s = Math.sin(a)
        return doubleArrayOf(c, -s, 0.0, s, c, 0.0, 0.0, 0.0, 1.0)
    }
    /** Apply [m] about the point (cx, cy). */
    fun about(m: DoubleArray, cx: Double, cy: Double) = mul(translate(cx, cy), mul(m, translate(-cx, -cy)))

    fun invert(m: DoubleArray): DoubleArray {
        val a = m[0]; val b = m[1]; val c = m[2]; val d = m[3]; val e = m[4]; val f = m[5]; val g = m[6]; val h = m[7]; val i = m[8]
        val det = a * (e * i - f * h) - b * (d * i - f * g) + c * (d * h - e * g)
        val k = 1.0 / det
        return doubleArrayOf(
            (e * i - f * h) * k, (c * h - b * i) * k, (b * f - c * e) * k,
            (f * g - d * i) * k, (a * i - c * g) * k, (c * d - a * f) * k,
            (d * h - e * g) * k, (b * g - a * h) * k, (a * e - b * d) * k,
        )
    }

    /** Homography mapping the four [src] points onto the four [dst] points (x0,y0,x1,y1,...). */
    fun polyToPoly(src: DoubleArray, dst: DoubleArray): DoubleArray {
        val a = Array(8) { DoubleArray(9) }
        for (k in 0..3) {
            val x = src[2 * k]; val y = src[2 * k + 1]; val u = dst[2 * k]; val v = dst[2 * k + 1]
            a[2 * k] = doubleArrayOf(x, y, 1.0, 0.0, 0.0, 0.0, -u * x, -u * y, u)
            a[2 * k + 1] = doubleArrayOf(0.0, 0.0, 0.0, x, y, 1.0, -v * x, -v * y, v)
        }
        for (col in 0 until 8) {            // Gaussian elimination with partial pivoting
            var piv = col
            for (r in col + 1 until 8) if (abs(a[r][col]) > abs(a[piv][col])) piv = r
            val t = a[col]; a[col] = a[piv]; a[piv] = t
            for (r in 0 until 8) if (r != col) {
                val f = a[r][col] / a[col][col]
                for (c in col until 9) a[r][c] -= f * a[col][c]
            }
        }
        return doubleArrayOf(a[0][8] / a[0][0], a[1][8] / a[1][1], a[2][8] / a[2][2], a[3][8] / a[3][3],
            a[4][8] / a[4][4], a[5][8] / a[5][5], a[6][8] / a[6][6], a[7][8] / a[7][7], 1.0)
    }
}

object Warp {
    /** Output same size as [src]; each output pixel samples src at inverse([forward]) with bilinear filtering. */
    fun apply(src: BufferedImage, forward: DoubleArray): BufferedImage {
        val w = src.width; val h = src.height
        val sp = Imaging.pixels(src)
        val inv = Mat3.invert(forward)
        val out = IntArray(w * h)
        IntStream.range(0, h).parallel().forEach { y ->
            for (x in 0 until w) {
                val den = inv[6] * x + inv[7] * y + inv[8]
                val u = (inv[0] * x + inv[1] * y + inv[2]) / den
                val v = (inv[3] * x + inv[4] * y + inv[5]) / den
                if (u < 0 || v < 0 || u > w - 1 || v > h - 1) continue
                val x0 = floor(u).toInt().coerceAtMost(w - 2).coerceAtLeast(0)
                val y0 = floor(v).toInt().coerceAtMost(h - 2).coerceAtLeast(0)
                val fx = (u - x0).toFloat(); val fy = (v - y0).toFloat()
                val p00 = sp[y0 * w + x0]; val p10 = sp[y0 * w + minOf(x0 + 1, w - 1)]
                val p01 = sp[minOf(y0 + 1, h - 1) * w + x0]; val p11 = sp[minOf(y0 + 1, h - 1) * w + minOf(x0 + 1, w - 1)]
                var res = 0
                for (sh in intArrayOf(24, 16, 8, 0)) {
                    val c = (((p00 shr sh) and 255) * (1 - fx) + ((p10 shr sh) and 255) * fx) * (1 - fy) +
                        (((p01 shr sh) and 255) * (1 - fx) + ((p11 shr sh) and 255) * fx) * fy
                    res = res or ((c + 0.5f).toInt().coerceIn(0, 255) shl sh)
                }
                out[y * w + x] = res
            }
        }
        return Imaging.fromPixels(out, w, h)
    }
}
