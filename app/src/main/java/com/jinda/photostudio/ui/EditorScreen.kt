package com.jinda.photostudio.ui

import android.app.Application
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.jinda.photostudio.editor.EditorViewModel
import com.jinda.photostudio.editor.Tab
import com.jinda.photostudio.engine.*
import com.jinda.photostudio.render.ExportFormat
import com.jinda.photostudio.render.ExportOptions
import kotlin.math.max

@Composable
fun EditorScreen(id: String, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val vm: EditorViewModel = viewModel(key = id, factory = EditorViewModel.Factory(ctx.applicationContext as Application, id))
    DisposableEffect(Unit) { onDispose { vm.persist(true) } }
    LaunchedEffect(vm.message) { vm.message?.let { Toast.makeText(ctx, it, Toast.LENGTH_SHORT).show(); vm.message = null } }
    var exportOpen by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(Ink).statusBarsPadding().navigationBarsPadding().imePadding()) {
        // ── top bar ──
        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Text("JINDA", fontSize = 13.sp, color = Gold, letterSpacing = 3.sp, modifier = Modifier.weight(1f))
            IconButton(onClick = vm::undo, enabled = vm.canUndo) { Icon(Icons.AutoMirrored.Filled.Undo, "Undo") }
            IconButton(onClick = vm::redo, enabled = vm.canRedo) { Icon(Icons.AutoMirrored.Filled.Redo, "Redo") }
            Box(
                Modifier.size(48.dp).pointerInput(Unit) {
                    detectTapGestures(onPress = { vm.showOriginal = true; vm.requestRender(); tryAwaitRelease(); vm.showOriginal = false; vm.requestRender() })
                },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Default.Compare, "Hold to see the original") }
            Box {
                IconButton(onClick = { menuOpen = true }) { Icon(Icons.Default.ContentCopy, "Settings") }
                DropdownMenu(menuOpen, { menuOpen = false }) {
                    DropdownMenuItem(text = { Text("Copy settings") }, leadingIcon = { Icon(Icons.Default.ContentCopy, null) }, onClick = { menuOpen = false; vm.copySettings() })
                    DropdownMenuItem(text = { Text("Paste settings") }, leadingIcon = { Icon(Icons.Default.ContentPaste, null) }, onClick = { menuOpen = false; vm.pasteSettings() })
                    DropdownMenuItem(text = { Text(if (vm.showClipping) "Hide clipping warning" else "Show clipping warning") }, onClick = { menuOpen = false; vm.showClipping = !vm.showClipping; vm.requestRender() })
                }
            }
            IconButton(onClick = { exportOpen = true }) { Icon(Icons.Default.FileDownload, "Export", tint = Gold) }
        }

        // ── canvas ──
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val t = vm.tab
            val comp = vm.component
            val layer = vm.layer
            val interactive = when (t) {
                Tab.MASKS -> comp != null && (comp.shape is BrushShape || comp.shape is LinearShape || comp.shape is RadialShape)
                Tab.RETOUCH -> true
                Tab.LAYERS -> vm.doodleMode || (layer != null && layer !is DoodleLayer)
                else -> false
            }
            ImageCanvas(
                bitmap = vm.preview,
                overlay = vm.overlay,
                checkerboard = vm.state.removeBackground && vm.state.backgroundColor == null,
                interactive = interactive,
                onStart = { p ->
                    when (t) {
                        Tab.MASKS -> vm.maskDragStart(p)
                        Tab.RETOUCH -> vm.retouchStart(p)
                        Tab.LAYERS -> if (vm.doodleMode) vm.doodleStart(p) else { vm.begin(); vm.dragLayer(p) }
                        else -> {}
                    }
                },
                onMove = { p ->
                    when (t) {
                        Tab.MASKS -> vm.maskDrag(p)
                        Tab.RETOUCH -> vm.retouchMove(p)
                        Tab.LAYERS -> if (vm.doodleMode) vm.doodleMove(p) else vm.dragLayer(p)
                        else -> {}
                    }
                },
                onEnd = {
                    when (t) {
                        Tab.MASKS -> vm.maskDragEnd()
                        Tab.RETOUCH -> vm.retouchEnd()
                        Tab.LAYERS -> if (vm.doodleMode) vm.doodleEnd() else vm.end()
                        else -> {}
                    }
                },
                onTap = { p ->
                    when (t) {
                        Tab.RETOUCH -> vm.retouchTap(p)
                        Tab.LAYERS -> if (!vm.doodleMode) { vm.begin(); vm.dragLayer(p); vm.end() }
                        else -> {}
                    }
                },
                drawExtra = { r -> drawGuides(vm, r) },
            )
            if (!vm.ready) CircularProgressIndicator(Modifier.align(Alignment.Center), color = Gold)
            HistogramView(vm.histogram, Modifier.align(Alignment.TopEnd).padding(8.dp).clickable { vm.showClipping = !vm.showClipping; vm.requestRender() })
            if (vm.showClipping) Text("Clipping: red = highlights, blue = shadows", fontSize = 10.sp, color = Color.White,
                modifier = Modifier.align(Alignment.TopStart).padding(8.dp).background(Color(0x99000000)).padding(4.dp))
            vm.busy?.let {
                Column(Modifier.fillMaxSize().background(Color(0xAA000000)), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = Gold); Spacer(Modifier.height(12.dp)); Text(it, fontSize = 13.sp)
                }
            }
        }

        // ── panel ──
        Box(Modifier.fillMaxWidth().heightIn(max = 290.dp).background(Panel).verticalScroll(rememberScrollState())) {
            Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) { PanelContent(vm) }
        }

        // ── tabs ──
        Row(Modifier.fillMaxWidth().background(Ink).horizontalScroll(rememberScrollState())) {
            for (tab in Tab.entries) {
                val sel = tab == vm.tab
                Text(
                    tab.label, fontSize = 13.sp, color = if (sel) Gold else Color(0xFFB0B0B8),
                    modifier = Modifier.clickable { vm.tab = tab; vm.requestRender() }.padding(horizontal = 14.dp, vertical = 12.dp),
                )
            }
        }
    }

    if (exportOpen) ExportDialog(
        transparent = vm.state.removeBackground && vm.state.backgroundColor == null,
        onDismiss = { exportOpen = false },
        onGo = { opt, share ->
            exportOpen = false
            vm.export(opt, share) { uri, err ->
                if (err != null || uri == null) Toast.makeText(ctx, err ?: "Export failed", Toast.LENGTH_LONG).show()
                else if (share) ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                    type = "image/*"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }, "Share photo"))
                else Toast.makeText(ctx, "Saved to Pictures/JINDA Photo Studio", Toast.LENGTH_LONG).show()
            }
        },
    )
}

