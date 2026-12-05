package com.jinda.photostudio.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jinda.photostudio.editor.EditorViewModel
import com.jinda.photostudio.engine.*

@Composable
fun MaskPanel(vm: EditorViewModel) {
    val state = vm.state
    val mask = vm.mask
    var adjustTab by remember { mutableIntStateOf(0) }

    SectionTitle("New mask")
    ChipRow {
        AssistChip(onClick = { vm.addMask(BrushShape(), "Brush") }, label = { Text("Brush") })
        AssistChip(onClick = { vm.addMask(LinearShape(0.5f, 0.25f, 0.5f, 0.65f), "Linear") }, label = { Text("Linear gradient") })
        AssistChip(onClick = { vm.addMask(RadialShape(), "Radial") }, label = { Text("Radial gradient") })
        AssistChip(onClick = { vm.addMask(SubjectShape, "Subject") }, label = { Text("Subject (auto)") })
        AssistChip(onClick = { vm.addMask(SkyShape, "Sky") }, label = { Text("Sky") })
        AssistChip(onClick = { vm.addMask(LuminanceShape(), "Luminance") }, label = { Text("Luminance range") })
        AssistChip(onClick = { vm.addMask(DepthShape(), "Depth") }, label = { Text("Depth range") })
        AssistChip(onClick = { vm.addMask(ColorRangeShape(), "Color range") }, label = { Text("Color range") })
    }

    if (state.masks.isEmpty()) {
        Text("Add a mask, then adjust only the area it covers. Paint or drag on the photo to shape brush and gradient masks.",
            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(14.dp))
        return
    }

    SectionTitle("Masks")
    ChipRow {
        for (m in state.masks) Chip(m.name, m.id == vm.selectedMask) { vm.selectedMask = m.id; vm.selectedComp = m.components.firstOrNull()?.id; vm.requestRender() }
    }
    if (mask == null) return

    // header actions
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { vm.commit { s -> s.copy(masks = s.masks.map { if (it.id == mask.id) it.copy(visible = !it.visible) else it }) } }) {
            Icon(if (mask.visible) Icons.Default.Visibility else Icons.Default.VisibilityOff, "Toggle mask")
        }
        IconButton(onClick = { vm.duplicateMask(mask.id) }) { Icon(Icons.Default.ContentCopy, "Duplicate") }
        IconButton(onClick = { vm.deleteMask(mask.id) }) { Icon(Icons.Default.Delete, "Delete") }
        Spacer(Modifier.weight(1f))
        Text("Show overlay", fontSize = 12.sp)
        Switch(checked = vm.showMaskOverlay, onCheckedChange = { vm.showMaskOverlay = it; vm.requestRender() }, modifier = Modifier.padding(start = 6.dp))
    }
    ParamSlider("Mask amount", mask.amount, 0f..100f, vm::begin, { v -> vm.updateMask(mask.id) { it.copy(amount = v) } }, vm::end, default = 100f)

    // components (the Lightroom "Add / Subtract / Intersect" stack)
    SectionTitle("Shape · combine")
    ChipRow {
        mask.components.forEachIndexed { i, c ->
            val sym = when (c.op) { MaskOp.ADD -> "+"; MaskOp.SUBTRACT -> "−"; MaskOp.INTERSECT -> "∩" }
            Chip("${if (i == 0) "" else "$sym "}${shapeName(c.shape)}${if (c.invert) " (inv)" else ""}", c.id == vm.selectedComp) { vm.selectedComp = c.id }
        }
    }
    ChipRow {
        Text("Add:", fontSize = 12.sp)
        for ((label, shape) in listOf("Brush" to BrushShape(), "Linear" to LinearShape(0.5f, 0.25f, 0.5f, 0.65f), "Radial" to RadialShape(),
            "Luma" to LuminanceShape(), "Depth" to DepthShape(), "Color" to ColorRangeShape(), "Subject" to SubjectShape, "Sky" to SkyShape)) {
            AssistChip(onClick = { vm.addComponent(shape, MaskOp.ADD) }, label = { Text("+ $label", fontSize = 11.sp) })
        }
    }
    ChipRow {
        Text("Subtract:", fontSize = 12.sp)
        for ((label, shape) in listOf("Brush" to BrushShape(), "Linear" to LinearShape(0.5f, 0.25f, 0.5f, 0.65f), "Radial" to RadialShape(), "Luma" to LuminanceShape(), "Depth" to DepthShape())) {
            AssistChip(onClick = { vm.addComponent(shape, MaskOp.SUBTRACT) }, label = { Text("− $label", fontSize = 11.sp) })
        }
    }
    ChipRow {
        Text("Intersect:", fontSize = 12.sp)
        for ((label, shape) in listOf("Luma" to LuminanceShape(), "Depth" to DepthShape(), "Radial" to RadialShape(), "Linear" to LinearShape(0.5f, 0.25f, 0.5f, 0.65f), "Color" to ColorRangeShape())) {
            AssistChip(onClick = { vm.addComponent(shape, MaskOp.INTERSECT) }, label = { Text("∩ $label", fontSize = 11.sp) })
        }
    }

    val comp = vm.component
    if (comp != null) {
        ComponentControls(vm, mask, comp)
    }

    // adjustments applied inside the mask
    SectionTitle("Adjust inside mask")
    ChipRow {
        listOf("Light", "Color", "Effects", "Detail", "Curve", "Grade", "HSL").forEachIndexed { i, n -> Chip(n, adjustTab == i) { adjustTab = i } }
        TextButton(onClick = { vm.commit { s -> s.copy(masks = s.masks.map { if (it.id == mask.id) it.copy(look = Look()) else it }) } }) { Text("Reset") }
    }
    val target = LookTarget(mask.look, { l -> vm.updateMask(mask.id) { it.copy(look = l) } }, vm::begin, vm::end, vm.histogram)
    when (adjustTab) {
        0 -> SlidersSection(AdjKey.light, target)
        1 -> SlidersSection(AdjKey.color, target)
        2 -> SlidersSection(listOf(AdjKey.TEXTURE, AdjKey.CLARITY, AdjKey.DEHAZE, AdjKey.BLUR), target)
        3 -> SlidersSection(AdjKey.detail, target)
        4 -> CurveSection(target)
        5 -> GradeSection(target)
        else -> HslSection(target)
    }
}

