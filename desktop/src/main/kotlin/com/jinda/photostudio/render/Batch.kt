package com.jinda.photostudio.render

import com.jinda.photostudio.data.Imaging
import com.jinda.photostudio.data.ProjectStore
import com.jinda.photostudio.editor.SettingsClipboard
import com.jinda.photostudio.engine.EditState
import java.io.File
import kotlin.math.max

/** Work done on several projects at once from the gallery. */
object Batch {
    fun paste(store: ProjectStore, ids: Collection<String>, onProgress: (Int, Int) -> Unit) {
        for ((i, id) in ids.withIndex()) {
            onProgress(i, ids.size)
            val s = SettingsClipboard.applyTo(store.loadState(id))
            store.saveState(id, s)
            refreshThumb(store, id, s)
        }
        onProgress(ids.size, ids.size)
    }

    fun exportAll(store: ProjectStore, ids: Collection<String>, opt: ExportOptions, folder: File, onProgress: (Int, Int) -> Unit): Int {
        var ok = 0
        for ((i, id) in ids.withIndex()) {
            onProgress(i, ids.size)
            try {
                val img = Exporter.render(store, id, store.loadState(id), opt.maxEdge, opt.upscale)
                Exporter.write(img, File(folder, "JINDA_${System.currentTimeMillis()}_$i.${opt.format.ext}"), opt)
                ok++
            } catch (e: Throwable) { /* skip this photo and carry on */ }
        }
        onProgress(ids.size, ids.size)
        return ok
    }

    fun refreshThumb(store: ProjectStore, id: String, state: EditState = store.loadState(id)) {
        val src = Imaging.read(store.original(id), 640) ?: return
        val engine = PreviewEngine(src, store.loadSubject(id))
        engine.sync(state)
        val composed = Compositor.compose(engine.renderBase(state), state, store.dir(id), HashMap())
        val s = 480f / max(composed.width, composed.height)
        store.saveThumb(id, if (s < 1f) Imaging.scaled(composed, (composed.width * s).toInt().coerceAtLeast(1), (composed.height * s).toInt().coerceAtLeast(1)) else composed)
    }
}
