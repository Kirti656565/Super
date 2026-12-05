package com.jinda.photostudio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jinda.photostudio.engine.*
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Everything a section needs to edit a [Look] (the global one, or a mask's). */
class LookTarget(
    val look: Look,
    val change: (Look) -> Unit,
    val begin: () -> Unit,
    val end: () -> Unit,
    val histogram: HistogramData?,
)

@Composable
fun ParamSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onStart: () -> Unit,
    onChange: (Float) -> Unit,
    onEnd: () -> Unit,
    default: Float = 0f,
    decimals: Int = 0,
    accent: Color? = null,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f).pointerInput(default) {
                    detectTapGestures(onDoubleTap = { onStart(); onChange(default); onEnd() })
                },
            )
            Text(
                if (decimals == 0) "%.0f".format(value) else "%.${decimals}f".format(value),
                fontSize = 12.sp, color = if (value != default) Gold else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = { onStart(); onChange(it) },
            onValueChangeFinished = onEnd,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = accent ?: Gold, activeTrackColor = accent ?: Gold),
            modifier = Modifier.height(28.dp),
        )
    }
}

@Composable
fun ChipRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(selected = selected, onClick = onClick, label = { Text(text, fontSize = 12.sp) })
}

@Composable
fun SectionTitle(text: String) {
    Text(text.uppercase(), fontSize = 11.sp, color = Gold, letterSpacing = 1.sp, modifier = Modifier.padding(start = 14.dp, top = 10.dp, bottom = 2.dp))
}

@Composable
fun SwatchRow(colors: List<Int>, selected: Int?, onPick: (Int) -> Unit) {
    ChipRow {
        for (c in colors) Box(
            Modifier.size(30.dp).clip(CircleShape).background(Color(c))
                .border(if (c == selected) 2.dp else 1.dp, if (c == selected) Gold else Color(0x55FFFFFF), CircleShape)
                .clickable { onPick(c) },
        )
    }
}

// ───────────────────────────── develop sections ─────────────────────────────

@Composable
fun SlidersSection(keys: List<AdjKey>, t: LookTarget) {
    for (k in keys) {
        ParamSlider(
            k.label, k.get(t.look.adj), k.min..k.max,
            onStart = t.begin, onEnd = t.end,
            decimals = if (k == AdjKey.EXPOSURE) 2 else 0,
            onChange = { v -> t.change(t.look.copy(adj = k.set(t.look.adj, v))) },
        )
    }
}

@Composable
fun HslSection(t: LookTarget) {
    var band by remember { mutableIntStateOf(0) }
    val b = t.look.hsl.bands[band]
    fun set(nb: HslBand) = t.change(t.look.copy(hsl = Hsl(t.look.hsl.bands.mapIndexed { i, old -> if (i == band) nb else old })))
    ChipRow {
        for (i in 0 until 8) Box(
            Modifier.size(if (i == band) 36.dp else 28.dp).clip(CircleShape).background(Color(Hsl.swatches[i]))
                .border(if (i == band) 2.dp else 0.dp, Color.White, CircleShape).clickable { band = i },
        )
    }
    Text(Hsl.names[band], fontSize = 12.sp, modifier = Modifier.padding(horizontal = 14.dp))
    ParamSlider("Hue", b.hue, -100f..100f, t.begin, { set(b.copy(hue = it)) }, t.end, accent = Color(Hsl.swatches[band]))
    ParamSlider("Saturation", b.sat, -100f..100f, t.begin, { set(b.copy(sat = it)) }, t.end, accent = Color(Hsl.swatches[band]))
    ParamSlider("Luminance", b.lum, -100f..100f, t.begin, { set(b.copy(lum = it)) }, t.end, accent = Color(Hsl.swatches[band]))
}

