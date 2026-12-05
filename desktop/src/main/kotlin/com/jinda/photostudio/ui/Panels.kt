package com.jinda.photostudio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.drawscope.withTransform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.jinda.photostudio.render.StickerShapes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jinda.photostudio.editor.EditorViewModel
import com.jinda.photostudio.editor.newId
import com.jinda.photostudio.engine.*

private val dim: androidx.compose.ui.graphics.Color
    @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant

@Composable
fun Hint(text: String) = Text(text, fontSize = 11.sp, color = dim, modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp))

// ───────────────────────────── presets ─────────────────────────────

@Composable
fun PresetsPanel(vm: EditorViewModel) {
    SectionTitle("Looks")
    ChipRow {
        for (p in Presets.builtIn) Chip(p.name, vm.state.look == p.look) { vm.applyPreset(p) }
    }
    Hint("Tap a look to apply it. Fine-tune it afterwards in Light, Color and Effects. Copy / paste in the top bar reuses your own settings on other photos.")
}

// ───────────────────────────── retouch ─────────────────────────────

@Composable
fun RetouchPanel(vm: EditorViewModel) {
    SectionTitle("Tool")
    ChipRow {
        Chip("Spot heal", vm.retouchKind == RetouchKind.HEAL) { vm.retouchKind = RetouchKind.HEAL }
        Chip("Erase object", vm.retouchKind == RetouchKind.ERASE) { vm.retouchKind = RetouchKind.ERASE }
        Chip("Clone stamp", vm.retouchKind == RetouchKind.CLONE) { vm.retouchKind = RetouchKind.CLONE }
    }
    ParamSlider("Brush size", vm.retouchSize * 100f, 1f..25f, {}, { vm.retouchSize = it / 100f }, {}, default = 5f)
    when (vm.retouchKind) {
        RetouchKind.HEAL -> Hint("Tap or paint over a spot, dust or blemish.")
        RetouchKind.ERASE -> Hint("Paint over an object to erase it. Works best on simple, smooth backgrounds - this is a diffusion fill, not generative AI.")
        RetouchKind.CLONE -> {
            Hint(if (vm.cloneSource == null) "Tap once to choose the source point, then paint where the copy should go." else "Source set. Paint to clone from it. Each stroke keeps the same offset.")
            ChipRow { TextButton(onClick = { vm.cloneSource = null }) { Text("Pick a new source") } }
        }
        else -> {}
    }
    SectionTitle("Automatic")
    ChipRow {
        AssistChip(onClick = { vm.removeSubjectFromPhoto() }, label = { Text("Remove main subject / person") })
        TextButton(onClick = { vm.commit { it.copy(retouch = emptyList()) } }, enabled = vm.state.retouch.isNotEmpty()) { Text("Clear all retouching (${vm.state.retouch.size})") }
    }
}

// ───────────────────────────── geometry ─────────────────────────────

