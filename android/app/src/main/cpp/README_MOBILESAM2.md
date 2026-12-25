# Optional `MobileSAM2` C++ NDK Path (`Point-to-Mask Anything`)

The main GestureFX Android build stays **NDK-free** so anyone can compile `app-debug.apk` quickly without installing CMake/NDK or bundling large ONNX weights.

When you are ready to enable tap/point-to-mask object segmentation via **MobileSAM2**:

1. Install **NDK 27+** and **CMake 3.22+** via Android Studio SDK Manager.
2. Add **ONNX Runtime Mobile** (`com.microsoft.onnxruntime:onnxruntime-android`) or **LiteRT** C++ library into `android/app/build.gradle.kts`.
3. Download quantized `mobilesam2_encoder.onnx` and `mobilesam2_decoder.onnx` into `android/app/src/main/assets/models/` (already gitignored via `*.onnx`).
4. Implement JNI native bridge `mobilesam2_jni.cpp` exposing `segmentPoint(rgbaPtr, width, height, normX, normY) -> uint8_t[] mask`.
5. Implement `com.gesturefx.app.segmentation.PointToMaskEngine` backed by the JNI library and wire it into `GestureFxViewModel` replacing `UnavailableMobileSam2Engine`.

### Target Hardware Note
- On **Poco X7 Pro (Dimensity 8400-Ultra, Mali-G720 MC7)**, run the encoder once per captured object frame (async background worker) and execute the lightweight prompt decoder on tap/finger-point events so the 60fps GLES 3.0 render thread never stalls.