@Composable
fun GradeSection(t: LookTarget) {
    var zone by remember { mutableIntStateOf(0) }
    val names = listOf("Shadows", "Midtones", "Highlights", "Global")
    val g = t.look.grade
    val wheel = when (zone) { 0 -> g.shadows; 1 -> g.midtones; 2 -> g.highlights; else -> g.global }
    fun setWheel(w: ColorWheel) = t.change(t.look.copy(grade = when (zone) {
        0 -> g.copy(shadows = w); 1 -> g.copy(midtones = w); 2 -> g.copy(highlights = w); else -> g.copy(global = w)
    }))
    ChipRow { names.forEachIndexed { i, n -> Chip(n, zone == i) { zone = i } } }
    Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        ColorWheelPicker(wheel.hue, wheel.sat, t.begin, { h, s -> setWheel(wheel.copy(hue = h, sat = s)) }, t.end)
        Column(Modifier.weight(1f)) {
            ParamSlider("Luminance", wheel.lum, -100f..100f, t.begin, { setWheel(wheel.copy(lum = it)) }, t.end)
            ParamSlider("Hue", wheel.hue, 0f..360f, t.begin, { setWheel(wheel.copy(hue = it)) }, t.end)
            ParamSlider("Saturation", wheel.sat, 0f..100f, t.begin, { setWheel(wheel.copy(sat = it)) }, t.end)
        }
    }
    ParamSlider("Blending", g.blending, 0f..100f, t.begin, { t.change(t.look.copy(grade = g.copy(blending = it))) }, t.end, default = 50f)
    ParamSlider("Balance", g.balance, -100f..100f, t.begin, { t.change(t.look.copy(grade = g.copy(balance = it))) }, t.end)
}

@Composable
fun ColorWheelPicker(hue: Float, sat: Float, onStart: () -> Unit, onChange: (Float, Float) -> Unit, onEnd: () -> Unit) {
    val hues = remember { (0..12).map { Color.hsv(it * 30f % 360f, 1f, 1f) } }
    val size = 130.dp
    var px by remember { mutableStateOf(1f) }
    fun pick(o: Offset) {
        val c = px / 2f
        val dx = o.x - c; val dy = o.y - c
        var h = Math.toDegrees(atan2(dy, dx).toDouble()).toFloat(); if (h < 0) h += 360f
        onChange(h, (hypot(dx, dy) / c).coerceIn(0f, 1f) * 100f)
    }
    Canvas(
        Modifier.size(size)
            .pointerInput(Unit) { px = this.size.width.toFloat(); detectDragGestures(onDragStart = { onStart(); pick(it) }, onDragEnd = onEnd, onDragCancel = onEnd) { c, _ -> pick(c.position) } }
            .pointerInput(Unit) { detectTapGestures { onStart(); pick(it); onEnd() } },
    ) {
        val r = this.size.minDimension / 2f
        drawCircle(Brush.sweepGradient(hues, center))
        drawCircle(Brush.radialGradient(listOf(Color.White, Color.Transparent), center, r))
        drawCircle(Color(0x66FFFFFF), r, style = Stroke(1.5f))
        val a = Math.toRadians(hue.toDouble())
        val d = sat / 100f * r
        val p = Offset(center.x + (kotlin.math.cos(a) * d).toFloat(), center.y + (kotlin.math.sin(a) * d).toFloat())
        drawCircle(Color.Black, 9f, p, style = Stroke(3f)); drawCircle(Color.White, 7f, p, style = Stroke(2f))
    }
}

// ───────────────────────────── tone curve ─────────────────────────────

@Composable
fun CurveSection(t: LookTarget) {
    var ch by remember { mutableIntStateOf(0) }
    val c = t.look.curves
    val pts = when (ch) { 0 -> c.rgb; 1 -> c.r; 2 -> c.g; else -> c.b }
    fun setPts(p: List<Pt>) = t.change(t.look.copy(curves = when (ch) { 0 -> c.copy(rgb = p); 1 -> c.copy(r = p); 2 -> c.copy(g = p); else -> c.copy(b = p) }))
    ChipRow {
        listOf("RGB", "Red", "Green", "Blue").forEachIndexed { i, n -> Chip(n, ch == i) { ch = i } }
        TextButton(onClick = { t.begin(); setPts(ToneCurves.LINE); t.end() }) { Text("Reset") }
    }
    val tint = when (ch) { 1 -> Color(0xFFFF5252); 2 -> Color(0xFF69F0AE); 3 -> Color(0xFF448AFF); else -> Color.White }
    CurveEditor(pts, tint, t.histogram, t.begin, ::setPts, t.end)
}

