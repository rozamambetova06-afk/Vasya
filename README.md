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


## Stable connection baseline (owner-tested report, 2026-12-23)

The owner has confirmed a successful live connection from the installed app to the LADA Priora ECU. Treat this as the known-working field baseline; do not casually rewrite Bluetooth/ELM/ECU initialization while adding diagnostic or online-knowledge features.

Observed successful exchange:
- ELM adapter identity: `ATI -> ELM327 v2.1`
- Protocol report: `ATDP -> AUTO, ISO 14230-4 (KWP FAST)`
- Supported-PID response: `0100 -> 4100BE1FB811`
- RPM response: `010C -> 410C0E66`
- Coolant response: `0105 -> 41056B`
- ECU status response: `0101 -> 410181076504`
- Stored DTC response: `03 -> 43050700000000` (P0507)

This confirms end-to-end ECU communication in that session, not universal compatibility with every ECU/adapter or every future session.

### Connection regression guard

1. Keep Bluetooth RFCOMM, ELM command transport/response reader, adapter initialization, protocol selection and ECU-response validation isolated from diagnostic reasoning, internet lookup and UI/report enhancements.
2. Any future change to the connection path must be intentional, separately reviewed, and tested against this known exchange plus actual adapter/vehicle validation when available.
3. For changes outside the connection path, do not edit or refactor connection methods/constants.
4. A successful build is not proof of ECU connectivity. Report separately: compile/test status, adapter connection status, and ECU reply status.
5. On a regression, compare raw AT/OBD command-response logs and revert the connection-layer change first; do not compensate by adding unrelated protocol switches or speculative retries.
6. Treat unsupported PID/NO DATA/negative OBD responses as lack of support or lack of response, not automatically as a vehicle fault.

The field report above is a reference fixture for log parsing and regression tests; it must not be hard-coded as live vehicle data.
