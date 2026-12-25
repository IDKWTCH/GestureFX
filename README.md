# GestureFX

> Real-time, 100% offline mobile camera VFX & hand-gesture studio — freeze-patch invisibility, two-hand live portals, clone trails, fluid physics, optical-flow datamoshing, and point-to-mask segmentation.

## خلاصه پروژه (فارسی)

**GestureFX** یک استودیوی دوربین و جلوه‌های ویژه (VFX) **کاملاً آفلاین و بلادرنگ (۶۰ فریم بر ثانیه)** است که با **دست و حرکات انگشت** کنترل می‌شود:

- **ماسکِ ثابت و نامرئی شدن (`Freeze Patch` / `Clean-Plate Cloak`):** یک تیکه از کادر را با دست یا لمس فریز کن و برو پشتش تا غیب شوی — یا با حذف هوشمند بدن و جایگزینی پس‌زمینه‌ی خام، شنل نامرئی واقعی بساز!
- **پورتالِ زنده بین دو دست (`Hand Portal`):** با شست و اشاره‌ی دو دست پنجره‌ای تو هوا باز کن که داخلش یک فیلتر دیگر، دید حرارتی، اشعه X یا حتی **۳ ثانیه گذشته‌ی همون صحنه** باشد!
- **تکثیر و کلونِ زمانی (`Clone Trail`) + `Slit-Scan` / `Stargate`:** نسخه‌های منجمد خودت را در حرکت روی صحنه بکار!
- **قدرت‌های ابرقهرمانی و فیزیک زنده:** مایع و جوهر واقعی (`Stable Fluids`)، ذوب پیکسل با `Optical Flow Datamosh`، اسکن نئونی بدن/صورت، گوی پلاسما و رعدوبرق، نقاشی در هوا (`AirDraw`) و هولوگرام‌های سه‌بعدی (`HoloGesture`).
- **ضبط مستقیم ویدیوی نهایی همراه با صدا** (نه اسکرین‌شات ساده!).

---

## Chosen Tech Stack

