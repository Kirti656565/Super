# JINDA PHOTO STUDIO

A professional photo editor for Android (Kotlin · Jetpack Compose), inspired by Lightroom + Snapseed.
Dark studio UI, fully on-device, no accounts, no internet needed.

## Build & run
1. Open this folder in **Android Studio** (Ladybug or newer, JDK 17).
2. Let Gradle sync (needs Google + Maven Central access), pick a device/emulator (Android 10+), press **Run**.
3. Command line: `./gradlew :app:assembleDebug` → `app/build/outputs/apk/debug/app-debug.apk`.

> The `engine` module (all image maths) is plain Kotlin and has unit tests: `./gradlew :engine:test`.
> **Status:** engine + tests were compiled and run (13/13 pass). The Android/Compose UI layer was written without
> an Android SDK available, so it has **not been compiled or run yet** - expect to fix a few compile errors on the
> first build in Android Studio.

## What's inside
**Develop** – exposure, contrast, highlights, shadows, whites, blacks, temperature, tint, vibrance, saturation,
texture, clarity, dehaze, sharpen, noise reduction, vignette, grain · RGB + per-channel **tone curves** ·
**HSL colour mixer** (8 bands) · **colour grading wheels** (shadows / mids / highlights / global, blending, balance) ·
live **histogram** + **clipping warning** · one-tap **Auto** · 14 built-in looks.

**Masks (Lightroom-style)** – brush (size / feather / flow / erase / auto-mask), linear & radial gradients,
**luminance range**, **depth range** (estimated), **colour range**, **subject (AI)**, **sky**.
Combine shapes with **Add / Subtract / Intersect / Invert**, duplicate, hide, amount slider, red **overlay** view.
Each mask has its own light, colour, texture, clarity, dehaze, **blur**, sharpen, noise, **tone curve**, **colour grade** and HSL.

**Retouch** – spot heal, brush-erase objects, clone stamp, remove main subject/person (diffusion fill, not generative).

**Cutout** – on-device background removal (Google ML Kit), transparent PNG or solid-colour backdrop.

**Geometry** – crop with aspect presets, rotate 90°, flip, straighten, vertical/horizontal perspective.

**Creative** – text, emoji stickers, doodle/highlighter, photo layers with blend modes (double exposure),
frames (solid, polaroid, film, rounded), collage maker.

**Workflow** – unlimited undo/redo, hold-to-compare before/after, auto-saved projects, gallery of past edits,
copy/paste settings, batch paste + batch export from the gallery, gallery picker, camera, RAW/DNG import (decoded by Android),
export JPG/PNG/WebP with quality, up to 6000 px, 2×/4× upscale, save to gallery or share.

## Honest limitations
- RAW/DNG files are opened through Android's own decoder (a rendered image), not developed from raw sensor data.
- "Depth" mask and "Sky" mask are heuristics, not a depth sensor / segmentation model.
- Object removal is a diffusion fill: great for dust, wires, small objects; smudgy on large objects over busy backgrounds.
- Upscale is a smart resample + sharpen, not generative super-resolution.
- No pinch-zoom on the canvas yet.
