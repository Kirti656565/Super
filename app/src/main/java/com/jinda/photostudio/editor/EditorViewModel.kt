package com.jinda.photostudio.editor

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.jinda.photostudio.data.ProjectStore
import com.jinda.photostudio.engine.*
import com.jinda.photostudio.ml.SubjectDetector
import com.jinda.photostudio.render.Compositor
import com.jinda.photostudio.render.ExportOptions
import com.jinda.photostudio.render.Exporter
import com.jinda.photostudio.render.PreviewEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.abs

enum class Tab(val label: String) {
    LIGHT("Light"), COLOR("Color"), CURVE("Curve"), EFFECTS("Effects"), DETAIL("Detail"),
    MASKS("Masks"), PRESETS("Presets"), RETOUCH("Retouch"), GEOMETRY("Geometry"),
    LAYERS("Layers"), FRAME("Frame"), TOOLS("Tools");

    /** Tabs where the canvas shows the un-cropped source so touches map straight onto the image. */
    val sourceSpace: Boolean get() = this == MASKS || this == RETOUCH
}

/** Carried between photos for Copy / Paste settings (develop settings + masks + frame; not crop, retouch or layers). */
object SettingsClipboard {
    var copied by mutableStateOf<EditState?>(null)
    fun copy(s: EditState) { copied = s }
    fun applyTo(target: EditState): EditState {
        val c = copied ?: return target
        return target.copy(look = c.look, masks = c.masks, frame = c.frame)
    }
}

fun newId(): String = UUID.randomUUID().toString().take(8)

class EditorViewModel(app: Application, val id: String) : AndroidViewModel(app) {
    val store = ProjectStore(app)

    var state by mutableStateOf(EditState()); private set
    var ready by mutableStateOf(false); private set
    var tab by mutableStateOf(Tab.LIGHT)
    var preview by mutableStateOf<Bitmap?>(null); private set
    var overlay by mutableStateOf<Bitmap?>(null); private set
    var histogram by mutableStateOf<HistogramData?>(null); private set
    var busy by mutableStateOf<String?>(null)
    var message by mutableStateOf<String?>(null)

    var showClipping by mutableStateOf(false)
    var showOriginal by mutableStateOf(false)
    var showMaskOverlay by mutableStateOf(true)

    var canUndo by mutableStateOf(false); private set
    var canRedo by mutableStateOf(false); private set

    // selection
    var selectedMask by mutableStateOf<String?>(null)
    var selectedComp by mutableStateOf<String?>(null)
    var selectedLayer by mutableStateOf<String?>(null)

    // tool settings
    var brushSize by mutableStateOf(0.08f)
    var brushFeather by mutableStateOf(0.6f)
    var brushFlow by mutableStateOf(1f)
    var brushErase by mutableStateOf(false)
    var brushAuto by mutableStateOf(false)
    var retouchKind by mutableStateOf(RetouchKind.HEAL)
    var retouchSize by mutableStateOf(0.05f)
    var cloneSource by mutableStateOf<Pt?>(null)
    var doodleMode by mutableStateOf(false)
    var doodleColor by mutableStateOf(0xFFFFFFFF.toInt())
    var doodleWidth by mutableStateOf(0.008f)
    var doodleHighlighter by mutableStateOf(false)
    var liveStroke by mutableStateOf<List<Pt>>(emptyList()); private set

    var imgW = 1
        private set
    var imgH = 1
        private set

    private var engine: PreviewEngine? = null
    private var previewSource: Bitmap? = null
    private var subject: SubjectMap? = null
    private var pendingSubject: SubjectMap? = null
    private val trigger = Channel<Unit>(Channel.CONFLATED)
    private val undo = ArrayDeque<EditState>()
    private val redo = ArrayDeque<EditState>()
    private var gestureBase: EditState? = null
    private val layerImages = HashMap<String, Bitmap>()

    // render caches (touched only by the render loop)
    private var baseKey = 0
    private var baseBmp: Bitmap? = null
    private var clipBmp: Bitmap? = null
    private var overlayKey = 0

