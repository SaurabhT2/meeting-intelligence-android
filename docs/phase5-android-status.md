# Phase 5 – Android completion status

Branch: `feature/phase5-android-completion` (from `feature/phase6-contextual-location-intelligence`).
Tracker: `whisper-platform-api/docs/phase0-6-feature-inventory.csv`.

## What this branch adds (Android client)

| Tracker feature | Android work in this branch | Status |
|---|---|---|
| P5-11 My Actions across clients | `GET /workflows/my-actions` consumed: summary, urgency-ordered commitments, workflow actions, pending approvals (Actions → **Workflow**) | Client complete; needs live API run |
| P5-12 Reminders / push | Notification list + dismiss, reminder-lead preferences, FCM token registration/rotation/unregister, `WhisperMessagingService`, permission flow | Client complete; **inert until `google-services.json` is supplied** |
| P5-17 Approval gating | Approve / reject with optional reason, expiry-aware buttons; server stays authoritative | Client complete; needs live API run |
| P5-22 Audit, retry visibility, rollback | Per-action audit trail + execution attempts dialog; rollback proposal (reason required, idempotency key per confirmation); proposal still needs approval | Client complete; needs live API run |

## Verification performed

* `Phase5WorkflowTest` (15 tests: parsing against API row shapes, ordering, rollback/approval rules,
  idempotency keys, push endpoint/text, preference round-trip) compiled with Kotlin 2.0.21 and
  **15/15 passed** on a JVM harness. They are standard JUnit4 and run under `./gradlew testDebugUnitTest`.
* All touched Kotlin files were syntax-checked. **The full Gradle/Android build, Compose UI and the
  new Firebase dependency were NOT built or run** (no Android SDK in the authoring environment).
  Run `./gradlew assembleDebug testDebugUnitTest` before merging.

## Not done here (requires credentials, accounts or the API repo)

1. **FCM project**: create a Firebase project, add the Android app, place `google-services.json` in
   `app/` (git-ignored; inject from a CI secret). Without it the push switch is disabled with an
   explanation.
2. **Server-side FCM sender** (API repo): the API stores the endpoint as
   `https://fcm.googleapis.com/fcm/send/<token>` (schema requires HTTPS). The sender must take the
   token after the last `/` and send a **data-only** message with `title`, `body`, `notification_id`
   via FCM HTTP v1 (service-account credentials).
3. **Provider adapters and OAuth** (calendar, task manager, email/CRM) and live receiver tests are
   API-side and need real provider accounts and user consent; they cannot be completed from this repo.
4. On-device/instrumented checks: approve → execute → rollback flow against staging, push delivery
   on a physical device, Android 13+ permission prompt.
