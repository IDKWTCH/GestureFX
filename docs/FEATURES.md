# GestureFX — Feature & VFX Bible

All effects run **100% locally and offline** on the GPU. Organized into shipping tiers so the MVP stays laser-focused and ultra-fun.

---

## Tier 1 — Core MVP (Highest Wow-per-Day-of-Code!)

### 1. Masking, Freeze & Invisibility
- **`Freeze Patch` (ماسکِ ثابت و نامرئی شدن):** Draw a box/region with touch or pinch-drag between two hands → that patch freezes permanently onto a GPU texture while the rest of the frame stays live. Step behind it and disappear! Includes feathering slider for seamless edges + optional undo/stack of multiple frozen patches.
- **`Clean-Plate Invisibility / Predator Cloak`:** Capture a 2-second empty-room background frame (`Clean Plate`), then use [`Image Segmenter`](https://developers.google.com/edge/mediapipe/solutions/vision/image_segmenter) to replace the person cleanly with the empty background — OR render a refractive glass/ripple Predator camouflage shimmer over the silhouette!

### 2. Two-Hand Portal & Gesture Control
- **`Hand Portal` (پنجره‌ی جادویی بین دو دست):** Track thumb & index tips of both hands via [`Hand Landmarker`](https://developers.google.com/edge/mediapipe/solutions/vision/hand_landmarker) to stretch a live rectangular/circular window in mid-air. Inside the portal: alternate world shader (B&W, Neon, X-Ray, Thermal, Matrix) **OR Past-Time Portal** (showing frames from `1–3 seconds ago` pulled from the GPU ring buffer!). *(Ref: [hand-gesture-filters](https://github.com/Ab40D/hand-gesture-filters), [PinchFX](https://github.com/AashishThakuri/hand-gesture-live-visuals))*
- **`Dual-Pinch Scene Switch`:** Synchronized thumb-index pinch on both hands cycles the active shader/preset like a camera shutter — zero screen touching required.
- **`Hands-Free Gesture Shutter`:** Trigger record/stop, photo capture, or freeze-patch lock with ✌️ / ✋ / 👍 gestures ([`Gesture Recognizer`](https://developers.google.com/edge/mediapipe/solutions/vision/gesture_recognizer)) when the phone is on a tripod.

### 3. Essential Stylization Shaders
- Fast single-pass GLSL presets usable standalone or **inside** the Hand Portal: Thermal, X-Ray Invert, Neon Edge Glow, ASCII/Matrix Rain, VHS/CRT Glitch + Chromatic Aberration, Pencil/Sketch.

---

## Tier 2 — Viral Creator & Superhero VFX

### 4. Time Manipulation & Clones
- **`Freeze-Frame Clone Trail`:** Every `N` milliseconds (or on finger-snap / gesture trigger), stamp a segmented cutout of yourself into the persistent background layer — walk across the room leaving 5–10 frozen clones behind!
- **`Slit-Scan / Time Warp / Stargate Tunnel`:** Sweeping horizontal/vertical/radial scan line freezing pixels as it crosses *(Ref: [SlitScanCam](https://github.com/keijiro/SlitScanCam))*.
- **`Motion-Only Ghost Cam` / `Crowd Remover`:** Temporal median/frame-diff shows only moving trails (ghost mode) OR slowly removes moving passersby to empty a busy street.

### 5. Superhero Particle & Energy FX
- **`Lightning Hands` & `Plasma Orb`:** Electric arcs/glowing plasma spheres anchored between both open palms; intensity & crackle scale with palm distance!
- **`Spark Portal` (Doctor Strange style):** Rotating finger circle spawns radial golden spark particles in a vortex ring.
- **`Neon Face / Pose Scan`:** Sweeping glowing scan band over face/body; raised finger count dynamically swaps color theme (`1 = cyan`, `2 = red`, `open palm = magenta`, `L = green`, `fist = particle dissolve`).
- **`AirDraw` (نقاشی نئونی در هوا):** Index fingertip paints persistent glowing neon ribbons/particles suspended in 2D/3D screen space *(Ref: [AirDraw](https://github.com/nikithpadmanabhuni/air-draw))*.

### 6. Live GPU Physics & Distortion
- **`Stable Fluids / Ink`:** Real-time GPU Navier–Stokes fluid solver where fingertips drag curling pigment/smoke plumes through virtual water *(Ref: [gesture-lab](https://github.com/0xrichardlu/gesture-lab))*.
- **`Live Optical Flow Datamosh`:** Pixels from the previous frame smear/melt along real hand/body motion vectors *(Ref: [datamoshing-GLSL](https://github.com/alexr4/datamoshing-GLSL))*.
- **`Mirror Dimension / Fractal Kaleidoscope`:** Geometric folding planes & rotating kaleidoscope mirrors controlled by hand distance/tilt.
- **`Audio-Reactive Cymatics`:** Live microphone FFT bass/beat energy pulses shader distortion, glow, and zoom in sync with music or claps.

---

## Tier 3 — Experimental / Heavy Edge AI

- **`HoloGesture` 3D Objects:** Spawn rotating holographic cubes/spheres with Fresnel glow & scanlines manipulable via pinch-zoom & wrist rotation *(Ref: [HoloGesture](https://github.com/DEVSSDO/HoloGesture))*.
- **`Point-to-Mask Anything` (`MobileSAM2`):** Point your finger at any real object (cup, door, chair, friend) to run lightweight video/image segmentation ([`MobileSAM2`, Jul 2026](https://arxiv.org/abs/2607.12297)) and freeze, hide, recolor, or clone just that exact object!
- **Preset Recipe Sharing:** Export/import custom shader + gesture stacks as tiny JSON recipes.
