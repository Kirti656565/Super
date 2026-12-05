package com.jinda.photostudio.engine

import java.util.stream.IntStream
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

internal fun parallelRows(from: Int, to: Int, body: (Int) -> Unit) {
    IntStream.range(from, to).parallel().forEach { body(it) }
}

/** A [Look] pre-digested for per-pixel use. */
internal class CompiledLook(look: Look, private val isGlobal: Boolean) {
    private val a = look.adj
    private val gain = 2.0.pow(a.exposure.toDouble() / 2.0).toFloat() // exposure in gamma space (~linear gain^(1/2))
    private val lutR: FloatArray?
    private val lutG: FloatArray?
    private val lutB: FloatArray?
    private val hslBands = look.hsl.bands
    private val hslActive = !look.hsl.isIdentity
    private val gradeActive = !look.grade.isIdentity
    private val grade = look.grade

    // colour-grade tint vectors
    private val tintS = FloatArray(3); private val tintM = FloatArray(3)
    private val tintH = FloatArray(3); private val tintG = FloatArray(3)

    val hasBlur = a.blur > 0f
    val hasNr = a.noiseReduction > 0f
    val hasDetail = a.texture != 0f || a.sharpen > 0f || a.clarity != 0f
    val isIdentity = look.isIdentity

    init {
        if (look.curves.isIdentity) { lutR = null; lutG = null; lutB = null } else {
            val master = Curves.lut(look.curves.rgb)
            val cr = Curves.lut(look.curves.r); val cg = Curves.lut(look.curves.g); val cb = Curves.lut(look.curves.b)
            lutR = FloatArray(256) { Curves.sample(cr, master[it]) }
            lutG = FloatArray(256) { Curves.sample(cg, master[it]) }
            lutB = FloatArray(256) { Curves.sample(cb, master[it]) }
        }
        fillTint(grade.shadows, tintS); fillTint(grade.midtones, tintM)
        fillTint(grade.highlights, tintH); fillTint(grade.global, tintG)
    }

    private fun fillTint(w: ColorWheel, out: FloatArray) {
        val rgb = hsvToRgb(w.hue, 1f, 1f)
        val mean = (rgb[0] + rgb[1] + rgb[2]) / 3f
        val s = w.sat / 100f * 0.35f
        val l = w.lum / 100f * 0.25f
        for (k in 0..2) out[k] = (rgb[k] - mean) * s + l
    }

