# Priora Diagnostic PRO
Clean Android app project for LADA Priora + Bluetooth ELM327.

## Features in this starter
- Bluetooth Classic ELM327 pairing/connection screen
- Adapter initialization (ATZ, ATE0, ATL0, ATS0, ATSP0)
- Read standard OBD-II stored and pending DTCs (Mode 03 / 07)
- Clear standard OBD-II codes (Mode 04)
- Basic standard PID live data: coolant temp, RPM, speed, throttle, load, intake temp, MAF
- ECU response display and command log

## Important
Generic ELM327 OBD-II cannot guarantee full manufacturer-specific diagnostics for every Priora ECU or other modules. ECU profile and extended functions must be implemented and tested against exact ECU/protocol variants. Unsupported features are not simulated.

## Build
Open `android/` in Android Studio or use GitHub Actions. Workflow uploads APK artifact.
