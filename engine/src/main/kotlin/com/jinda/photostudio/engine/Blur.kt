package com.jinda.photostudio.engine

object Blur {
    /** Separable box blur with clamped edges. */
    fun box(src: FloatArray, w: Int, h: Int, radius: Int): FloatArray {
        if (radius <= 0) return src.copyOf()
        val tmp = FloatArray(src.size)
        val out = FloatArray(src.size)
        val inv = 1f / (2 * radius + 1)
        for (y in 0 until h) {
            val row = y * w
            var acc = 0f
            for (k in -radius..radius) acc += src[row + k.coerceIn(0, w - 1)]
            for (x in 0 until w) {
                tmp[row + x] = acc * inv
                acc += src[row + minOf(x + radius + 1, w - 1)] - src[row + maxOf(x - radius, 0)]
            }
        }
        for (x in 0 until w) {
            var acc = 0f
            for (k in -radius..radius) acc += tmp[k.coerceIn(0, h - 1) * w + x]
            for (y in 0 until h) {
                out[y * w + x] = acc * inv
                acc += tmp[minOf(y + radius + 1, h - 1) * w + x] - tmp[maxOf(y - radius, 0) * w + x]
            }
        }
        return out
    }

    fun smooth(src: FloatArray, w: Int, h: Int, radius: Int): FloatArray =
        box(box(src, w, h, radius), w, h, radius)
}
