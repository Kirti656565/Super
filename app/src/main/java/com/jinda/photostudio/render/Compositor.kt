package com.jinda.photostudio.render

import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Typeface
import com.jinda.photostudio.data.ProjectStore
import com.jinda.photostudio.engine.BlendKind
import com.jinda.photostudio.engine.DoodleLayer
import com.jinda.photostudio.engine.EditState
import com.jinda.photostudio.engine.Frame
import com.jinda.photostudio.engine.FrameStyle
import com.jinda.photostudio.engine.Geometry
import com.jinda.photostudio.engine.ImageLayer
import com.jinda.photostudio.engine.Layer
import com.jinda.photostudio.engine.StickerLayer
import com.jinda.photostudio.engine.TextLayer
import java.io.File
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Everything after the tonal render: geometry, layers (text, stickers, doodles, photos) and frames. */
object Compositor {

    // ───────────────────────── geometry ─────────────────────────

    fun applyGeometry(src: Bitmap, g: Geometry): Bitmap {
        if (g.isIdentity) return src
        var cur = src
        // 1. quarter turns + flips
        if (g.rot90 % 4 != 0 || g.flipH || g.flipV) {
            val m = Matrix()
            m.postRotate(((g.rot90 % 4 + 4) % 4) * 90f, cur.width / 2f, cur.height / 2f)
            val turned = Bitmap.createBitmap(cur, 0, 0, cur.width, cur.height, m, true)
            val f = Matrix()
            f.postScale(if (g.flipH) -1f else 1f, if (g.flipV) -1f else 1f, turned.width / 2f, turned.height / 2f)
            cur = if (g.flipH || g.flipV) Bitmap.createBitmap(turned, 0, 0, turned.width, turned.height, f, true) else turned
        }
        // 2. straighten + keystone in a single draw
        if (g.straighten != 0f || g.vertical != 0f || g.horizontal != 0f) {
            val w = cur.width.toFloat(); val h = cur.height.toFloat()
            val out = Bitmap.createBitmap(cur.width, cur.height, Bitmap.Config.ARGB_8888)
            val m = Matrix()
            if (g.vertical != 0f || g.horizontal != 0f) {
                val kv = g.vertical / 100f * 0.14f * w
                val kh = g.horizontal / 100f * 0.14f * h
                val srcPts = floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h)
                // top edge shifts by kv, left/right edges by kh
                val dstPts = floatArrayOf(kv, kh, w - kv, -kh, w + kv, h + kh, -kv, h - kh)
                m.setPolyToPoly(srcPts, 0, dstPts, 0, 4)
                val zoom = 1f + 0.16f * (abs(g.vertical) + abs(g.horizontal)) / 100f
                m.postScale(zoom, zoom, w / 2f, h / 2f)
            }
            if (g.straighten != 0f) {
                val rad = Math.toRadians(abs(g.straighten).toDouble())
                val zoom = (cos(rad) + sin(rad) * max(w / h, h / w)).toFloat()
                m.postRotate(g.straighten, w / 2f, h / 2f)
                m.postScale(zoom, zoom, w / 2f, h / 2f)
            }
            Canvas(out).drawBitmap(cur, m, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
            cur = out
        }
        // 3. crop
        val l = (g.cropL * cur.width).roundToInt().coerceIn(0, cur.width - 2)
        val t = (g.cropT * cur.height).roundToInt().coerceIn(0, cur.height - 2)
        val r = (g.cropR * cur.width).roundToInt().coerceIn(l + 1, cur.width)
        val b = (g.cropB * cur.height).roundToInt().coerceIn(t + 1, cur.height)
        if (l != 0 || t != 0 || r != cur.width || b != cur.height) cur = Bitmap.createBitmap(cur, l, t, r - l, b - t)
        return cur
    }

    // ───────────────────────── layers & frame ─────────────────────────

    fun compose(base: Bitmap, state: EditState, projectDir: File?, images: MutableMap<String, Bitmap>): Bitmap {
        val geo = applyGeometry(base, state.geometry)
        val visible = state.layers.filter { it.visible }
        val framed = state.frame.style != FrameStyle.NONE
        if (visible.isEmpty() && !framed) return geo
        val canvasBmp = geo.copy(Bitmap.Config.ARGB_8888, true)
        val c = Canvas(canvasBmp)
        for (layer in visible) drawLayer(c, layer, canvasBmp.width, canvasBmp.height, projectDir, images)
        return if (framed) applyFrame(canvasBmp, state.frame) else canvasBmp
    }

    private fun blendOf(k: BlendKind): BlendMode = when (k) {
        BlendKind.NORMAL -> BlendMode.SRC_OVER
        BlendKind.MULTIPLY -> BlendMode.MULTIPLY
        BlendKind.SCREEN -> BlendMode.SCREEN
        BlendKind.OVERLAY -> BlendMode.OVERLAY
        BlendKind.DARKEN -> BlendMode.DARKEN
        BlendKind.LIGHTEN -> BlendMode.LIGHTEN
        BlendKind.ADD -> BlendMode.PLUS
        BlendKind.DIFFERENCE -> BlendMode.DIFFERENCE
    }

