package com.jinda.photostudio.engine

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Everything in this file is plain data: the full, serialisable description of an edit. */

@Serializable
data class Pt(val x: Float, val y: Float)

// ───────────────────────────── Develop settings ─────────────────────────────

@Serializable
data class Adj(
    val exposure: Float = 0f,        // EV, -5..5
    val contrast: Float = 0f,        // -100..100
    val highlights: Float = 0f,
    val shadows: Float = 0f,
    val whites: Float = 0f,
    val blacks: Float = 0f,
    val temperature: Float = 0f,
    val tint: Float = 0f,
    val vibrance: Float = 0f,
    val saturation: Float = 0f,
    val texture: Float = 0f,
    val clarity: Float = 0f,
    val dehaze: Float = 0f,
    val sharpen: Float = 0f,         // 0..100
    val noiseReduction: Float = 0f,  // 0..100
    val blur: Float = 0f,            // 0..100 (lens / depth blur, most useful inside masks)
    val grain: Float = 0f,           // 0..100 (global only)
    val vignette: Float = 0f,        // -100..100 (global only)
)

/** Slider descriptor so the UI can be data driven. */
enum class AdjKey(val label: String, val min: Float, val max: Float, val step: Float = 1f) {
    EXPOSURE("Exposure", -5f, 5f, 0.05f),
    CONTRAST("Contrast", -100f, 100f),
    HIGHLIGHTS("Highlights", -100f, 100f),
    SHADOWS("Shadows", -100f, 100f),
    WHITES("Whites", -100f, 100f),
    BLACKS("Blacks", -100f, 100f),
    TEMPERATURE("Temperature", -100f, 100f),
    TINT("Tint", -100f, 100f),
    VIBRANCE("Vibrance", -100f, 100f),
    SATURATION("Saturation", -100f, 100f),
    TEXTURE("Texture", -100f, 100f),
    CLARITY("Clarity", -100f, 100f),
    DEHAZE("Dehaze", -100f, 100f),
    SHARPEN("Sharpen", 0f, 100f),
    NOISE("Noise reduction", 0f, 100f),
    BLUR("Blur", 0f, 100f),
    GRAIN("Grain", 0f, 100f),
    VIGNETTE("Vignette", -100f, 100f);

    fun get(a: Adj): Float = when (this) {
        EXPOSURE -> a.exposure; CONTRAST -> a.contrast; HIGHLIGHTS -> a.highlights
        SHADOWS -> a.shadows; WHITES -> a.whites; BLACKS -> a.blacks
        TEMPERATURE -> a.temperature; TINT -> a.tint; VIBRANCE -> a.vibrance
        SATURATION -> a.saturation; TEXTURE -> a.texture; CLARITY -> a.clarity
        DEHAZE -> a.dehaze; SHARPEN -> a.sharpen; NOISE -> a.noiseReduction
        BLUR -> a.blur; GRAIN -> a.grain; VIGNETTE -> a.vignette
    }

    fun set(a: Adj, v: Float): Adj = when (this) {
        EXPOSURE -> a.copy(exposure = v); CONTRAST -> a.copy(contrast = v)
        HIGHLIGHTS -> a.copy(highlights = v); SHADOWS -> a.copy(shadows = v)
        WHITES -> a.copy(whites = v); BLACKS -> a.copy(blacks = v)
        TEMPERATURE -> a.copy(temperature = v); TINT -> a.copy(tint = v)
        VIBRANCE -> a.copy(vibrance = v); SATURATION -> a.copy(saturation = v)
        TEXTURE -> a.copy(texture = v); CLARITY -> a.copy(clarity = v)
        DEHAZE -> a.copy(dehaze = v); SHARPEN -> a.copy(sharpen = v)
        NOISE -> a.copy(noiseReduction = v); BLUR -> a.copy(blur = v)
        GRAIN -> a.copy(grain = v); VIGNETTE -> a.copy(vignette = v)
    }

    companion object {
        val light = listOf(EXPOSURE, CONTRAST, HIGHLIGHTS, SHADOWS, WHITES, BLACKS)
        val color = listOf(TEMPERATURE, TINT, VIBRANCE, SATURATION)
        val effects = listOf(TEXTURE, CLARITY, DEHAZE, VIGNETTE, GRAIN)
        val detail = listOf(SHARPEN, NOISE)
    }
}

@Serializable
data class ToneCurves(
    val rgb: List<Pt> = LINE,
    val r: List<Pt> = LINE,
    val g: List<Pt> = LINE,
    val b: List<Pt> = LINE,
) {
    val isIdentity: Boolean get() = rgb == LINE && r == LINE && g == LINE && b == LINE

    companion object {
        val LINE: List<Pt> = listOf(Pt(0f, 0f), Pt(1f, 1f))
    }
}

