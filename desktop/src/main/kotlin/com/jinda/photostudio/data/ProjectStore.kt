package com.jinda.photostudio.data

import com.jinda.photostudio.engine.EditState
import com.jinda.photostudio.engine.SubjectMap
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.awt.image.BufferedImage
import java.io.File
import java.util.UUID

/** Projects live in %APPDATA%\JindaPhotoStudio\projects\<id>\{original.jpg, state.json, thumb.jpg, subject.png, layer_*.jpg}. */
class ProjectStore(root: File = defaultRoot()) {
    private val root = File(root, "projects").apply { mkdirs() }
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

    fun importFile(file: File): String? {
        val img = Imaging.read(file, MAX_IMPORT_EDGE) ?: return null
        return createFromImage(img)
    }

    fun createFromImage(img: BufferedImage): String {
        val id = UUID.randomUUID().toString().take(12)
        dir(id).mkdirs()
        original(id).outputStream().use { Imaging.writeJpeg(img, it, 95) }
        saveState(id, EditState())
        return id
    }

    fun loadState(id: String): EditState = try {
        json.decodeFromString<EditState>(stateFile(id).readText())
    } catch (e: Exception) { EditState() }

    fun saveState(id: String, s: EditState) { stateFile(id).writeText(json.encodeToString(s)) }

    fun saveThumb(id: String, img: BufferedImage) { thumb(id).outputStream().use { Imaging.writeJpeg(img, it, 85) } }

    fun delete(id: String) { dir(id).deleteRecursively() }

    fun addLayerImage(id: String, file: File): String? {
        val img = Imaging.read(file, 2048) ?: return null
        val name = "layer_" + UUID.randomUUID().toString().take(8) + ".jpg"
        File(dir(id), name).outputStream().use { Imaging.writeJpeg(img, it, 92) }
        return name
    }

    fun saveSubject(id: String, map: SubjectMap) {
        val px = IntArray(map.w * map.h) { ((map.data[it].coerceIn(0f, 1f) * 255f).toInt()) shl 24 }
        subjectFile(id).outputStream().use { Imaging.writePng(Imaging.fromPixels(px, map.w, map.h), it) }
    }

    fun loadSubject(id: String): SubjectMap? {
        val f = subjectFile(id)
        if (!f.exists()) return null
        val img = Imaging.read(f, 4096) ?: return null
        val px = Imaging.pixels(img)
        return SubjectMap(img.width, img.height, FloatArray(px.size) { (px[it] ushr 24) / 255f })
    }

    companion object {
        const val MAX_IMPORT_EDGE = 6000

        fun defaultRoot(): File {
            val base = System.getenv("APPDATA")?.takeIf { it.isNotBlank() } ?: System.getProperty("user.home")
            return File(base, "JindaPhotoStudio").apply { mkdirs() }
        }

        /** Where exported photos go by default: Pictures\JINDA Photo Studio. */
        fun picturesDir(): File {
            val pics = File(System.getProperty("user.home"), "Pictures")
            return File(if (pics.exists()) pics else File(System.getProperty("user.home")), "JINDA Photo Studio").apply { mkdirs() }
        }
    }
}
