# GestureFX Roadmap

## Phase 0 — Zero-Copy CameraX + GLSL Foundation
- [ ] Scaffold Android project (`Kotlin` + `Jetpack Compose` minimal viewfinder HUD + `CameraX`).
- [ ] Wire `GL_TEXTURE_EXTERNAL_OES` → `GLSL` shader pipeline (`IShaderPass` interface) at steady `60 fps`.
- [ ] Wire `MediaCodec` + `MediaMuxer` + `AudioRecord` to save real MP4 video with audio.
- [ ] Include 4 starter single-pass shaders (Normal, Thermal, Neon Edge, VHS/Glitch).

## Phase 1 — Hand Tracking + Core Illusion MVP
- [ ] Integrate `MediaPipe Hand Landmarker` & `Gesture Recognizer` on decoupled worker (`every 2nd frame`).
- [ ] Implement **`One Euro Filter`**, palm-relative pinch normalization, and `Temporal Majority Voting`.
- [ ] Ship **`Freeze Patch`** (draw/pinch region → lock texture → step behind & vanish + feather slider).
- [ ] Ship **`Hand Portal`** (two-hand thumb/index window revealing alternate shader inside!).
- [ ] Ship **`Dual-Pinch Scene Switch`** & **`Hands-Free Gesture Shutter`**.

## Phase 2 — Time Tricks & Invisibility Cloak
- [ ] Add GPU **`frameRingBuffer`** to power **`Past-Time Portal`** (live window looking 1–3s into the past!).
- [ ] Integrate `MediaPipe Image Segmenter` for **`Clean-Plate Invisibility`** & **`Predator Refractive Cloak`**.
- [ ] Ship **`Freeze-Frame Clone Trail`** (gesture/timer stamps segmented clones).
- [ ] Ship **`Slit-Scan` / `Time Warp` / `Stargate Tunnel`** shader.

## Phase 3 — Physics, Energy VFX & Audio Reactivity
- [ ] Ship **`Stable Fluids / Ink`** ping-pong FBO Navier–Stokes simulation driven by fingertips.
- [ ] Ship **`Lightning Hands` / `Plasma Orb` / `Neon Scan` / `Fist Dissolve`**.
- [ ] Ship **`Live Optical Flow Datamosh`** & **`Mirror Dimension / Kaleidoscope`**.
- [ ] Add mic FFT analyzer for **`Audio-Reactive Cymatics`**.

## Phase 4 — Experimental AI & Polish
- [ ] Prototype **`Point-to-Mask Anything`** via `MobileSAM2` (ONNX/LiteRT C++ path).
- [ ] Add **`HoloGesture`** 3D Fresnel objects & **`AirDraw`** ribbon trails.
- [ ] Add shareable JSON preset recipes + adaptive thermal/RAM throttling.
- [ ] Optional `Vulkan` compute backend + future **iOS (`Swift + Vision + Metal`)** port.