    /** Mutates [c] (r,g,b in 0..1). [i] is the pixel index in [p]; [x],[gy] are band-x and global-y. */
    fun apply(c: FloatArray, i: Int, x: Int, gy: Int, p: Prepared) {
        var r = c[0]; var g = c[1]; var b = c[2]

        if (hasNr) {
            val k = a.noiseReduction / 100f
            r += (p.rS[i] - r) * k; g += (p.gS[i] - g) * k; b += (p.bS[i] - b) * k
        }
        if (hasBlur) {
            val k = (a.blur / 100f).coerceIn(0f, 1f)
            r += (p.rB[i] - r) * k; g += (p.gB[i] - g) * k; b += (p.bB[i] - b) * k
        }
        if (hasDetail) {
            val l0 = 0.2126f * r + 0.7152f * g + 0.0722f * b
            val fine = p.lum[i] - p.lumS[i]
            var d = fine * (a.texture / 100f * 1.5f + a.sharpen / 100f * 2.2f)
            if (a.clarity != 0f) d += (p.lum[i] - p.lumL[i]) * a.clarity / 100f * 1.2f * (1f - abs(2f * l0 - 1f) * 0.6f)
            r += d; g += d; b += d
        }

        // white balance
        if (a.temperature != 0f) { val t = a.temperature / 100f * 0.25f; r *= 1f + t; b *= 1f - t }
        if (a.tint != 0f) g *= 1f - a.tint / 100f * 0.2f

        // exposure
        if (a.exposure != 0f) { r *= gain; g *= gain; b *= gain }

        // dehaze
        if (a.dehaze != 0f) {
            val k = a.dehaze / 100f
            if (k > 0f) {
                val black = 0.12f * k; val scale = 1f / (1f - 0.3f * k)
                r = (r - black) * scale; g = (g - black) * scale; b = (b - black) * scale
            } else {
                val m = -k * 0.3f
                r += (0.6f - r) * m; g += (0.6f - g) * m; b += (0.6f - b) * m
            }
        }

        // contrast
        if (a.contrast != 0f) {
            val k = a.contrast / 100f
            val f = if (k >= 0f) 1f + k else 1f + k * 0.8f
            r = (r - 0.5f) * f + 0.5f; g = (g - 0.5f) * f + 0.5f; b = (b - 0.5f) * f + 0.5f
        }

        // tonal zones
        if (a.highlights != 0f || a.shadows != 0f || a.whites != 0f || a.blacks != 0f) {
            val l = (0.2126f * r + 0.7152f * g + 0.0722f * b).coerceIn(0f, 1f)
            val d = a.shadows / 100f * 0.35f * (1f - l) * (1f - l) +
                a.highlights / 100f * 0.3f * l * l +
                a.whites / 100f * 0.25f * smoothstep(0.55f, 1f, l) +
                a.blacks / 100f * 0.25f * (1f - smoothstep(0f, 0.45f, l))
            r += d; g += d; b += d
        }

        // tone curves
        if (lutR != null && lutG != null && lutB != null) {
            r = Curves.sample(lutR, r); g = Curves.sample(lutG, g); b = Curves.sample(lutB, b)
        }

        // saturation / vibrance
        if (a.saturation != 0f || a.vibrance != 0f || a.dehaze > 0f) {
            val gray = 0.2126f * r + 0.7152f * g + 0.0722f * b
            val s = max(r, max(g, b)) - min(r, min(g, b))
            var f = 1f + a.saturation / 100f
            f *= 1f + a.vibrance / 100f * (1f - s.coerceIn(0f, 1f))
            if (a.dehaze > 0f) f *= 1f + a.dehaze / 100f * 0.15f
            if (f < 0f) f = 0f
            r = gray + (r - gray) * f; g = gray + (g - gray) * f; b = gray + (b - gray) * f
        }

        // HSL mixer
        if (hslActive) {
            val mx = max(r, max(g, b)); val mn = min(r, min(g, b))
            val d = mx - mn
            if (d > 1e-4f && mx > 0f) {
                var h = when (mx) {
                    r -> 60f * (((g - b) / d) % 6f)
                    g -> 60f * ((b - r) / d + 2f)
                    else -> 60f * ((r - g) / d + 4f)
                }
                if (h < 0f) h += 360f
                var s = d / mx; var v = mx
                var hueShift = 0f; var satMul = 0f; var lumAdd = 0f
                for (k in 0 until 8) {
                    var dist = abs(h - Hsl.centers[k]); if (dist > 180f) dist = 360f - dist
                    val w = 1f - dist / 45f
                    if (w > 0f) {
                        val band = hslBands[k]
                        hueShift += w * band.hue * 0.3f; satMul += w * band.sat / 100f; lumAdd += w * band.lum / 100f * 0.3f
                    }
                }
                h = (h + hueShift + 360f) % 360f
                s = (s * (1f + satMul)).coerceIn(0f, 1f)
                v = (v + lumAdd * s).coerceIn(0f, 1.5f)
                val out = hsvToRgb(h, s, v)
                r = out[0]; g = out[1]; b = out[2]
            }
        }

        // colour grading
        if (gradeActive) {
            val l = (0.2126f * r + 0.7152f * g + 0.0722f * b).coerceIn(0f, 1f)
            val mid = 0.5f + grade.balance / 200f
            val width = 0.12f + grade.blending / 100f * 0.38f
            val sm = smoothstep(mid - width, mid + width, l)
            val wS = 1f - sm; val wH = sm; val wM = 4f * sm * (1f - sm)
            r += tintS[0] * wS + tintM[0] * wM + tintH[0] * wH + tintG[0]
            g += tintS[1] * wS + tintM[1] * wM + tintH[1] * wH + tintG[1]
            b += tintS[2] * wS + tintM[2] * wM + tintH[2] * wH + tintG[2]
        }

        if (isGlobal) {
            if (a.vignette != 0f) {
                val dx = (x + 0.5f) / p.fullW - 0.5f
                val dy = (gy + 0.5f) / p.fullH - 0.5f
                val d = sqrt(dx * dx + dy * dy) / 0.7071f
                val fall = smoothstep(0.35f, 1f, d)
                val f = 1f + a.vignette / 100f * fall * (if (a.vignette < 0f) 1f else 0.8f)
                r *= f; g *= f; b *= f
            }
            if (a.grain > 0f) {
                val l = (0.2126f * r + 0.7152f * g + 0.0722f * b).coerceIn(0f, 1f)
                val n = (hash(x, gy) - 0.5f) * a.grain / 100f * 0.3f * (1f - abs(2f * l - 1f) * 0.5f)
                r += n; g += n; b += n
            }
        }

        c[0] = r; c[1] = g; c[2] = b
    }

