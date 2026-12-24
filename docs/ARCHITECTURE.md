# GestureFX Architecture

## 1. Zero-Copy GPU Camera Pipeline (Android Primary)

To sustain **60 FPS** without overheating or stuttering, camera frames should stay in GPU memory end-to-end:

1. **`CameraX`** outputs live frames directly to a **`SurfaceTexture` (`GL_TEXTURE_EXTERNAL_OES`)** via `CameraEffect` / `BaseGlShaderProgram` (or custom EGL context driving both preview `SurfaceView` and encoder input surface).
2. **Pass 0 — Convert & Cache:** Convert external OES texture to standard `RGBA8` `GL_TEXTURE_2D` (half-res or 1080p depending on device tier) and push into:
   - **`cleanPlateTex`** (on-demand frozen background plate for invisibility/freeze patches)
   - **`freezeMaskTex`** (persistent alpha + color composite for `Freeze Patch` and `Clone Trail`)
   - **`frameRingBuffer`** (optional compressed/downscaled GPU ring buffer for `Past-Time Portal` — e.g., `720p` or `540p` × `30–60` textures = ~`45–90 MB` VRAM for 1–2 seconds of smooth time lag!)
3. **Pass 1 — Segmentation / Compositor:** Blends live frame, `cleanPlateTex`, `freezeMaskTex`, and `Hand Portal` cutout shape (rounded rectangle/circle with soft SDF feathering).
4. **Pass 2 — Effect Chain (`IShaderPass`):** Runs active GLSL fragment shader (or ping-pong FBO passes for `Stable Fluids` / `Optical Flow Datamosh` / bloom).
5. **Pass 3 — Dual Output:**
   - Preview screen `EGLSurface`
   - Hardware video encoder (`MediaCodec` H.264/HEVC input `EGLSurface`) + `AudioRecord` muxed via **`MediaMuxer`** for crisp recorded MP4 with synced audio!

## 2. Decoupled ML Inference & Anti-Jitter Smoothing

**Golden rule from real-world MediaPipe mobile/web deployments:** never block the 60fps render thread on ML inference!

1. Feed a **downscaled copy** (e.g., `256×256`–`320×320`) from `CameraX` `ImageAnalysis` (`STRATEGY_KEEP_ONLY_LATEST`) to the background **MediaPipe worker thread**.
2. Run [`Hand Landmarker`](https://developers.google.com/edge/mediapipe/solutions/vision/hand_landmarker) / [`Gesture Recognizer`](https://developers.google.com/edge/mediapipe/solutions/vision/gesture_recognizer) **every 2nd or 3rd frame** (e.g., `20–30 Hz`) while rendering continues at **60 Hz**.
3. Apply the **`One Euro Filter`** to every `(x, y, z)` landmark coordinate:
   - Heavy smoothing when the hand is steady (eliminates jitter!).
   - Minimal lag when the hand moves fast (snappy portals and air drawing!).
4. Apply **`Temporal Majority Voting`** (e.g. last `5` predictions) + **cooldown debounce** (`400 ms`) for discrete gesture triggers (like Dual-Pinch filter switch or Gesture Shutter) so lighting flickers don't misfire!
5. Add **per-user pinch normalization**: express pinch distance as a ratio of **palm scale** (`wrist ↔ middle_mcp`), NOT raw screen pixels, so hand distance from the camera doesn't break pinch sensitivity!

## 3. Shader & Memory Safety Budget

| Resource | Target Budget |
|---|---|
| Preview & Encode FPS | `60 fps` steady (auto-drop ML cadence to every 3rd frame if thermal throttle hits) |
| Ring Buffer (`Past-Time Portal`) | Cap resolution (`540×960` @ `30 fps` × `2s` ≈ `~60 textures`, configurable / disabled on `<6 GB` RAM devices) |
| `Stable Fluids` Grid | `128×128` to `256×256` `RGBA16F` ping-pong velocity/density textures |
| GPU Driver Compatibility | Target `OpenGL ES 3.0` first for universal Android support; optional `Vulkan` compute backend later for heavy shaders on modern GPUs |

## 4. Target Hardware Notes & Thermal Resilience
- Must degrade gracefully on mid-range Android 10+ devices (disable ring buffer or lower fluid grid resolution dynamically based on measured frame time).
- On flagship/upper-mid hardware like **Poco X7 Pro (Dimensity 8400-Ultra, Mali-G720 MC7, OLED 120Hz)**, full-res preview + `MediaPipe GPU delegate` + high-res fluid/particle passes + `Vulkan` experiments can shine.
- Always test under **warm indoor lighting & backlit windows**, where hand tracking drops earliest — fall back smoothly (hold last portal gently for `300 ms` with fade-out instead of snapping violently!).

## 5. iOS Parity Plan (Future Port)
- Replace `CameraX` → `AVFoundation` (`AVCaptureVideoDataOutput`)
- Replace `MediaPipe` → **Apple `Vision`** (`DetectHumanHandPoseRequest`, `VNGeneratePersonSegmentationRequest` — built into OS with Neural Engine acceleration!)
- Replace `GLSL` → **`Metal`** (`MTLTexture` zero-copy `CVMetalTextureCache`)
- Keep shader math, `One Euro Filter`, majority voting, and gesture state-machine specs 1:1 identical!
