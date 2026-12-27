Place optional offline model binaries in this folder before building on device:

- ormbg.tflite  (Apache-2.0, ISNet architecture, ~176 MB, LiteRT GPU delegate)
  Copy to: app/src/main/assets/models/ormbg.tflite
  When absent, BackgroundRemovalEngine automatically falls back to bundled
  ML Kit Selfie Segmentation and labels the UI "Currently portrait cutout only".

- Optional Phase 8 enhanced inpainting model (MI-GAN or INT8 LaMa) for Text Eraser.
  Until placed here, Text Eraser uses the pure-algorithm surrounding-color diffusion
  inpainting in TextPrivacyProcessor.kt (zero model dependency).

Note: app/build.gradle.kts already configures `noCompress += "tflite"` and `noCompress += "onnx"`.