@Serializable
data class HslBand(val hue: Float = 0f, val sat: Float = 0f, val lum: Float = 0f)

@Serializable
data class Hsl(val bands: List<HslBand> = List(8) { HslBand() }) {
    val isIdentity: Boolean get() = bands.all { it == HslBand() }

    companion object {
        val names = listOf("Red", "Orange", "Yellow", "Green", "Aqua", "Blue", "Purple", "Magenta")
        val centers = floatArrayOf(0f, 30f, 60f, 120f, 180f, 240f, 270f, 320f)
        /** Swatch colours for the UI (ARGB). */
        val swatches = intArrayOf(
            0xFFE53935.toInt(), 0xFFFB8C00.toInt(), 0xFFFDD835.toInt(), 0xFF43A047.toInt(),
            0xFF00ACC1.toInt(), 0xFF1E88E5.toInt(), 0xFF8E24AA.toInt(), 0xFFD81B60.toInt(),
        )
    }
}

@Serializable
data class ColorWheel(val hue: Float = 0f, val sat: Float = 0f, val lum: Float = 0f) {
    val isIdentity: Boolean get() = sat == 0f && lum == 0f
}

@Serializable
data class Grade(
    val shadows: ColorWheel = ColorWheel(),
    val midtones: ColorWheel = ColorWheel(),
    val highlights: ColorWheel = ColorWheel(),
    val global: ColorWheel = ColorWheel(),
    val blending: Float = 50f,   // 0..100
    val balance: Float = 0f,     // -100..100
) {
    val isIdentity: Boolean
        get() = shadows.isIdentity && midtones.isIdentity && highlights.isIdentity && global.isIdentity
}

/** One complete "look": used for the global edit, for every mask and for presets. */
@Serializable
data class Look(
    val adj: Adj = Adj(),
    val curves: ToneCurves = ToneCurves(),
    val hsl: Hsl = Hsl(),
    val grade: Grade = Grade(),
) {
    val isIdentity: Boolean get() = this == Look()
}

// ───────────────────────────────── Masks ─────────────────────────────────

enum class MaskOp { ADD, SUBTRACT, INTERSECT }

@Serializable
data class BrushStroke(
    val points: List<Pt>,
    val size: Float = 0.06f,      // brush diameter as a fraction of the longest image side
    val feather: Float = 0.5f,    // 0 hard .. 1 soft
    val flow: Float = 1f,         // 0..1
    val erase: Boolean = false,
    val auto: Boolean = false,    // auto-mask: stay inside similar colours
)

@Serializable
sealed interface MaskShape

@Serializable @SerialName("brush")
data class BrushShape(val strokes: List<BrushStroke> = emptyList()) : MaskShape

/** Gradient: fully selected at (x0,y0), fading to nothing at (x1,y1). Coordinates 0..1. */
@Serializable @SerialName("linear")
data class LinearShape(val x0: Float, val y0: Float, val x1: Float, val y1: Float) : MaskShape

/** Ellipse. rx/ry are fractions of the longest side. */
@Serializable @SerialName("radial")
data class RadialShape(
    val cx: Float = 0.5f, val cy: Float = 0.5f,
    val rx: Float = 0.3f, val ry: Float = 0.2f,
    val rotation: Float = 0f, val feather: Float = 0.5f,
) : MaskShape

/** Select by brightness range, 0..1. */
@Serializable @SerialName("luma")
data class LuminanceShape(val min: Float = 0.5f, val max: Float = 1f, val smooth: Float = 0.15f) : MaskShape

/** Select by estimated depth, 0 = near .. 1 = far. */
@Serializable @SerialName("depth")
data class DepthShape(val near: Float = 0f, val far: Float = 0.5f, val smooth: Float = 0.15f) : MaskShape

@Serializable @SerialName("color")
data class ColorRangeShape(val hue: Float = 210f, val range: Float = 40f, val minSat: Float = 0.1f) : MaskShape

@Serializable @SerialName("subject")
data object SubjectShape : MaskShape

@Serializable @SerialName("sky")
data object SkyShape : MaskShape

@Serializable
data class MaskComponent(
    val id: String,
    val shape: MaskShape,
    val op: MaskOp = MaskOp.ADD,
    val invert: Boolean = false,
)

@Serializable
data class Mask(
    val id: String,
    val name: String,
    val components: List<MaskComponent>,
    val look: Look = Look(),
    val amount: Float = 100f,
    val visible: Boolean = true,
)

// ─────────────────────────────── Retouch ───────────────────────────────

enum class RetouchKind { HEAL, ERASE, CLONE, REMOVE_SUBJECT }

@Serializable
data class RetouchOp(
    val kind: RetouchKind,
    val points: List<Pt> = emptyList(),
    val size: Float = 0.04f,
    val srcDx: Float = 0f,   // clone source offset (fraction of width / height)
    val srcDy: Float = 0f,
)

