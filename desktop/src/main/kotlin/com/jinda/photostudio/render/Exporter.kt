package com.jinda.photostudio.render

import com.jinda.photostudio.data.Imaging
import com.jinda.photostudio.data.ProjectStore
import com.jinda.photostudio.engine.*
import java.awt.image.BufferedImage
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

enum class ExportFormat(val label: String, val ext: String) {
    JPG("JPG", "jpg"),
    PNG("PNG", "png"),
}

data class ExportOptions(
    val format: ExportFormat = ExportFormat.JPG,
    val quality: Int = 92,
    val maxEdge: Int = 4096,
    val upscale: Int = 1,
)

object Exporter {

    /** Full-resolution render, processed in horizontal bands so memory stays bounded. */
    fun render(store: ProjectStore, id: String, state: EditState, maxEdge: Int, upscale: Int, onProgress: (Float) -> Unit = {}): BufferedImage {
        val src = Imaging.read(store.original(id), maxEdge) ?: error("Could not read the photo")
        val w = src.width; val h = src.height
        var px = Imaging.pixels(src).copyOf()
        val subject = store.loadSubject(id)
        px = Retouch.apply(px, w, h, state.retouch, subject)

        val out = IntArray(w * h)
        val margin = (max(w, h) * 0.05f).toInt() + 6
        val bandRows = max(64, 2_000_000 / w)
        var y = 0
        while (y < h) {
            val y1 = minOf(h, y + bandRows)
            val from = max(0, y - margin); val to = minOf(h, y1 + margin)
            val band = px.copyOfRange(from * w, to * w)
            val bandOut = IntArray(band.size)
            val prep = Prepared(w, to - from, band, fullH = h, offsetY = from, fullW = w)
            Renderer(prep, subject).render(state, bandOut, y - from, y1 - from)
            System.arraycopy(bandOut, (y - from) * w, out, y * w, (y1 - y) * w)
            y = y1
            onProgress(y / h.toFloat() * 0.8f)
        }
        var img = Imaging.fromPixels(out, w, h)
        img = Compositor.compose(img, state, store.dir(id), HashMap())
        onProgress(0.9f)
        if (upscale > 1) img = upscale(img, upscale)
        onProgress(1f)
        return img
    }

    /** Resamples by [factor] and restores edge crispness with an unsharp mask. Not generative. */
    private fun upscale(src: BufferedImage, factor: Int): BufferedImage {
        val s = minOf(factor.toFloat(), 8192f / max(src.width, src.height))
        if (s <= 1.01f) return src
        val big = Imaging.scaled(src, (src.width * s).roundToInt(), (src.height * s).roundToInt())
        val sharp = Analysis.unsharp(Imaging.pixels(big), big.width, big.height, 0.6f, 2)
        return Imaging.fromPixels(sharp, big.width, big.height)
    }

    fun write(img: BufferedImage, file: File, opt: ExportOptions) {
        val png = opt.format == ExportFormat.PNG || Imaging.hasTransparency(img)
        val target = if (png && file.extension.lowercase() != "png") File(file.parentFile, file.nameWithoutExtension + ".png") else file
        target.outputStream().buffered().use { if (png) Imaging.writePng(img, it) else Imaging.writeJpeg(img, it, opt.quality) }
    }

    fun defaultName(opt: ExportOptions) = "JINDA_" + System.currentTimeMillis() + "." + opt.format.ext
}
