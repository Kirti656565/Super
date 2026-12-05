package com.jinda.photostudio.render

import android.graphics.Bitmap
import com.jinda.photostudio.engine.Analysis
import com.jinda.photostudio.engine.EditState
import com.jinda.photostudio.engine.HistogramData
import com.jinda.photostudio.engine.Look
import com.jinda.photostudio.engine.Mask
import com.jinda.photostudio.engine.Prepared
import com.jinda.photostudio.engine.Renderer
import com.jinda.photostudio.engine.Retouch
import com.jinda.photostudio.engine.SubjectMap

/** Interactive renderer for the editor canvas. Not thread-safe: call from one coroutine at a time. */
class PreviewEngine(source: Bitmap, private var subject: SubjectMap?) {
    val w = source.width
    val h = source.height
    private val srcPixels = IntArray(w * h).also { source.getPixels(it, 0, w, 0, 0, w, h) }
    private var retouchKey = 0
    private var working: IntArray = srcPixels
    private var renderer = Renderer(Prepared(w, h, srcPixels), subject)
    private val out = IntArray(w * h)

    fun setSubject(map: SubjectMap?) {
        subject = map
        renderer = Renderer(renderer.prep, subject)
        retouchKey = Int.MIN_VALUE // force rebuild (REMOVE_SUBJECT depends on it)
    }

    /** Re-applies retouching when it changed. Returns true if the underlying pixels changed. */
    fun sync(state: EditState): Boolean {
        val key = state.retouch.hashCode() * 31 + (subject?.hashCode() ?: 0)
        if (key == retouchKey) return false
        retouchKey = key
        working = Retouch.apply(srcPixels, w, h, state.retouch, subject)
        renderer = Renderer(Prepared(w, h, working), subject)
        return true
    }

    fun renderBase(state: EditState): Bitmap {
        renderer.render(state, out)
        return Bitmap.createBitmap(out.copyOf(), w, h, Bitmap.Config.ARGB_8888)
    }

    fun histogram(): HistogramData = Analysis.histogram(out, step = maxOf(1, out.size / 200_000))

    fun clippingBitmap(): Bitmap =
        Bitmap.createBitmap(Analysis.clippingOverlay(out), w, h, Bitmap.Config.ARGB_8888)

    fun autoLook(): Look = Analysis.autoEnhance(working)

    /** Red overlay (alpha = mask weight) for the mask-visualisation toggle. */
    fun maskOverlay(mask: Mask): Bitmap {
        val wts = renderer.weightsFor(mask)
        val px = IntArray(w * h) { i ->
            val a = (wts[i].coerceIn(0f, 1f) * 150f).toInt()
            (a shl 24) or (255 shl 16) or (40 shl 8) or 40
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }
}
