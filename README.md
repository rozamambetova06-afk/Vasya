# GO AI — Android assistant

Native Android application built with Kotlin and Jetpack Compose. The app connects directly to Pemius using the OpenAI-compatible Chat Completions API.

## Included
- GPT-6.3 Astra model ID: `gpt-6-3-astra`.
- Pemius endpoint preconfigured: `https://pemius.com/v1/chat/completions`.
- One-time API-key setup; the key is stored using Android Keystore-backed encrypted preferences.
- Native chat UI with assistant profiles: General, Business Strategist, Inventor, Engineer and Analyst.
- Local conversation persistence.
- Local notes for memory, tasks and projects; these notes are included in the assistant's system context.
- Per-request Idempotency-Key header.
- No WebView and no background polling.

## Build and install
GitHub Actions builds a signed-with-debug-key release APK on every push to `main`.
Download the latest successful `GOAI-release-apk` artifact from the repository Actions tab, unzip it and install the APK on Android 8.0+.

## First launch
1. Open GO AI.
2. Paste the API key created in Pemius.
3. Save. The API address and model are already configured.
4. Send a message. Requests are billed by Pemius according to its current model pricing.

## Privacy and limitations
The API key is stored encrypted on the device. Chat history, memory notes, tasks and projects are stored locally in app-private storage. Messages sent to GPT-6.3 Astra are transmitted to Pemius for processing. Do not store passwords or other secrets in chat memory.

This version is a complete native chat and local project workspace. It does not claim autonomous background execution or built-in live web search; those require separately configured tools/services.