// ───────────────────────────── Geometry & layers ─────────────────────────────

@Serializable
data class Geometry(
    val cropL: Float = 0f, val cropT: Float = 0f, val cropR: Float = 1f, val cropB: Float = 1f,
    val straighten: Float = 0f,   // degrees, -45..45
    val rot90: Int = 0,           // quarter turns clockwise
    val flipH: Boolean = false,
    val flipV: Boolean = false,
    val vertical: Float = 0f,     // keystone, -100..100
    val horizontal: Float = 0f,
) {
    val isIdentity: Boolean get() = this == Geometry()
}

enum class BlendKind { NORMAL, MULTIPLY, SCREEN, OVERLAY, DARKEN, LIGHTEN, ADD, DIFFERENCE }

@Serializable
sealed interface Layer {
    val id: String
    val visible: Boolean
    val opacity: Float
    val blend: BlendKind
}

@Serializable @SerialName("text")
data class TextLayer(
    override val id: String,
    val text: String,
    val x: Float = 0.5f, val y: Float = 0.5f,
    val size: Float = 0.08f,         // fraction of output height
    val color: Int = -1,             // ARGB
    val rotation: Float = 0f,
    val bold: Boolean = true,
    override val visible: Boolean = true,
    override val opacity: Float = 1f,
    override val blend: BlendKind = BlendKind.NORMAL,
) : Layer

@Serializable @SerialName("sticker")
data class StickerLayer(
    override val id: String,
    val emoji: String,              // sticker key, e.g. "heart" (see Stickers.all)
    val x: Float = 0.5f, val y: Float = 0.5f,
    val size: Float = 0.15f,
    val color: Int = 0xFFFF4081.toInt(),
    val rotation: Float = 0f,
    override val visible: Boolean = true,
    override val opacity: Float = 1f,
    override val blend: BlendKind = BlendKind.NORMAL,
) : Layer

@Serializable
data class DoodleStroke(
    val points: List<Pt>,
    val color: Int = -1,
    val width: Float = 0.01f,      // fraction of output height
    val highlighter: Boolean = false,
)

@Serializable @SerialName("doodle")
data class DoodleLayer(
    override val id: String,
    val strokes: List<DoodleStroke> = emptyList(),
    override val visible: Boolean = true,
    override val opacity: Float = 1f,
    override val blend: BlendKind = BlendKind.NORMAL,
) : Layer

/** A second photo laid over the edit (double exposure / overlay). [file] lives in the project folder. */
@Serializable @SerialName("image")
data class ImageLayer(
    override val id: String,
    val file: String,
    val x: Float = 0.5f, val y: Float = 0.5f,
    val scale: Float = 1f,           // 1 = fits (cover) the output
    val rotation: Float = 0f,
    override val visible: Boolean = true,
    override val opacity: Float = 0.5f,
    override val blend: BlendKind = BlendKind.SCREEN,
) : Layer

fun Layer.withCommon(visible: Boolean = this.visible, opacity: Float = this.opacity, blend: BlendKind = this.blend): Layer =
    when (this) {
        is TextLayer -> copy(visible = visible, opacity = opacity, blend = blend)
        is StickerLayer -> copy(visible = visible, opacity = opacity, blend = blend)
        is DoodleLayer -> copy(visible = visible, opacity = opacity, blend = blend)
        is ImageLayer -> copy(visible = visible, opacity = opacity, blend = blend)
    }

fun Layer.movedTo(nx: Float, ny: Float): Layer = when (this) {
    is TextLayer -> copy(x = nx, y = ny)
    is StickerLayer -> copy(x = nx, y = ny)
    is ImageLayer -> copy(x = nx, y = ny)
    is DoodleLayer -> this
}

enum class FrameStyle { NONE, SOLID, POLAROID, FILM, ROUNDED }

@Serializable
data class Frame(
    val style: FrameStyle = FrameStyle.NONE,
    val color: Int = -1,
    val thickness: Float = 0.04f,   // fraction of the shorter side
)

/** The full document. Immutable so undo/redo is just a list of these. */
@Serializable
data class EditState(
    val look: Look = Look(),
    val masks: List<Mask> = emptyList(),
    val retouch: List<RetouchOp> = emptyList(),
    val geometry: Geometry = Geometry(),
    val layers: List<Layer> = emptyList(),
    val frame: Frame = Frame(),
    val removeBackground: Boolean = false,
    val backgroundColor: Int? = null,   // when background is removed: fill colour, null = transparent
)

object Stickers {
    val all = listOf("heart", "star", "sparkle", "sun", "moon", "bolt", "circle", "ring", "arrow", "flower", "crown", "bubble")
}
