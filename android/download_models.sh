#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
MODELS_DIR="${SCRIPT_DIR}/app/src/main/assets/models"
mkdir -p "${MODELS_DIR}"

GESTURE_URL="https://storage.googleapis.com/mediapipe-models/gesture_recognizer/gesture_recognizer/float16/latest/gesture_recognizer.task"
SEGMENTER_URL="https://storage.googleapis.com/mediapipe-models/image_segmenter/selfie_segmenter/float16/latest/selfie_segmenter.tflite"
HAND_URL="https://storage.googleapis.com/mediapipe-models/hand_landmarker/hand_landmarker/float16/latest/hand_landmarker.task"

echo "Downloading MediaPipe Gesture Recognizer model..."
curl -fL --progress-bar "${GESTURE_URL}" -o "${MODELS_DIR}/gesture_recognizer.task"

echo "Downloading MediaPipe Selfie Segmenter model (Phase 2)..."
curl -fL --progress-bar "${SEGMENTER_URL}" -o "${MODELS_DIR}/selfie_segmenter.tflite"

echo "Optional: pass --with-hand-landmarker to also download standalone hand_landmarker.task"
if [[ "${1:-}" == "--with-hand-landmarker" ]]; then
    curl -fL --progress-bar "${HAND_URL}" -o "${MODELS_DIR}/hand_landmarker.task"
fi

ls -lh "${MODELS_DIR}"