    init {
        viewModelScope.launch(Dispatchers.Default) {
            val bmp = ProjectStore.decode(store.original(id), PREVIEW_EDGE)
            if (bmp == null) { message = "Could not open this photo"; return@launch }
            previewSource = bmp
            imgW = bmp.width; imgH = bmp.height
            subject = store.loadSubject(id)
            engine = PreviewEngine(bmp, subject)
            state = store.loadState(id)
            ready = true
            renderNow()
            for (u in trigger) renderNow()
        }
    }

    // ───────────────────────── rendering ─────────────────────────

    fun requestRender() { trigger.trySend(Unit) }

    private fun renderNow() {
        val eng = engine ?: return
        pendingSubject?.let { eng.setSubject(it); pendingSubject = null }
        val s = state
        val orig = showOriginal
        val t = tab
        val eff = if (orig) EditState() else s
        eng.sync(eff)
        val clip = showClipping
        val key = listOf(eff.look, eff.masks, eff.retouch, eff.removeBackground, eff.backgroundColor, clip, subject != null).hashCode()
        if (key != baseKey || baseBmp == null) {
            baseBmp = eng.renderBase(eff)
            histogram = eng.histogram()
            clipBmp = if (clip) eng.clippingBitmap() else null
            baseKey = key
        }
        val display = (if (clip) clipBmp else baseBmp) ?: return
        val composeState = if (t == Tab.LAYERS) eff.copy(frame = Frame()) else eff
        preview = if (t.sourceSpace) display else Compositor.compose(display, composeState, store.dir(id), layerImages)

        val mask = if (t == Tab.MASKS && showMaskOverlay && !orig) s.masks.firstOrNull { it.id == selectedMask } else null
        if (mask == null) { overlay = null; overlayKey = 0 } else {
            val k = listOf(mask.components, mask.amount, subject != null).hashCode()
            if (k != overlayKey || overlay == null) { overlay = eng.maskOverlay(mask); overlayKey = k }
        }
    }

    // ───────────────────────── editing + history ─────────────────────────

    fun edit(f: (EditState) -> EditState) {
        state = f(state)
        requestRender()
    }

    fun begin() { if (gestureBase == null) gestureBase = state }

    fun end() {
        val base = gestureBase ?: return
        gestureBase = null
        if (base != state) {
            undo.addLast(base); if (undo.size > 100) undo.removeFirst()
            redo.clear()
            syncHistoryFlags()
            persist(false)
        }
    }

    fun commit(f: (EditState) -> EditState) { begin(); edit(f); end() }

    fun undo() {
        val prev = undo.removeLastOrNull() ?: return
        redo.addLast(state); state = prev; syncHistoryFlags(); requestRender(); persist(false)
    }

    fun redo() {
        val next = redo.removeLastOrNull() ?: return
        undo.addLast(state); state = next; syncHistoryFlags(); requestRender(); persist(false)
    }

    private fun syncHistoryFlags() { canUndo = undo.isNotEmpty(); canRedo = redo.isNotEmpty() }

    fun persist(withThumb: Boolean) {
        runCatching { store.saveState(id, state) }
        if (withThumb) runCatching {
            val base = baseBmp ?: return
            val composed = Compositor.compose(base, state, store.dir(id), layerImages)
            val s = 480f / maxOf(composed.width, composed.height)
            val thumb = if (s < 1f) Bitmap.createScaledBitmap(composed, (composed.width * s).toInt().coerceAtLeast(1), (composed.height * s).toInt().coerceAtLeast(1), true) else composed
            store.saveThumb(id, thumb)
        }
    }

    // ───────────────────────── look helpers ─────────────────────────

    fun setLook(f: (Look) -> Look) = edit { it.copy(look = f(it.look)) }

    fun resetLook() = commit { it.copy(look = Look()) }

    fun applyPreset(p: Preset) = commit { it.copy(look = p.look) }

