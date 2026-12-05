package com.jinda.photostudio.render

import android.content.Context
import com.jinda.photostudio.data.ProjectStore
import com.jinda.photostudio.editor.SettingsClipboard
import com.jinda.photostudio.engine.EditState
import kotlin.math.max

/** Work done on several projects at once from the gallery. */
object Batch {
    /** Pastes the copied settings onto [ids] and refreshes their thumbnails. */
    fun paste(ctx: Context, store: ProjectStore, ids: Collection<String>, onProgress: (Int, Int) -> Unit) {
        var i = 0
        for (id in ids) {
            onProgress(i++, ids.size)
            val s = SettingsClipboard.applyTo(store.loadState(id))
            store.saveState(id, s)
            refreshThumb(store, id, s)
        }
        onProgress(ids.size, ids.size)
    }

    fun exportAll(ctx: Context, store: ProjectStore, ids: Collection<String>, opt: ExportOptions, onProgress: (Int, Int) -> Unit): Int {
        var ok = 0
        for ((i, id) in ids.withIndex()) {
            onProgress(i, ids.size)
            try {
                val bmp = Exporter.render(ctx, store, id, store.loadState(id), opt.maxEdge, opt.upscale)
                if (Exporter.saveToGallery(ctx, bmp, opt) != null) ok++
                bmp.recycle()
            } catch (e: Throwable) { /* skip this photo, carry on with the rest */ }
        }
        onProgress(ids.size, ids.size)
        return ok
    }

    fun refreshThumb(store: ProjectStore, id: String, state: EditState = store.loadState(id)) {
        val src = ProjectStore.decode(store.original(id), 640) ?: return
        val engine = PreviewEngine(src, store.loadSubject(id))
        engine.sync(state)
        val base = engine.renderBase(state)
        val composed = Compositor.compose(base, state, store.dir(id), HashMap())
        val s = 480f / max(composed.width, composed.height)
        val thumb = if (s < 1f) android.graphics.Bitmap.createScaledBitmap(composed, (composed.width * s).toInt().coerceAtLeast(1), (composed.height * s).toInt().coerceAtLeast(1), true) else composed
        store.saveThumb(id, thumb)
    }
}
