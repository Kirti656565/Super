package com.jinda.photostudio.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jinda.photostudio.data.ProjectStore
import com.jinda.photostudio.render.ExportOptions
import com.jinda.photostudio.render.Exporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max

private class CollageLayout(val name: String, val count: Int, val cells: List<RectF>)

private val layouts = listOf(
    CollageLayout("2 side by side", 2, listOf(RectF(0f, 0f, .5f, 1f), RectF(.5f, 0f, 1f, 1f))),
    CollageLayout("2 stacked", 2, listOf(RectF(0f, 0f, 1f, .5f), RectF(0f, .5f, 1f, 1f))),
    CollageLayout("3 · big left", 3, listOf(RectF(0f, 0f, .6f, 1f), RectF(.6f, 0f, 1f, .5f), RectF(.6f, .5f, 1f, 1f))),
    CollageLayout("3 · big top", 3, listOf(RectF(0f, 0f, 1f, .6f), RectF(0f, .6f, .5f, 1f), RectF(.5f, .6f, 1f, 1f))),
    CollageLayout("4 grid", 4, listOf(RectF(0f, 0f, .5f, .5f), RectF(.5f, 0f, 1f, .5f), RectF(0f, .5f, .5f, 1f), RectF(.5f, .5f, 1f, 1f))),
)

@Composable
fun CollageScreen(onBack: () -> Unit, onOpen: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var photos by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var layoutIdx by remember { mutableIntStateOf(0) }
    var gap by remember { mutableFloatStateOf(1.5f) }
    var bg by remember { mutableIntStateOf(0xFF000000.toInt()) }
    var busy by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(4)) { uris: List<Uri> ->
        if (uris.isNotEmpty()) scope.launch {
            busy = true
            photos = withContext(Dispatchers.IO) { uris.mapNotNull { ProjectStore.decode(ctx, it, 2000) } }
            val fit = layouts.indexOfFirst { it.count == photos.size }
            if (fit >= 0) layoutIdx = fit
            busy = false
        }
    }
    val layout = layouts[layoutIdx]
    val aspect = 1f
    val preview = remember(photos, layoutIdx, gap, bg) { if (photos.isEmpty()) null else render(photos, layout, 900, 900, gap, bg) }

    Column(Modifier.fillMaxSize().background(Ink).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Text("Collage maker", Modifier.weight(1f))
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
            if (preview == null) Text("Pick up to 4 photos to start", fontSize = 14.sp)
            else Image(preview.asImageBitmap(), null, Modifier.aspectRatio(aspect))
            if (busy) CircularProgressIndicator(color = Gold)
        }
        Column(Modifier.fillMaxWidth().background(Panel).padding(bottom = 8.dp)) {
            ChipRow { for ((i, l) in layouts.withIndex()) Chip(l.name, i == layoutIdx) { layoutIdx = i } }
            ParamSlider("Spacing", gap, 0f..8f, {}, { gap = it }, {}, default = 1.5f, decimals = 1)
            SwatchRow(listOf(0xFF000000, 0xFFFFFFFF, 0xFF1E88E5, 0xFFE53935, 0xFFE8B44C).map { it.toInt() }, bg) { bg = it }
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text("Pick photos") }
                Button(enabled = photos.isNotEmpty(), onClick = {
                    scope.launch {
                        busy = true
                        val ok = withContext(Dispatchers.IO) {
                            Exporter.saveToGallery(ctx, render(photos, layout, 2400, 2400, gap, bg), ExportOptions()) != null
                        }
                        busy = false
                        Toast.makeText(ctx, if (ok) "Saved to Pictures/JINDA Photo Studio" else "Couldn't save", Toast.LENGTH_SHORT).show()
                    }
                }, colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink)) { Text("Save") }
                OutlinedButton(enabled = photos.isNotEmpty(), onClick = {
                    scope.launch {
                        busy = true
                        val id = withContext(Dispatchers.IO) { ProjectStore(ctx).createFromBitmap(render(photos, layout, 3000, 3000, gap, bg)) }
                        busy = false
                        onOpen(id)
                    }
                }) { Text("Edit in studio") }
            }
        }
    }
}

private fun render(photos: List<Bitmap>, layout: CollageLayout, w: Int, h: Int, gapPercent: Float, bg: Int): Bitmap {
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(out)
    c.drawColor(bg)
    val g = gapPercent / 100f * max(w, h)
    val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    for ((i, cell) in layout.cells.withIndex()) {
        val p = photos.getOrNull(i) ?: continue
        val dst = RectF(cell.left * w + g, cell.top * h + g, cell.right * w - g, cell.bottom * h - g)
        val s = max(dst.width() / p.width, dst.height() / p.height)
        val sw = dst.width() / s; val sh = dst.height() / s
        val src = android.graphics.Rect(((p.width - sw) / 2).toInt(), ((p.height - sh) / 2).toInt(), ((p.width + sw) / 2).toInt(), ((p.height + sh) / 2).toInt())
        c.drawBitmap(p, src, dst, paint)
    }
    return out
}