    private fun drawLayer(c: Canvas, layer: Layer, w: Int, h: Int, dir: File?, images: MutableMap<String, Bitmap>) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            alpha = (layer.opacity.coerceIn(0f, 1f) * 255).roundToInt()
            blendMode = blendOf(layer.blend)
        }
        when (layer) {
            is TextLayer -> {
                paint.color = layer.color
                paint.alpha = (layer.opacity.coerceIn(0f, 1f) * 255).roundToInt()
                paint.textSize = layer.size * h
                paint.textAlign = Paint.Align.CENTER
                paint.typeface = if (layer.bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                paint.setShadowLayer(paint.textSize * 0.06f, 0f, paint.textSize * 0.03f, 0x88000000.toInt())
                c.save()
                c.rotate(layer.rotation, layer.x * w, layer.y * h)
                var y = layer.y * h - (layer.text.lines().size - 1) * paint.textSize * 0.55f
                for (line in layer.text.lines()) { c.drawText(line, layer.x * w, y + paint.textSize * 0.35f, paint); y += paint.textSize * 1.1f }
                c.restore()
            }
            is StickerLayer -> {
                paint.textSize = layer.size * h
                paint.textAlign = Paint.Align.CENTER
                c.save()
                c.rotate(layer.rotation, layer.x * w, layer.y * h)
                c.drawText(layer.emoji, layer.x * w, layer.y * h + paint.textSize * 0.35f, paint)
                c.restore()
            }
            is DoodleLayer -> {
                for (s in layer.strokes) {
                    if (s.points.isEmpty()) continue
                    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
                        strokeWidth = s.width * h * (if (s.highlighter) 3f else 1f)
                        color = s.color
                        alpha = ((if (s.highlighter) 0.45f else 1f) * layer.opacity * 255).roundToInt()
                        blendMode = blendOf(layer.blend)
                    }
                    if (s.points.size == 1) {
                        p.style = Paint.Style.FILL
                        c.drawCircle(s.points[0].x * w, s.points[0].y * h, p.strokeWidth / 2f, p)
                    } else {
                        val path = Path()
                        path.moveTo(s.points[0].x * w, s.points[0].y * h)
                        for (i in 1 until s.points.size) path.lineTo(s.points[i].x * w, s.points[i].y * h)
                        c.drawPath(path, p)
                    }
                }
            }
            is ImageLayer -> {
                val bmp = images.getOrPut(layer.file) {
                    (dir?.let { ProjectStore.decode(File(it, layer.file), 2048) }) ?: return
                }
                val cover = max(w / bmp.width.toFloat(), h / bmp.height.toFloat()) * layer.scale
                val m = Matrix()
                m.postTranslate(-bmp.width / 2f, -bmp.height / 2f)
                m.postScale(cover, cover)
                m.postRotate(layer.rotation)
                m.postTranslate(layer.x * w, layer.y * h)
                c.drawBitmap(bmp, m, paint)
            }
        }
    }

    // ───────────────────────── frames ─────────────────────────

    fun applyFrame(src: Bitmap, f: Frame): Bitmap {
        val t = (f.thickness * min(src.width, src.height)).roundToInt().coerceAtLeast(1)
        return when (f.style) {
            FrameStyle.NONE -> src
            FrameStyle.SOLID -> border(src, t, t, t, t, f.color)
            FrameStyle.POLAROID -> border(src, t, t, t, t * 4, f.color)
            FrameStyle.FILM -> film(src, t * 2)
            FrameStyle.ROUNDED -> {
                val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
                val c = Canvas(out)
                val p = Paint(Paint.ANTI_ALIAS_FLAG)
                val r = t * 2f
                c.drawRoundRect(RectF(0f, 0f, src.width.toFloat(), src.height.toFloat()), r, r, p)
                p.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
                c.drawBitmap(src, 0f, 0f, p)
                out
            }
        }
    }

    private fun border(src: Bitmap, l: Int, tp: Int, r: Int, b: Int, color: Int): Bitmap {
        val out = Bitmap.createBitmap(src.width + l + r, src.height + tp + b, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(color)
        c.drawBitmap(src, l.toFloat(), tp.toFloat(), null)
        return out
    }

    private fun film(src: Bitmap, band: Int): Bitmap {
        val out = border(src, 0, band, 0, band, Color.BLACK)
        val c = Canvas(out)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF5F0E0.toInt() }
        val hole = band * 0.42f
        val step = hole * 2.1f
        var x = step / 2f
        while (x < out.width - hole) {
            c.drawRoundRect(RectF(x, band * 0.28f, x + hole, band * 0.28f + hole * 0.75f), hole * 0.18f, hole * 0.18f, p)
            c.drawRoundRect(RectF(x, out.height - band * 0.28f - hole * 0.75f, x + hole, out.height - band * 0.28f), hole * 0.18f, hole * 0.18f, p)
            x += step
        }
        return out
    }
}