@Composable
fun GeometryPanel(vm: EditorViewModel) {
    val g = vm.state.geometry
    SectionTitle("Crop")
    ChipRow {
        Chip("Free", g.cropL == 0f && g.cropT == 0f && g.cropR == 1f && g.cropB == 1f) { vm.aspect(null) }
        for ((n, r) in listOf("1:1" to 1f, "4:5" to 4f / 5f, "3:4" to 3f / 4f, "4:3" to 4f / 3f, "3:2" to 1.5f, "16:9" to 16f / 9f, "9:16" to 9f / 16f)) {
            Chip(n, false) { vm.aspect(r) }
        }
    }
    ParamSlider("Left", g.cropL * 100f, 0f..45f, vm::begin, { v -> vm.setGeometry { it.copy(cropL = (v / 100f).coerceAtMost(it.cropR - 0.1f)) } }, vm::end)
    ParamSlider("Top", g.cropT * 100f, 0f..45f, vm::begin, { v -> vm.setGeometry { it.copy(cropT = (v / 100f).coerceAtMost(it.cropB - 0.1f)) } }, vm::end)
    ParamSlider("Right", (1f - g.cropR) * 100f, 0f..45f, vm::begin, { v -> vm.setGeometry { it.copy(cropR = (1f - v / 100f).coerceAtLeast(it.cropL + 0.1f)) } }, vm::end)
    ParamSlider("Bottom", (1f - g.cropB) * 100f, 0f..45f, vm::begin, { v -> vm.setGeometry { it.copy(cropB = (1f - v / 100f).coerceAtLeast(it.cropT + 0.1f)) } }, vm::end)

    SectionTitle("Rotate & flip")
    ChipRow {
        AssistChip(onClick = { vm.rotate90(-1) }, label = { Text("Rotate ⟲ 90°") })
        AssistChip(onClick = { vm.rotate90(1) }, label = { Text("Rotate ⟳ 90°") })
        Chip("Flip horizontal", g.flipH) { vm.commit { it.copy(geometry = it.geometry.copy(flipH = !it.geometry.flipH)) } }
        Chip("Flip vertical", g.flipV) { vm.commit { it.copy(geometry = it.geometry.copy(flipV = !it.geometry.flipV)) } }
    }
    ParamSlider("Straighten", g.straighten, -45f..45f, vm::begin, { v -> vm.setGeometry { it.copy(straighten = v) } }, vm::end, decimals = 1)

    SectionTitle("Perspective")
    ParamSlider("Vertical", g.vertical, -100f..100f, vm::begin, { v -> vm.setGeometry { it.copy(vertical = v) } }, vm::end)
    ParamSlider("Horizontal", g.horizontal, -100f..100f, vm::begin, { v -> vm.setGeometry { it.copy(horizontal = v) } }, vm::end)
    ChipRow { TextButton(onClick = { vm.commit { it.copy(geometry = Geometry()) } }) { Text("Reset geometry") } }
}

// ───────────────────────────── layers ─────────────────────────────

private val palette = listOf(0xFFFFFFFF, 0xFF000000, 0xFFE53935, 0xFFFB8C00, 0xFFFDD835, 0xFF43A047, 0xFF1E88E5, 0xFF8E24AA, 0xFFE8B44C).map { it.toInt() }