    fun autoEnhance() {
        val bmp = previewSource ?: return
        viewModelScope.launch(Dispatchers.Default) {
            val px = IntArray(bmp.width * bmp.height)
            bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
            val look = Analysis.autoEnhance(px)
            commit { it.copy(look = look) }
        }
    }

    fun copySettings() { SettingsClipboard.copy(state); message = "Settings copied" }
    fun pasteSettings() {
        if (SettingsClipboard.copied == null) { message = "Nothing copied yet"; return }
        commit { SettingsClipboard.applyTo(it) }
        message = "Settings pasted"
    }

    // ───────────────────────── subject / background ─────────────────────────

    fun withSubject(then: () -> Unit) {
        if (subject != null) { then(); return }
        val bmp = previewSource ?: return
        busy = "Detecting subject…"
        viewModelScope.launch {
            val m = SubjectDetector.detect(bmp)
            if (m == null) message = "Couldn't detect a subject in this photo" else {
                subject = m; pendingSubject = m
                withContext(Dispatchers.IO) { store.saveSubject(id, m) }
                then()
            }
            busy = null
            requestRender()
        }
    }

    fun removeBackground(on: Boolean) {
        if (!on) { commit { it.copy(removeBackground = false) }; return }
        withSubject { commit { it.copy(removeBackground = true) } }
    }

    fun removeSubjectFromPhoto() = withSubject {
        commit { it.copy(retouch = it.retouch + RetouchOp(RetouchKind.REMOVE_SUBJECT)) }
    }

    // ───────────────────────── masks ─────────────────────────

    val mask: Mask? get() = state.masks.firstOrNull { it.id == selectedMask }
    val component: MaskComponent? get() = mask?.components?.firstOrNull { it.id == selectedComp }

    fun addMask(shape: MaskShape, name: String) {
        val needsSubject = shape is SubjectShape
        val create = {
            val comp = MaskComponent(newId(), shape)
            val m = Mask(newId(), name, listOf(comp))
            commit { it.copy(masks = it.masks + m) }
            selectedMask = m.id; selectedComp = comp.id
            requestRender()
        }
        if (needsSubject) withSubject(create) else create()
    }

    fun addComponent(shape: MaskShape, op: MaskOp) {
        val m = mask ?: return
        val create = {
            val comp = MaskComponent(newId(), shape, op)
            commit { st -> st.copy(masks = st.masks.map { if (it.id == m.id) it.copy(components = it.components + comp) else it }) }
            selectedComp = comp.id
        }
        if (shape is SubjectShape) withSubject(create) else create()
    }

    fun updateMask(maskId: String, f: (Mask) -> Mask) =
        edit { st -> st.copy(masks = st.masks.map { if (it.id == maskId) f(it) else it }) }

    fun updateComponent(maskId: String, compId: String, f: (MaskComponent) -> MaskComponent) =
        updateMask(maskId) { m -> m.copy(components = m.components.map { if (it.id == compId) f(it) else it }) }

    fun deleteMask(maskId: String) {
        commit { it.copy(masks = it.masks.filterNot { m -> m.id == maskId }) }
        if (selectedMask == maskId) { selectedMask = null; selectedComp = null }
    }

    fun deleteComponent(maskId: String, compId: String) {
        val m = state.masks.firstOrNull { it.id == maskId } ?: return
        if (m.components.size <= 1) { deleteMask(maskId); return }
        commit { st -> st.copy(masks = st.masks.map { if (it.id == maskId) it.copy(components = it.components.filterNot { c -> c.id == compId }) else it }) }
        selectedComp = state.masks.firstOrNull { it.id == maskId }?.components?.firstOrNull()?.id
    }

    fun duplicateMask(maskId: String) {
        val m = state.masks.firstOrNull { it.id == maskId } ?: return
        val copy = m.copy(id = newId(), name = m.name + " copy", components = m.components.map { it.copy(id = newId()) })
        commit { it.copy(masks = it.masks + copy) }
        selectedMask = copy.id; selectedComp = copy.components.first().id
    }

