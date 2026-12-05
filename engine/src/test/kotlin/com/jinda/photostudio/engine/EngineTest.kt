package com.jinda.photostudio.engine

import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EngineTest {
    private val w = 64
    private val h = 48

    private fun gradient(): IntArray = IntArray(w * h) { i ->
        val x = i % w; val y = i / w
        val v = (x * 255 / (w - 1))
        (255 shl 24) or (v shl 16) or ((y * 255 / (h - 1)) shl 8) or 120
    }

    private fun render(state: EditState, src: IntArray = gradient(), subject: SubjectMap? = null): IntArray {
        val out = IntArray(w * h)
        Renderer(Prepared(w, h, src), subject).render(state, out)
        return out
    }

    private fun meanLum(a: IntArray) = a.map { (((it shr 16) and 255) + ((it shr 8) and 255) + (it and 255)) / 3.0 }.average()

    @Test fun identityKeepsPixels() {
        val src = gradient()
        val out = render(EditState(), src)
        for (i in src.indices) assertTrue(abs(((src[i] shr 16) and 255) - ((out[i] shr 16) and 255)) <= 1, "pixel $i")
    }

    @Test fun exposureBrightens() {
        val base = meanLum(render(EditState()))
        val up = meanLum(render(EditState(look = Look(Adj(exposure = 1f)))))
        val down = meanLum(render(EditState(look = Look(Adj(exposure = -1f)))))
        assertTrue(up > base && down < base)
    }

    @Test fun saturationMinusHundredIsGrey() {
        val out = render(EditState(look = Look(Adj(saturation = -100f))))
        for (p in out) {
            val r = (p shr 16) and 255; val g = (p shr 8) and 255; val b = p and 255
            assertTrue(abs(r - g) <= 2 && abs(g - b) <= 2)
        }
    }

    @Test fun curveLutIsMonotoneAndHitsEnds() {
        val lut = Curves.lut(listOf(Pt(0f, 0f), Pt(0.25f, 0.4f), Pt(0.75f, 0.7f), Pt(1f, 1f)))
        for (i in 1 until lut.size) assertTrue(lut[i] >= lut[i - 1] - 1e-5f)
        assertEquals(0f, lut[0], 1e-4f); assertEquals(1f, lut[255], 1e-4f)
    }

    @Test fun linearMaskOnlyAffectsOneSide() {
        val mask = Mask("m", "Grad", listOf(MaskComponent("c", LinearShape(0f, 0f, 0.5f, 0f))),
            look = Look(Adj(exposure = -2f)))
        val base = render(EditState())
        val out = render(EditState(masks = listOf(mask)))
        val left = (0 until h).sumOf { y -> (base[y * w + 2] and 255) - (out[y * w + 2] and 255) }
        val right = (0 until h).sumOf { y -> abs((base[y * w + w - 3] and 255) - (out[y * w + w - 3] and 255)) }
        assertTrue(left > 0, "left should be darker"); assertEquals(0, right)
    }

    @Test fun maskOpsCombine() {
        val p = Prepared(w, h, gradient())
        val add = Mask("m", "m", listOf(
            MaskComponent("a", LuminanceShape(0f, 1f, 0.001f)),
            MaskComponent("b", RadialShape(0.5f, 0.5f, 0.2f, 0.2f, feather = 0f), MaskOp.SUBTRACT)))
        val wts = MaskEngine.evaluate(add, p, null)
        assertTrue(wts[(h / 2) * w + w / 2] < 0.05f, "hole in the centre")
        assertTrue(wts[2 * w + 2] > 0.9f, "full outside")
        val inter = Mask("m", "m", listOf(
            MaskComponent("a", LuminanceShape(0f, 1f, 0.001f)),
            MaskComponent("b", RadialShape(0.5f, 0.5f, 0.2f, 0.2f, feather = 0f), MaskOp.INTERSECT)))
        val w2 = MaskEngine.evaluate(inter, p, null)
        assertTrue(w2[(h / 2) * w + w / 2] > 0.9f && w2[2 * w + 2] < 0.05f)
    }

    @Test fun brushMaskPaintsAndErases() {
        val p = Prepared(w, h, gradient())
        val paint = BrushStroke(listOf(Pt(0.5f, 0.5f)), size = 0.3f, feather = 0f)
        val erase = BrushStroke(listOf(Pt(0.5f, 0.5f)), size = 0.1f, feather = 0f, erase = true)
        val a = MaskEngine.shape(BrushShape(listOf(paint)), p, null)
        val b = MaskEngine.shape(BrushShape(listOf(paint, erase)), p, null)
        val c = (h / 2) * w + w / 2
        assertTrue(a[c] > 0.9f && b[c] < 0.1f)
    }

    @Test fun subjectMaskAndBackgroundRemoval() {
        val data = FloatArray(w * h) { if (it % w < w / 2) 1f else 0f }
        val subject = SubjectMap(w, h, data)
        val out = render(EditState(removeBackground = true), subject = subject)
        assertEquals(255, out[5] ushr 24); assertEquals(0, out[w - 5] ushr 24)
        val filled = render(EditState(removeBackground = true, backgroundColor = 0xFF00FF00.toInt()), subject = subject)
        assertEquals(0xFF00FF00.toInt(), filled[w - 5])
    }

    @Test fun inpaintFillsHole() {
        val px = IntArray(w * h) { 0xFF336699.toInt() }
        val mask = BooleanArray(w * h)
        for (y in 20..26) for (x in 30..36) { mask[y * w + x] = true; px[y * w + x] = 0xFFFF0000.toInt() }
        Inpaint.fill(px, w, h, mask)
        val v = px[23 * w + 33]
        assertTrue(abs(((v shr 16) and 255) - 0x33) <= 2 && abs(((v shr 8) and 255) - 0x66) <= 2 && abs((v and 255) - 0x99) <= 2, "filled=${v.toUInt().toString(16)}")
    }

    @Test fun cloneCopiesFromOffset() {
        val src = IntArray(w * h) { if (it % w < 32) 0xFFFF0000.toInt() else 0xFF0000FF.toInt() }
        val out = Retouch.apply(src, w, h, listOf(RetouchOp(RetouchKind.CLONE, listOf(Pt(0.8f, 0.5f)), 0.1f, srcDx = -0.5f, srcDy = 0f)), null)
        assertEquals(0xFFFF0000.toInt(), out[(h / 2) * w + (0.8f * w).toInt()])
    }

    @Test fun bandedRenderMatchesFullRender() {
        val src = gradient()
        val state = EditState(
            look = Look(Adj(contrast = 20f, vignette = -40f, grain = 20f, clarity = 30f)),
            masks = listOf(Mask("m", "m", listOf(MaskComponent("c", LinearShape(0f, 0.2f, 0f, 0.9f))), Look(Adj(exposure = 1f)))),
        )
        val full = render(state, src)
        val y0 = 10; val y1 = 30; val margin = 8
        val from = y0 - margin; val to = y1 + margin
        val band = src.copyOfRange(from * w, to * w)
        val bandOut = IntArray(w * (to - from))
        Renderer(Prepared(w, to - from, band, fullH = h, offsetY = from, fullW = w)).render(state, bandOut, margin, margin + (y1 - y0))
        var worst = 0
        for (y in y0 until y1) for (x in 0 until w) {
            val a = full[y * w + x]; val b = bandOut[(y - from) * w + x]
            worst = maxOf(worst, abs(((a shr 16) and 255) - ((b shr 16) and 255)))
        }
        assertTrue(worst <= 6, "band seam too visible: $worst")
    }

    @Test fun autoEnhanceBrightensDarkImages() {
        val dark = IntArray(w * h) { (255 shl 24) or (0x30 shl 16) or (0x30 shl 8) or 0x30 }
        assertTrue(Analysis.autoEnhance(dark).adj.exposure > 0.3f)
    }

    @Test fun stateSurvivesJson() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
        val s = EditState(
            look = Look(Adj(exposure = 0.5f), ToneCurves(rgb = listOf(Pt(0f, 0f), Pt(0.5f, 0.6f), Pt(1f, 1f)))),
            masks = listOf(Mask("m", "Sky", listOf(MaskComponent("a", SkyShape), MaskComponent("b", BrushShape(listOf(BrushStroke(listOf(Pt(0.1f, 0.2f))))), MaskOp.SUBTRACT)))),
            retouch = listOf(RetouchOp(RetouchKind.CLONE, listOf(Pt(0.1f, 0.1f)), srcDx = 0.2f)),
            layers = listOf(TextLayer("t", "Hi"), DoodleLayer("d", listOf(DoodleStroke(listOf(Pt(0f, 0f))))), ImageLayer("i", "a.jpg")),
            frame = Frame(FrameStyle.POLAROID),
            backgroundColor = 0xFF123456.toInt(),
        )
        val text = json.encodeToString(s)
        assertEquals(s, json.decodeFromString<EditState>(text))
    }
}

class SubjectGuessTest {
    @Test fun findsRedDiscOnGreen() {
        val w = 120; val h = 90
        val px = IntArray(w * h) { i ->
            val x = i % w; val y = i / w
            val inside = (x - 60) * (x - 60) + (y - 45) * (y - 45) < 25 * 25
            if (inside) 0xFFD02020.toInt() else 0xFF2E8B57.toInt()
        }
        val m = SubjectGuess.estimate(px, w, h)!!
        assertTrue(m.sample(0.5f, 0.5f) > 0.9f, "centre should be subject")
        assertTrue(m.sample(0.05f, 0.05f) < 0.1f, "corner should be background")
        assertTrue(m.sample(0.95f, 0.9f) < 0.1f)
    }
}
