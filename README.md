# BRO Offline AI

An Android-native foundation for an offline AI coding engineer.

## Current milestone
- Native Android Java app shell
- Import a local GGUF model into app-private storage
- GitHub Actions workflow to build a debug APK

## Important
This foundation does **not** run AI inference yet. The next milestone is integrating llama.cpp and validating local model inference on supported Android devices. Project ZIP analysis, safe targeted code edits, backups/undo, and ZIP export will follow.

## Android configuration
- Application ID: `com.ihtisham.broofflineai`
- Minimum Android: API 23
- Compile/Target SDK: 35
- Java: 17

## Build
Run `gradle assembleDebug` from the repository root, or run the **Build BRO Offline AI APK** workflow from GitHub Actions.

## Model files
Do not commit GGUF model files to this repository. They are large and should be imported into the app or downloaded separately by the user.
