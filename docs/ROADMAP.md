# GestureFX Roadmap

## Phase 0 — Zero-Copy CameraX + GLSL Foundation
- [x] Scaffold Android project (`Kotlin` + `Jetpack Compose` minimal viewfinder HUD + `CameraX`).
- [x] Wire `GL_TEXTURE_EXTERNAL_OES` → `GLSL` shader pipeline (`IShaderPass` interface) targeting `60 fps` (needs physical-device FPS check).
- [x] Wire `MediaCodec` + `MediaMuxer` + `AudioRecord` to save real MP4 video with audio (needs physical-device playback/sync check).
- [x] Include starter single-pass shaders (Normal, Thermal, Neon Edge, VHS/Glitch, X-Ray, Matrix, Sketch).

## Phase 1 — Hand Tracking + Core Illusion MVP
- [x] Integrate `MediaPipe Gesture Recognizer` (with `Hand Landmarker` fallback) on decoupled worker (`every 2nd frame`, adaptive stride `3` under load).
- [x] Implement **`One Euro Filter`**, palm-relative pinch normalization, and `Temporal Majority Voting` (unit-tested on JVM).
- [x] Ship **`Freeze Patch`** (touch-drag region → lock GPU texture stack up to 6 layers → live feather slider + undo/clear).
- [x] Ship **`Hand Portal`** (two-hand thumb/index SDF rounded-rect/circle window revealing alternate shader inside + demo frame toggle).
- [x] Ship **`Dual-Pinch Scene Switch`** & **`Hands-Free Gesture Shutter`** (`Victory` record/stop, `Open_Palm` freeze portal area, `Thumb_Up` clear freezes).

## Phase 2 — Time Tricks & Invisibility Cloak
- [x] Add lazy RAM-tier-aware GPU **`frameRingBuffer`** powering **`Past-Time Portal`** (~1.5s past window).
- [x] Integrate `MediaPipe Image Segmenter` for **`Clean-Plate Invisibility`** & **`Predator Refractive Cloak`** (needs physical-device testing).
- [x] Ship **`Freeze-Frame Clone Trail`** (manual stamp + 0.9s auto trail, live person composited in front of frozen clones).
- [x] Ship **`Slit-Scan` / `Time Warp` / `Stargate Tunnel`** shader (`H-Scan` / `V-Scan` + radial wormhole shader).

## Phase 3 — Physics, Energy VFX & Audio Reactivity
- [x] Ship **`Stable Fluids / Ink`** ping-pong FBO simulation (`128×128` RGBA8 curl-swirl velocity/dye) driven by fingertips.
- [x] Ship **`Lightning Hands` / `Plasma Orb` / `Neon Scan` / `Fist Dissolve`** (`energy_vfx.frag`).
- [x] Ship **`Live Optical Flow Datamosh`** & **`Mirror Dimension / Kaleidoscope`** (`datamosh.frag`, `kaleidoscope.frag`).
- [x] Add mic Goertzel band analyzer for **`Audio-Reactive Cymatics`** (`AudioEnergyAnalyzer`, `cymatics.frag`, unit-tested).

## Phase 4 — Experimental AI & Polish
- [ ] Wire optional native **`MobileSAM2`** ONNX/LiteRT C++ JNI bridge (`PointToMaskEngine` contract + NDK guide ready in `android/app/src/main/cpp/README_MOBILESAM2.md`).
- [x] Add **`HoloGesture`** 3D Fresnel objects & **`AirDraw`** neon ribbon trails (`holo_gesture.frag`, `airdraw_stroke.frag`, `Phase4VfxEngine`).
- [x] Add shareable JSON preset recipes + adaptive thermal/frame-time governor (`PresetRecipe`, `AdaptivePerformanceGovernor`, unit-tested).
- [ ] Optional `Vulkan` compute backend + future **iOS (`Swift + Vision + Metal`)** implementation (`ios/README.md` parity map ready).
