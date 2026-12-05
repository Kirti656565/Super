package com.jinda.photostudio.engine

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

object Inpaint {
    /**
     * Fills masked pixels from the outside in ("onion peel"), then relaxes the result so the layers blend.
     * Great for dust, blemishes, wires and small objects on smooth backgrounds; large objects on busy
     * backgrounds will look smudged - it is a diffusion fill, not a generative model.
     */
    fun fill(px: IntArray, w: Int, h: Int, mask: BooleanArray) {
        val known = BooleanArray(w * h) { !mask[it] }
        val queued = BooleanArray(w * h)
        var cur = ArrayList<Int>()
        for (i in mask.indices) if (mask[i] && hasKnownNeighbour(i, w, h, known)) { cur.add(i); queued[i] = true }
        if (cur.isEmpty()) return
        val order = ArrayList<Int>()
        while (cur.isNotEmpty()) {
            val colours = IntArray(cur.size)
            for ((k, i) in cur.withIndex()) colours[k] = averageKnown(px, i, w, h, known)
            val next = ArrayList<Int>()
            for ((k, i) in cur.withIndex()) {
                px[i] = colours[k]; known[i] = true; order.add(i)
                val x = i % w; val y = i / w
                for (dy in -1..1) for (dx in -1..1) {
                    val nx = x + dx; val ny = y + dy
                    if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                    val j = ny * w + nx
                    if (mask[j] && !known[j] && !queued[j]) { queued[j] = true; next.add(j) }
                }
            }
            cur = next
        }
        // relaxation: pull each filled pixel toward its neighbours' mean
        repeat(6) {
            for (i in order) {
                val x = i % w; val y = i / w
                var r = 0; var g = 0; var b = 0; var n = 0
                for ((dx, dy) in NEIGH4) {
                    val nx = x + dx; val ny = y + dy
                    if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                    val p = px[ny * w + nx]
                    r += (p shr 16) and 255; g += (p shr 8) and 255; b += p and 255; n++
                }
                if (n > 0) px[i] = (255 shl 24) or (((r + n / 2) / n) shl 16) or (((g + n / 2) / n) shl 8) or ((b + n / 2) / n)
            }
        }
    }

    private val NEIGH4 = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)

    private fun hasKnownNeighbour(i: Int, w: Int, h: Int, known: BooleanArray): Boolean {
        val x = i % w; val y = i / w
        for (dy in -1..1) for (dx in -1..1) {
            if (dx == 0 && dy == 0) continue
            val nx = x + dx; val ny = y + dy
            if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
            if (known[ny * w + nx]) return true
        }
        return false
    }

    private fun averageKnown(px: IntArray, i: Int, w: Int, h: Int, known: BooleanArray): Int {
        val x = i % w; val y = i / w
        var r = 0f; var g = 0f; var b = 0f; var wt = 0f
        for (dy in -1..1) for (dx in -1..1) {
            if (dx == 0 && dy == 0) continue
            val nx = x + dx; val ny = y + dy
            if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
            val j = ny * w + nx
            if (!known[j]) continue
            val k = if (dx == 0 || dy == 0) 1f else 0.7f
            val p = px[j]
            r += ((p shr 16) and 255) * k; g += ((p shr 8) and 255) * k; b += (p and 255) * k; wt += k
        }
        if (wt == 0f) return px[i]
        return (255 shl 24) or ((r / wt + 0.5f).toInt() shl 16) or ((g / wt + 0.5f).toInt() shl 8) or (b / wt + 0.5f).toInt()
    }
}

object Retouch {
    /** Applies [ops] to a copy of [src]. Coordinates in the ops are normalised so they work at any resolution. */
    fun apply(src: IntArray, w: Int, h: Int, ops: List<RetouchOp>, subject: SubjectMap?): IntArray {
        if (ops.isEmpty()) return src
        val out = src.copyOf()
        val maxDim = max(w, h)
        for (op in ops) {
            val radius = max(1f, op.size * maxDim / 2f)
            when (op.kind) {
                RetouchKind.HEAL, RetouchKind.ERASE -> {
                    val mask = BooleanArray(w * h)
                    stampDisks(mask, w, h, op.points, radius)
                    if (mask.any { it }) Inpaint.fill(out, w, h, grow(mask, w, h, 1))
                }
                RetouchKind.CLONE -> clone(out, w, h, op, radius)
                RetouchKind.REMOVE_SUBJECT -> if (subject != null) {
                    val mask = BooleanArray(w * h)
                    for (y in 0 until h) for (x in 0 until w) {
                        if (subject.sample((x + 0.5f) / w, (y + 0.5f) / h) > 0.4f) mask[y * w + x] = true
                    }
                    val grown = grow(mask, w, h, max(2, (maxDim * 0.006f).toInt()))
                    if (grown.any { it }) Inpaint.fill(out, w, h, grown)
                }
            }
        }
        return out
    }

