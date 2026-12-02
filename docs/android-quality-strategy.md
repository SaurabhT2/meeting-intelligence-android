# Android Quality Strategy — Meeting Intelligence

**Repository:** `SaurabhT2/voice-transcriber-android`  
**Roadmap:** Meeting Intelligence Combined Product Plan v3.0 (28 November 2026)  
**Baseline:** `main` at `1406e42f503a492789ffabcd609322e33faf2c52`  
**Branch:** `test/android-phase-wise-feature-coverage`  
**Status:** Test design in progress; no new test execution is implied by this document.

## 1. Objective

Build a phase-wise, feature-wise Android test system with maximum meaningful coverage of user journeys, state transitions, failure modes, data integrity, privacy, security, accessibility, performance and device compatibility.

The roadmap's feature IDs remain canonical. Android-specific case IDs use:

`AND-P{phase}-{feature-number}-{sequence}`

Examples: `AND-P1-01-001`, `AND-P4-12-004`.

## 2. Coverage model

Every feature is assessed against applicable dimensions:

| Dimension | Required checks |
|---|---|
| Functional | Primary success path, alternate path, empty state, invalid input |
| Boundary | Minimum/maximum values, just-inside/just-outside limits, long content |
| State | Initial, loading, success, empty, error, retry, cancelled, offline |
| Lifecycle | Rotation, background, process death, force-stop, relaunch, upgrade |
| Persistence | Relaunch, sync, conflict, duplicate submission, idempotency |
| Security | Authentication, authorization, ownership, tenant isolation, secret handling |
| Privacy | Consent, local/shared/cloud routing, network disclosure, retention, deletion |
| Reliability | Network loss, timeout, server error, worker offline, retry, partial completion |
| UX/accessibility | TalkBack, content descriptions, touch targets, text scaling, keyboard/focus |
| Performance | Startup, latency, memory, battery, thermal, large data, long-running work |
| Compatibility | Supported Android versions, OEM behavior, screen sizes, API-level differences |

Not every dimension applies to every feature. N/A must include a reason.

## 3. Test layers

1. **Local JVM unit:** ViewModels, use cases, repositories, parsers, mappers, validators, state reducers, retry/idempotency logic.
2. **Compose UI:** rendering, navigation, semantics, validation, accessibility, loading/empty/error states.
3. **Android instrumentation:** Activity, lifecycle, permissions, intents, services, Media3, Room/DataStore, WorkManager, notifications.
4. **Contract tests:** API request/response schemas, auth headers, error mapping, pagination, version compatibility.
5. **Backend integration:** dedicated non-production Supabase project; RLS, Storage, migrations, queue and worker behavior.
6. **End-to-end:** Android → API/Storage → worker → transcript/notes → Android.
7. **Physical-device:** microphone, Bluetooth, foreground service, background restrictions, battery, thermal, OEM-specific behavior.
8. **Human/AI evaluation:** transcription quality, diarisation, summary factuality, extraction precision/recall, citation correctness.

Mocks are useful for deterministic client tests but cannot certify RLS, Storage policies, worker processing or end-to-end behavior.

## 4. Environment and fixture rules

- Use a dedicated non-production Supabase project. Never use production meeting data.
- Use independent test identities A and B; add a third identity for role/tenant tests.
- Complete magic-link challenges through the normal sign-in path. Do not seed Supabase Auth directly.
- Never place service-role keys, access tokens, refresh tokens, passwords or signed URLs in source control or test reports.
- Use deterministic audio fixtures: clean/noisy, mono/stereo, supported/unsupported codecs, short/long, clipped, silent, overlapping speakers, English, Hindi, Marathi and Hinglish.
- Store fixture checksums and expected metadata; keep golden transcripts and human-reviewed labels versioned.
- Use a controllable fake clock for reminder, expiry, retention and date-boundary tests.
- Capture logs with secrets redacted; attach screenshots/video only when they materially prove UI behavior.
- Each test run records app commit, API commit, worker version, migration version, device, Android API level, test identity, fixture version and CI URL.

## 5. Execution status vocabulary

| Status | Meaning |
|---|---|
| PASS | Executed; assertions passed; evidence recorded |
| FAIL | Executed; one or more assertions failed |
| BLOCKED | Could not execute because a named dependency was unavailable |
| NOT RUN | No execution evidence |
| N/A | Explicitly outside the release scope, with rationale |