@Composable
fun LayersPanel(vm: EditorViewModel) {
    var textDialog by remember { mutableStateOf(false) }
    var textValue by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    var stickerColor by remember { mutableStateOf(0xFFFF4081.toInt()) }

    SectionTitle("Add")
    ChipRow {
        AssistChip(onClick = { textValue = ""; textDialog = true }, label = { Text("Text") })
        AssistChip(onClick = { scope.launch(Dispatchers.IO) { Dialogs.openImages(false).firstOrNull()?.let { vm.addPhotoLayer(it) } } }, label = { Text("Photo (double exposure)") })
        Chip("Doodle", vm.doodleMode) { vm.doodleMode = !vm.doodleMode; if (vm.doodleMode && vm.layer !is DoodleLayer) vm.selectedLayer = vm.state.layers.lastOrNull { it is DoodleLayer }?.id }
    }
    SectionTitle("Stickers")
    SwatchRow(palette + listOf(0xFFFF4081, 0xFF00E5FF).map { it.toInt() }, stickerColor) { stickerColor = it }
    ChipRow {
        for (key in Stickers.all) {
            val path = remember(key) { StickerShapes.shape(key).toComposePath() }
            Canvas(Modifier.size(44.dp).clickable { vm.addLayer(StickerLayer(newId(), key, color = stickerColor)) }.padding(6.dp)) {
                val s = size.minDimension
                withTransform({ translate(s / 2, s / 2); scale(s, s, androidx.compose.ui.geometry.Offset.Zero) }) {
                    drawPath(path, androidx.compose.ui.graphics.Color(stickerColor))
                }
            }
        }
    }

    if (vm.doodleMode) {
        SectionTitle("Doodle pen")
        Hint("Draw on the photo with your finger.")
        SwatchRow(palette, vm.doodleColor) { vm.doodleColor = it }
        ParamSlider("Width", vm.doodleWidth * 1000f, 2f..40f, {}, { vm.doodleWidth = it / 1000f }, {}, default = 8f)
        ChipRow { Chip("Highlighter", vm.doodleHighlighter) { vm.doodleHighlighter = !vm.doodleHighlighter } }
    }

    if (vm.state.layers.isNotEmpty()) {
        SectionTitle("Layers (top is last)")
        ChipRow {
            for (l in vm.state.layers) Chip(layerName(l), l.id == vm.selectedLayer) { vm.selectedLayer = l.id; vm.doodleMode = l is DoodleLayer }
        }
    }
    val layer = vm.layer
    if (layer != null) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { vm.commit { s -> s.copy(layers = s.layers.map { if (it.id == layer.id) it.withCommon(visible = !it.visible) else it }) } }) {
                Icon(if (layer.visible) Icons.Default.Visibility else Icons.Default.VisibilityOff, "Visibility")
            }
            IconButton(onClick = { vm.moveLayerOrder(layer.id, 1) }) { Icon(Icons.Default.KeyboardArrowUp, "Bring forward") }
            IconButton(onClick = { vm.moveLayerOrder(layer.id, -1) }) { Icon(Icons.Default.KeyboardArrowDown, "Send back") }
            IconButton(onClick = { vm.deleteLayer(layer.id) }) { Icon(Icons.Default.Delete, "Delete layer") }
        }
        ParamSlider("Opacity", layer.opacity * 100f, 0f..100f, vm::begin, { v -> vm.updateLayer(layer.id) { it.withCommon(opacity = v / 100f) } }, vm::end, default = if (layer is ImageLayer) 50f else 100f)
        Text("Blend mode", fontSize = 11.sp, color = dim, modifier = Modifier.padding(start = 14.dp))
        ChipRow { for (b in BlendKind.entries) Chip(b.name.lowercase().replaceFirstChar { it.uppercase() }, layer.blend == b) { vm.commit { s -> s.copy(layers = s.layers.map { if (it.id == layer.id) it.withCommon(blend = b) else it }) } } }
        when (layer) {
            is TextLayer -> {
                SwatchRow(palette, layer.color) { c -> vm.commit { s -> s.copy(layers = s.layers.map { if (it.id == layer.id) (it as TextLayer).copy(color = c) else it }) } }
                ParamSlider("Size", layer.size * 100f, 2f..30f, vm::begin, { v -> vm.updateLayer(layer.id) { (it as TextLayer).copy(size = v / 100f) } }, vm::end, default = 8f)
                ParamSlider("Rotation", layer.rotation, -180f..180f, vm::begin, { v -> vm.updateLayer(layer.id) { (it as TextLayer).copy(rotation = v) } }, vm::end)
                Hint("Drag on the photo to move the text.")
            }
            is StickerLayer -> {
                SwatchRow(palette + listOf(0xFFFF4081, 0xFF00E5FF).map { it.toInt() }, layer.color) { c -> vm.commit { s -> s.copy(layers = s.layers.map { if (it.id == layer.id) (it as StickerLayer).copy(color = c) else it }) } }
                ParamSlider("Size", layer.size * 100f, 3f..60f, vm::begin, { v -> vm.updateLayer(layer.id) { (it as StickerLayer).copy(size = v / 100f) } }, vm::end, default = 15f)
                ParamSlider("Rotation", layer.rotation, -180f..180f, vm::begin, { v -> vm.updateLayer(layer.id) { (it as StickerLayer).copy(rotation = v) } }, vm::end)
                Hint("Drag on the photo to move the sticker.")
            }
            is ImageLayer -> {
                ParamSlider("Scale", layer.scale * 100f, 20f..300f, vm::begin, { v -> vm.updateLayer(layer.id) { (it as ImageLayer).copy(scale = v / 100f) } }, vm::end, default = 100f)
                ParamSlider("Rotation", layer.rotation, -180f..180f, vm::begin, { v -> vm.updateLayer(layer.id) { (it as ImageLayer).copy(rotation = v) } }, vm::end)
                Hint("Try Screen or Lighten for a classic double exposure. Drag to reposition.")
            }
            is DoodleLayer -> ChipRow { TextButton(onClick = { vm.commit { s -> s.copy(layers = s.layers.map { if (it.id == layer.id) (it as DoodleLayer).copy(strokes = emptyList()) else it }) } }) { Text("Clear doodles") } }
        }
    }

    if (textDialog) AlertDialog(
        onDismissRequest = { textDialog = false },
        title = { Text("Add text") },
        text = { OutlinedTextField(textValue, { textValue = it }, label = { Text("Text") }) },
        confirmButton = { TextButton(onClick = { if (textValue.isNotBlank()) vm.addLayer(TextLayer(newId(), textValue)); textDialog = false }) { Text("Add") } },
        dismissButton = { TextButton(onClick = { textDialog = false }) { Text("Cancel") } },
    )
}