    private fun hash(x: Int, y: Int): Float {
        var h = x * 374761393 + y * 668265263
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h and 0xFFFFFF) / 16777215f
    }
}

internal fun hsvToRgb(h: Float, s: Float, v: Float): FloatArray {
    val hh = ((h % 360f) + 360f) % 360f / 60f
    val c = v * s
    val x = c * (1f - abs(hh % 2f - 1f))
    val m = v - c
    val (r, g, b) = when (hh.toInt()) {
        0 -> Triple(c, x, 0f)
        1 -> Triple(x, c, 0f)
        2 -> Triple(0f, c, x)
        3 -> Triple(0f, x, c)
        4 -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    return floatArrayOf(r + m, g + m, b + m)
}

/**
 * Renders an [EditState]'s tonal side (develop + masks + background removal) for one [Prepared] image.
 * Keep one instance per image; it caches mask weights between renders.
 */
class Renderer(val prep: Prepared, private val subject: SubjectMap? = null) {
    private val maskCache = HashMap<Int, FloatArray>()

    private fun maskWeights(m: Mask): FloatArray {
        val key = m.components.hashCode() * 31 + m.amount.hashCode()
        return maskCache.getOrPut(key) {
            if (maskCache.size >= 6) maskCache.clear()
            MaskEngine.evaluate(m, prep, subject)
        }
    }

    /** Weights of a mask, for overlays in the UI. */
    fun weightsFor(m: Mask): FloatArray = maskWeights(m)

    fun render(state: EditState, out: IntArray, rowFrom: Int = 0, rowTo: Int = prep.h) {
        val p = prep
        val global = CompiledLook(state.look, true)
        val active = state.masks.filter { it.visible && !it.look.isIdentity && it.components.isNotEmpty() }
        val compiled = active.map { CompiledLook(it.look, false) }
        val weights = active.map { maskWeights(it) }
        val cutout = state.removeBackground && subject != null
        val bg = state.backgroundColor

        parallelRows(rowFrom, rowTo) { y ->
            val c = FloatArray(3)
            val t = FloatArray(3)
            val gy = y + p.offsetY
            for (x in 0 until p.w) {
                val i = y * p.w + x
                c[0] = p.r[i]; c[1] = p.g[i]; c[2] = p.b[i]
                global.apply(c, i, x, gy, p)
                for (k in compiled.indices) {
                    val wgt = weights[k][i]
                    if (wgt > 0.002f) {
                        t[0] = c[0]; t[1] = c[1]; t[2] = c[2]
                        compiled[k].apply(t, i, x, gy, p)
                        c[0] += (t[0] - c[0]) * wgt; c[1] += (t[1] - c[1]) * wgt; c[2] += (t[2] - c[2]) * wgt
                    }
                }
                var alpha = (p.argb[i] ushr 24) / 255f
                if (cutout) alpha *= smoothstep(0.35f, 0.65f, subject!!.sample((x + 0.5f) / p.fullW, (gy + 0.5f) / p.fullH))
                var r = c[0].coerceIn(0f, 1f); var g = c[1].coerceIn(0f, 1f); var b = c[2].coerceIn(0f, 1f)
                if (cutout && bg != null) {
                    val br = ((bg shr 16) and 255) / 255f; val bgG = ((bg shr 8) and 255) / 255f; val bb = (bg and 255) / 255f
                    r = br + (r - br) * alpha; g = bgG + (g - bgG) * alpha; b = bb + (b - bb) * alpha
                    alpha = 1f
                }
                out[i] = ((alpha * 255f + 0.5f).toInt() shl 24) or
                    ((r * 255f + 0.5f).toInt() shl 16) or ((g * 255f + 0.5f).toInt() shl 8) or (b * 255f + 0.5f).toInt()
            }
        }
    }
}