@Composable
private fun PanelContent(vm: EditorViewModel) {
    val target = LookTarget(vm.state.look, { l -> vm.edit { it.copy(look = l) } }, vm::begin, vm::end, vm.histogram)
    when (vm.tab) {
        Tab.LIGHT -> {
            ChipRow {
                AssistChip(onClick = { vm.autoEnhance() }, label = { Text("Auto") })
                TextButton(onClick = { vm.commit { it.copy(look = it.look.copy(adj = it.look.adj.copy(exposure = 0f, contrast = 0f, highlights = 0f, shadows = 0f, whites = 0f, blacks = 0f))) } }) { Text("Reset light") }
            }
            SlidersSection(AdjKey.light, target)
        }
        Tab.COLOR -> {
            var sub by remember { mutableIntStateOf(0) }
            ChipRow { listOf("Basic", "Color mixer (HSL)", "Color grading").forEachIndexed { i, n -> Chip(n, sub == i) { sub = i } } }
            when (sub) { 0 -> SlidersSection(AdjKey.color, target); 1 -> HslSection(target); else -> GradeSection(target) }
        }
        Tab.CURVE -> CurveSection(target)
        Tab.EFFECTS -> SlidersSection(AdjKey.effects, target)
        Tab.DETAIL -> { SlidersSection(AdjKey.detail, target); Hint("Zoom is not available yet - sharpen and noise reduction are easiest to judge on the exported photo.") }
        Tab.MASKS -> MaskPanel(vm)
        Tab.PRESETS -> PresetsPanel(vm)
        Tab.RETOUCH -> RetouchPanel(vm)
        Tab.GEOMETRY -> GeometryPanel(vm)
        Tab.LAYERS -> LayersPanel(vm)
        Tab.FRAME -> FramePanel(vm)
        Tab.TOOLS -> ToolsPanel(vm)
    }
}

