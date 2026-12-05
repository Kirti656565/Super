package com.jinda.photostudio.data

import com.drew.imaging.ImageMetadataReader
import com.drew.metadata.exif.ExifIFD0Directory
import java.awt.RenderingHints
import java.awt.geom.AffineTransform
import java.awt.image.BufferedImage
import java.awt.image.DataBufferInt
import java.io.File
import java.io.OutputStream
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import kotlin.math.max
import kotlin.math.roundToInt

/** Image I/O helpers on top of Java's ImageIO (JPEG, PNG, BMP, GIF, TIFF). */
object Imaging {
    val readable = setOf("jpg", "jpeg", "png", "bmp", "gif", "tif", "tiff", "wbmp")

    /** Decodes [file] (EXIF rotation applied), shrinking so the longest side is at most [maxEdge]. */
    fun read(file: File, maxEdge: Int): BufferedImage? = try {
        val stream = ImageIO.createImageInputStream(file) ?: return null
        stream.use { s ->
            val reader = ImageIO.getImageReaders(s).asSequence().firstOrNull() ?: return null
            try {
                reader.input = s
                val w = reader.getWidth(0); val h = reader.getHeight(0)
                val sub = max(1, max(w, h) / (maxEdge * 2)) // cheap sub-sampling at decode time for huge files
                val param = reader.defaultReadParam
                if (sub > 1) param.setSourceSubsampling(sub, sub, 0, 0)
                var img = toArgb(reader.read(0, param))
                if (max(img.width, img.height) > maxEdge) {
                    val k = maxEdge / max(img.width, img.height).toFloat()
                    img = scaled(img, max(1, (img.width * k).roundToInt()), max(1, (img.height * k).roundToInt()))
                }
                applyOrientation(img, exifOrientation(file))
            } finally { reader.dispose() }
        }
    } catch (e: Throwable) { null }

    private fun exifOrientation(file: File): Int = try {
        ImageMetadataReader.readMetadata(file).getFirstDirectoryOfType(ExifIFD0Directory::class.java)
            ?.getInteger(ExifIFD0Directory.TAG_ORIENTATION) ?: 1
    } catch (e: Throwable) { 1 }

    private fun applyOrientation(img: BufferedImage, o: Int): BufferedImage {
        if (o == 1) return img
        val w = img.width; val h = img.height
        val swap = o in 5..8
        val t = AffineTransform()
        when (o) {
            2 -> { t.scale(-1.0, 1.0); t.translate(-w.toDouble(), 0.0) }
            3 -> { t.translate(w.toDouble(), h.toDouble()); t.rotate(Math.PI) }
            4 -> { t.scale(1.0, -1.0); t.translate(0.0, -h.toDouble()) }
            5 -> { t.rotate(-Math.PI / 2); t.scale(-1.0, 1.0) }
            6 -> { t.translate(h.toDouble(), 0.0); t.rotate(Math.PI / 2) }
            7 -> { t.scale(-1.0, 1.0); t.translate(-h.toDouble(), 0.0); t.translate(0.0, w.toDouble()); t.rotate(3 * Math.PI / 2) }
            8 -> { t.translate(0.0, w.toDouble()); t.rotate(3 * Math.PI / 2) }
        }
        val out = BufferedImage(if (swap) h else w, if (swap) w else h, BufferedImage.TYPE_INT_ARGB)
        val g = out.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
        g.drawImage(img, t, null); g.dispose()
        return out
    }

    fun toArgb(src: BufferedImage): BufferedImage {
        if (src.type == BufferedImage.TYPE_INT_ARGB) return src
        val out = BufferedImage(src.width, src.height, BufferedImage.TYPE_INT_ARGB)
        val g = out.createGraphics(); g.drawImage(src, 0, 0, null); g.dispose()
        return out
    }

    fun newArgb(w: Int, h: Int) = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)

    /** Direct view of the pixel array of a TYPE_INT_ARGB image (non-premultiplied). */
    fun pixels(img: BufferedImage): IntArray =
        (toArgb(img).raster.dataBuffer as DataBufferInt).data

    fun fromPixels(px: IntArray, w: Int, h: Int): BufferedImage {
        val img = newArgb(w, h)
        System.arraycopy(px, 0, (img.raster.dataBuffer as DataBufferInt).data, 0, w * h)
        return img
    }

    fun scaled(src: BufferedImage, w: Int, h: Int): BufferedImage {
        // step down by halves for quality
        var cur = toArgb(src)
        var cw = cur.width; var ch = cur.height
        while (cw / 2 >= w && ch / 2 >= h) { cw /= 2; ch /= 2; cur = draw(cur, cw, ch) }
        return draw(cur, w, h)
    }

    private fun draw(src: BufferedImage, w: Int, h: Int): BufferedImage {
        val out = newArgb(w, h)
        val g = out.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
        g.drawImage(src, 0, 0, w, h, null); g.dispose()
        return out
    }

    fun hasTransparency(img: BufferedImage): Boolean {
        val p = pixels(img)
        var i = 0
        val step = max(1, p.size / 50_000)
        while (i < p.size) { if ((p[i] ushr 24) < 250) return true; i += step }
        return false
    }

    fun writeJpeg(img: BufferedImage, out: OutputStream, quality: Int) {
        val rgb = BufferedImage(img.width, img.height, BufferedImage.TYPE_INT_RGB)
        val g = rgb.createGraphics()
        g.color = java.awt.Color.WHITE; g.fillRect(0, 0, img.width, img.height)
        g.drawImage(img, 0, 0, null); g.dispose()
        val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
        val param = writer.defaultWriteParam.apply {
            compressionMode = ImageWriteParam.MODE_EXPLICIT
            compressionQuality = quality.coerceIn(1, 100) / 100f
        }
        ImageIO.createImageOutputStream(out).use { ios ->
            writer.output = ios
            writer.write(null, IIOImage(rgb, null, null), param)
        }
        writer.dispose()
    }

    fun writePng(img: BufferedImage, out: OutputStream) { ImageIO.write(img, "png", out) }
}
