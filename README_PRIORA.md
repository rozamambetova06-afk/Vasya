# Priora Diagnostic PRO

Android application for LADA Priora diagnostics via Bluetooth ELM327.

## Current scope
- Russian-language Android UI
- Bluetooth Classic ELM327 adapter selection and connection
- Standard OBD-II Mode 01 live data (supported PIDs are queried)
- Mode 03 trouble-code reading, Mode 04 clearing, Mode 07 pending codes
- ECU identity probing where adapters/ECUs expose standard identification
- DTC descriptions and exportable diagnostic session

## Important compatibility note
Priora ECU variants do not all expose the same diagnostics over generic ELM327 OBD-II. Manufacturer-specific protocols, extended identifiers, actuator tests, coding, and full module coverage require verified ECU-specific protocol definitions and suitable adapter hardware. The app must report unsupported functions honestly and never fabricate ECU identity or measurements.

## Build
The Android project is in `android/`. GitHub Actions workflow is in `.github/workflows/android.yml`. Successful builds upload a debug APK as an Actions artifact.