| Platform | Stack | Why |
|---|---|---|
| **Android (Primary)** | **`Kotlin`** + **[`CameraX`](https://developer.android.com/media/camera/camerax)** (`BaseGlShaderProgram` / `CameraEffect`) + **`OpenGL ES 3.0` (`GLSL`)** (future `Vulkan` compute) + **[`MediaPipe Tasks`](https://developers.google.com/edge/mediapipe/solutions)** + **`MediaCodec`/`MediaMuxer`** | Zero-copy GPU camera texture pipeline, direct hardware H.264/HEVC encoding with audio, built-in `Hand Landmarker` (21 3D points), `Gesture Recognizer`, `Image Segmenter`, `Pose`, and `Face Landmarker`. |
| **Optional Heavy CV / Physics** | **`C++`** (NDK/JNI) | For `ONNX Runtime` / `LiteRT` inference (e.g. [`MobileSAM2`](https://arxiv.org/abs/2607.12297)) and compute-heavy shaders if needed. |
| **iOS (Planned)** | **`Swift`** + **`AVFoundation`** + **`Apple Vision`** + **`Metal`** | Zero-bundle built-in hand/body pose & person segmentation + GPU shaders. |

## Architecture Overview

```mermaid
flowchart LR
    CAM["CameraX (SurfaceTexture\nGL_TEXTURE_EXTERNAL_OES)"]
    subgraph GPU["Real-Time GPU Graph (60 FPS)"]
        RB["Ring Buffer\n(Past-Time Frames / Clean Plate)"]
        MASK["Mask Compositor\n(Freeze Patch / Hand Portal / Segmentation)"]
        FX["Multi-Pass GLSL Shaders\n(Fluids / Datamosh / Slit-Scan / Neon)"]
        OUT["Preview Surface + MediaCodec Recorder"]
    end
    subgraph ML["Decoupled ML Worker (Every 2-3 Frames)"]
        MP["MediaPipe Tasks\n(Hand / Gesture / Segmenter / Pose)"]
        OEF["One Euro Filter +\nTemporal Majority Voting"]
    end
    MIC["AudioRecord (Audio-Reactive FFT + Mux)"]

    CAM --> RB
    CAM --> MASK
    CAM -->|"Downscaled frame"| MP
    MP --> OEF
    OEF -->|"Smoothed 21-pt joints & gestures"| MASK
    OEF --> FX
    RB --> MASK
    MASK --> FX
    MIC -->|"Bass/beat energy"| FX
    FX --> OUT
```

## Documentation Index

- [`docs/FEATURES.md`](docs/FEATURES.md) — Complete categorized VFX & gesture bible (MVP Tier 1, Viral Tier 2, Experimental Tier 3) with verified open-source reference links.
- [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) — Zero-copy GPU camera pipeline, ring-buffer memory math, `One Euro Filter`, `MediaPipe` frame-skipping strategy, thermal throttling, Mali-G720/Vulkan tuning, and Android/iOS parity notes.
- [`docs/ROADMAP.md`](docs/ROADMAP.md) — Phased implementation plan from 60fps GLSL passthrough to full VFX studio.
- [`AGENTS.md`](AGENTS.md) — Quick-start context file for continuing development in future chats.

## Planned Repository Structure

```text
GestureFX/
├── android/
│   ├── app/src/main/
│   │   ├── kotlin/          # CameraX, MediaPipe workers, Compose HUD, MediaMuxer
│   │   ├── cpp/             # Optional C++ NDK helpers (fluids / MobileSAM2 / optical flow)
│   │   └── assets/shaders/  # GLSL fragment/compute shaders (freeze, portal, fluids, etc.)
├── ios/                     # Future Swift + Metal + Vision port
└── docs/
    ├── FEATURES.md
    ├── ARCHITECTURE.md
    └── ROADMAP.md
```

## Key Open-Source References

- [Google AI Edge — MediaPipe Tasks](https://developers.google.com/edge/mediapipe/solutions)
- [PinchFX — Two-Hand Gesture Live Visuals](https://github.com/AashishThakuri/hand-gesture-live-visuals)
- [Hand Gesture Filters — Two-Hand Portal](https://github.com/Ab40D/hand-gesture-filters)
- [gesture-lab — Real-Time Fluids & Ink](https://github.com/0xrichardlu/gesture-lab)
- [HoloGesture — 3D Holographic Hand Manipulation](https://github.com/DEVSSDO/HoloGesture)
- [AirDraw — Spatial Finger Drawing](https://github.com/nikithpadmanabhuni/air-draw)
- [SlitScanCam — Real-Time Slit-Scan](https://github.com/keijiro/SlitScanCam)
- [datamoshing-GLSL — GPU Optical Flow Datamosh](https://github.com/alexr4/datamoshing-GLSL)
- [MobileSAM2 — Lightweight Mobile Video Segmentation (Jul 2026)](https://arxiv.org/abs/2607.12297)

## Quick Status

- **Current Stage:** Android `Phase 0` – `Phase 4` implemented & compiling (`25` GLSL shaders + `MediaPipe Hand/Gesture` + `Image Segmenter` + `Stable Fluids` + `Optical Flow Datamosh` + `Energy VFX` + `Audio-Reactive Cymatics` + `AirDraw` + `HoloGesture` 3D + JSON presets + adaptive thermal governor + `MobileSAM2` contract & `iOS` parity blueprint)
- **Build & Test (Android):**
  ```bash
  cd android
  ./download_models.sh              # downloads gitignored gesture_recognizer.task & selfie_segmenter.tflite
  ./gradlew testDebugUnitTest assembleDebug
  ```
- **Next Concrete Milestone:** Physical Android 10+ device validation (Poco X7 Pro 60fps/thermals/MP4 audio sync), optional `MobileSAM2` NDK/ONNX weights, optional `Vulkan` compute backend, and `iOS` (`Swift + Vision + Metal`) port.

## Author

- **Parhamgd** — GitHub: [IDKWTCH](https://github.com/IDKWTCH) · Telegram: [@imnotokyt](https://t.me/imnotokyt)
