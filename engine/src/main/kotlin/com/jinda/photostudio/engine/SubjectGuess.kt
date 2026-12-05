package com.jinda.photostudio.engine

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Finds "the subject" without a neural network: it learns the background colours from the picture's border,
 * flood-fills everything connected to the border that looks like them, and calls the rest the subject.
 * Works well for studio shots, product photos, sky/wall/grass backdrops; it will struggle when the
 * background is busy or the subject touches the border with the same colours as the backdrop.
 */
object SubjectGuess {
    fun estimate(argb: IntArray, w: Int, h: Int): SubjectMap? {
        // work on a small copy
        val scale = min(1f, 384f / max(w, h))
        val sw = max(8, (w * scale).roundToInt()); val sh = max(8, (h * scale).roundToInt())
        val px = Array(3) { FloatArray(sw * sh) }
        for (y in 0 until sh) for (x in 0 until sw) {
            val p = argb[min(h - 1, (y / scale).toInt()) * w + min(w - 1, (x / scale).toInt())]
            px[0][y * sw + x] = ((p shr 16) and 255) / 255f
            px[1][y * sw + x] = ((p shr 8) and 255) / 255f
            px[2][y * sw + x] = (p and 255) / 255f
        }
        val smooth = Array(3) { Blur.box(px[it], sw, sh, 1) }

        // 1. background palette from the border ring (top 4 colour bins)
        val ring = max(2, (min(sw, sh) * 0.04f).toInt())
        val bins = HashMap<Int, IntArray>() // key -> [count, sumR, sumG, sumB] (x255)
        fun addBorder(x: Int, y: Int) {
            val i = y * sw + x
            val r = (smooth[0][i] * 255).toInt(); val g = (smooth[1][i] * 255).toInt(); val b = (smooth[2][i] * 255).toInt()
            val key = (r shr 5 shl 6) or (g shr 5 shl 3) or (b shr 5)
            val e = bins.getOrPut(key) { IntArray(4) }
            e[0]++; e[1] += r; e[2] += g; e[3] += b
        }
        for (y in 0 until sh) for (x in 0 until sw) if (x < ring || y < ring || x >= sw - ring || y >= sh - ring) addBorder(x, y)
        val total = bins.values.sumOf { it[0] }.toFloat()
        val palette = bins.values.sortedByDescending { it[0] }.take(4).filter { it[0] / total > 0.08f }
            .map { floatArrayOf(it[1] / (255f * it[0]), it[2] / (255f * it[0]), it[3] / (255f * it[0])) }
        if (palette.isEmpty()) return null

        // 2. which pixels look like background?
        val tol = 0.13f
        val like = BooleanArray(sw * sh) { i ->
            palette.any { c ->
                val dr = smooth[0][i] - c[0]; val dg = smooth[1][i] - c[1]; val db = smooth[2][i] - c[2]
                sqrt(dr * dr + dg * dg + db * db) < tol
            }
        }

        // 3. flood fill from the border through background-like pixels
        val bg = BooleanArray(sw * sh)
        val stack = IntArray(sw * sh); var sp = 0
        fun push(i: Int) { if (like[i] && !bg[i]) { bg[i] = true; stack[sp++] = i } }
        for (x in 0 until sw) { push(x); push((sh - 1) * sw + x) }
        for (y in 0 until sh) { push(y * sw); push(y * sw + sw - 1) }
        while (sp > 0) {
            val i = stack[--sp]; val x = i % sw; val y = i / sw
            if (x > 0) push(i - 1); if (x < sw - 1) push(i + 1); if (y > 0) push(i - sw); if (y < sh - 1) push(i + sw)
        }

        // 4. drop specks: keep connected subject blobs bigger than 1.5% of the picture
        val subject = BooleanArray(sw * sh) { !bg[it] }
        val label = IntArray(sw * sh)
        val keep = BooleanArray(sw * sh)
        var next = 0
        for (start in subject.indices) {
            if (!subject[start] || label[start] != 0) continue
            next++
            val comp = ArrayList<Int>()
            sp = 0; stack[sp++] = start; label[start] = next
            while (sp > 0) {
                val i = stack[--sp]; comp.add(i); val x = i % sw; val y = i / sw
                fun nb(j: Int) { if (subject[j] && label[j] == 0) { label[j] = next; stack[sp++] = j } }
                if (x > 0) nb(i - 1); if (x < sw - 1) nb(i + 1); if (y > 0) nb(i - sw); if (y < sh - 1) nb(i + sw)
            }
            if (comp.size > sw * sh * 0.015f) for (i in comp) keep[i] = true
        }
        if (keep.none { it }) return null

        // 5. soften the edge
        val soft = Blur.smooth(FloatArray(sw * sh) { if (keep[it]) 1f else 0f }, sw, sh, 1)
        return SubjectMap(sw, sh, soft)
    }
}
