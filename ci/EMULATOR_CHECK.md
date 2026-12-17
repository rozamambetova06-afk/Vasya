# Android emulator smoke test

The CI smoke test uses an API 34 Google APIs x86_64 Pixel 2 emulator with software rendering, no audio, and disabled animations. It waits for the Android boot-complete property before running `connectedDebugAndroidTest`.

The debug APK is built and uploaded before the emulator test so a runner boot problem cannot prevent APK delivery.