private fun shapeName(s: MaskShape) = when (s) {
    is BrushShape -> "Brush"; is LinearShape -> "Linear"; is RadialShape -> "Radial"
    is LuminanceShape -> "Luminance"; is DepthShape -> "Depth"; is ColorRangeShape -> "Color"
    SubjectShape -> "Subject"; SkyShape -> "Sky"
}

@Composable
private fun ComponentControls(vm: EditorViewModel, mask: Mask, comp: MaskComponent) {
    fun upd(f: (MaskShape) -> MaskShape) = vm.updateComponent(mask.id, comp.id) { it.copy(shape = f(it.shape)) }
    SectionTitle("${shapeName(comp.shape)} settings")
    Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Chip("Invert", comp.invert) { vm.commit { s -> s.copy(masks = s.masks.map { m -> if (m.id == mask.id) m.copy(components = m.components.map { if (it.id == comp.id) it.copy(invert = !it.invert) else it }) else m }) } }
        Spacer(Modifier.width(8.dp))
        listOf(MaskOp.ADD to "Add", MaskOp.SUBTRACT to "Subtract", MaskOp.INTERSECT to "Intersect").forEach { (op, n) ->
            Chip(n, comp.op == op) { vm.commit { s -> s.copy(masks = s.masks.map { m -> if (m.id == mask.id) m.copy(components = m.components.map { if (it.id == comp.id) it.copy(op = op) else it }) else m }) } }
            Spacer(Modifier.width(6.dp))
        }
        IconButton(onClick = { vm.deleteComponent(mask.id, comp.id) }) { Icon(Icons.Default.Delete, "Remove shape") }
    }
    when (val sh = comp.shape) {
        is BrushShape -> {
            Text("Paint on the photo. Auto-mask keeps the brush inside similar colours.", fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 14.dp))
            ParamSlider("Size", vm.brushSize * 100f, 1f..40f, {}, { vm.brushSize = it / 100f }, {}, default = 8f)
            ParamSlider("Feather", vm.brushFeather * 100f, 0f..100f, {}, { vm.brushFeather = it / 100f }, {}, default = 60f)
            ParamSlider("Flow", vm.brushFlow * 100f, 5f..100f, {}, { vm.brushFlow = it / 100f }, {}, default = 100f)
            ChipRow {
                Chip("Erase", vm.brushErase) { vm.brushErase = !vm.brushErase }
                Chip("Auto-mask", vm.brushAuto) { vm.brushAuto = !vm.brushAuto }
                TextButton(onClick = { vm.commit { s -> s.copy(masks = s.masks.map { m -> if (m.id == mask.id) m.copy(components = m.components.map { if (it.id == comp.id) it.copy(shape = BrushShape()) else it }) else m }) } }) { Text("Clear strokes") }
            }
        }
        is LinearShape -> Text("Drag on the photo from the bright end to where the effect fades out.", fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 14.dp))
        is RadialShape -> {
            Text("Drag from the centre outward on the photo, then fine-tune below.", fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 14.dp))
            ParamSlider("Width", sh.rx * 100f, 1f..100f, vm::begin, { v -> upd { (it as RadialShape).copy(rx = v / 100f) } }, vm::end, default = 30f)
            ParamSlider("Height", sh.ry * 100f, 1f..100f, vm::begin, { v -> upd { (it as RadialShape).copy(ry = v / 100f) } }, vm::end, default = 20f)
            ParamSlider("Rotation", sh.rotation, -90f..90f, vm::begin, { v -> upd { (it as RadialShape).copy(rotation = v) } }, vm::end)
            ParamSlider("Feather", sh.feather * 100f, 0f..100f, vm::begin, { v -> upd { (it as RadialShape).copy(feather = v / 100f) } }, vm::end, default = 50f)
            ParamSlider("Centre X", sh.cx * 100f, 0f..100f, vm::begin, { v -> upd { (it as RadialShape).copy(cx = v / 100f) } }, vm::end, default = 50f)
            ParamSlider("Centre Y", sh.cy * 100f, 0f..100f, vm::begin, { v -> upd { (it as RadialShape).copy(cy = v / 100f) } }, vm::end, default = 50f)
        }
        is LuminanceShape -> {
            ParamSlider("Range min", sh.min * 100f, 0f..100f, vm::begin, { v -> upd { (it as LuminanceShape).copy(min = v / 100f) } }, vm::end)
            ParamSlider("Range max", sh.max * 100f, 0f..100f, vm::begin, { v -> upd { (it as LuminanceShape).copy(max = v / 100f) } }, vm::end, default = 100f)
            ParamSlider("Smoothness", sh.smooth * 100f, 0f..50f, vm::begin, { v -> upd { (it as LuminanceShape).copy(smooth = v / 100f) } }, vm::end, default = 15f)
        }
        is DepthShape -> {
            Text("Depth is estimated from position in frame and focus - handy for backgrounds, not exact.", fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 14.dp))
            ParamSlider("Near", sh.near * 100f, 0f..100f, vm::begin, { v -> upd { (it as DepthShape).copy(near = v / 100f) } }, vm::end)
            ParamSlider("Far", sh.far * 100f, 0f..100f, vm::begin, { v -> upd { (it as DepthShape).copy(far = v / 100f) } }, vm::end, default = 50f)
            ParamSlider("Smoothness", sh.smooth * 100f, 0f..50f, vm::begin, { v -> upd { (it as DepthShape).copy(smooth = v / 100f) } }, vm::end, default = 15f)
        }
        is ColorRangeShape -> {
            ParamSlider("Hue", sh.hue, 0f..360f, vm::begin, { v -> upd { (it as ColorRangeShape).copy(hue = v) } }, vm::end, default = 210f)
            ParamSlider("Range", sh.range, 5f..120f, vm::begin, { v -> upd { (it as ColorRangeShape).copy(range = v) } }, vm::end, default = 40f)
            ParamSlider("Min saturation", sh.minSat * 100f, 0f..80f, vm::begin, { v -> upd { (it as ColorRangeShape).copy(minSat = v / 100f) } }, vm::end, default = 10f)
        }
        SubjectShape, SkyShape -> Text("Automatic - use Invert to select everything else.", fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 14.dp))
    }
}