    private fun stampDisks(mask: BooleanArray, w: Int, h: Int, pts: List<Pt>, radius: Float) {
        if (pts.isEmpty()) return
        val spacing = max(1f, radius * 0.5f)
        fun disk(cx: Float, cy: Float) {
            val x0 = max(0, (cx - radius).toInt()); val x1 = min(w - 1, (cx + radius).toInt() + 1)
            val y0 = max(0, (cy - radius).toInt()); val y1 = min(h - 1, (cy + radius).toInt() + 1)
            val r2 = radius * radius
            for (y in y0..y1) for (x in x0..x1) {
                val dx = x - cx; val dy = y - cy
                if (dx * dx + dy * dy <= r2) mask[y * w + x] = true
            }
        }
        var px = pts[0].x * w; var py = pts[0].y * h
        disk(px, py)
        for (k in 1 until pts.size) {
            val x = pts[k].x * w; val y = pts[k].y * h
            val dist = sqrt((x - px) * (x - px) + (y - py) * (y - py))
            val steps = max(1, (dist / spacing).toInt())
            for (j in 1..steps) disk(px + (x - px) * j / steps, py + (y - py) * j / steps)
            px = x; py = y
        }
    }

    private fun grow(mask: BooleanArray, w: Int, h: Int, r: Int): BooleanArray {
        var cur = mask
        repeat(r) {
            val next = cur.copyOf()
            for (y in 0 until h) for (x in 0 until w) {
                if (!cur[y * w + x]) continue
                for (dy in -1..1) for (dx in -1..1) {
                    val nx = x + dx; val ny = y + dy
                    if (nx in 0 until w && ny in 0 until h) next[ny * w + nx] = true
                }
            }
            cur = next
        }
        return cur
    }

    private fun clone(out: IntArray, w: Int, h: Int, op: RetouchOp, radius: Float) {
        if (op.points.isEmpty()) return
        val base = out.copyOf()
        val ox = op.srcDx * w; val oy = op.srcDy * h
        val spacing = max(1f, radius * 0.4f)
        fun dab(cx: Float, cy: Float) {
            val x0 = max(0, (cx - radius).toInt()); val x1 = min(w - 1, (cx + radius).toInt() + 1)
            val y0 = max(0, (cy - radius).toInt()); val y1 = min(h - 1, (cy + radius).toInt() + 1)
            for (y in y0..y1) for (x in x0..x1) {
                val dx = x - cx; val dy = y - cy
                val d = sqrt(dx * dx + dy * dy) / radius
                if (d >= 1f) continue
                val wgt = 1f - smoothstep(0.5f, 1f, d)
                val sx = (x + ox).toInt().coerceIn(0, w - 1); val sy = (y + oy).toInt().coerceIn(0, h - 1)
                val s = base[sy * w + sx]; val dst = out[y * w + x]
                fun ch(sh: Int) = ((((s shr sh) and 255) * wgt + ((dst shr sh) and 255) * (1f - wgt)) + 0.5f).toInt()
                out[y * w + x] = (255 shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
            }
        }
        var px = op.points[0].x * w; var py = op.points[0].y * h
        dab(px, py)
        for (k in 1 until op.points.size) {
            val x = op.points[k].x * w; val y = op.points[k].y * h
            val dist = sqrt((x - px) * (x - px) + (y - py) * (y - py))
            val steps = max(1, (dist / spacing).toInt())
            for (j in 1..steps) dab(px + (x - px) * j / steps, py + (y - py) * j / steps)
            px = x; py = y
        }
    }
}
