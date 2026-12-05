package com.jinda.photostudio.render

import com.jinda.photostudio.data.Imaging
import com.jinda.photostudio.engine.*
import java.awt.image.BufferedImage

/** Interactive renderer for the editor canvas. Not thread-safe: call from one coroutine at a time. */
class PreviewEngine(source: BufferedImage, private var subject: SubjectMap?) {
    val w = source.width
    val h = source.height
    private val srcPixels: IntArray = Imaging.pixels(source).copyOf()
    private var retouchKey = 0
    private var working: IntArray = srcPixels
    private var renderer = Renderer(Prepared(w, h, srcPixels), subject)
    private val out = IntArray(w * h)

    fun setSubject(map: SubjectMap?) {
        subject = map
        renderer = Renderer(renderer.prep, subject)
        retouchKey = Int.MIN_VALUE
    }

    /** Re-applies retouching when it changed. Returns true if the underlying pixels changed. */
    fun sync(state: EditState): Boolean {
        val key = state.retouch.hashCode() * 31 + (subject?.let { System.identityHashCode(it) } ?: 0)
        if (key == retouchKey) return false
        retouchKey = key
        working = Retouch.apply(srcPixels, w, h, state.retouch, subject)
        renderer = Renderer(Prepared(w, h, working), subject)
        return true
    }

    fun renderBase(state: EditState): BufferedImage {
        renderer.render(state, out)
        return Imaging.fromPixels(out, w, h)
    }

    fun histogram(): HistogramData = Analysis.histogram(out, step = maxOf(1, out.size / 200_000))
    fun clipping(): BufferedImage = Imaging.fromPixels(Analysis.clippingOverlay(out), w, h)
    fun pixelsForAuto(): IntArray = working
    fun subjectPixels(): IntArray = srcPixels

    /** Red overlay (alpha = mask weight) for the mask-visualisation toggle. */
    fun maskOverlay(mask: Mask): BufferedImage {
        val wts = renderer.weightsFor(mask)
        val px = IntArray(w * h) { i -> ((wts[i].coerceIn(0f, 1f) * 150f).toInt() shl 24) or (255 shl 16) or (40 shl 8) or 40 }
        return Imaging.fromPixels(px, w, h)
    }
}
