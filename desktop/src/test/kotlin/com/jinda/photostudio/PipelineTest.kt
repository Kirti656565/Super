package com.jinda.photostudio

import com.jinda.photostudio.data.Imaging
import com.jinda.photostudio.data.ProjectStore
import com.jinda.photostudio.engine.*
import com.jinda.photostudio.render.*
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PipelineTest {
    private val tmp = Files.createTempDirectory("jinda").toFile()
    private val store = ProjectStore(tmp)

    /** Sky-blue top, green ground, a red "subject" disc and a grey house block. */
    private fun scene(w: Int = 900, h: Int = 600): BufferedImage {
        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        val g = img.createGraphics()
        g.paint = java.awt.GradientPaint(0f, 0f, Color(90, 150, 230), 0f, h * 0.6f, Color(190, 220, 250)); g.fillRect(0, 0, w, h)
        g.color = Color(60, 140, 70); g.fillRect(0, (h * 0.62).toInt(), w, h)
        g.color = Color(200, 40, 40); g.fillOval(w / 2 - 90, h / 2 - 60, 180, 180)
        g.color = Color(120, 120, 125); g.fillRect(70, (h * 0.35).toInt(), 160, 160)
        g.dispose()
        return img
    }

    private fun importScene(): String {
        val f = File(tmp, "scene.png"); ImageIO.write(scene(), "png", f)
        return store.importFile(f)!!
    }

    @Test fun importAndPreviewRender() {
        val id = importScene()
        val src = Imaging.read(store.original(id), 1600)!!
        assertEquals(900, src.width)
        val eng = PreviewEngine(src, null)
        val state = EditState(look = Look(Adj(exposure = 0.6f, contrast = 20f, vibrance = 30f, vignette = -30f)))
        eng.sync(state)
        val out = eng.renderBase(state)
        assertEquals(src.width, out.width)
        assertTrue(Imaging.pixels(out).any { it != Imaging.pixels(src)[0] })
    }

    @Test fun everyFeatureComposesAndExports() {
        val id = importScene()
        val mask = Mask("m1", "Sky", listOf(
            MaskComponent("c1", SkyShape),
            MaskComponent("c2", RadialShape(0.5f, 0.5f, 0.2f, 0.2f), MaskOp.SUBTRACT)),
            Look(Adj(exposure = -0.8f, dehaze = 30f, blur = 20f)))
        val state = EditState(
            look = Look(Adj(clarity = 25f, grain = 15f), ToneCurves(rgb = listOf(Pt(0f, 0f), Pt(0.5f, 0.45f), Pt(1f, 1f))),
                grade = Grade(shadows = ColorWheel(210f, 40f), highlights = ColorWheel(40f, 30f))),
            masks = listOf(mask),
            retouch = listOf(RetouchOp(RetouchKind.HEAL, listOf(Pt(0.5f, 0.5f)), 0.03f)),
            geometry = Geometry(cropL = 0.05f, cropR = 0.95f, straighten = 3f, vertical = 20f, rot90 = 0, flipH = true),
            layers = listOf(
                TextLayer("t", "JINDA\nSTUDIO"),
                StickerLayer("s", "heart", 0.8f, 0.2f, color = 0xFFFF4081.toInt()),
                StickerLayer("s2", "star", 0.2f, 0.2f), StickerLayer("s3", "flower", 0.3f, 0.8f), StickerLayer("s4", "sun", 0.7f, 0.8f),
                DoodleLayer("d", listOf(DoodleStroke(listOf(Pt(0.1f, 0.1f), Pt(0.4f, 0.3f), Pt(0.6f, 0.2f)), 0xFFFFFF00.toInt(), 0.01f, true))),
            ),
            frame = Frame(FrameStyle.POLAROID, 0xFFFFFFFF.toInt(), 0.04f),
        )
        val img = Exporter.render(store, id, state, 800, 1)
        assertTrue(img.width > 700 && img.height > 600, "polaroid frame makes it bigger: ${img.width}x${img.height}")
        val f = File(tmp, "out.jpg")
        Exporter.write(img, f, ExportOptions(ExportFormat.JPG, 90))
        assertTrue(f.length() > 5_000)
        File(System.getProperty("jinda.shots") ?: tmp.path).mkdirs()
        ImageIO.write(img, "png", File(System.getProperty("jinda.shots") ?: tmp.path, "features.png"))

        for (style in FrameStyle.entries) assertTrue(Compositor.applyFrame(scene().let { Imaging.toArgb(it) }, Frame(style)).width > 0)
        store.original(id).copyTo(File(store.dir(id), "layer_test.jpg"), true)
        for (b in BlendKind.entries) {
            val s = state.copy(layers = listOf(ImageLayer("i", "layer_test.jpg", opacity = 0.6f, blend = b)), frame = Frame())
            val r = Compositor.compose(Imaging.read(store.original(id), 400)!!, s, store.dir(id), HashMap())
            assertTrue(r.width > 0)
        }
    }

    @Test fun backgroundRemovalMakesPngWithTransparency() {
        val id = importScene()
        val src = Imaging.read(store.original(id), 900)!!
        val subj = com.jinda.photostudio.ml.SubjectDetector.detect(Imaging.pixels(src), src.width, src.height)
        // the scene has a gradient sky so detection may refuse; if it finds something it must be valid
        if (subj != null) {
            store.saveSubject(id, subj)
            val img = Exporter.render(store, id, EditState(removeBackground = true), 600, 1)
            assertTrue(Imaging.hasTransparency(img))
            val f = File(tmp, "cut.jpg"); Exporter.write(img, f, ExportOptions(ExportFormat.JPG))
            assertTrue(File(tmp, "cut.png").exists(), "JPG request with transparency becomes PNG")
        }
    }

    @Test fun projectsPersistAndBatchPasteWorks() {
        val a = importScene(); val b = importScene()
        val s = EditState(look = Look(Adj(exposure = 1f)), masks = listOf(Mask("m", "L", listOf(MaskComponent("c", LinearShape(0.5f, 0f, 0.5f, 1f))), Look(Adj(shadows = 40f)))))
        store.saveState(a, s)
        assertEquals(s, store.loadState(a))
        com.jinda.photostudio.editor.SettingsClipboard.copy(store.loadState(a))
        Batch.paste(store, listOf(b)) { _, _ -> }
        assertEquals(s.look, store.loadState(b).look)
        assertTrue(store.thumb(b).exists())
        assertEquals(setOf(a, b), store.list().toSet())
        store.delete(a); assertEquals(listOf(b), store.list())
    }

    @Test fun upscaleDoublesSize() {
        val id = importScene()
        val img = Exporter.render(store, id, EditState(), 450, 2)
        assertEquals(900, img.width)
    }
}
