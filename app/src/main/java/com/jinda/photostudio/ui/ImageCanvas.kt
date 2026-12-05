package com.jinda.photostudio.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.jinda.photostudio.engine.Pt
import kotlin.math.min

/**
 * Shows [bitmap] fitted in the available space and reports touches in normalised image coordinates (0..1).
 * [drawExtra] draws handles/guides on top; it receives the rectangle the image occupies.
 */
@Composable
fun ImageCanvas(
    bitmap: Bitmap?,
    modifier: Modifier = Modifier,
    overlay: Bitmap? = null,
    checkerboard: Boolean = false,
    interactive: Boolean = false,
    onStart: (Pt) -> Unit = {},
    onMove: (Pt) -> Unit = {},
    onEnd: () -> Unit = {},
    onTap: (Pt) -> Unit = {},
    drawExtra: DrawScope.(Rect) -> Unit = {},
) {
    var box by remember { mutableStateOf(IntSize.Zero) }
    val bmp by rememberUpdatedState(bitmap)
    val on by rememberUpdatedState(interactive)
    val startCb by rememberUpdatedState(onStart)
    val moveCb by rememberUpdatedState(onMove)
    val endCb by rememberUpdatedState(onEnd)
    val tapCb by rememberUpdatedState(onTap)

    fun fit(): Rect {
        val b = bmp ?: return Rect.Zero
        val s = min(box.width / b.width.toFloat(), box.height / b.height.toFloat())
        val w = b.width * s; val h = b.height * s
        return Rect((box.width - w) / 2f, (box.height - h) / 2f, (box.width + w) / 2f, (box.height + h) / 2f)
    }
    fun norm(o: Offset): Pt {
        val r = fit()
        if (r.width <= 0f) return Pt(0f, 0f)
        return Pt(((o.x - r.left) / r.width).coerceIn(0f, 1f), ((o.y - r.top) / r.height).coerceIn(0f, 1f))
    }

    Canvas(
        modifier.fillMaxSize().onSizeChanged { box = it }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { if (on) startCb(norm(it)) },
                    onDragEnd = { if (on) endCb() },
                    onDragCancel = { if (on) endCb() },
                ) { change, _ -> if (on) { change.consume(); moveCb(norm(change.position)) } }
            }
            .pointerInput(Unit) { detectTapGestures { if (on) tapCb(norm(it)) } },
    ) {
        val b = bitmap ?: return@Canvas
        val r = fit()
        if (checkerboard) {
            val cell = 18f
            var y = r.top; var row = 0
            while (y < r.bottom) {
                var x = r.left; var col = row % 2
                while (x < r.right) {
                    drawRect(if (col % 2 == 0) Color(0xFF3A3A40) else Color(0xFF26262B), Offset(x, y),
                        Size(min(cell, r.right - x), min(cell, r.bottom - y)))
                    x += cell; col++
                }
                y += cell; row++
            }
        }
        val dstOff = IntOffset(r.left.toInt(), r.top.toInt())
        val dstSize = IntSize(r.width.toInt(), r.height.toInt())
        drawImage(b.asImageBitmap(), dstOffset = dstOff, dstSize = dstSize, filterQuality = FilterQuality.High)
        overlay?.let { drawImage(it.asImageBitmap(), dstOffset = dstOff, dstSize = dstSize) }
        drawExtra(r)
    }
}
