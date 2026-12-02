# Android Phase 0–6 Automation Status

**Android repository:** `SaurabhT2/voice-transcriber-android`  
**API repository:** `SaurabhT2/whisper-platform-api`  
**Working Android branch:** `test/android-phase-wise-feature-coverage`  
**Current traceability update:** `5ab037d341e4b089fd04b31b4ff95c57b3e1f8be`  
**Draft Android PR:** [#7](https://github.com/SaurabhT2/voice-transcriber-android/pull/7)

## Catalogue integrity

The Phase 0–6 catalogue contains **590 rows, 590 distinct IDs and zero duplicate IDs**.

| Phase | Cases |
|---|---:|
| P0 | 110 |
| P1 | 156 |
| P2 | 125 |
| P3 | 58 |
| P4 | 61 |
| P5 | 48 |
| P6 | 32 |
| **Total** | **590** |

ID uniqueness does not prove semantic uniqueness. Keep every source ID; review overlap without silently dropping requirements.

## Current scenario status

Source of truth: `docs/android-p0-6-590-scenario-traceability.csv`. The ledger records `test_repo` and `test_branch` as well as test file/method, execution evidence, feasibility and blockers.

| Status | Cases | Meaning |
|---|---:|---|
| AUTOMATED | 30 | Matching executable test exists |
| BEING_AUTOMATED | 141 | Partial or layer-specific executable coverage exists |
| NOT_AUTOMATED | 419 | No sufficient executable mapping yet |
| CANNOT_BE_AUTOMATED | 0 | No scenario has been proven inherently infeasible |
| **Total** | **590** | |

Do not equate `AUTOMATED` with `EXECUTED` or `PASSED`. A mocked repository test does not prove live RLS, a worker unit test does not prove device sync, and a JVM policy helper does not prove Android permission UI.

## Hosted validation evidence

### Android repository

- Hosted build run [#354](https://github.com/SaurabhT2/voice-transcriber-android/actions/runs/46361808036) on PR head `28d2a6c36da74872e7c0722e825549d086c7aed9`: unit tests, lint, debug APK assembly and 16 KB alignment all passed. The emulator-acceptance job was skipped on this PR-triggered run; no device PASS is inferred from it.
- PR run [#361](https://github.com/SaurabhT2/voice-transcriber-android/actions/runs/46364863217) on `275831974517a9b773e045b0b63bbfd12bc1bade` passed unit tests, lint, APK assembly and 16 KB alignment.
- PR run [#365](https://github.com/SaurabhT2/voice-transcriber-android/actions/runs/46364895939) on `c12f3969898ce439e72caa777b26e156d103fc6d` completed successfully: unit tests, lint, debug APK assembly and 16 KB alignment passed, including the cross-meeting speaker-alias isolation test.
- The additional stop-while-paused lifecycle test is included in commit `63725f5a476d0834f4cfef348c93b8212943114c`; PR run [#391](https://github.com/SaurabhT2/voice-transcriber-android/actions/runs/46367433032) passed unit tests, lint, APK assembly and 16 KB alignment. This is a prior head, not the current branch head.
- QA push run [#349](https://github.com/SaurabhT2/voice-transcriber-android/actions/runs/46360264678): hosted build passed (unit tests, lint, APK assembly and 16 KB alignment); self-hosted emulator acceptance remained queued.
- Phase 6 Android branch PR run [#348](https://github.com/SaurabhT2/voice-transcriber-android/actions/runs/46359717939): hosted checks passed. Push run [#347](https://github.com/SaurabhT2/voice-transcriber-android/actions/runs/46359715483) has emulator acceptance queued.
- The repeated-start/stop lifecycle test failure was fixed in commit `d7715f1`; the subsequent hosted unit-test step passed.
- No emulator/device PASS is claimed while the self-hosted jobs remain queued.

### API repository

- Phase 4–5 branch `feature/phase4-5-executive-memory-agents`, run [#1094](https://github.com/SaurabhT2/whisper-platform-api/actions/runs/46366527179) on `da865033caad4e8c70527d41384b80f1a594ddb8`: Ruff lint, Ruff format, Pytest, migration validation and transactional local Supabase P0–P5 database acceptance all passed. In addition to owner/other-owner read isolation, the suite now verifies authenticated owner create/read, cross-owner UPDATE/DELETE denial, and anonymous read denial.
- Phase 6 branch `feature/phase6-location-intelligence`, run [#1035](https://github.com/SaurabhT2/whisper-platform-api/actions/runs/46290516037): Ruff lint, Ruff format and Pytest passed.
- Browser functional acceptance was skipped on those API runs because the cross-repository browser token was unavailable. Ready Vercel preview deployments exist for the feature branches; these are not production validation.
- The API work is on feature branches/draft PRs, not yet merged to the default branch.

## Coverage increments

### Latest import-validation increment

- Commit `3d77724` adds a production guard that rejects and deletes empty or missing staged audio imports before they enter the meeting pipeline.
- Commit `3a2ceac` adds three JVM tests covering zero-byte rejection/cleanup, missing staged files and valid non-empty files.
- Case `AND-P1-02-002` is now `BEING_AUTOMATED`; the matching test has not yet been executed in hosted CI. Full document-picker URI permissions, media decoding and meeting persistence remain separate coverage gaps.
- Current QA branch head at this report update: `5ab037d341e4b089fd04b31b4ff95c57b3e1f8be`. Hosted CI runs [#421](https://github.com/SaurabhT2/voice-transcriber-android/actions/runs/46369725613) and [#422](https://github.com/SaurabhT2/voice-transcriber-android/actions/runs/46369733656) are pending; no pass is claimed for the new import test.

### Android unit tests

The QA branch contains 26 JVM test files and two Android instrumentation/Compose test files. Recent deterministic additions include recording lifecycle, manifest contracts, MIME resolution, reminder timezone/DST conversion, exact live-chunk tail boundary and Unicode Markdown/JSON export. Playback, transcript-find, speaker-alias, local meeting-store, history-search, audio-processing, recording-lifecycle and live-chunk tests are now mapped to additional Phase 0–2 scenarios as `BEING_AUTOMATED`; each mapping records the remaining UI, device or cross-layer gap. The speaker-alias isolation test specifically verifies that identical speaker IDs in two meetings retain separate aliases.

### API and worker tests

The manifest maps matching API tests from the Phase 4–5 branch for:
- Transcription job idempotency, worker success/retry, lease ownership, unsupported media and cancellation.
- Meeting-QA evidence construction, exact citation quotes, abstention, lexical/vector fusion and owner-scoped retrieval.
- Executive-memory ingestion provenance, stable source keys, ambiguous entity matching, decision creation/supersession, commitment carry-forward, memory export and deletion.
- Workflow proposal validation, request hashing, idempotency-key validation, compensation proposals, draft-only worker behavior, unknown-action rejection, worker fencing, webhook delivery and owner-scoped action/integration queries.

These remain **BEING_AUTOMATED** where they cover only one layer or do not yet prove the complete catalogue scenario. Additional P0–P6 scenario mappings have been added or strengthened using Android unit tests, API/worker tests and green P0–P6 database acceptance runs. The API repository also contains `tests/acceptance/phase0_4_supabase.sql`, `tests/acceptance/phase5_workflow_control_plane.sql` and `tests/acceptance/phase6_location.sql`; they were executed against ephemeral local Supabase in runs #1085, #1094 and #1147. The Phase 6 migration sequence was moved after the P4 memory foundation it references, and duplicate migration version numbers were removed. Acceptance-harness corrections include using a meeting that survives the P4 deletion test, checking the actual `integration_connections` table, and explicitly validating the second JWT identity in the Phase 5 RLS check.

### Phase 6

- Android client implementation and eight policy/snapshot tests are on draft PR [#6](https://github.com/SaurabhT2/voice-transcriber-android/pull/6). Hosted PR checks passed; its push-triggered emulator job is queued.
- API implementation and location contract tests are on draft API PR [#14](https://github.com/SaurabhT2/whisper-platform-api/pull/14). API run #1035 passed.
- P6 rows are mapped only to matching policy/API tests; live permission UX, device providers, RLS and end-to-end location lifecycle remain outstanding.

## Remaining product and environment dependencies

- **Android device behavior:** microphone interruptions, lock-screen/background capture, long recordings, process death, audio playback controls, notification behavior and OEM/API-level differences require emulator or physical-device evidence.
- **Backend security:** baseline two-user meeting/workflow RLS now passes in ephemeral local Supabase CI. Broader RLS/Storage isolation across every owned table, migration idempotency/upgrades, deletion cascades and worker lease-expiry/reclaim still need dedicated assertions and API/worker E2E.
- **Live chunk E2E:** Android chunk framing is tested, but the current API branch does not yet provide the complete live-chunk upload/finalization/retention contract.
- **AI quality:** transcription, diarisation, summarization, Q&A, citations and memory extraction need versioned gold fixtures, model/prompt version capture and explicit quality thresholds.
- **Phase 5 client:** workflow/approval APIs exist on a draft API branch; the dedicated Android proposal/preview/approval/execute client flow and full connector E2E are not yet integrated.
- **Phase 6 integration:** Android and API implementations remain on separate draft branches; merge/review and trusted device/RLS evidence are still required.

## Feasibility policy

Use `CANNOT_BE_AUTOMATED` only if the assertion is inherently not machine-verifiable even with the correct device, account, backend, fixtures and lab. Missing implementation, credentials, device-farm capacity, golden data or an isolated test environment are **NOT_AUTOMATED / BLOCKED**, not proof of impossibility.

No Phase 0–6 scenario has met the bar for `CANNOT_BE_AUTOMATED` so far. Continue toward 590/590 using JVM, Compose, instrumentation, device farm, API/worker E2E, Supabase RLS/Storage, security/network inspection, AI golden evaluation and release-governance checks.

## CI reliability

The Android workflow declares `cancel-in-progress: false`, but run history shows older push/PR runs (#362/#363) were cancelled as newer revisions arrived. Treat only a completed run on the current branch head as authoritative; the current head's PR run #365 is still in progress and the push run #364 is pending.

Do not merge PR #7 to main until required checks, trusted emulator evidence and review are complete.