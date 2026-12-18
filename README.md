# JARVIS — Personal AI System

A fresh native Android application built from scratch with Kotlin and Jetpack Compose.

## Performance principles
- Native UI; no WebView wrapper.
- Small runtime footprint and minimal dependencies.
- Local-first operation and instant local persistence.
- No background polling.
- External AI providers remain optional.

## Build
Requires JDK 17 and Android SDK. Run `gradle assembleDebug`.
GitHub Actions builds a debug APK on every push to `main`.
