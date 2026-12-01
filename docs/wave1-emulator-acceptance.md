# Wave 1 Android emulator acceptance run

This branch is a trusted-main-derived trigger for the existing owner-controlled Samvad emulator acceptance job. It does not change application code or configure a deployment.

## Targeted Wave 1 areas

- P0-04: offline recording/upload recovery — existing instrumentation coverage is run as part of the full connected Android test suite; process-death, network interruption, imported URI persistence and retry/cancel behavior still require explicit scenario evidence if not covered by current tests.
- P1-03: offline recording and reliable upload/sync — run the available instrumentation coverage; airplane-mode/reconnect and server-side idempotency remain distinct acceptance checks.
- P0-12: crash/recording recovery — run current instrumentation coverage; force-stop and interrupted MediaRecorder recovery remain explicit physical-device gates.
- P0-01: live transcription V1 — the emulator suite is not a substitute for two physical device classes or supported-version coverage.

## Execution boundary

The workflow boots or reuses the configured Medium_Phone_API_36.0 AVD on the owner-controlled Windows runner and runs connectedDebugAndroidTest. It does not deploy, upload an APK to a store, or invoke Vercel.