@Composable
fun CurveEditor(points: List<Pt>, tint: Color, hist: HistogramData?, onStart: () -> Unit, onChange: (List<Pt>) -> Unit, onEnd: () -> Unit) {
    val ptsState by rememberUpdatedState(points)
    var dragging by remember { mutableIntStateOf(-1) }
    var boxPx by remember { mutableStateOf(1f) }
    fun toPt(o: Offset) = Pt((o.x / boxPx).coerceIn(0f, 1f), 1f - (o.y / boxPx).coerceIn(0f, 1f))
    fun nearest(o: Offset): Int {
        var best = -1; var bd = 28f
        ptsState.forEachIndexed { i, p ->
            val d = hypot(p.x * boxPx - o.x, (1f - p.y) * boxPx - o.y)
            if (d < bd) { bd = d; best = i }
        }
        return best
    }
    Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
        Canvas(
            Modifier.size(220.dp).background(Color(0xFF0B0B0D))
                .pointerInput(Unit) {
                    boxPx = this.size.width.toFloat()
                    detectDragGestures(
                        onDragStart = { o ->
                            onStart()
                            var i = nearest(o)
                            if (i < 0) {
                                val np = toPt(o)
                                val list = (ptsState + np).sortedBy { it.x }
                                onChange(list); i = list.indexOf(np)
                            }
                            dragging = i
                        },
                        onDragEnd = { dragging = -1; onEnd() }, onDragCancel = { dragging = -1; onEnd() },
                    ) { change, _ ->
                        val i = dragging
                        val list = ptsState
                        if (i in list.indices) {
                            val p = toPt(change.position)
                            val lo = if (i == 0) 0f else list[i - 1].x + 0.02f
                            val hi = if (i == list.lastIndex) 1f else list[i + 1].x - 0.02f
                            val x = if (i == 0) 0f else if (i == list.lastIndex) 1f else p.x.coerceIn(min(lo, hi), max(lo, hi))
                            onChange(list.toMutableList().also { it[i] = Pt(x, p.y) })
                        }
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = { o ->
                        val i = nearest(o)
                        if (i > 0 && i < ptsState.lastIndex) { onStart(); onChange(ptsState.filterIndexed { k, _ -> k != i }); onEnd() }
                    })
                },
        ) {
            val s = size.width
            hist?.let { h ->
                val bins = h.luma; val peak = h.peak.toFloat()
                for (i in 0 until 256) {
                    val bh = bins[i] / peak * s * 0.85f
                    drawRect(Color(0x33FFFFFF), Offset(i / 256f * s, s - bh), Size(s / 256f + 1f, bh))
                }
            }
            for (k in 1..3) {
                drawLine(Color(0x22FFFFFF), Offset(k * s / 4f, 0f), Offset(k * s / 4f, s))
                drawLine(Color(0x22FFFFFF), Offset(0f, k * s / 4f), Offset(s, k * s / 4f))
            }
            drawLine(Color(0x33FFFFFF), Offset(0f, s), Offset(s, 0f))
            val lut = Curves.lut(points, 128)
            val path = Path()
            for (i in lut.indices) {
                val x = i / (lut.size - 1f) * s; val y = (1f - lut[i]) * s
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, tint, style = Stroke(3f, cap = StrokeCap.Round))
            points.forEach { drawCircle(Color.Black, 9f, Offset(it.x * s, (1f - it.y) * s)); drawCircle(tint, 7f, Offset(it.x * s, (1f - it.y) * s)) }
        }
    }
    Text("Tap to add a point · drag to shape · double-tap a point to remove", fontSize = 10.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 14.dp))
}

/** Tiny RGB/luma histogram for the canvas corner. */
@Composable
fun HistogramView(h: HistogramData?, modifier: Modifier = Modifier) {
    Canvas(modifier.size(width = 110.dp, height = 56.dp).background(Color(0x99000000), RoundedCornerShape(6.dp))) {
        if (h == null) return@Canvas
        val peak = h.peak.toFloat()
        fun plot(bins: IntArray, c: Color) {
            val path = Path()
            path.moveTo(0f, size.height)
            for (i in 0 until 256) path.lineTo(i / 255f * size.width, size.height - bins[i] / peak * size.height * 0.95f)
            path.lineTo(size.width, size.height); path.close()
            drawPath(path, c)
        }
        plot(h.r, Color(0x66FF3B30)); plot(h.g, Color(0x6634C759)); plot(h.b, Color(0x660A84FF))
        plot(h.luma, Color(0x44FFFFFF))
    }
}
