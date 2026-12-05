package com.jinda.photostudio.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.net.Uri
import com.jinda.photostudio.engine.EditState
import com.jinda.photostudio.engine.SubjectMap
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/** Projects live in filesDir/projects/<id>/{original.jpg, state.json, thumb.jpg, subject.png, layer_*.jpg}. */
class ProjectStore(private val ctx: Context) {
    private val root = File(ctx.filesDir, "projects").apply { mkdirs() }
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

    fun dir(id: String) = File(root, id)
    fun original(id: String) = File(dir(id), "original.jpg")
    fun thumb(id: String) = File(dir(id), "thumb.jpg")
    private fun stateFile(id: String) = File(dir(id), "state.json")
    private fun subjectFile(id: String) = File(dir(id), "subject.png")

    /** Newest first. */
    fun list(): List<String> =
        (root.listFiles { f -> f.isDirectory && original(f.name).exists() } ?: emptyArray())
            .sortedByDescending { maxOf(stateFile(it.name).lastModified(), original(it.name).lastModified()) }
            .map { it.name }

    fun importUri(uri: Uri): String? {
        val bmp = decode(ctx, uri, MAX_IMPORT_EDGE) ?: return null
        return createFromBitmap(bmp)
    }

    fun createFromBitmap(bmp: Bitmap): String {
        val id = UUID.randomUUID().toString().take(12)
        dir(id).mkdirs()
        original(id).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        saveState(id, EditState())
        return id
    }

    fun loadState(id: String): EditState = try {
        json.decodeFromString<EditState>(stateFile(id).readText())
    } catch (e: Exception) { EditState() }

    fun saveState(id: String, s: EditState) {
        stateFile(id).writeText(json.encodeToString(s))
    }

    fun saveThumb(id: String, bmp: Bitmap) {
        thumb(id).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
    }

    fun delete(id: String) { dir(id).deleteRecursively() }

    fun addLayerImage(id: String, uri: Uri): String? {
        val bmp = decode(ctx, uri, 2048) ?: return null
        val name = "layer_" + UUID.randomUUID().toString().take(8) + ".jpg"
        File(dir(id), name).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        return name
    }

    fun saveSubject(id: String, map: SubjectMap) {
        val px = IntArray(map.w * map.h) { ((map.data[it].coerceIn(0f, 1f) * 255f).toInt()) shl 24 }
        val bmp = Bitmap.createBitmap(px, map.w, map.h, Bitmap.Config.ARGB_8888)
        subjectFile(id).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    fun loadSubject(id: String): SubjectMap? {
        val f = subjectFile(id)
        if (!f.exists()) return null
        val bmp = decode(f, 4096) ?: return null
        val px = IntArray(bmp.width * bmp.height)
        bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        return SubjectMap(bmp.width, bmp.height, FloatArray(px.size) { (px[it] ushr 24) / 255f })
    }

    fun hasSubject(id: String) = subjectFile(id).exists()

    companion object {
        const val MAX_IMPORT_EDGE = 6000

        fun decode(ctx: Context, uri: Uri, maxEdge: Int): Bitmap? = try {
            finish(ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { d, info, _ -> configure(d, info.size.width, info.size.height, maxEdge) })
        } catch (e: Throwable) { null }

        fun decode(file: File, maxEdge: Int): Bitmap? = try {
            finish(ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { d, info, _ -> configure(d, info.size.width, info.size.height, maxEdge) })
        } catch (e: Throwable) { null }

        private fun configure(d: ImageDecoder, w: Int, h: Int, maxEdge: Int) {
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            d.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
            val m = max(w, h)
            if (m > maxEdge) {
                val s = maxEdge / m.toFloat()
                d.setTargetSize(max(1, (w * s).roundToInt()), max(1, (h * s).roundToInt()))
            }
        }

        private fun finish(b: Bitmap): Bitmap =
            if (b.config == Bitmap.Config.ARGB_8888) b else b.copy(Bitmap.Config.ARGB_8888, false)
    }
}
