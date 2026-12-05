package com.jinda.photostudio.render

import com.jinda.photostudio.data.Imaging
import com.jinda.photostudio.engine.*
import java.awt.AlphaComposite
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.geom.AffineTransform
import java.awt.geom.Ellipse2D
import java.awt.geom.Path2D
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import java.io.File
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Everything after the tonal render: geometry, layers (text, stickers, doodles, photos) and frames. */
object Compositor {

    private fun hq(g: Graphics2D) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
    }

    // ───────────────────────── geometry ─────────────────────────

    fun applyGeometry(src: BufferedImage, g: Geometry): BufferedImage {
        if (g.isIdentity) return src
        var cur = Imaging.toArgb(src)

        // 1. quarter turns + flips
        val turns = ((g.rot90 % 4) + 4) % 4
        if (turns != 0 || g.flipH || g.flipV) {
            val w = cur.width; val h = cur.height
            val swap = turns % 2 == 1
            val out = Imaging.newArgb(if (swap) h else w, if (swap) w else h)
            val gr = out.createGraphics(); hq(gr)
            val t = AffineTransform()
            t.translate(out.width / 2.0, out.height / 2.0)
            t.scale(if (g.flipH) -1.0 else 1.0, if (g.flipV) -1.0 else 1.0)
            t.rotate(Math.toRadians(turns * 90.0))
            t.translate(-w / 2.0, -h / 2.0)
            gr.drawImage(cur, t, null); gr.dispose()
            cur = out
        }

        // 2. keystone + straighten in a single resample
        if (g.straighten != 0f || g.vertical != 0f || g.horizontal != 0f) {
            val w = cur.width.toDouble(); val h = cur.height.toDouble()
            var m = Mat3.identity
            if (g.vertical != 0f || g.horizontal != 0f) {
                val kv = g.vertical / 100.0 * 0.14 * w
                val kh = g.horizontal / 100.0 * 0.14 * h
                val src4 = doubleArrayOf(0.0, 0.0, w, 0.0, w, h, 0.0, h)
                val dst4 = doubleArrayOf(kv, kh, w - kv, -kh, w + kv, h + kh, -kv, h - kh)
                val zoom = 1.0 + 0.16 * (abs(g.vertical) + abs(g.horizontal)) / 100.0
                m = Mat3.mul(Mat3.about(Mat3.scale(zoom), w / 2, h / 2), Mat3.polyToPoly(src4, dst4))
            }
            if (g.straighten != 0f) {
                val rad = Math.toRadians(abs(g.straighten).toDouble())
                val zoom = cos(rad) + sin(rad) * max(w / h, h / w)
                val r = Mat3.about(Mat3.mul(Mat3.scale(zoom), Mat3.rotate(g.straighten.toDouble())), w / 2, h / 2)
                m = Mat3.mul(r, m)
            }
            cur = Warp.apply(cur, m)
        }

        // 3. crop
        val l = (g.cropL * cur.width).roundToInt().coerceIn(0, cur.width - 2)
        val t = (g.cropT * cur.height).roundToInt().coerceIn(0, cur.height - 2)
        val r = (g.cropR * cur.width).roundToInt().coerceIn(l + 1, cur.width)
        val b = (g.cropB * cur.height).roundToInt().coerceIn(t + 1, cur.height)
        if (l != 0 || t != 0 || r != cur.width || b != cur.height) {
            val out = Imaging.newArgb(r - l, b - t)
            val gr = out.createGraphics(); gr.drawImage(cur, -l, -t, null); gr.dispose()
            cur = out
        }
        return cur
    }

    // ───────────────────────── layers & frame ─────────────────────────

    fun compose(base: BufferedImage, state: EditState, projectDir: File?, images: MutableMap<String, BufferedImage>): BufferedImage {
        val geo = applyGeometry(base, state.geometry)
        val visible = state.layers.filter { it.visible }
        val framed = state.frame.style != FrameStyle.NONE
        if (visible.isEmpty() && !framed) return geo
        val canvas = Imaging.newArgb(geo.width, geo.height)
        run { val g = canvas.createGraphics(); g.drawImage(geo, 0, 0, null); g.dispose() }
        for (layer in visible) drawLayer(canvas, layer, projectDir, images)
        return if (framed) applyFrame(canvas, state.frame) else canvas
    }

    private fun drawLayer(canvas: BufferedImage, layer: Layer, dir: File?, images: MutableMap<String, BufferedImage>) {
        val w = canvas.width; val h = canvas.height
        val opacity = layer.opacity.coerceIn(0f, 1f)
        if (layer.blend == BlendKind.NORMAL) {
            val g = canvas.createGraphics(); hq(g)
            g.composite = AlphaComposite.getInstance(AlphaComposite.SRC_OVER, opacity)
            drawContent(g, layer, w, h, dir, images)
            g.dispose()
        } else {
            val tmp = Imaging.newArgb(w, h)
            val g = tmp.createGraphics(); hq(g)
            drawContent(g, layer, w, h, dir, images)
            g.dispose()
            blend(Imaging.pixels(canvas), Imaging.pixels(tmp), layer.blend, opacity)
        }
    }

    private fun blend(base: IntArray, top: IntArray, mode: BlendKind, opacity: Float) {
        fun f(b: Float, s: Float): Float = when (mode) {
            BlendKind.MULTIPLY -> b * s
            BlendKind.SCREEN -> 1f - (1f - b) * (1f - s)
            BlendKind.OVERLAY -> if (b < 0.5f) 2f * b * s else 1f - 2f * (1f - b) * (1f - s)
            BlendKind.DARKEN -> min(b, s)
            BlendKind.LIGHTEN -> max(b, s)
            BlendKind.ADD -> min(1f, b + s)
            BlendKind.DIFFERENCE -> abs(b - s)
            BlendKind.NORMAL -> s
        }
        for (i in base.indices) {
            val t = top[i]
            val sa = (t ushr 24) / 255f * opacity
            if (sa <= 0f) continue
            val p = base[i]
            val ba = (p ushr 24) / 255f
            var out = 0
            for (sh in intArrayOf(16, 8, 0)) {
                val b = ((p shr sh) and 255) / 255f; val s = ((t shr sh) and 255) / 255f
                val c = b * (1f - sa) + f(b, s) * sa
                out = out or ((c * 255f + 0.5f).toInt().coerceIn(0, 255) shl sh)
            }
            val oa = (ba + sa - ba * sa)
            base[i] = ((oa * 255f + 0.5f).toInt().coerceIn(0, 255) shl 24) or out
        }
    }

    private fun drawContent(g: Graphics2D, layer: Layer, w: Int, h: Int, dir: File?, images: MutableMap<String, BufferedImage>) {
        when (layer) {
            is TextLayer -> {
                val size = layer.size * h
                val font = Font("Segoe UI", if (layer.bold) Font.BOLD else Font.PLAIN, 12).deriveFont(size)
                g.font = font
                val fm = g.fontMetrics
                val lines = layer.text.lines()
                val total = fm.height * lines.size
                val old = g.transform
                g.rotate(Math.toRadians(layer.rotation.toDouble()), (layer.x * w).toDouble(), (layer.y * h).toDouble())
                var y = layer.y * h - total / 2f + fm.ascent
                for (line in lines) {
                    val x = layer.x * w - fm.stringWidth(line) / 2f
                    g.color = Color(0, 0, 0, 110); g.drawString(line, x + size * 0.04f, y + size * 0.04f)
                    g.color = Color(layer.color, true); g.drawString(line, x, y)
                    y += fm.height
                }
                g.transform = old
            }
            is StickerLayer -> {
                val old = g.transform
                g.translate((layer.x * w).toDouble(), (layer.y * h).toDouble())
                g.rotate(Math.toRadians(layer.rotation.toDouble()))
                val s = layer.size * h.toDouble()
                g.scale(s, s)
                val shape = StickerShapes.shape(layer.emoji)
                g.color = Color(layer.color, true); g.fill(shape)
                g.color = Color(0, 0, 0, 70); g.stroke = BasicStroke(0.018f); g.draw(shape)
                g.transform = old
            }
            is DoodleLayer -> for (s in layer.strokes) {
                if (s.points.isEmpty()) continue
                val width = s.width * h * (if (s.highlighter) 3f else 1f)
                val c = Color(s.color, true)
                g.color = if (s.highlighter) Color(c.red, c.green, c.blue, (c.alpha * 0.45f).toInt()) else c
                g.stroke = BasicStroke(width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
                if (s.points.size == 1) {
                    val p = s.points[0]
                    g.fill(Ellipse2D.Double(p.x * w - width / 2.0, p.y * h - width / 2.0, width.toDouble(), width.toDouble()))
                } else {
                    val path = Path2D.Double()
                    path.moveTo(s.points[0].x * w.toDouble(), s.points[0].y * h.toDouble())
                    for (i in 1 until s.points.size) path.lineTo(s.points[i].x * w.toDouble(), s.points[i].y * h.toDouble())
                    g.draw(path)
                }
            }
            is ImageLayer -> {
                val img = images.getOrPut(layer.file) { dir?.let { Imaging.read(File(it, layer.file), 2048) } ?: return }
                val cover = max(w / img.width.toDouble(), h / img.height.toDouble()) * layer.scale
                val t = AffineTransform()
                t.translate(layer.x * w.toDouble(), layer.y * h.toDouble())
                t.rotate(Math.toRadians(layer.rotation.toDouble()))
                t.scale(cover, cover)
                t.translate(-img.width / 2.0, -img.height / 2.0)
                g.drawImage(img, t, null)
            }
        }
    }

    // ───────────────────────── frames ─────────────────────────

    fun applyFrame(src: BufferedImage, f: Frame): BufferedImage {
        val t = (f.thickness * min(src.width, src.height)).roundToInt().coerceAtLeast(1)
        return when (f.style) {
            FrameStyle.NONE -> src
            FrameStyle.SOLID -> border(src, t, t, t, t, f.color)
            FrameStyle.POLAROID -> border(src, t, t, t, t * 4, f.color)
            FrameStyle.FILM -> film(src, t * 2)
            FrameStyle.ROUNDED -> {
                val out = Imaging.newArgb(src.width, src.height)
                val g = out.createGraphics(); hq(g)
                g.fill(RoundRectangle2D.Double(0.0, 0.0, src.width.toDouble(), src.height.toDouble(), t * 4.0, t * 4.0))
                g.composite = AlphaComposite.SrcIn
                g.drawImage(src, 0, 0, null); g.dispose()
                out
            }
        }
    }

    private fun border(src: BufferedImage, l: Int, tp: Int, r: Int, b: Int, color: Int): BufferedImage {
        val out = Imaging.newArgb(src.width + l + r, src.height + tp + b)
        val g = out.createGraphics()
        g.color = Color(color, true); g.fillRect(0, 0, out.width, out.height)
        g.drawImage(src, l, tp, null); g.dispose()
        return out
    }

    private fun film(src: BufferedImage, band: Int): BufferedImage {
        val out = border(src, 0, band, 0, band, 0xFF000000.toInt())
        val g = out.createGraphics(); hq(g)
        g.color = Color(0xF5F0E0)
        val hole = band * 0.42; val step = hole * 2.1
        var x = step / 2
        while (x < out.width - hole) {
            g.fill(RoundRectangle2D.Double(x, band * 0.28, hole, hole * 0.75, hole * 0.2, hole * 0.2))
            g.fill(RoundRectangle2D.Double(x, out.height - band * 0.28 - hole * 0.75, hole, hole * 0.75, hole * 0.2, hole * 0.2))
            x += step
        }
        g.dispose()
        return out
    }
}
