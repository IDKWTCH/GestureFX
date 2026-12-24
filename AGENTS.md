# AGENTS.md — GestureFX Handoff Guide

## Purpose
Immediate context file so any agent opening a fresh chat attached to **GestureFX** can start coding right away with all design decisions intact.

## Key Decisions (Already Locked)
- **Concept:** Real-time, 100% offline mobile camera VFX & hand-gesture studio featuring **freeze-patch invisibility**, **clean-plate Predator cloak**, **two-hand live portals** (incl. past-time window!), **clone trails**, **slit-scan**, **GPU fluids**, **optical-flow datamoshing**, and future **`MobileSAM2`** point-to-mask.
- **Primary Platform:** Android first (`Kotlin` + `CameraX` + `OpenGL ES 3.0` `GLSL` + `MediaPipe Tasks` + `MediaCodec`/`MediaMuxer`), with optional `C++` NDK for heavy CV/compute. Future iOS port uses `Swift` + `AVFoundation` + `Apple Vision` + `Metal`.
- **Target Hardware:** Runs adaptively across Android 10+ devices; developer also tests on **Poco X7 Pro (Dimensity 8400-Ultra, Mali-G720 MC7, OLED 120Hz)**. Keep `OpenGL ES 3.0` as the universal baseline before adding optional `Vulkan` compute paths.
- **Critical Pipeline Rules:**
  - Keep camera frames on the GPU (zero-copy `GL_TEXTURE_EXTERNAL_OES` → FBO → encoder `EGLSurface`).
  - Run `MediaPipe` on a decoupled worker **every 2–3 frames** on a downscaled buffer — never block the 60fps render thread!
  - Always stabilize landmarks with **`One Euro Filter`** and smooth discrete gestures with **`Temporal Majority Voting`** + cooldown debounce.
  - Always normalize pinch distance by **palm scale** (`wrist ↔ middle_mcp`), never raw pixel thresholds.
  - Record real MP4 video **with synced audio** via `MediaCodec` + `MediaMuxer` (not screen capture hacks).

## Non-Goals (For MVP)
- No cloud rendering, login, watermarks, ads, or social feed.
- Do not start with `MobileSAM2` or 3D holograms before **Phase 0 & Phase 1** (`Freeze Patch` + `Hand Portal` + real MP4 recording) are rock-solid at 60fps.

## Recommended First Task in a New Chat
Start **Phase 0** in [`docs/ROADMAP.md`](docs/ROADMAP.md):
1. Scaffold minimal Android app (`Kotlin` + `Jetpack Compose`) with `CameraX` rendering into an `OpenGL ES 3.0` shader pipeline.
2. Add `IShaderPass` interface + `MediaCodec`/`MediaMuxer` MP4+audio recording.
3. Verify `60 fps` live preview and clean saved MP4 before wiring `MediaPipe` in Phase 1.

## Full Docs
- [`README.md`](README.md)
- [`docs/FEATURES.md`](docs/FEATURES.md)
- [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md)
- [`docs/ROADMAP.md`](docs/ROADMAP.md)
