package com.jinda.photostudio.render

import java.awt.BasicStroke
import java.awt.Shape
import java.awt.geom.Area
import java.awt.geom.Ellipse2D
import java.awt.geom.Line2D
import java.awt.geom.Path2D
import java.awt.geom.RoundRectangle2D
import java.awt.geom.AffineTransform
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Colourful vector stickers (Java2D can't draw colour emoji). All shapes live in the unit box -0.5..0.5. */
object StickerShapes {
    fun shape(key: String): Shape = when (key) {
        "heart" -> Path2D.Double().apply {
            moveTo(0.0, 0.42); curveTo(-0.75, -0.05, -0.38, -0.55, 0.0, -0.18)
            curveTo(0.38, -0.55, 0.75, -0.05, 0.0, 0.42); closePath()
        }
        "star" -> star(5, 0.5, 0.21)
        "sparkle" -> star(4, 0.5, 0.09)
        "sun" -> Area(Ellipse2D.Double(-0.2, -0.2, 0.4, 0.4)).apply {
            val rays = Path2D.Double()
            for (i in 0 until 8) { val a = i * PI / 4; rays.append(Line2D.Double(cos(a) * 0.3, sin(a) * 0.3, cos(a) * 0.48, sin(a) * 0.48), false) }
            add(Area(BasicStroke(0.07f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND).createStrokedShape(rays)))
        }
        "moon" -> Area(Ellipse2D.Double(-0.42, -0.42, 0.84, 0.84)).apply { subtract(Area(Ellipse2D.Double(-0.15, -0.5, 0.78, 0.78))) }
        "bolt" -> poly(0.12, -0.5, -0.28, 0.06, -0.02, 0.06, -0.14, 0.5, 0.3, -0.1, 0.04, -0.1)
        "circle" -> Ellipse2D.Double(-0.45, -0.45, 0.9, 0.9)
        "ring" -> Area(Ellipse2D.Double(-0.45, -0.45, 0.9, 0.9)).apply { subtract(Area(Ellipse2D.Double(-0.3, -0.3, 0.6, 0.6))) }
        "arrow" -> poly(-0.5, -0.12, 0.1, -0.12, 0.1, -0.35, 0.5, 0.0, 0.1, 0.35, 0.1, 0.12, -0.5, 0.12)
        "flower" -> Area().apply {
            for (i in 0 until 6) {
                val t = AffineTransform.getRotateInstance(i * PI / 3)
                add(Area(t.createTransformedShape(Ellipse2D.Double(-0.11, -0.46, 0.22, 0.34))))
            }
            add(Area(Ellipse2D.Double(-0.16, -0.16, 0.32, 0.32)))
            subtract(Area(Ellipse2D.Double(-0.07, -0.07, 0.14, 0.14)))
        }
        "crown" -> poly(-0.5, 0.3, -0.5, -0.3, -0.25, -0.05, 0.0, -0.4, 0.25, -0.05, 0.5, -0.3, 0.5, 0.3)
        "bubble" -> Area(RoundRectangle2D.Double(-0.5, -0.42, 1.0, 0.68, 0.3, 0.3)).apply {
            add(Area(poly(-0.2, 0.2, -0.28, 0.5, 0.08, 0.2)))
        }
        else -> Ellipse2D.Double(-0.4, -0.4, 0.8, 0.8)
    }

    private fun poly(vararg xy: Double): Path2D.Double = Path2D.Double().apply {
        moveTo(xy[0], xy[1]); var i = 2; while (i < xy.size) { lineTo(xy[i], xy[i + 1]); i += 2 }; closePath()
    }

    private fun star(points: Int, outer: Double, inner: Double): Path2D.Double = Path2D.Double().apply {
        for (i in 0 until points * 2) {
            val r = if (i % 2 == 0) outer else inner
            val a = -PI / 2 + i * PI / points
            if (i == 0) moveTo(cos(a) * r, sin(a) * r) else lineTo(cos(a) * r, sin(a) * r)
        }
        closePath()
    }
}