Implementation state is tracked separately: IMPLEMENTED, PARTIAL, PENDING IMPLEMENTATION, CONFIGURATION or FUTURE SCOPE.

A green build, lint result, screenshot, source inspection or mocked response is not an end-to-end functional PASS.

## 6. Phase exit gates

- **P0:** no lost/duplicated meetings on recovery; backend isolation and storage policies verified; live chunk cleanup verified; privacy copy matches actual network traffic; CI and device matrix are reproducible.
- **P1:** record/import → transcript → notes → playback → export → delete works; deletion leaves no associated data; language and summary quality evaluated.
- **P2:** library search/edit/organisation/templates/My Actions work with durable sync and permission checks; original summaries are not overwritten.
- **P3:** Q&A is grounded, cites evidence, abstains when needed and cannot retrieve another user's data.
- **P4:** memory, decisions and commitments retain provenance and history; user correction/rejection is honored.
- **P5:** agents are approval-gated, idempotent, auditable and recoverable; no consequential side effect occurs without required approval.
- **P6:** contextual data is opt-in, independently revocable/deletable and cannot silently change decisions or actions.
- **P7–P9:** hardware-dependent acceptance only on actual supported hardware; simulators do not count as hardware PASS.
- **P10:** billing, metering, quota, operations, support and rollback validated in sandbox/controlled environments.

## 7. Automation priorities

**Tier 0 — every PR:** compile, lint, JVM tests, static checks, secret scan, manifest/config checks, APK assembly, 16 KB native alignment.

**Tier 1 — every PR where stable:** Compose UI smoke, auth validation, parser/schema compatibility, repository/ViewModel tests, local persistence, navigation and regression tests.

**Tier 2 — main/nightly:** emulator lifecycle, permission flows, WorkManager retry, offline queue, media playback, database migration, API contract and two-user authorization suites.

**Tier 3 — release candidate:** physical-device capture matrix, long recordings, OEM background restrictions, real Supabase RLS/Storage tests, worker E2E, privacy network traces, battery/thermal and accessibility.

**Tier 4 — phase-specific quality:** golden audio/AI evaluation, retrieval metrics, memory/ledger quality, agent approval/audit and commercial operations.

## 8. Device matrix

Minimum planned matrix (final supported versions must be declared by the app):

- Android 13, 14 and 15 baseline; add newer supported API levels when adopted.
- Pixel reference device plus at least one Samsung device and one other OEM with aggressive background process management.
- Low-memory and storage-constrained device profile.
- Small, standard and large display; portrait and landscape.
- Wi-Fi, cellular, airplane mode, captive/unstable network.
- Battery saver, Doze, app standby, permission revocation and notification denial.

Emulator tests validate deterministic UI and lifecycle behavior. Real microphone, OEM power management, thermal and battery acceptance requires physical devices.

## 9. Traceability and release reporting

Every feature row in the roadmap must link to:
- one or more Android test cases;
- the automated test class/method, if automated;
- execution status and evidence;
- known gaps and defects;
- platform limitations and release-flag state.

Coverage reports must publish separate figures for:
1. roadmap feature coverage;
2. designed test-case coverage;
3. automated test implementation coverage;
4. executed pass rate;
5. critical-risk coverage.

Do not use one percentage to combine these different measures.

## 10. Known baseline

The prior Android acceptance branch contained six Compose instrumentation cases for the unauthenticated sign-in screen and defensive PKCE callback handling. Existing JVM coverage spans several core areas, but must be inventoried from the current main branch before being counted. Those earlier tests are not evidence that all roadmap acceptance scenarios have passed.

## 11. Next engineering sequence

1. Inventory current main-branch test source, Gradle dependencies, CI workflows and app feature architecture.
2. Map every roadmap feature ID to Android screens, services, repositories, API calls and persistence.
3. Expand this catalogue into atomic cases with preconditions, steps, expected results, priority and automation layer.
4. Implement deterministic JVM and Compose tests first; add emulator and backend suites next.
5. Run on emulator and physical devices; attach evidence and defects.
6. Keep all test changes on this branch until the suite is green and reviewed.