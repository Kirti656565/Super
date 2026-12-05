package com.jinda.photostudio.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jinda.photostudio.data.Imaging
import com.jinda.photostudio.data.ProjectStore
import com.jinda.photostudio.render.ExportOptions
import com.jinda.photostudio.render.Exporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.Color
import java.awt.RenderingHints
import java.awt.geom.Rectangle2D
import java.awt.image.BufferedImage
import kotlin.math.max

private class CollageLayout(val name: String, val count: Int, val cells: List<DoubleArray>)

private val layouts = listOf(
    CollageLayout("2 side by side", 2, listOf(doubleArrayOf(0.0, 0.0, .5, 1.0), doubleArrayOf(.5, 0.0, 1.0, 1.0))),
    CollageLayout("2 stacked", 2, listOf(doubleArrayOf(0.0, 0.0, 1.0, .5), doubleArrayOf(0.0, .5, 1.0, 1.0))),
    CollageLayout("3 · big left", 3, listOf(doubleArrayOf(0.0, 0.0, .6, 1.0), doubleArrayOf(.6, 0.0, 1.0, .5), doubleArrayOf(.6, .5, 1.0, 1.0))),
    CollageLayout("3 · big top", 3, listOf(doubleArrayOf(0.0, 0.0, 1.0, .6), doubleArrayOf(0.0, .6, .5, 1.0), doubleArrayOf(.5, .6, 1.0, 1.0))),
    CollageLayout("4 grid", 4, listOf(doubleArrayOf(0.0, 0.0, .5, .5), doubleArrayOf(.5, 0.0, 1.0, .5), doubleArrayOf(0.0, .5, .5, 1.0), doubleArrayOf(.5, .5, 1.0, 1.0))),
)

@Composable
fun CollageScreen(store: ProjectStore, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var photos by remember { mutableStateOf<List<BufferedImage>>(emptyList()) }
    var layoutIdx by remember { mutableIntStateOf(0) }
    var gap by remember { mutableFloatStateOf(1.5f) }
    var bg by remember { mutableIntStateOf(0xFF000000.toInt()) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val layout = layouts[layoutIdx]
    val preview = remember(photos, layoutIdx, gap, bg) { if (photos.isEmpty()) null else render(photos, layout, 900, 900, gap, bg).toComposeImageBitmap() }

    Column(Modifier.fillMaxSize().background(Ink)) {
        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Text("Collage maker", Modifier.weight(1f))
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
            if (preview == null) Text("Pick up to 4 photos to start", fontSize = 14.sp)
            else Image(preview, null, Modifier.aspectRatio(1f))
            if (busy) CircularProgressIndicator(color = Gold)
            MessageBanner(message, { message = null }, Modifier.align(Alignment.BottomCenter))
        }
        Column(Modifier.fillMaxWidth().background(Panel).padding(bottom = 8.dp)) {
            ChipRow { for ((i, l) in layouts.withIndex()) Chip(l.name, i == layoutIdx) { layoutIdx = i } }
            ParamSlider("Spacing", gap, 0f..8f, {}, { gap = it }, {}, default = 1.5f, decimals = 1)
            SwatchRow(listOf(0xFF000000, 0xFFFFFFFF, 0xFF1E88E5, 0xFFE53935, 0xFFE8B44C).map { it.toInt() }, bg) { bg = it }
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    scope.launch(Dispatchers.IO) {
                        val files = Dialogs.openImages(true).take(4)
                        if (files.isEmpty()) return@launch
                        busy = true
                        photos = files.mapNotNull { Imaging.read(it, 2000) }
                        layouts.indexOfFirst { it.count == photos.size }.takeIf { it >= 0 }?.let { layoutIdx = it }
                        busy = false
                    }
                }) { Text("Pick photos") }
                Button(enabled = photos.isNotEmpty(), onClick = {
                    scope.launch(Dispatchers.IO) {
                        val opt = ExportOptions()
                        val target = Dialogs.saveFile(Exporter.defaultName(opt)) ?: return@launch
                        busy = true
                        Exporter.write(render(photos, layout, 2400, 2400, gap, bg), target, opt)
                        busy = false
                        message = "Saved ${target.name}"
                    }
                }, colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink)) { Text("Save as…") }
                OutlinedButton(enabled = photos.isNotEmpty(), onClick = {
                    scope.launch {
                        busy = true
                        val id = withContext(Dispatchers.IO) { store.createFromImage(render(photos, layout, 3000, 3000, gap, bg)) }
                        busy = false
                        onOpen(id)
                    }
                }) { Text("Edit in studio") }
            }
        }
    }
}

private fun render(photos: List<BufferedImage>, layout: CollageLayout, w: Int, h: Int, gapPercent: Float, bg: Int): BufferedImage {
    val out = Imaging.newArgb(w, h)
    val g = out.createGraphics()
    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
    g.color = Color(bg, true); g.fillRect(0, 0, w, h)
    val gap = gapPercent / 100.0 * max(w, h)
    for ((i, c) in layout.cells.withIndex()) {
        val p = photos.getOrNull(i) ?: continue
        val dst = Rectangle2D.Double(c[0] * w + gap, c[1] * h + gap, (c[2] - c[0]) * w - 2 * gap, (c[3] - c[1]) * h - 2 * gap)
        val s = max(dst.width / p.width, dst.height / p.height)
        val sw = dst.width / s; val sh = dst.height / s
        val clip = g.clip
        g.clip(dst)
        g.drawImage(p, dst.x.toInt(), dst.y.toInt(), (dst.x + dst.width).toInt(), (dst.y + dst.height).toInt(),
            ((p.width - sw) / 2).toInt(), ((p.height - sh) / 2).toInt(), ((p.width + sw) / 2).toInt(), ((p.height + sh) / 2).toInt(), null)
        g.clip = clip
    }
    g.dispose()
    return out
}