private fun layerName(l: Layer) = when (l) {
    is TextLayer -> "T: " + l.text.take(10)
    is StickerLayer -> l.emoji.replaceFirstChar { it.uppercase() }
    is DoodleLayer -> "Doodle"
    is ImageLayer -> "Photo"
}

// ───────────────────────────── frames ─────────────────────────────

@Composable
fun FramePanel(vm: EditorViewModel) {
    val f = vm.state.frame
    SectionTitle("Style")
    ChipRow {
        for (s in FrameStyle.entries) Chip(s.name.lowercase().replaceFirstChar { it.uppercase() }, f.style == s) { vm.commit { it.copy(frame = it.frame.copy(style = s)) } }
    }
    if (f.style != FrameStyle.NONE) {
        SwatchRow(palette, f.color) { c -> vm.commit { it.copy(frame = it.frame.copy(color = c)) } }
        ParamSlider("Thickness", f.thickness * 100f, 1f..15f, vm::begin, { v -> vm.edit { it.copy(frame = it.frame.copy(thickness = v / 100f)) } }, vm::end, default = 4f)
    }
}

// ───────────────────────────── tools (AI & cutout) ─────────────────────────────

@Composable
fun ToolsPanel(vm: EditorViewModel) {
    val s = vm.state
    SectionTitle("Enhance")
    ChipRow {
        AssistChip(onClick = { vm.autoEnhance() }, label = { Text("Auto enhance") })
        TextButton(onClick = { vm.resetLook() }) { Text("Reset develop") }
    }
    SectionTitle("Background")
    ChipRow {
        Chip("Remove background", s.removeBackground) { vm.removeBackground(!s.removeBackground) }
    }
    if (s.removeBackground) {
        Hint("Replace with:")
        ChipRow {
            Chip("Transparent", s.backgroundColor == null) { vm.commit { it.copy(backgroundColor = null) } }
        }
        SwatchRow(palette.take(2) + listOf(0xFFF5F5F5, 0xFF1E88E5, 0xFFE53935, 0xFF43A047, 0xFFFDD835).map { it.toInt() }, s.backgroundColor) { c -> vm.commit { it.copy(backgroundColor = c) } }
        Hint("Export as PNG to keep transparency.")
    } else Hint("Cuts out the main subject on your PC. It learns the backdrop from the photo's edges, so it works best on plain or smooth backgrounds (studio, wall, sky, grass).")
    SectionTitle("Cleanup")
    ChipRow { AssistChip(onClick = { vm.removeSubjectFromPhoto() }, label = { Text("Remove main subject / person") }) }
    Hint("Resolution upscaling (2× / 4×) is in the Export dialog.")
}
