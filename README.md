# BRO Offline AI v1.4

BRO is an Android app that runs a user-imported GGUF model locally with llama.cpp.
No cloud API key is required for local inference.

## v1.4 inference fixes
- Adds llama.cpp CPU abort callback so STOP can interrupt active decode work.
- Uses the Qwen2.5-Instruct ChatML prompt format.
- Resets the sampler for each new message.
- Adds native inference logs and clearer prompt/decode errors.
- Reduces context and CPU thread pressure for entry-level Android phones.
- Keeps both workflow YAML copies identical.

## Build
GitHub Actions builds a debug APK on pushes to `main` or via manual workflow dispatch.
The functional workflow is `.github/workflows/android-apk.yml`.
The root `android-apk.yml` is a visible duplicate for convenience; keep both identical.

## Model
Import a compatible `.gguf` file from the app's Settings screen. The model file is not bundled in the APK.
The current prompt formatting is tailored to Qwen2.5-Instruct ChatML models.


## v1.5 Quick Response changes
- Reduced maximum generated output from 160 to 48 tokens to shorten simple replies.
- Reduced inference context to 1024 and batch sizes to lower memory pressure.
- Limited CPU worker threads to a maximum of 3 for entry-level phones.
- Both GitHub Actions workflow copies are included and identical.
