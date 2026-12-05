package com.jinda.photostudio.engine

class Preset(val name: String, val look: Look)

object Presets {
    private fun wheel(h: Float, s: Float, l: Float = 0f) = ColorWheel(h, s, l)

    val builtIn: List<Preset> = listOf(
        Preset("Original", Look()),
        Preset("Vivid", Look(Adj(contrast = 18f, vibrance = 35f, saturation = 12f, clarity = 12f))),
        Preset("Matte", Look(Adj(contrast = -12f, blacks = 35f, saturation = -8f),
            ToneCurves(rgb = listOf(Pt(0f, 0.07f), Pt(0.5f, 0.5f), Pt(1f, 0.95f))))),
        Preset("Mono", Look(Adj(saturation = -100f, contrast = 18f, clarity = 15f))),
        Preset("Noir", Look(Adj(saturation = -100f, contrast = 45f, blacks = -25f, vignette = -35f, grain = 25f))),
        Preset("Vintage", Look(Adj(temperature = 18f, saturation = -18f, contrast = -6f, grain = 22f, vignette = -25f),
            ToneCurves(rgb = listOf(Pt(0f, 0.06f), Pt(0.5f, 0.52f), Pt(1f, 0.93f))))),
        Preset("Cinematic", Look(Adj(contrast = 14f, saturation = -6f, vignette = -18f),
            grade = Grade(shadows = wheel(200f, 40f), highlights = wheel(35f, 45f), blending = 60f))),
        Preset("Warm", Look(Adj(temperature = 28f, tint = 4f, vibrance = 14f, highlights = -10f))),
        Preset("Cool", Look(Adj(temperature = -26f, tint = -4f, contrast = 6f))),
        Preset("Fade", Look(Adj(contrast = -22f, blacks = 45f, saturation = -15f, exposure = 0.15f))),
        Preset("Film", Look(Adj(contrast = 10f, saturation = -10f, grain = 30f, highlights = -15f, shadows = 15f),
            ToneCurves(rgb = listOf(Pt(0f, 0.04f), Pt(0.25f, 0.22f), Pt(0.75f, 0.8f), Pt(1f, 0.97f))),
            grade = Grade(shadows = wheel(170f, 20f), highlights = wheel(45f, 25f)))),
        Preset("Soft glow", Look(Adj(clarity = -35f, highlights = -15f, exposure = 0.2f, vibrance = 15f, dehaze = -10f))),
        Preset("HDR", Look(Adj(highlights = -70f, shadows = 60f, clarity = 40f, texture = 30f, vibrance = 25f, dehaze = 15f))),
        Preset("Teal & orange", Look(Adj(contrast = 12f, vibrance = 15f),
            hsl = Hsl(List(8) { i -> when (i) { 1 -> HslBand(0f, 20f, 0f); 4 -> HslBand(-10f, 25f, -10f); 5 -> HslBand(-10f, 15f, -15f); else -> HslBand() } }),
            grade = Grade(shadows = wheel(195f, 35f), highlights = wheel(30f, 30f)))),
    )
}
