package com.jinda.photostudio.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** A soft 0..1 map (e.g. from ML subject segmentation), sampled with normalised coordinates. */
class SubjectMap(val w: Int, val h: Int, val data: FloatArray) {
    fun sample(u: Float, v: Float): Float {
        val x = (u * w - 0.5f).coerceIn(0f, w - 1f)
        val y = (v * h - 0.5f).coerceIn(0f, h - 1f)
        val x0 = x.toInt().coerceAtMost(w - 2).coerceAtLeast(0)
        val y0 = y.toInt().coerceAtMost(h - 2).coerceAtLeast(0)
        if (w < 2 || h < 2) return data[0]
        val fx = x - x0; val fy = y - y0
        val a = data[y0 * w + x0]; val b = data[y0 * w + x0 + 1]
        val c = data[(y0 + 1) * w + x0]; val d = data[(y0 + 1) * w + x0 + 1]
        return (a * (1 - fx) + b * fx) * (1 - fy) + (c * (1 - fx) + d * fx) * fy
    }
}

internal fun smoothstep(e0: Float, e1: Float, x: Float): Float {
    if (e1 <= e0) return if (x >= e1) 1f else 0f
    val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** Turns mask definitions into per-pixel weights (0..1). */
object MaskEngine {

    fun evaluate(mask: Mask, p: Prepared, subject: SubjectMap?): FloatArray {
        val acc = FloatArray(p.n)
        for (comp in mask.components) {
            val m = shape(comp.shape, p, subject)
            if (comp.invert) for (i in m.indices) m[i] = 1f - m[i]
            when (comp.op) {
                MaskOp.ADD -> for (i in acc.indices) acc[i] = acc[i] + m[i] - acc[i] * m[i]
                MaskOp.SUBTRACT -> for (i in acc.indices) acc[i] = acc[i] * (1f - m[i])
                MaskOp.INTERSECT -> for (i in acc.indices) acc[i] = acc[i] * m[i]
            }
        }
        val k = (mask.amount / 100f).coerceIn(0f, 1f)
        if (k != 1f) for (i in acc.indices) acc[i] *= k
        return acc
    }

    fun shape(s: MaskShape, p: Prepared, subject: SubjectMap?): FloatArray = when (s) {
        is BrushShape -> brush(s, p)
        is LinearShape -> linear(s, p)
        is RadialShape -> radial(s, p)
        is LuminanceShape -> luminance(s, p)
        is DepthShape -> depth(s, p)
        is ColorRangeShape -> colorRange(s, p)
        SubjectShape -> subjectMask(p, subject)
        SkyShape -> sky(p)
    }

    // ── brush ──
    private fun brush(s: BrushShape, p: Prepared): FloatArray {
        val out = FloatArray(p.n)
        for (stroke in s.strokes) stamp(out, stroke, p)
        return out
    }

    private fun stamp(out: FloatArray, st: BrushStroke, p: Prepared) {
        if (st.points.isEmpty()) return
        val radius = max(1f, st.size * p.maxDim / 2f)
        val spacing = max(1f, radius * 0.35f)
        // reference colour for auto-mask: where the stroke started
        var refR = 0f; var refG = 0f; var refB = 0f; var haveRef = false
        if (st.auto) {
            val sx = (st.points[0].x * p.fullW).toInt().coerceIn(0, p.w - 1)
            val sy = (st.points[0].y * p.fullH - p.offsetY).toInt()
            if (sy in 0 until p.h) {
                val i = sy * p.w + sx
                refR = p.rS[i]; refG = p.gS[i]; refB = p.bS[i]; haveRef = true
            }
        }
        var prevX = st.points[0].x * p.fullW
        var prevY = st.points[0].y * p.fullH
        dab(out, p, prevX, prevY, radius, st, haveRef, refR, refG, refB)
        for (k in 1 until st.points.size) {
            val x = st.points[k].x * p.fullW
            val y = st.points[k].y * p.fullH
            val dx = x - prevX; val dy = y - prevY
            val dist = sqrt(dx * dx + dy * dy)
            val steps = max(1, (dist / spacing).toInt())
            for (j in 1..steps) {
                val t = j / steps.toFloat()
                dab(out, p, prevX + dx * t, prevY + dy * t, radius, st, haveRef, refR, refG, refB)
            }
            prevX = x; prevY = y
        }
    }

    private fun dab(
        out: FloatArray, p: Prepared, cx: Float, cyGlobal: Float, radius: Float, st: BrushStroke,
        auto: Boolean, refR: Float, refG: Float, refB: Float,
    ) {
        val cy = cyGlobal - p.offsetY
        val x0 = max(0, (cx - radius).toInt()); val x1 = min(p.w - 1, (cx + radius).toInt() + 1)
        val y0 = max(0, (cy - radius).toInt()); val y1 = min(p.h - 1, (cy + radius).toInt() + 1)
        val inner = 1f - st.feather.coerceIn(0f, 1f)
        for (y in y0..y1) {
            val dy = y - cy
            for (x in x0..x1) {
                val dx = x - cx
                val d = sqrt(dx * dx + dy * dy) / radius
                if (d >= 1f) continue
                var v = (1f - smoothstep(inner, 1f, d)) * st.flow
                val i = y * p.w + x
                if (auto) {
                    val dr = p.rS[i] - refR; val dg = p.gS[i] - refG; val db = p.bS[i] - refB
                    val cd = sqrt(dr * dr + dg * dg + db * db)
                    v *= 1f - smoothstep(0.08f, 0.28f, cd)
                }
                out[i] = if (st.erase) out[i] * (1f - v) else out[i] + v - out[i] * v
            }
        }
    }

    // ── gradients ──
    private fun linear(s: LinearShape, p: Prepared): FloatArray {
        val out = FloatArray(p.n)
        val x0 = s.x0 * p.fullW; val y0 = s.y0 * p.fullH
        val dx = s.x1 * p.fullW - x0; val dy = s.y1 * p.fullH - y0
        val len2 = max(1e-3f, dx * dx + dy * dy)
        for (y in 0 until p.h) {
            val gy = y + p.offsetY
            for (x in 0 until p.w) {
                val t = (((x - x0) * dx + (gy - y0) * dy) / len2).coerceIn(0f, 1f)
                out[y * p.w + x] = 1f - smoothstep(0f, 1f, t)
            }
        }
        return out
    }

    private fun radial(s: RadialShape, p: Prepared): FloatArray {
        val out = FloatArray(p.n)
        val cx = s.cx * p.fullW; val cy = s.cy * p.fullH
        val rx = max(1f, s.rx * p.maxDim); val ry = max(1f, s.ry * p.maxDim)
        val a = (s.rotation * PI / 180.0).toFloat()
        val ca = cos(a); val sa = sin(a)
        val inner = 1f - s.feather.coerceIn(0f, 1f)
        for (y in 0 until p.h) {
            val gy = y + p.offsetY
            for (x in 0 until p.w) {
                val dx = x - cx; val dy = gy - cy
                val u = (dx * ca + dy * sa) / rx
                val v = (-dx * sa + dy * ca) / ry
                val d = sqrt(u * u + v * v)
                out[y * p.w + x] = 1f - smoothstep(inner, 1.0001f, d)
            }
        }
        return out
    }

    // ── range masks ──
    private fun luminance(s: LuminanceShape, p: Prepared): FloatArray {
        val out = FloatArray(p.n)
        val sm = max(0.001f, s.smooth)
        for (i in 0 until p.n) {
            val l = p.lumS[i]
            out[i] = smoothstep(s.min - sm, s.min, l) * (1f - smoothstep(s.max, s.max + sm, l))
        }
        return out
    }

    private fun depth(s: DepthShape, p: Prepared): FloatArray {
        val out = FloatArray(p.n)
        val d = p.depth
        val sm = max(0.001f, s.smooth)
        for (i in 0 until p.n) {
            out[i] = smoothstep(s.near - sm, s.near, d[i]) * (1f - smoothstep(s.far, s.far + sm, d[i]))
        }
        return out
    }

    private fun colorRange(s: ColorRangeShape, p: Prepared): FloatArray {
        val out = FloatArray(p.n)
        val range = max(1f, s.range)
        for (i in 0 until p.n) {
            val r = p.rS[i]; val g = p.gS[i]; val b = p.bS[i]
            val mx = max(r, max(g, b)); val mn = min(r, min(g, b))
            val d = mx - mn
            if (mx <= 0f || d <= 0f) continue
            val sat = d / mx
            var h = when (mx) {
                r -> 60f * (((g - b) / d) % 6f)
                g -> 60f * ((b - r) / d + 2f)
                else -> 60f * ((r - g) / d + 4f)
            }
            if (h < 0f) h += 360f
            var dh = abs(h - s.hue) % 360f
            if (dh > 180f) dh = 360f - dh
            out[i] = (1f - smoothstep(range * 0.5f, range, dh)) * smoothstep(s.minSat * 0.5f, s.minSat + 0.05f, sat)
        }
        return out
    }

    private fun subjectMask(p: Prepared, subject: SubjectMap?): FloatArray {
        val out = FloatArray(p.n)
        if (subject == null) return out
        for (y in 0 until p.h) {
            val v = (y + p.offsetY + 0.5f) / p.fullH
            for (x in 0 until p.w) {
                out[y * p.w + x] = smoothstep(0.3f, 0.7f, subject.sample((x + 0.5f) / p.fullW, v))
            }
        }
        return out
    }

    /** Heuristic sky detector: bluish or bright-grey, smooth, and more likely near the top of the frame. */
    private fun sky(p: Prepared): FloatArray {
        val raw = FloatArray(p.n)
        for (y in 0 until p.h) {
            val gy = (y + p.offsetY) / max(1f, p.fullH - 1f)
            val prior = (1f - gy).coerceIn(0f, 1f).let { sqrt(it) }
            for (x in 0 until p.w) {
                val i = y * p.w + x
                val r = p.rS[i]; val g = p.gS[i]; val b = p.bS[i]
                val l = p.lumS[i]
                val blue = smoothstep(0.02f, 0.16f, b - max(r, g * 0.9f))
                val grey = (1f - smoothstep(0.04f, 0.14f, max(r, max(g, b)) - min(r, min(g, b)))) *
                    smoothstep(0.62f, 0.8f, l)
                val smooth = 1f - smoothstep(0.01f, 0.05f, abs(p.lum[i] - p.lumS[i]) * 4f)
                raw[i] = max(blue, grey) * smooth * prior * smoothstep(0.25f, 0.4f, l)
            }
        }
        return Blur.smooth(raw, p.w, p.h, max(2, (p.maxDim * 0.004f).toInt()))
    }
}