    // canvas gestures in the Masks tab ─ normalised image coordinates
    fun maskDragStart(p: Pt) {
        val m = mask ?: return; val c = component ?: return
        begin()
        when (val sh = c.shape) {
            is BrushShape -> updateComponent(m.id, c.id) {
                it.copy(shape = sh.copy(strokes = sh.strokes + BrushStroke(listOf(p), brushSize, brushFeather, brushFlow, brushErase, brushAuto)))
            }
            is LinearShape -> updateComponent(m.id, c.id) { it.copy(shape = LinearShape(p.x, p.y, p.x, p.y)) }
            is RadialShape -> updateComponent(m.id, c.id) { it.copy(shape = sh.copy(cx = p.x, cy = p.y, rx = 0.01f, ry = 0.01f)) }
            else -> {}
        }
    }

    fun maskDrag(p: Pt) {
        val m = mask ?: return; val c = component ?: return
        when (val sh = c.shape) {
            is BrushShape -> updateComponent(m.id, c.id) {
                val cur = it.shape as BrushShape
                val last = cur.strokes.lastOrNull() ?: return@updateComponent it
                it.copy(shape = cur.copy(strokes = cur.strokes.dropLast(1) + last.copy(points = last.points + p)))
            }
            is LinearShape -> updateComponent(m.id, c.id) { it.copy(shape = (it.shape as LinearShape).copy(x1 = p.x, y1 = p.y)) }
            is RadialShape -> updateComponent(m.id, c.id) {
                val cur = it.shape as RadialShape
                val d = kotlin.math.hypot((p.x - cur.cx) * imgW.toDouble(), (p.y - cur.cy) * imgH.toDouble()).toFloat() / maxOf(imgW, imgH)
                it.copy(shape = cur.copy(rx = d.coerceAtLeast(0.01f), ry = (d * cur.ry / maxOf(cur.rx, 0.01f)).coerceAtLeast(0.01f)))
            }
            else -> {}
        }
    }

    fun maskDragEnd() = end()

    // ───────────────────────── retouch ─────────────────────────

    fun retouchStart(p: Pt) {
        if (retouchKind == RetouchKind.CLONE && cloneSource == null) { cloneSource = p; return }
        liveStroke = listOf(p)
    }
    fun retouchMove(p: Pt) { if (liveStroke.isNotEmpty()) liveStroke = liveStroke + p }
    fun retouchEnd() {
        val pts = liveStroke; liveStroke = emptyList()
        if (pts.isEmpty()) return
        val src = cloneSource
        val op = if (retouchKind == RetouchKind.CLONE) {
            if (src == null) return
            RetouchOp(RetouchKind.CLONE, pts, retouchSize, src.x - pts[0].x, src.y - pts[0].y)
        } else RetouchOp(retouchKind, pts, retouchSize)
        commit { it.copy(retouch = it.retouch + op) }
    }
    fun retouchTap(p: Pt) { retouchStart(p); retouchEnd() }

    // ───────────────────────── geometry ─────────────────────────

    fun setGeometry(f: (Geometry) -> Geometry) = edit { it.copy(geometry = f(it.geometry)) }

    fun rotate90(dir: Int) = commit { it.copy(geometry = it.geometry.copy(rot90 = (it.geometry.rot90 + dir + 4) % 4, cropL = 0f, cropT = 0f, cropR = 1f, cropB = 1f)) }

    fun aspect(ratio: Float?) {
        val g = state.geometry
        val odd = g.rot90 % 2 != 0
        val w0 = if (odd) imgH else imgW; val h0 = if (odd) imgW else imgH
        if (ratio == null) { commit { it.copy(geometry = g.copy(cropL = 0f, cropT = 0f, cropR = 1f, cropB = 1f)) }; return }
        val cur = w0.toFloat() / h0
        val l: Float; val t: Float; val r: Float; val b: Float
        if (cur > ratio) { val cw = ratio / cur; l = (1 - cw) / 2; r = 1 - l; t = 0f; b = 1f }
        else { val ch = cur / ratio; t = (1 - ch) / 2; b = 1 - t; l = 0f; r = 1f }
        commit { it.copy(geometry = g.copy(cropL = l, cropT = t, cropR = r, cropB = b)) }
    }

