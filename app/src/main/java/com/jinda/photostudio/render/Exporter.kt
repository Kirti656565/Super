package com.jinda.photostudio.render

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.jinda.photostudio.data.ProjectStore
import com.jinda.photostudio.engine.Analysis
import com.jinda.photostudio.engine.EditState
import com.jinda.photostudio.engine.Prepared
import com.jinda.photostudio.engine.Renderer
import com.jinda.photostudio.engine.Retouch
import com.jinda.photostudio.engine.SubjectMap
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

enum class ExportFormat(val label: String, val mime: String, val ext: String) {
    JPG("JPG", "image/jpeg", "jpg"),
    PNG("PNG", "image/png", "png"),
    WEBP("WebP", "image/webp", "webp"),
}

data class ExportOptions(
    val format: ExportFormat = ExportFormat.JPG,
    val quality: Int = 92,
    val maxEdge: Int = 4096,     // longest side of the develop render
    val upscale: Int = 1,        // 1, 2 or 4
)

object Exporter {

    /** Full-resolution render (in horizontal bands so memory stays bounded). Throws OutOfMemoryError if the device can't cope. */
    fun render(ctx: Context, store: ProjectStore, id: String, state: EditState, maxEdge: Int, upscale: Int, onProgress: (Float) -> Unit = {}): Bitmap {
        val src = ProjectStore.decode(store.original(id), maxEdge) ?: error("Could not read the photo")
        val w = src.width; val h = src.height
        var px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        src.recycle()
        val subject: SubjectMap? = store.loadSubject(id)
        px = Retouch.apply(px, w, h, state.retouch, subject)

        val out = IntArray(w * h)
        val maxDim = max(w, h)
        val margin = (maxDim * 0.05f).toInt() + 6
        val bandRows = max(64, 1_500_000 / w)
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
        px = IntArray(0)
        var bmp = Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
        bmp = Compositor.compose(bmp, state, store.dir(id), HashMap())
        onProgress(0.9f)
        if (upscale > 1) bmp = upscale(bmp, upscale)
        onProgress(1f)
        return bmp
    }

    /** Resamples by [factor] (bicubic-quality via Android's filter) and restores edge crispness with an unsharp mask. Not generative. */
    private fun upscale(src: Bitmap, factor: Int): Bitmap {
        val limit = 8192
        val s = minOf(factor.toFloat(), limit / max(src.width, src.height).toFloat())
        if (s <= 1.01f) return src
        var cur = src
        var scale = s
        while (scale > 1.01f) {                 // step by at most 2x for a cleaner result
            val step = minOf(2f, scale)
            cur = Bitmap.createScaledBitmap(cur, (cur.width * step).roundToInt(), (cur.height * step).roundToInt(), true)
            scale /= step
        }
        val px = IntArray(cur.width * cur.height)
        cur.getPixels(px, 0, cur.width, 0, 0, cur.width, cur.height)
        val sharp = Analysis.unsharp(px, cur.width, cur.height, 0.6f, 2)
        return Bitmap.createBitmap(sharp, cur.width, cur.height, Bitmap.Config.ARGB_8888)
    }

    fun hasTransparency(state: EditState) = state.removeBackground && state.backgroundColor == null

    fun saveToGallery(ctx: Context, bmp: Bitmap, opt: ExportOptions): Uri? {
        val fmt = if (bmp.hasAlpha() && opt.format == ExportFormat.JPG) ExportFormat.PNG else opt.format
        val name = "JINDA_" + System.currentTimeMillis() + "." + fmt.ext
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, fmt.mime)
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/JINDA Photo Studio")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val resolver = ctx.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        resolver.openOutputStream(uri)?.use { compress(bmp, fmt, opt.quality, it) } ?: return null
        values.clear(); values.put(MediaStore.Images.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        return uri
    }

    fun writeForShare(ctx: Context, bmp: Bitmap, opt: ExportOptions): Uri {
        val fmt = if (bmp.hasAlpha() && opt.format == ExportFormat.JPG) ExportFormat.PNG else opt.format
        val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val f = File(dir, "JINDA_" + System.currentTimeMillis() + "." + fmt.ext)
        f.outputStream().use { compress(bmp, fmt, opt.quality, it) }
        return FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
    }

    private fun compress(bmp: Bitmap, fmt: ExportFormat, q: Int, out: java.io.OutputStream) {
        val f = when (fmt) {
            ExportFormat.JPG -> Bitmap.CompressFormat.JPEG
            ExportFormat.PNG -> Bitmap.CompressFormat.PNG
            ExportFormat.WEBP -> if (q >= 100) Bitmap.CompressFormat.WEBP_LOSSLESS else Bitmap.CompressFormat.WEBP_LOSSY
        }
        bmp.compress(f, q, out)
    }
}
