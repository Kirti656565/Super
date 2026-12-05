# JINDA PHOTO STUDIO — Windows

A professional photo editor for **Windows** (Kotlin · Compose Multiplatform Desktop), inspired by Lightroom + Snapseed.
Dark studio UI, fully offline, no accounts. (This project began as an Android app; the Android layer was replaced
by this desktop app and the editing engine was kept unchanged.)

## Run it
Needs **JDK 17+** (Windows 10/11).

```
gradlew.bat :desktop:run
```

## Build an installer (.msi / .exe)
Installers can only be built **on Windows**:

```
gradlew.bat :desktop:packageMsi          # or :desktop:packageExe
```
Output: `desktop\build\compose\binaries\main\msi\JINDA Photo Studio-1.0.0.msi`.
(The MSI target needs the free [WiX Toolset 3](https://wixtoolset.org) installed.)
You can also let GitHub build it: push, open **Actions → Windows build**, download the artifact
(workflow in `.github/workflows/windows.yml`).

## Layout
| module | what |
|---|---|
| `engine/` | pure-Kotlin image engine: develop, curves, HSL, grading, masks, retouch, subject finder — 14 unit tests |
| `desktop/` | Windows app: Compose UI, Java2D compositing, file dialogs, project storage in `%APPDATA%\JindaPhotoStudio` |

`gradlew.bat :engine:test :desktop:test` runs all tests.

## Features
**Develop** – exposure, contrast, highlights, shadows, whites, blacks, temperature, tint, vibrance, saturation,
texture, clarity, dehaze, sharpen, noise reduction, vignette, grain · RGB + per-channel **tone curves** ·
**HSL colour mixer** · **colour grading wheels** · live **histogram** + **clipping warning** · **Auto** · 14 looks.

**Masks (Lightroom-style)** – brush (size / feather / flow / erase / auto-mask), linear & radial gradients,
**luminance range**, **depth range** (estimated), **colour range**, **subject**, **sky**. Combine with
**Add / Subtract / Intersect / Invert**; per-mask light, colour, detail, **blur**, **tone curve**, **colour grade**, HSL; red overlay view.

**Retouch** – spot heal, erase object, clone stamp, remove main subject. **Cutout** – background removal to transparent PNG or solid colour.
**Geometry** – crop + aspect presets, rotate, flip, straighten, perspective. **Creative** – text, vector stickers, doodle/highlighter,
photo layers with blend modes (double exposure), frames, collage maker.
**Workflow** – undo/redo, hold-to-compare, auto-saved projects, gallery of edits, copy/paste settings, batch paste & export,
export JPG/PNG (quality, up to 6000 px, 2×/4× upscale).

**Shortcuts** – `Ctrl+Z` undo · `Ctrl+Y` / `Ctrl+Shift+Z` redo · `Ctrl+E` or `Ctrl+S` export · `Ctrl+Shift+C` / `V` copy / paste settings.

## Status — read this
- Verified by running: the engine (14 tests) and the whole render/export pipeline (5 tests: import, masks, retouch, geometry, layers,
  frames, blend modes, background removal, batch, upscale; output inspected visually).
- The **UI compiles but has not been launched** — the machine it was written on could not download one runtime library from Google's
  Maven. On a normal PC it resolves automatically. Expect a few cosmetic fixes on first launch.

## Differences from the Android version
- Opens JPG, PNG, BMP, GIF, TIFF. **No RAW/DNG** and no WebP export (Java has no decoder/encoder for them).
- **No camera capture** button.
- Subject / background removal uses a built-in method (learns the backdrop from the photo's edges) instead of Google ML Kit, so it
  works best on plain or smooth backgrounds; it is not a trained segmentation model.
- Stickers are colourful vector shapes (Java2D can't render colour emoji).
- Depth/Sky masks are heuristics; object removal is a diffusion fill (good for dust, wires, small objects); upscale is resample + sharpen.
- No canvas zoom yet.