    // ───────────────────────── layers ─────────────────────────

    val layer: Layer? get() = state.layers.firstOrNull { it.id == selectedLayer }

    fun addLayer(l: Layer) { commit { it.copy(layers = it.layers + l) }; selectedLayer = l.id }

    fun updateLayer(layerId: String, f: (Layer) -> Layer) =
        edit { st -> st.copy(layers = st.layers.map { if (it.id == layerId) f(it) else it }) }

    fun deleteLayer(layerId: String) {
        commit { it.copy(layers = it.layers.filterNot { l -> l.id == layerId }) }
        if (selectedLayer == layerId) selectedLayer = null
    }

    fun moveLayerOrder(layerId: String, delta: Int) = commit { st ->
        val list = st.layers.toMutableList()
        val i = list.indexOfFirst { it.id == layerId }
        val j = i + delta
        if (i < 0 || j !in list.indices) st else { val x = list.removeAt(i); list.add(j, x); st.copy(layers = list) }
    }

    fun addPhotoLayer(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val name = store.addLayerImage(id, uri)
            if (name == null) message = "Couldn't open that photo" else addLayer(ImageLayer(newId(), name))
        }
    }

    fun dragLayer(p: Pt) {
        val l = layer ?: return
        if (l is DoodleLayer) return
        updateLayer(l.id) { it.movedTo(p.x.coerceIn(0f, 1f), p.y.coerceIn(0f, 1f)) }
    }

    fun doodleStart(p: Pt) {
        var l = layer as? DoodleLayer
        begin()
        if (l == null) {
            l = DoodleLayer(newId())
            edit { it.copy(layers = it.layers + l) }
            selectedLayer = l.id
        }
        val stroke = DoodleStroke(listOf(p), doodleColor, doodleWidth, doodleHighlighter)
        updateLayer(l.id) { (it as DoodleLayer).copy(strokes = it.strokes + stroke) }
    }

    fun doodleMove(p: Pt) {
        val l = layer as? DoodleLayer ?: return
        updateLayer(l.id) {
            val d = it as DoodleLayer
            val last = d.strokes.lastOrNull() ?: return@updateLayer it
            d.copy(strokes = d.strokes.dropLast(1) + last.copy(points = last.points + p))
        }
    }

    fun doodleEnd() = end()

    // ───────────────────────── export ─────────────────────────

    /** Renders at full quality on a background thread. [onDone] runs on the calling (main) context via the result. */
    fun export(opt: ExportOptions, share: Boolean, onResult: (Uri?, String?) -> Unit) {
        persist(false)
        busy = "Rendering…"
        val ctx = getApplication<Application>()
        val snapshot = state
        viewModelScope.launch(Dispatchers.Default) {
            var uri: Uri? = null; var err: String? = null
            var edge = opt.maxEdge
            while (true) {
                try {
                    val bmp = Exporter.render(ctx, store, id, snapshot, edge, opt.upscale) { busy = "Rendering… ${(it * 100).toInt()}%" }
                    uri = if (share) Exporter.writeForShare(ctx, bmp, opt) else Exporter.saveToGallery(ctx, bmp, opt)
                    if (uri == null) err = "Couldn't write the file"
                    break
                } catch (oom: OutOfMemoryError) {
                    if (edge <= 1536) { err = "Not enough memory for this export size"; break }
                    edge = (edge * 0.7f).toInt()
                } catch (e: Exception) { err = e.message ?: "Export failed"; break }
            }
            busy = null
            withContext(Dispatchers.Main) { onResult(uri, err) }
        }
    }

    override fun onCleared() {
        persist(true)
        trigger.close()
        super.onCleared()
    }

    class Factory(private val app: Application, private val id: String) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = EditorViewModel(app, id) as T
    }

    companion object {
        const val PREVIEW_EDGE = 1600
    }
}
