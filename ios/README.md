# GestureFX — iOS Parity Blueprint (Planned)

All core math, gesture smoothing, state machines, and shader math in `android/` are designed to port 1:1 to iOS with zero third-party ML bundles.

| Android (Implemented) | iOS Equivalent (Planned) |
|---|---|
| `CameraX` (`GL_TEXTURE_EXTERNAL_OES`) | `AVFoundation` (`AVCaptureVideoDataOutput` → `CVMetalTextureCache`) |
| `OpenGL ES 3.0` (`GLSL`) shaders (`assets/shaders/*.frag`) | `Metal` (`MSL`) fragment/compute shaders |
| `MediaPipe GestureRecognizer` / `HandLandmarker` | Apple `Vision` (`VNDetectHumanHandPoseRequest`) |
| `MediaPipe ImageSegmenter` (`selfie_segmenter.tflite`) | Apple `Vision` (`VNGeneratePersonSegmentationRequest`) |
| `OneEuroFilter`, `TemporalMajorityVoter`, `GestureMetrics` | Direct 1:1 Swift ports (same coefficients & palm-scale normalization) |
| `PresetRecipe` JSON format | Identical JSON v1 schema (cross-platform shareable recipes!) |
| `MediaCodec` + `MediaMuxer` + `AudioRecord` | `AVAssetWriter` (H.264/HEVC + AAC) |
| `AdaptivePerformanceGovernor` | Monitor `ProcessInfo.thermalState` + rolling `CACurrentMediaTime()` frame delta |