private fun DrawScope.drawGuides(vm: EditorViewModel, r: Rect) {
    fun pt(p: Pt) = Offset(r.left + p.x * r.width, r.top + p.y * r.height)
    when (vm.tab) {
        Tab.MASKS -> when (val sh = vm.component?.shape) {
            is LinearShape -> {
                val a = pt(Pt(sh.x0, sh.y0)); val b = pt(Pt(sh.x1, sh.y1))
                drawLine(Color.White, a, b, 3f, StrokeCap.Round)
                drawCircle(Gold, 12f, a); drawCircle(Color.White, 10f, b, style = Stroke(3f))
            }
            is RadialShape -> {
                val c = pt(Pt(sh.cx, sh.cy))
                val m = max(r.width, r.height)
                rotate(sh.rotation, c) {
                    drawOval(Color.White, Offset(c.x - sh.rx * m, c.y - sh.ry * m), androidx.compose.ui.geometry.Size(sh.rx * 2 * m, sh.ry * 2 * m), style = Stroke(3f))
                }
                drawCircle(Gold, 8f, c)
            }
            else -> {}
        }
        Tab.RETOUCH -> {
            val m = max(r.width, r.height)
            if (vm.liveStroke.isNotEmpty()) {
                for (p in vm.liveStroke) drawCircle(Color(0x66FF3B30), vm.retouchSize * m / 2f, pt(p))
            }
            vm.cloneSource?.let { s ->
                val c = pt(s)
                drawCircle(Color.White, vm.retouchSize * m / 2f, c, style = Stroke(2f))
                drawLine(Color.White, Offset(c.x - 14f, c.y), Offset(c.x + 14f, c.y), 2f); drawLine(Color.White, Offset(c.x, c.y - 14f), Offset(c.x, c.y + 14f), 2f)
            }
        }
        Tab.LAYERS -> when (val l = vm.layer) {
            is TextLayer -> drawCircle(Gold, 10f, pt(Pt(l.x, l.y)), style = Stroke(3f))
            is StickerLayer -> drawCircle(Gold, 10f, pt(Pt(l.x, l.y)), style = Stroke(3f))
            is ImageLayer -> drawCircle(Gold, 10f, pt(Pt(l.x, l.y)), style = Stroke(3f))
            else -> {}
        }
        else -> {}
    }
}

@Composable
fun ExportDialog(transparent: Boolean, onDismiss: () -> Unit, onGo: (ExportOptions, Boolean) -> Unit) {
    var fmt by remember { mutableStateOf(if (transparent) ExportFormat.PNG else ExportFormat.JPG) }
    var quality by remember { mutableFloatStateOf(92f) }
    var edge by remember { mutableIntStateOf(4096) }
    var up by remember { mutableIntStateOf(1) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Export") },
        text = {
            Column {
                Text("Format", fontSize = 12.sp)
                ChipRow { for (f in ExportFormat.entries) Chip(f.label, fmt == f) { fmt = f } }
                if (transparent && fmt == ExportFormat.JPG) Text("JPG can't hold transparency - PNG will be used.", fontSize = 11.sp, color = Gold)
                if (fmt != ExportFormat.PNG) ParamSlider("Quality", quality, 50f..100f, {}, { quality = it }, {}, default = 92f)
                Text("Size (longest side)", fontSize = 12.sp)
                ChipRow { for ((n, e) in listOf("2048" to 2048, "4096" to 4096, "Max (6000)" to 6000)) Chip(n, edge == e) { edge = e } }
                Text("Upscale", fontSize = 12.sp)
                ChipRow { for (u in listOf(1, 2, 4)) Chip("${u}×", up == u) { up = u } }
                if (up > 1) Text("Smart resample + sharpen, capped at 8192 px. It adds size, not new detail.", fontSize = 11.sp)
            }
        },
        confirmButton = {
            Row {
                TextButton(onClick = { onGo(ExportOptions(fmt, quality.toInt(), edge, up), true) }) { Text("Share") }
                TextButton(onClick = { onGo(ExportOptions(fmt, quality.toInt(), edge, up), false) }) { Text("Save to gallery", color = Gold) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
