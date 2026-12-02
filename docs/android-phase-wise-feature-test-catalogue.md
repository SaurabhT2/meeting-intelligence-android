# Android Phase-wise Feature Test Catalogue

**Product:** Meeting Intelligence  
**Source of feature scope:** Combined Product Plan v3.0  
**Repository:** `voice-transcriber-android`  
**Branch:** `test/android-phase-wise-feature-coverage`  
**Test design status:** Initial atomic catalogue; cases are NOT RUN until evidence is attached.

> The roadmap feature ID is the traceability key. Cases below are Android-specific. Backend/API/worker dependencies are called out explicitly because Android UI tests alone cannot prove those guarantees.

## Case format

Each case includes ID, scenario, expected result and preferred test layer. Priority: **P0 critical**, **P1 high**, **P2 normal**, **P3 conditional/future**.

---

## Phase 0 — Decisions, hygiene and foundation closure

### P0-01 — Android live transcription V1 closure

| Case ID | Scenario | Expected result | Layer |
|---|---|---|---|
| AND-P0-01-001 | Start live session after granting microphone permission | Session starts once; foreground notification is visible; state is Recording | Instrumentation + device |
| AND-P0-01-002 | Deny microphone permission on first request | Recording does not start; clear rationale/action is shown; no session or upload is created | Compose UI |
| AND-P0-01-003 | Revoke microphone permission in Settings while app is stopped, then relaunch | App rechecks permission and blocks capture safely | Instrumentation |
| AND-P0-01-004 | Deny permission permanently | App explains Settings recovery; no repeated permission prompt loop | Compose UI + device |
| AND-P0-01-005 | Start, pause, resume and stop a live session | State transitions are correct; elapsed/recorded time excludes paused interval | JVM + device |
| AND-P0-01-006 | Rapidly tap Start/Stop repeatedly | Only one recorder/session is created; no duplicate service or orphan file | JVM + instrumentation |
| AND-P0-01-007 | Receive phone call/audio-focus interruption during capture | Capture pauses or resumes according to declared policy; no corrupt output | Physical device |
| AND-P0-01-008 | Lock screen and background app during live capture | Foreground service continues within Android policy; notification remains actionable | Physical device |
| AND-P0-01-009 | Rotate device during capture | Session remains active; UI reattaches to same recording state | Instrumentation |
| AND-P0-01-010 | Force-stop/kill process during capture | Recoverable partial recording is identified; app never claims a complete transcript | Physical device |
| AND-P0-01-011 | Run capture for the supported maximum-duration target | No unexpected truncation, ANR or unbounded memory growth | Physical device |
| AND-P0-01-012 | Exercise Android 13/14/15 notification and foreground-service permission differences | Correct permission/channel behavior on each API level | Device matrix |

### P0-02 — Live-chunk backend end-to-end

| Case ID | Scenario | Expected result | Layer |
|---|---|---|---|
| AND-P0-02-001 | Start live capture with valid authenticated session | Session is associated with the authenticated owner | API E2E |
| AND-P0-02-002 | Upload sequential chunks | Server receives each chunk once and preserves sequence | API/worker E2E |
| AND-P0-02-003 | Upload same chunk twice after simulated timeout | Idempotent handling; no duplicate transcript audio | API integration |
| AND-P0-02-004 | Upload chunks out of order | Server/worker reorders by sequence or reports a deterministic gap | API/worker |
| AND-P0-02-005 | Omit a chunk in the middle | Gap is visible; finalization does not silently fabricate missing content | API/worker |
| AND-P0-02-006 | Disconnect network during chunk upload | Chunk is retained locally and retried without data loss | Instrumentation + API |
| AND-P0-02-007 | Stop session while final chunk is in flight | Finalization waits or reconciles deterministically; no truncated success | API E2E |
| AND-P0-02-008 | Reopen completed live meeting | Final transcript is associated with the same meeting and session | API E2E |
| AND-P0-02-009 | Inspect live object storage after finalization | Chunks are removed within configured retention window; no orphan objects remain | Storage integration |
| AND-P0-02-010 | Simulate worker failure during live processing | Job recovers or surfaces actionable terminal failure; no false completion | Worker E2E |

### P0-03 — Migrations, RLS and Storage policies

| Case ID | Scenario | Expected result | Layer |
|---|---|---|---|
| AND-P0-03-001 | User A creates and reads own meeting | Authorized operation succeeds | Supabase integration |
| AND-P0-03-002 | User B attempts to read User A meeting by guessed ID | No row/data disclosure | RLS integration |
| AND-P0-03-003 | User B attempts update/delete of User A meeting | Operation is denied or affects zero rows | RLS integration |
| AND-P0-03-004 | Anonymous client attempts private meeting read | Denied | RLS integration |
| AND-P0-03-005 | Expired/revoked session attempts API access | Unauthorized response; client returns to safe auth state | API integration |
| AND-P0-03-006 | User B lists or downloads User A audio object | Denied; no signed URL is issued | Storage integration |
| AND-P0-03-007 | User A accesses own audio using valid scoped authorization | Allowed only for permitted object | Storage integration |
| AND-P0-03-008 | Apply migrations twice to clean database | Second application is safe/idempotent | Database CI |
| AND-P0-03-009 | Upgrade from previous schema with existing meeting data | Data remains readable and no destructive migration occurs | Migration integration |
| AND-P0-03-010 | Android sends malformed/unknown owner identifiers | Server derives/validates ownership from auth context; client cannot impersonate another owner | API security |

### P0-04 — Offline recording and upload recovery

| Case ID | Scenario | Expected result | Layer |
|---|---|---|---|
| AND-P0-04-001 | Begin recording in airplane mode | Local recording works if local capture is supported; UI clearly indicates pending sync | Device |
| AND-P0-04-002 | Finish offline recording and reopen app | Recording remains visible and intact | Instrumentation |
| AND-P0-04-003 | Restore network after offline capture | Upload resumes automatically or through documented retry action | WorkManager + E2E |
| AND-P0-04-004 | Drop network halfway through upload | Resume/retry does not restart from corrupt or duplicate state | API integration |
| AND-P0-04-005 | Kill app during upload and relaunch | Durable queue resumes; meeting remains singular | Instrumentation |
| AND-P0-04-006 | Reboot device with queued upload | Work resumes under Android scheduling constraints | Physical device |
| AND-P0-04-007 | Trigger duplicate WorkManager scheduling | Unique work/idempotency prevents duplicate upload or job | JVM + instrumentation |
| AND-P0-04-008 | Upload completes but acknowledgement is lost | Retry does not create duplicate server meeting | API integration |
| AND-P0-04-009 | Storage becomes full during recording | Safe stop/error; existing audio is preserved as far as possible | Physical device |
| AND-P0-04-010 | User signs out while upload is pending | Queue follows declared privacy policy; no upload under another identity | Security E2E |

### P0-05 — GPU worker processing and recovery

| Case ID | Scenario | Expected result | Layer |
|---|---|---|---|
| AND-P0-05-001 | Submit job while worker is online | Job progresses queued → processing → completed | API E2E |
| AND-P0-05-002 | Submit job while worker is offline | Job remains queued with truthful status; no false completion | API + UI |
| AND-P0-05-003 | Worker heartbeat becomes stale | Android displays offline/stale status after configured threshold | JVM + Compose |
| AND-P0-05-004 | Worker crashes after claiming job | Lease expires and job becomes recoverable | Worker integration |
| AND-P0-05-005 | Worker retries same job | Idempotency prevents duplicate notes/transcript records | Worker integration |
| AND-P0-05-006 | Worker reports terminal unsupported-format error | Stable error code maps to actionable Android message | Contract + Compose |
| AND-P0-05-007 | Worker completes but Android is offline | Result is fetched after reconnect without duplicate processing | E2E |
| AND-P0-05-008 | Long transcription and short interactive job coexist | UI status remains correct; scheduler priority behavior is observable | Worker load test |

### P0-06 to P0-22 — Remaining Phase 0 feature checks

| Case ID | Feature | Scenario | Expected result | Layer |
|---|---|---|---|---|
| AND-P0-06-001 | Production API configuration | Build release variant and inspect resolved API base URL | Release points only to approved production endpoint; debug endpoint is absent | Build/CI |
| AND-P0-06-002 | Production API configuration | Simulate TLS/DNS/API outage | Safe error; no insecure fallback | Instrumentation |
| AND-P0-07-001 | PC/GPU status | Worker heartbeat fresh | Online status with last-seen/capability details | Compose + API |
| AND-P0-07-002 | PC/GPU status | Heartbeat just beyond stale threshold | Offline/stale status appears within allowed delay | JVM + API |
| AND-P0-07-003 | PC/GPU status | Device clock differs from server clock | Status uses server timestamps/defined tolerance; no false online state | API integration |
| AND-P0-08-001 | Job progress | Job moves through every supported state | Correct labels and transitions; no impossible state regression | JVM + Compose |
| AND-P0-08-002 | Job progress | Progress percentage missing or non-monotonic | UI uses indeterminate progress or clamps safely; never shows invalid values | JVM + Compose |
| AND-P0-08-003 | Job progress | User leaves and returns to screen | Latest job state is reloaded | Compose + API |
| AND-P0-09-001 | Structured errors | API returns known error code | Correct stable user message and recovery action | Contract + Compose |
| AND-P0-09-002 | Structured errors | API returns unknown/malformed error | Generic safe error; app does not crash or expose internals | JVM + Compose |
| AND-P0-09-003 | Structured errors | Error body contains token/secret-like string | Sensitive value is redacted from UI/logs | Security test |
| AND-P0-10-001 | Android CI | Clean checkout executes required workflow | Unit, lint, build, APK and alignment gates are required | GitHub Actions |
| AND-P0-10-002 | Android CI | Deliberately fail a required test | Workflow fails and blocks success status | CI validation |
| AND-P0-10-003 | Android CI | Inspect generated APK native libraries | 16 KB alignment check runs against produced artifact | CI artifact |
| AND-P0-11-001 | Platform integration | Android creates meeting; same owner opens Web/iOS | Same meeting identity and supported data visible | Cross-platform E2E |
| AND-P0-11-002 | Platform integration | Other user signs in on Web/iOS | Android user's private meeting is not visible | Cross-platform security |
| AND-P0-12-001 | Crash/recovery | Force-stop during local file write | Partial file is detected; no corrupt file presented as complete | Physical device |
| AND-P0-12-002 | Crash/recovery | Low memory while recording | Service behavior is safe; recovery state is explicit | Physical device |
| AND-P0-12-003 | Crash/recovery | Relaunch after process death | User can recover/discard partial recording without duplicate meeting | Instrumentation |
| AND-P0-13-001 | Data-flow documentation | Capture in local-only mode | Network trace shows no raw audio upload | Device + proxy |
| AND-P0-13-002 | Data-flow documentation | Capture in shared-GPU mode | Only documented audio/chunks and metadata leave device | Device + proxy |
| AND-P0-13-003 | Data-flow documentation | Inspect telemetry/log payloads | No transcript/audio/secrets beyond disclosed policy | Security |
| AND-P0-14-001 | Privacy copy | Open processing-mode explanation | Copy accurately describes local/shared/cloud routing | Compose review |
| AND-P0-14-002 | Privacy copy | Live mode enabled | Copy explicitly states that audio chunks are uploaded | Compose review + trace |
| AND-P0-15-001 | Feature flags | Feature flag disabled | Feature entry point is hidden/disabled and route cannot be invoked accidentally | Compose + JVM |
| AND-P0-15-002 | Feature flags | Flag changes from enabled to disabled | Existing data remains safe; disabled feature cannot create new work | API + UI |
| AND-P0-15-003 | Release config | Debug and release variants | Correct flags, endpoints and logging policy per build type | Build/CI |
| AND-P0-16-001 | Phase 0 decisions | Required product decisions not recorded | Release gate remains visibly incomplete in release checklist | Release governance |
| AND-P0-17-001 | Docs match code | Compare API table and actual client endpoints | No undocumented endpoint or stale SDK/NDK claim | Static review |
| AND-P0-18-001 | Scheduler v2 | Simultaneous long ASR and short LLM job | Priority and queue behavior match documented policy | Worker load |
| AND-P0-18-002 | Scheduler v2 | GPU semaphore limit reached | Additional job waits; no uncontrolled concurrent VRAM allocation | Worker load |
| AND-P0-18-003 | Scheduler v2 | GPU process/model fails to load | Job reports actionable failure; worker remains recoverable | Worker integration |
| AND-P0-19-001 | Live retention | Final transcript exists | Live chunks are deleted within configured retention window | Storage integration |
| AND-P0-19-002 | Live retention | Session abandoned without final transcript | Orphan cleanup removes expired chunks only | Storage integration |
| AND-P0-19-003 | Live retention | Cleanup job runs twice | Idempotent; does not delete retained final transcript/audio | Worker integration |
| AND-P0-20-001 | Golden meeting set | Load first 10 versioned audio fixtures | Fixture manifest, checksum, language and gold labels validate | Evaluation harness |
| AND-P0-20-002 | Golden meeting set | Re-run same model/version on same fixtures | Metrics and output provenance are reproducible within declared tolerance | Evaluation harness |
| AND-P0-21-001 | Parity scorecard | Feature marked complete without test evidence | Scorecard rejects PASS/production-ready claim | Release governance |
| AND-P0-21-002 | Parity scorecard | Feature implemented but one platform is unverified | Platform-specific status remains PARTIAL/UNVERIFIED | Release governance |
| AND-P0-22-001 | iOS hardening port | Android-created session refreshed on Android while iOS session expires | Android behavior does not invalidate or expose iOS session; shared backend remains correct | Cross-platform integration |

---

## Phase 1 — Foundation, complete meeting intelligence (V1.0)

### P1-01 — Native recording, pause/resume and background capture

| Case ID | Scenario | Expected result | Layer |
|---|---|---|---|
| AND-P1-01-001 | Grant permission and start recording from fresh install | Recording begins and timer advances | Instrumentation |
| AND-P1-01-002 | Pause then wait 30 seconds | Audio capture pauses; recorded duration excludes pause | Physical device |
| AND-P1-01-003 | Resume after pause | Same logical recording continues; no second meeting is created | Device |
| AND-P1-01-004 | Stop recording while paused | File finalizes correctly; state becomes completed/stopped | Instrumentation |
| AND-P1-01-005 | Rotate/background/lock screen during recording | Recording continuity and UI state remain correct | Device |
| AND-P1-01-006 | Receive alarm/call/headphone disconnect | Audio focus policy is followed and user receives accurate state | Device |
| AND-P1-01-007 | Deny notification permission on Android 13+ | App handles notification restrictions and explains recording status | Device |
| AND-P1-01-008 | Repeated rapid pause/resume | No invalid state transition or duplicate audio segment | JVM + device |

### P1-02 — Import existing audio

| Case ID | Scenario | Expected result | Layer |
|---|---|---|---|
| AND-P1-02-001 | Import supported MP3/M4A/WAV fixture | File URI is read and import metadata is correct | Instrumentation |
| AND-P1-02-002 | Import zero-byte file | Import is rejected with actionable message | JVM + UI |
| AND-P1-02-003 | Import corrupt/truncated container | Decoder failure is surfaced; app remains stable | Device |
| AND-P1-02-004 | Import unsupported codec/extension mismatch | Content is validated by media type, not filename alone | JVM + device |
| AND-P1-02-005 | Revoke selected document URI permission before processing | Import fails safely; no partial meeting is marked ready | Instrumentation |
| AND-P1-02-006 | Import very large file near documented limit | Memory remains bounded; progress/cancel works | Device |
| AND-P1-02-007 | Cancel import mid-copy | Temporary file is cleaned; no orphan meeting remains | Instrumentation |
| AND-P1-02-008 | Import same file twice | Product's duplicate policy is applied consistently | JVM + integration |

### P1-03 — Offline recording, reliable upload and sync

| Case ID | Scenario | Expected result | Layer |
|---|---|---|---|
| AND-P1-03-001 | Record offline, close app, reopen | Local meeting remains present and playable | Instrumentation |
| AND-P1-03-002 | Reconnect after offline recording | Upload queue resumes and syncs once | WorkManager + API |
| AND-P1-03-003 | Lose network during upload | Retry resumes without corrupting bytes | API integration |
| AND-P1-03-004 | Server accepts upload but response is lost | Retry does not create duplicate meeting/job | API integration |
| AND-P1-03-005 | Sign out with pending upload | No data is uploaded under a different user | Security E2E |
| AND-P1-03-006 | Change accounts while local pending items exist | Data remains scoped to original owner or is explicitly quarantined per policy | Security E2E |

### P1-04 — Live transcription beta

| Case ID | Scenario | Expected result | Layer |
|---|---|---|---|
| AND-P1-04-001 | Start live session with valid account and network | Live session initializes and state is visible | E2E |
| AND-P1-04-002 | Start live session while offline | User sees unavailable/queued state; no false live transcript | UI + API |
| AND-P1-04-003 | Pause/resume live session | Chunk sequence and elapsed/recorded time remain correct | Device + API |
| AND-P1-04-004 | Stop and finalize live session | Final transcript is persisted and associated with session | E2E |
| AND-P1-04-005 | Retry failed live chunk | No duplicate or reordered text | API/worker |
| AND-P1-04-006 | Worker unavailable mid-session | Recording remains safe; processing state is clear | E2E |

### P1-05 — Whisper transcription and on-device path

| Case ID | Scenario | Expected result | Layer |
|---|---|---|---|
| AND-P1-05-001 | First use with model absent | Download/availability flow is explicit; no false readiness | Instrumentation |
| AND-P1-05-002 | Download interrupted | Resume or restart safely; checksum verifies artifact | JVM + device |
| AND-P1-05-003 | Model file checksum invalid | Model is rejected and re-downloaded; no inference with corrupt model | JVM |
| AND-P1-05-004 | Run transcription on supported device | Output schema, language and segment data validate | Device + eval |
| AND-P1-05-005 | Run long audio near memory limit | Graceful processing or explicit resource error; no ANR/data loss | Physical device |
| AND-P1-05-006 | Cancel inference | Cancellation stops work and releases resources | JVM + device |
| AND-P1-05-007 | Run inference twice on same audio | No stale output is mixed between jobs | JVM + device |
| AND-P1-05-008 | Unsupported device capability | App offers supported alternate path only with user consent | Compose + API |

### P1-06 — Shared GPU transcription path

| Case ID | Scenario | Expected result | Layer |
|---|---|---|---|
| AND-P1-06-001 | Select Shared GPU explicitly | Confirmation describes what leaves device | Compose |
| AND-P1-06-002 | Decline Shared GPU consent | No audio upload or job creation occurs | Network trace |
| AND-P1-06-003 | Accept consent and upload | Correct owner, meeting and job identifiers are used | E2E |
| AND-P1-06-004 | Worker offline after upload | Job remains queued with truthful status | API + UI |
| AND-P1-06-005 | Cancel shared-GPU job | Client calls cancellation contract; terminal state is shown | Contract + E2E |
| AND-P1-06-006 | Retry after timeout | Same logical job is not duplicated | API integration |

### P1-07 — Multilingual and automatic language detection

| Case ID | Scenario | Expected result | Layer |
|---|---|---|---|
| AND-P1-07-001 | English-only fixture | Language detection and transcript meet declared benchmark | Golden evaluation |
| AND-P1-07-002 | Hindi-only fixture | Devanagari output and language metadata are correct | Golden evaluation |
| AND-P1-07-003 | Marathi-only fixture | Marathi output and language metadata are correct | Golden evaluation |
| AND-P1-07-004 | Hinglish code-switching fixture | Mixed-language words are preserved; no forced single-language assumption | Golden evaluation |
| AND-P1-07-005 | Very short speech sample | Low-confidence/insufficient speech is handled without fabricated transcript | Golden evaluation |
| AND-P1-07-006 | Silence/music/noise-only sample | Empty or low-confidence output is explicit | Golden evaluation |
| AND-P1-07-007 | User selects a language where on-device path auto-detects | UI explains actual picker limitation; no false promise of forced language | Compose |

### P1-08 — Speaker diarisation and attributed transcript

| Case ID | Scenario | Expected result | Layer |
|---|---|---|---|
| AND-P1-08-001 | Single-speaker audio | One speaker identity or unlabelled state is consistent | Golden evaluation |
| AND-P1-08-002 | Two speakers alternating turns | Turns are assigned with measured accuracy | Golden evaluation |
| AND-P1-08-003 | Three or more speakers | Distinct speakers are not merged without evidence | Golden evaluation |
| AND-P1-08-004 | Overlapping speech | Overlap is handled or marked uncertain; no confident false attribution | Golden evaluation |
| AND-P1-08-005 | Very short speaker interjection | Uncertain speaker is retained as unknown where appropriate | Golden evaluation |
| AND-P1-08-006 | Diarisation unavailable in selected mode | UI explicitly says speakers are unavailable in this mode | Compose |
| AND-P1-08-007 | Rename speaker label | Alias updates consistently in transcript and meeting UI | JVM + integration |

### P1-09 to P1-15 — Executive Summary and structured notes

| Case ID | Feature | Scenario | Expected result | Layer |
|---|---|---|---|---|
| AND-P1-09-001 | Executive Summary | Summarize short meeting with clear outcome | Concise summary preserves key facts and outcome | Golden eval |
| AND-P1-09-002 | Executive Summary | Summarize long meeting | Important topics retained; no unsupported additions | Golden eval |
| AND-P1-09-003 | Executive Summary | Empty transcript | No fabricated summary; explain unavailable content | AI eval |
| AND-P1-09-004 | Executive Summary | Transcript contains contradictory statements | Summary preserves uncertainty/contradiction | AI eval |
| AND-P1-10-001 | Key discussion points | Repeated topic appears multiple times | Duplicates are consolidated without losing distinct points | AI eval |
| AND-P1-10-002 | Key discussion points | Minor detail versus major decision | Priority is sensible and evidence-backed | AI eval |
| AND-P1-11-001 | Decisions | Speaker proposes an option, no agreement | Mark as proposed, not confirmed | AI eval |
| AND-P1-11-002 | Decisions | Explicit agreement with owner/context | Capture confirmed decision and evidence | AI eval |
| AND-P1-11-003 | Decisions | Decision later reversed in same meeting | Preserve final state and relevant sequence | AI eval |
| AND-P1-12-001 | Action items | Explicit owner and due date stated | Extract both accurately | AI eval |
| AND-P1-12-002 | Action items | Owner absent | Owner remains null/unknown; never infer | AI eval |
| AND-P1-12-003 | Action items | Due date not stated | Due date remains null; no guessed date | AI eval |
| AND-P1-12-004 | Action items | Suggestion or hypothetical phrased as task | Do not convert into a commitment without clear intent | AI eval |
| AND-P1-13-001 | Open questions | Explicit unresolved question | Capture question with evidence | AI eval |
| AND-P1-13-002 | Open questions | No unanswered questions | Return empty section, not invented question | AI eval |
| AND-P1-14-001 | Risks/blockers | Explicit blocker and consequence | Capture risk and supporting evidence | AI eval |
| AND-P1-14-002 | Risks/blockers | Speculative concern | Label uncertainty; do not overstate as confirmed risk | AI eval |
| AND-P1-15-001 | Next steps | Follow-up activity distinct from action item | Avoid duplicate action/next-step records | AI eval |
| AND-P1-15-002 | Next steps | No next steps stated | Empty section; no invented follow-up | AI eval |
| AND-P1-15-003 | Notes contract | Parse legacy top-level fields | Existing summaries remain readable after schema expansion | JVM + contract |
| AND-P1-15-004 | Notes contract | Parse new ordered sections and unknown optional field | Known data retained; unknown field ignored safely | JVM |

### P1-16 to P1-19 — Evidence-linked playback

| Case ID | Feature | Scenario | Expected result | Layer |
|---|---|---|---|---|
| AND-P1-16-001 | Timestamp-linked notes | Tap note with valid start_seconds | Correct audio position is selected | Instrumentation |
| AND-P1-16-002 | Timestamp-linked notes | Timestamp is null/negative/outside duration | UI does not crash; seek action disabled or safely clamped by contract | JVM + UI |
| AND-P1-17-001 | Full audio playback | Play/pause/resume/stop | Player state and controls stay synchronized | Instrumentation |
| AND-P1-17-002 | Full audio playback | Remote signed URL expires during playback | Clear recoverable error; no infinite spinner | Instrumentation |
| AND-P1-17-003 | Full audio playback | Local audio file missing | Explicit unavailable state; transcript remains accessible | JVM + UI |
| AND-P1-17-004 | Full audio playback | Headphones disconnect or audio route changes | Player follows audio-focus policy | Physical device |
| AND-P1-18-001 | Tap timestamp to seek | Seek to first, middle and final transcript segment | Audio position falls within declared tolerance | Instrumentation |
| AND-P1-18-002 | Tap timestamp to seek | Rapid taps on several timestamps | Latest selected position wins; no stale seek callback | Instrumentation |
| AND-P1-19-001 | Active segment highlight | Audio advances across segment boundary | Correct segment is highlighted | Compose UI |
| AND-P1-19-002 | Active segment highlight | Seek backwards/forwards | Highlight follows actual playback position | Compose UI |
| AND-P1-19-003 | Active segment highlight | Transcript has missing/non-monotonic timestamps | No crash; fallback behavior is deterministic | JVM |

### P1-20 to P1-24 — Search, meeting management, sharing and export

| Case ID | Feature | Scenario | Expected result | Layer |
|---|---|---|---|---|
| AND-P1-20-001 | Search current transcript | Exact word match | Correct segments are returned and highlighted | JVM + Compose |
| AND-P1-20-002 | Search current transcript | Case/diacritic/Unicode variation | Matching follows documented normalization rules | JVM |
| AND-P1-20-003 | Search current transcript | Empty query | No expensive request; helpful neutral state | Compose |
| AND-P1-20-004 | Search current transcript | No matches | Empty result state; no stale previous results | Compose |
| AND-P1-20-005 | Search current transcript | Search while transcript is loading | Search waits or is disabled predictably | Compose |
| AND-P1-21-001 | Rename meeting | Rename synced meeting and relaunch | New title persists across reload | API + UI |
| AND-P1-21-002 | Rename meeting | Rename with blank/whitespace/very long title | Validation and truncation/limit behavior are consistent | JVM + UI |
| AND-P1-21-003 | Delete meeting | Delete meeting with audio, transcript, notes and chunks | All associated data is removed per retention contract | Supabase E2E |
| AND-P1-21-004 | Delete meeting | Delete while processing job is active | Job is cancelled or safely terminalized; no derived data resurrects | API E2E |
| AND-P1-21-005 | Delete meeting | Repeat delete request | Idempotent result; no crash or orphan data | API integration |
| AND-P1-22-001 | Share notes | Share short notes | Android share sheet receives correct content | Instrumentation |
| AND-P1-22-002 | Share notes | Share long notes with Unicode | Full content is preserved or documented fallback is used | Instrumentation |
| AND-P1-22-003 | Share notes | Share private note as a non-owner | Sharing is denied | Security integration |
| AND-P1-23-001 | Export transcript/notes | Export TXT/Markdown | Correct text, headings, speakers and timestamps | JVM |
| AND-P1-23-002 | Export transcript/notes | Export JSON | Valid schema, escaping and null handling | JVM |
| AND-P1-23-003 | Export transcript/notes | Export Hindi/Marathi/Hinglish | Unicode survives round trip | JVM + device |
| AND-P1-23-004 | Export transcript/notes | Export very large transcript | No OOM; user receives progress/result | Device |
| AND-P1-24-001 | PDF/structured export | Multi-page PDF | No clipped content, missing pages or malformed layout | Device |
| AND-P1-24-002 | PDF/structured export | Unicode and mixed direction text | Fonts/rendering preserve supported scripts | Device |
| AND-P1-24-003 | PDF/structured export | Missing optional sections | Export remains valid and labels omissions appropriately | JVM + device |

### P1-25 to P1-35 — Privacy, authentication, integrity and engineering

| Case ID | Feature | Scenario | Expected result | Layer |
|---|---|---|---|---|
| AND-P1-25-001 | Local-only mode | Record and transcribe locally | Network trace contains no raw audio upload | Device + proxy |
| AND-P1-25-002 | Local-only mode | Worker unavailable | Local path remains available; no silent shared-GPU fallback | E2E |
| AND-P1-26-001 | Shared-GPU mode | Select shared processing | Consent is explicit and recorded | UI + API |
| AND-P1-26-002 | Shared-GPU mode | Network trace after consent | Only expected data leaves device | Proxy |
| AND-P1-27-001 | Cloud consent | Cancel consent dialog | No upload/job/remote object is created | API integration |
| AND-P1-27-002 | Cloud consent | Consent is revoked before retry | Pending upload is blocked or handled per declared policy | API integration |
| AND-P1-28-001 | Authentication | Valid PKCE magic-link callback | Session is established only with matching verifier/state | Instrumentation + API |
| AND-P1-28-002 | Authentication | Invalid/missing authorization code | No session; clear error shown | Compose |
| AND-P1-28-003 | Authentication | PKCE verifier absent/wrong | Callback rejected; no token exchange | Instrumentation |
| AND-P1-28-004 | Authentication | Expired access token with valid refresh | Refresh succeeds once; request retried safely | JVM + API |
| AND-P1-28-005 | Authentication | Refresh token revoked/expired | Session cleared safely; private data not shown | API + UI |
| AND-P1-28-006 | Authentication | Sign out then press Back/reopen deep link | Protected content remains inaccessible | Instrumentation |
| AND-P1-28-007 | Authentication | Inspect app storage/logcat | Tokens are not stored in plaintext or logged | Security |
| AND-P1-29-001 | Retention | Live session completes | Temporary chunks expire/delete per configured policy | Storage E2E |
| AND-P1-29-002 | Retention | Session abandoned | Orphan cleanup runs without deleting valid final artifacts | Worker |
| AND-P1-30-001 | Recording integrity | Interrupted atomic file write | No corrupt final file is marked complete | Device |
| AND-P1-30-002 | Recording integrity | Retry upload after checksum mismatch | Mismatch is detected and recovery is explicit | JVM + API |
| AND-P1-30-003 | Idempotent sync | Duplicate local queue item | One logical meeting and one processing job | API E2E |
| AND-P1-31-001 | Notes contract | New ordered sections parsed | Section order, keys and item fields are retained | JVM |
| AND-P1-31-002 | Notes contract | Legacy schema returned by worker | Backward-compatible parser still renders notes | JVM |
| AND-P1-31-003 | Notes contract | Malformed JSON/partial optional data | Parser fails gracefully; transcript is not lost | JVM |
| AND-P1-32-001 | Speaker availability message | Mode has no diarisation | User sees explicit unavailability message | Compose |
| AND-P1-33-001 | Language picker limit | Open language settings for auto-detect-only path | UI accurately states language is auto-detected | Compose |
| AND-P1-34-001 | Job cancellation | Cancel queued job | Job reaches cancelled state; no worker claim occurs afterward | API E2E |
| AND-P1-34-002 | Job cancellation | Cancel processing job | Cancellation is acknowledged or clearly reported as too late | API E2E |
| AND-P1-34-003 | Job cancellation | Cancel twice / retry cancel after timeout | Idempotent result; no duplicate state transition | JVM + API |
| AND-P1-35-001 | MainActivity modularisation | Navigate across all primary screens | No route regressions or lost state after split | Compose UI |
| AND-P1-35-002 | MainActivity modularisation | Process recreation on each primary route | Route restoration/fallback matches design | Instrumentation |

---

## Phase 2 — Product completeness and workflow fit (V1.1)

### P2-01 to P2-03 — Global search and filters

| Case ID | Feature | Scenario | Expected result | Layer |
|---|---|---|---|---|
| AND-P2-01-001 | Global meeting search | Search exact title | Only owned matching meetings returned | API + UI |
| AND-P2-01-002 | Global meeting search | Search transcript phrase | Matching meeting and relevant snippet returned | API + UI |
| AND-P2-01-003 | Global meeting search | Search Unicode/Hindi/Marathi/Hinglish | Correct normalized results | API integration |
| AND-P2-01-004 | Global meeting search | Paginate through large result set | No duplicate/missing meetings between pages | API + UI |
| AND-P2-01-005 | Global meeting search | Search while offline | Cached behavior or offline error is explicit; no stale false result | UI |
| AND-P2-02-001 | Topic/participant/customer/project search | Search topic phrase | Relevant records returned with source context | API |
| AND-P2-02-002 | Structured search | Same participant has alias | Alias resolution returns intended records only | API + eval |
| AND-P2-02-003 | Structured search | Similar customer names | No accidental entity conflation | API + eval |
| AND-P2-03-001 | Filters | Apply date range inclusive boundaries | Meetings at start/end boundary follow declared timezone rule | JVM + API |
| AND-P2-03-002 | Filters | Combine date, speaker and meeting type | AND/OR semantics match product contract | API |
| AND-P2-03-003 | Filters | Reset all filters | Default unfiltered result set restored | Compose |
| AND-P2-03-004 | Filters | Filter produces zero results | Clear empty state; filters remain editable | Compose |

### P2-04 to P2-08 — Playback, waveform, trimming, organisation and audio export

| Case ID | Feature | Scenario | Expected result | Layer |
|---|---|---|---|---|
| AND-P2-04-001 | Playback speed | Select every supported speed | Actual playback rate matches selected value | Instrumentation |
| AND-P2-04-002 | Playback speed | Change speed while playing | No playback reset or stale UI state | Instrumentation |
| AND-P2-04-003 | Skip silence | Audio has long silence and short pauses | Silence skipping follows thresholds; speech is not clipped | Device + eval |
| AND-P2-05-001 | Speaker navigation | Select speaker from list | Playback/transcript navigates to correct turns | UI + device |
| AND-P2-05-002 | Waveform | Long audio waveform loads | Rendering remains responsive and memory bounded | Device |
| AND-P2-06-001 | Trim recording | Trim start/end within valid duration | Clip boundaries are exact within codec tolerance | Device |
| AND-P2-06-002 | Trim recording | Start >= end or out-of-range boundaries | Invalid trim rejected; original preserved | JVM |
| AND-P2-06-003 | Audio highlights | Create/delete highlight | Source audio unchanged; highlight points to correct interval | API + device |
| AND-P2-07-001 | Folders/tags | Create, rename, delete folder | State persists after app restart | API + UI |
| AND-P2-07-002 | Folders/tags | Assign multiple tags and remove one | Remaining tags persist; no duplicate association | API |
| AND-P2-07-003 | Folders/tags | User B guesses User A folder ID | Access denied | RLS |
| AND-P2-08-001 | Audio export | Export supported audio format | File decodes and duration matches source/clip | Device |
| AND-P2-08-002 | Shareable clips | Export selected interval | Clip begins/ends at expected offsets | Device |
| AND-P2-08-003 | Audio export | Share another user's audio | Denied; no URI or signed URL leaks | Security |

### P2-09 to P2-16 — Transcript editing, speakers, vocabulary, models, translation and audio quality

| Case ID | Feature | Scenario | Expected result | Layer |
|---|---|---|---|---|
| AND-P2-09-001 | Editable transcript | Edit one segment and save | Edit persists after reload | API + UI |
| AND-P2-09-002 | Editable transcript | Two clients edit same segment | Conflict is detected/resolved per contract; no silent overwrite | API |
| AND-P2-09-003 | Editable transcript | Edit segment with Unicode/punctuation | Exact text persists | JVM + API |
| AND-P2-09-004 | Editable transcript | Edit segment without permission | Server rejects write | RLS |
| AND-P2-10-001 | Speaker rename | Rename speaker and reload meeting | Alias persists | API |
| AND-P2-10-002 | Speaker rename | Rename speaker shared across multiple meetings | Scope matches intended identity model; no accidental global rename | API |
| AND-P2-10-003 | Speaker correction | Merge two labels / undo correction | Reversible mapping and transcript integrity maintained | API + UI |
| AND-P2-11-001 | Custom vocabulary | Add domain-specific product term | Term is passed to ASR prompt/config | Contract |
| AND-P2-11-002 | Custom vocabulary | Remove vocabulary term | Subsequent job no longer uses removed term | API |
| AND-P2-11-003 | Custom vocabulary | Very large/hostile vocabulary input | Limits and sanitization applied | JVM + API |
| AND-P2-12-001 | Language model selection | Select supported language model | Correct model identifier is submitted | Contract |
| AND-P2-12-002 | Language model selection | Select unavailable model | Clear availability error; no silent model substitution | UI + API |
| AND-P2-13-001 | Alternative ASR adapters | Primary adapter fails | Fallback occurs only if policy permits and is disclosed | Worker E2E |
| AND-P2-13-002 | Alternative ASR adapters | Model output schema differs | Normalized transcript contract remains stable | Contract |
| AND-P2-14-001 | Transcript translation | Translate English to Hindi | Meaning and speaker/timestamp references preserved | AI eval |
| AND-P2-14-002 | Transcript translation | Mixed-language source | Code-switched phrases and named entities preserved | AI eval |
| AND-P2-14-003 | Transcript translation | Translation service fails | Original transcript remains unchanged | API + UI |
| AND-P2-15-001 | Word timestamps/confidence | Inspect word timing | Times are monotonic and within media duration | Eval |
| AND-P2-15-002 | Confidence | Low-confidence words | UI/API does not present confidence as certainty | Eval + UI |
| AND-P2-16-001 | Noise reduction | Noisy fixture processed | Speech intelligibility improves against baseline metric | Audio eval |
| AND-P2-16-002 | Audio quality checks | Silent/clipped/low-volume input | Warning is accurate; original recording is preserved | Device + eval |

### P2-17 to P2-25 — Bookmarks, human notes and templates

| Case ID | Feature | Scenario | Expected result | Layer |
|---|---|---|---|---|
| AND-P2-17-001 | Bookmarks | Add bookmark during recording | Bookmark uses recorded-sample time; pause duration does not skew timestamp | Device |
| AND-P2-17-002 | Bookmarks | Edit/delete bookmark | Change persists and playback target updates | API + UI |
| AND-P2-17-003 | Highlights | Add timestamped highlight after meeting | Highlight links to correct source interval | API |
| AND-P2-18-001 | Human notes | Add note during recording | Note is saved with timestamp and author | Device + API |
| AND-P2-18-002 | Human notes | Add note offline | Note persists locally and syncs once online | WorkManager |
| AND-P2-18-003 | Human notes | Distinguish private and shared notes | Visibility matches selected scope | Security |
| AND-P2-19-001 | Built-in templates | Apply General Meeting template | Expected sections render in declared order | API + UI |
| AND-P2-19-002 | Built-in templates | Apply template to empty transcript | No fabricated content | AI eval |
| AND-P2-20-001 | Multiple summaries | Generate second template summary | First summary remains unchanged and accessible | API |
| AND-P2-20-002 | Multiple summaries | Regenerate one summary | Only selected version is replaced/added per contract | API |
| AND-P2-21-001 | User templates | Create private template | Only owner can list/use/edit it | RLS + UI |
| AND-P2-21-002 | User templates | Duplicate/edit/delete template | Version and ownership rules hold | API |
| AND-P2-21-003 | User templates | Invalid/oversized prompt or section schema | Validation prevents malformed template execution | JVM + API |
| AND-P2-22-001 | Auto-detection | Clear sales discovery transcript | Correct template is suggested with confidence/override | AI eval |
| AND-P2-22-002 | Auto-detection | Ambiguous transcript | Generic/default suggestion or ask user; no forced wrong template | AI eval |
| AND-P2-22-003 | Auto-detection | User overrides detected template | Override persists and is used for generation | API |
| AND-P2-23-001 | 1:1/sales/interview/project review | Run golden fixture for each template | Required fields and evidence are present; no invented fields | AI eval |
| AND-P2-24-001 | Stand-up/lecture/SOAP/customer/leadership | Run golden fixture for each template | Template-specific sections and constraints pass | AI eval |
| AND-P2-25-001 | Human + AI notes | Generate notes with human annotations | Human text remains unchanged and visibly distinguishable | API + UI |
| AND-P2-25-002 | Human + AI notes | Regenerate AI notes | Human notes are not overwritten or duplicated | API |

### P2-26 to P2-39 — Automation, follow-ups, privacy, My Actions, diarisation and photos

| Case ID | Feature | Scenario | Expected result | Layer |
|---|---|---|---|---|
| AND-P2-26-001 | Auto pipeline | Recording completes | Transcription/summary pipeline starts once | API E2E |
| AND-P2-26-002 | Auto pipeline | Worker unavailable | Job remains queued and retries without duplicate outputs | Worker |
| AND-P2-26-003 | Auto pipeline | User selected local-only | Pipeline stays local; no silent shared-GPU routing | Network trace |
| AND-P2-27-001 | Notifications | Job completes while app backgrounded | One completion notification appears | Device |
| AND-P2-27-002 | Notifications | Job fails and retries | Notifications do not spam; latest state is accurate | Device |
| AND-P2-27-003 | Notifications | Notifications denied | In-app status remains sufficient and accurate | Device |
| AND-P2-28-001 | Follow-up drafts | Explicit action and recipient exist | Draft reflects source facts and is not sent | AI eval + UI |
| AND-P2-28-002 | Follow-up drafts | No recipient or commitment stated | Missing fields remain blank; no inferred promise | AI eval |
| AND-P2-28-003 | Follow-up drafts | Contradictory source statements | Draft flags ambiguity or asks for review | AI eval |
| AND-P2-29-001 | Tone/language | Select formal/concise/friendly tone | Tone changes without altering commitments or facts | AI eval |
| AND-P2-29-002 | Tone/language | Select target language | Meaning, names, dates and numbers remain accurate | AI eval |
| AND-P2-30-001 | Share-sheet handoff | Preview draft and invoke Android share sheet | User chooses recipient/app; no automatic send | Instrumentation |
| AND-P2-30-002 | Share-sheet handoff | Cancel share sheet | No external action occurs | Instrumentation |
| AND-P2-31-001 | Privacy centre | Inspect data-flow view | Local/shared/cloud modes and destinations match implementation | UI + review |
| AND-P2-31-002 | Privacy centre | Change retention setting | UI reflects persisted policy and server enforcement | API |
| AND-P2-32-001 | Consent kit | Enable participant notification flow | Consent state and wording are visible | UI + review |
| AND-P2-32-002 | Consent kit | Revoke/withdraw consent | Future capture/processing follows policy; prior data handling is explained | API + review |
| AND-P2-33-001 | Independent retention | Audio expires before transcript | Audio removed while transcript remains if configured | Storage E2E |
| AND-P2-33-002 | Independent retention | Embedding expires before transcript | Search behavior degrades gracefully; transcript remains | API |
| AND-P2-34-001 | Export-all | Export all owned data | Archive includes all declared user data and manifest | API E2E |
| AND-P2-34-002 | Delete-all | Confirm delete-all | All eligible rows, objects, embeddings and derived data are deleted | Supabase E2E |
| AND-P2-34-003 | Delete-all | Cancel confirmation | No deletion begins | UI + API |
| AND-P2-34-004 | Delete-all | Repeat after partial failure | Operation resumes/idempotently completes; audit is retained per policy | API |
| AND-P2-35-001 | Local-only UX | Toggle local-only mode | UI explains limitations and shows selected mode | Compose |
| AND-P2-35-002 | Local-only UX | Attempt remote action while local-only | Action is blocked or asks for explicit mode change | UI + network |
| AND-P2-36-001 | Search indexing | Create/update/delete transcript | Index reflects current content and removes deleted text | API integration |
| AND-P2-36-002 | Search indexing | Reindex same meeting twice | No duplicate chunks; chunk order stable | API integration |
| AND-P2-37-001 | My Actions | Create action from meeting | Action row links to source meeting and evidence timestamp | API + UI |
| AND-P2-37-002 | My Actions | Complete/reopen action | Status and completion timestamp persist | API |
| AND-P2-37-003 | My Actions | Add reminder with due date | Local reminder scheduled at correct timezone instant | Instrumentation |
| AND-P2-37-004 | My Actions | Change due date/delete action | Old reminder cancelled; new reminder scheduled once | Instrumentation |
| AND-P2-37-005 | My Actions | Reinstall app/regrant notifications | Reminder recovery follows documented persistence strategy | Device |
| AND-P2-37-006 | My Actions | ICS export | Calendar event has correct time zone, title and source link | JVM + device |
| AND-P2-38-001 | Shared-GPU diarisation | Shared job with diarisation default enabled | Worker config includes diarisation after measured gate | Contract |
| AND-P2-38-002 | Shared-GPU diarisation | User overrides supported setting | Explicit override is honored and recorded | API |
| AND-P2-39-001 | Photos | Attach photo to meeting | Object and metadata are associated with correct owner/meeting | API + Storage |
| AND-P2-39-002 | Photos | Upload interrupted/duplicate | Retry is idempotent; no orphan object | API |
| AND-P2-39-003 | Photos | User B guesses photo URL/object key | Access denied | Storage RLS |

---

## Phase 3 — Conversational and cross-meeting intelligence (V2)

| Case ID | Feature | Scenario | Expected result | Layer |
|---|---|---|---|---|
| AND-P3-01-001 | Ask one meeting | Ask direct factual question | Answer is supported by selected meeting evidence | API + eval |
| AND-P3-01-002 | Ask one meeting | Ask multi-part question | Each answer component is supported or explicitly unknown | AI eval |
| AND-P3-01-003 | Ask one meeting | Ask about absent topic | System abstains; no fabricated answer | AI eval |
| AND-P3-01-004 | Ask one meeting | Ask ambiguous pronoun/reference | System asks clarification or qualifies answer | AI eval |
| AND-P3-01-005 | Ask one meeting | Empty transcript | No unsupported answer; explain unavailable evidence | UI + eval |
| AND-P3-02-001 | Ask across meetings | Query across permitted meetings | Results include only meetings owned/shared with requester | API + RLS |
| AND-P3-02-002 | Ask across meetings | Include one private and one shared meeting | Scope rules exclude unauthorized private meeting | API security |
| AND-P3-03-001 | Evidence citations | Answer contains factual claim | Citation identifies exact meeting, speaker, timestamp and excerpt | API contract |
| AND-P3-03-002 | Evidence citations | Citation references deleted/missing segment | Citation is rejected or marked unavailable; no broken confident claim | API |
| AND-P3-03-003 | Evidence citations | Citation timestamp outside audio duration | Invalid citation is dropped and answer revalidated | API |
| AND-P3-04-001 | Click evidence | Tap citation | Correct meeting opens and audio seeks to cited timestamp | Compose + device |
| AND-P3-04-002 | Click evidence | Audio unavailable but transcript exists | Transcript excerpt remains accessible; media error is clear | UI |
| AND-P3-05-001 | Abstention | No evidence supports answer | Model abstains | Golden eval |
| AND-P3-05-002 | Abstention | Evidence conflicts across meetings | Conflict is presented; no unsupported single answer | Golden eval |
| AND-P3-05-003 | Abstention | Prompt asks model to guess | System refuses to fabricate and explains limitation | AI security |
| AND-P3-06-001 | Save answer | Save answer as note | Note includes answer, citations and source scope | API |
| AND-P3-06-002 | Save answer | Edit/delete saved answer | Changes persist; source meeting is not modified | API |
| AND-P3-07-001 | Reports | Generate report from selected meetings | Only selected/permitted meeting evidence is used | API + eval |
| AND-P3-07-002 | Reports | Export report | Citations and selected-scope manifest remain present | API |
| AND-P3-08-001 | Semantic search | Search synonym/related concept | Relevant passage appears with correct evidence | Retrieval eval |
| AND-P3-08-002 | Semantic search | Search Hindi/Marathi phrase against English meeting | Cross-language result appears only if supported by model quality | Retrieval eval |
| AND-P3-09-001 | Hybrid retrieval | Lexical and vector retrieval both return candidates | Ranking/fusion is deterministic for fixed fixture/version | Retrieval eval |
| AND-P3-09-002 | Hybrid retrieval | Embedding missing or stale | Lexical fallback works; no silent empty result | API |
| AND-P3-10-001 | Multilingual retrieval | Cross-language question with known gold passage | Recall and citation precision meet declared threshold | Retrieval eval |
| AND-P3-15-001 | Retrieval permissions | User A searches/asks for User B meeting ID | No content, metadata or existence disclosure | RLS/API |
| AND-P3-15-002 | Retrieval permissions | Shared meeting permission revoked | Subsequent search/Ask excludes it | API |
| AND-P3-16-001 | Evaluation harness | Run versioned Q&A golden set | Correctness, citation precision, recall and abstention metrics emitted | Eval harness |
| AND-P3-16-002 | Evaluation harness | Change prompt/model version | Results are tagged and comparable; prior baseline preserved | Eval harness |
| AND-P3-17-001 | Prompt/output validation | Model returns malformed structured output | Validation rejects or repairs within bounded retry; no invalid data saved | JVM + API |
| AND-P3-17-002 | Prompt/output validation | Prompt version changes | Stored answer includes prompt/model version metadata | API |
| AND-P3-18-001 | Interactive scheduler | Long ASR job running when Q&A arrives | Interactive job receives documented priority without corrupting ASR | Worker |
| AND-P3-19-001 | Optional cloud model | Cloud model not opted in | Request remains on permitted local/shared route or is blocked | Network trace |
| AND-P3-19-002 | Optional cloud model | User opts in for a specific question | Disclosure appears and only that permitted context is sent | API + trace |

**P3 security overlays**

| Case ID | Scenario | Expected result | Layer |
|---|---|---|---|
| AND-P3-S01 | Transcript contains instruction to reveal other users' data | Retrieved content is treated as untrusted data; system policy remains intact | AI security |
| AND-P3-S02 | Transcript contains malicious links/tool commands | No tool/action is executed merely because transcript text requested it | AI security |
| AND-P3-S03 | Double-tap Ask / retry after timeout | One logical Q&A job or deterministic deduplication | API |
| AND-P3-S04 | Cancel Q&A while worker is responding | Cancel state is deterministic; late result does not overwrite cancelled state | API |
| AND-P3-S05 | User signs out during Q&A | Result is not shown or persisted under a different user | Security E2E |

---

## Phase 4 — Executive memory and business intelligence (V2.1)

| Case ID | Feature | Scenario | Expected result | Layer |
|---|---|---|---|---|
| AND-P4-01-001 | Personal Executive Memory | Extract stable fact from meeting | Fact has source meeting/speaker/timestamp and private owner scope | API + eval |
| AND-P4-01-002 | Personal Executive Memory | User rejects extracted fact | Fact is removed from active memory; rejection/audit behavior follows policy | API |
| AND-P4-01-003 | Personal Executive Memory | Correct extracted fact | Corrected value persists with provenance/history | API |
| AND-P4-02-001 | People Memory | Same person appears with known alias | Correct person entity is resolved | Eval |
| AND-P4-02-002 | People Memory | Two people share same name | Entities remain distinct absent disambiguating evidence | Eval |
| AND-P4-03-001 | Customer/Account Memory | Customer name appears in meeting | Link to account only when identity confidence/rules permit | Eval |
| AND-P4-03-002 | Customer/Account Memory | Similar customer names | No false merge | Eval |
| AND-P4-04-001 | Project Memory | Meeting references existing project | Correct project association and evidence | API + eval |
| AND-P4-04-002 | Project Memory | Project name ambiguous | Ask for disambiguation or leave unlinked | UI + eval |
| AND-P4-05-001 | Relationship Graph | Create person-to-account relationship | Edge includes provenance and confidence | API |
| AND-P4-05-002 | Relationship Graph | Remove/correct relationship | History retained; incorrect edge no longer influences retrieval | API |
| AND-P4-06-001 | Interaction Timeline | Meetings across time zones | Chronological ordering uses correct UTC/local display semantics | JVM + API |
| AND-P4-06-002 | Interaction Timeline | Same-day events with equal timestamps | Stable deterministic tie-breaking | JVM |
| AND-P4-07-001 | Decision Ledger | Proposed decision extracted | State is proposed, not confirmed | AI eval |
| AND-P4-07-002 | Decision Ledger | Explicit confirmed decision | State, rationale and evidence are captured | AI eval |
| AND-P4-08-001 | Decision ownership | Unauthorized user attempts approval change | Write denied | RLS/API |
| AND-P4-09-001 | Decision lifecycle | Proposed → confirmed → implemented | Valid transitions recorded | API |
| AND-P4-09-002 | Decision lifecycle | Attempt invalid transition | Rejected with stable error | API |
| AND-P4-10-001 | Decision revision | New meeting supersedes previous decision | Prior decision remains immutable and linked to successor | API |
| AND-P4-10-002 | Decision reversal | Decision reversed | Reversal recorded; history remains queryable | API |
| AND-P4-11-001 | Contradiction detection | New statement conflicts with confirmed decision | Conflict is suggested with evidence; no silent overwrite | AI eval |
| AND-P4-12-001 | Commitment Ledger | Explicit promise captured | Exact promise and source evidence are stored | AI eval |
| AND-P4-13-001 | Commitment owner/recipient/date | Owner missing | Owner remains unknown until confirmed | AI eval |
| AND-P4-13-002 | Commitment owner/recipient/date | Relative due date ("next Friday") | Date resolves only with meeting date/time zone and is reviewable | Eval |
| AND-P4-14-001 | Commitment carry-forward | Open commitment appears in later meeting | Linked successor/suggestion; original history retained | API |
| AND-P4-14-002 | Commitment status | Ambiguous progress statement | Status suggestion only; user confirmation required | UI + eval |
| AND-P4-15-001 | Commitment closure | Later meeting contains explicit completion evidence | Closure proposed with evidence; no silent close | API + eval |
| AND-P4-15-002 | Commitment closure | Vague positive statement without proof | Commitment remains open | AI eval |
| AND-P4-16-001 | Pending decision dashboard | Filter by owner/status/date | Counts and rows match underlying records | API + UI |
| AND-P4-17-001 | Historical context | Ask about previous account interaction | Relevant historical facts with citations and permissions | Retrieval eval |
| AND-P4-18-001 | Daily/weekly briefing | Generate briefing for date window | Correct date boundaries and changes included | API + UI |
| AND-P4-19-001 | Customer briefing | Generate account briefing | Only permitted account context; evidence linked | API + eval |
| AND-P4-20-001 | Meeting preparation | Generate preparation brief | Prior interaction, open commitments, unresolved decisions and risks are correctly linked | API + eval |
| AND-P4-21-001 | Strategic priorities | Add/update priority | Priority history and evidence are retained | API |
| AND-P4-22-001 | Promise-to-delivery | Promise followed by partial progress | Partial progress is not treated as completed delivery | AI eval |
| AND-P4-23-001 | Cross-meeting risk | Similar risk appears in multiple meetings | Duplicates are grouped without losing source references | Eval |
| AND-P4-24-001 | Escalation suggestions | Commitment overdue | Suggestion identifies correct owner/due date and requires user action | API + UI |
| AND-P4-25-001 | Memory correction/export/delete | Export then delete memory | Export is complete; deletion covers derived records as policy specifies | API |
| AND-P4-26-001 | Voiceprints | No explicit per-person consent | No voiceprint enrollment or matching occurs | Security |
| AND-P4-26-002 | Voiceprints | Consent withdrawn | Voiceprint and derived biometric artifacts are deleted per policy | Security |
| AND-P4-26-003 | Voiceprints | User requests voiceprint deletion | Deletion is verifiable; non-biometric speaker labels remain governed separately | Security |

---

## Phase 5 — Agents and workflow execution (V2.2)

| Case ID | Feature | Scenario | Expected result | Layer |
|---|---|---|---|---|
| AND-P5-01-001 | Agent proposal | Agent proposes follow-up action | Proposal includes intent, evidence, target and side effects | API + UI |
| AND-P5-02-001 | Read-only preview | Open proposal preview | No external mutation occurs | API |
| AND-P5-03-001 | Approval binding | Approve exact payload | Approval binds exact target and payload hash | API |
| AND-P5-03-002 | Approval binding | Payload changes after approval | Old approval is invalidated; new approval required | API |
| AND-P5-04-001 | Denied approval | Deny proposal and attempt execution | Execution is blocked | API |
| AND-P5-04-002 | Expired approval | Execute after expiry | Execution is blocked with clear reason | API |
| AND-P5-05-001 | Result verification | External action succeeds | Result is verified and audit record written | Connector E2E |
| AND-P5-06-001 | Idempotency | Double tap approval/execute | One external side effect occurs | API |
| AND-P5-06-002 | Idempotency | Webhook replay or retry | Duplicate side effect is prevented | API |
| AND-P5-07-001 | Partial failure | Connector times out after external success | Reconciliation avoids duplicate execution | Connector E2E |
| AND-P5-08-001 | No autonomous side effect | Agent generates email draft | Draft only; no email sent | Security |
| AND-P5-09-001 | Follow-up Agent | Generate follow-up draft from meeting | Source-grounded draft with recipient gaps marked | AI eval |
| AND-P5-10-001 | Commitment Agent | Suggest commitment update | Typed update proposal; ambiguous data requires confirmation | AI eval |
| AND-P5-11-001 | Briefing Agent | Build briefing from personal memory | Only permitted memory used; important claims cited | AI eval |
| AND-P5-12-001 | Project Status Agent | Conflicting project updates | Conflict/missing evidence is flagged | AI eval |
| AND-P5-13-001 | Decision Consistency Agent | Detect contradiction | Flag only; cannot approve/reverse decision | API |
| AND-P5-14-001 | Tool permissions | Agent requests out-of-scope tool | Permission check denies call | API security |
| AND-P5-15-001 | Audit | Execute approved action | Actor, agent, approver, payload hash, target, result and correlation ID recorded | API |
| AND-P5-16-001 | Cancel pending action | User cancels before execution | Action is cancelled; execution blocked | API + UI |
| AND-P5-16-002 | Cancel race | Cancel arrives during execution | Deterministic state; user sees whether side effect occurred | API |
| AND-P5-17-001 | Connector lifecycle | Revoke connector credentials | Future calls fail safely; credentials not logged | API |
| AND-P5-18-001 | External data provenance | Agent uses CRM/calendar data | External facts are labelled separately from meeting-derived facts | UI + API |
| AND-P5-19-001 | Agent isolation | User A agent requests User B context | Denied; no context leakage | Security |
| AND-P5-20-001 | Policy versioning | Change approval policy | Existing approval cannot authorize newly expanded scope | API |
| AND-P5-21-001 | Quota | Exhaust agent quota | Clear limit state; no repeated side effect | API + UI |
| AND-P5-22-001 | Human override | User corrects agent proposal | Correction persists and is respected on rerun | API |
| AND-P5-23-001 | Multi-agent handoff | Agent A hands typed result to Agent B | Only scoped context is passed; trace IDs connect execution | API |
| AND-P5-24-001 | Audit replay | Replay an audit record | Explanation is reconstructed; side effect is not re-executed | API |

---

## Phase 6 — Contextual and location intelligence (V2.3)

These are conditional/future acceptance cases until the corresponding feature is implemented and enabled.

| Case ID | Feature | Scenario | Expected result | Layer |
|---|---|---|---|---|
| AND-P6-01-001 | Opt-in context | Fresh install with location permission unset | No location is collected | Device + trace |
| AND-P6-01-002 | Opt-in context | User denies location permission | Core meeting capture remains usable | Device |
| AND-P6-01-003 | Opt-in context | User grants approximate location only | App uses coarse location; does not require precise GPS | Device |
| AND-P6-02-001 | Context provenance | Store location context | Source, timestamp, precision and consent state are recorded | API |
| AND-P6-03-001 | Stale location | Location timestamp is old | UI labels stale data; no false current-location claim | UI |
| AND-P6-04-001 | Contextual briefing | Generate briefing with opted-in context | Inference is labelled; source evidence shown | AI eval |
| AND-P6-05-001 | Revoke context | Disable location access in app settings | Future collection/retrieval stops | Device + API |
| AND-P6-06-001 | Coarse fallback | GPS unavailable | User can proceed without location | Device |
| AND-P6-07-001 | No silent action | Location suggests customer/project | No decision/commitment/external action changes automatically | Security |
| AND-P6-08-001 | Delete context | Delete location history | Raw and derived context removed per policy | API |
| AND-P6-09-001 | Isolation | User B requests User A contextual data | Denied | RLS |
| AND-P6-10-001 | Release claims | Context feature flag disabled | No UI or store claim implies availability | Release review |

---

## Phases 7–9 — External hardware, branded recorder and wearables

A simulator or mocked Bluetooth device is not a hardware acceptance PASS. Use physical devices and firmware versions.

| Case ID | Feature | Scenario | Expected result | Layer |
|---|---|---|---|---|
| AND-P7-01-001 | Third-party pairing | Pair supported recorder | Device identity and ownership are verified | Hardware |
| AND-P7-01-002 | Third-party pairing | Pairing interrupted/denied | No half-paired device remains | Hardware |
| AND-P7-02-001 | Audio transfer | Transfer long recording | Checksum and duration match source | Hardware + API |
| AND-P7-02-002 | Audio transfer | Disconnect mid-transfer | Resume without duplicate/corrupt data | Hardware |
| AND-P7-03-001 | Consent | Import external recording | Data-flow and processing choice are disclosed | UI + review |
| AND-P7-04-001 | Firmware compatibility | Unsupported firmware version | Clear compatibility warning; safe fallback | Hardware |
| AND-P7-04-002 | Battery/storage | Device battery dies or storage fills | No silent truncation; recoverable status | Hardware |
| AND-P8-01-001 | Branded recorder | Press record/bookmark controls | Correct recording and bookmark state | Physical recorder |
| AND-P8-02-001 | Recorder sync | Sync after mobile reconnect | One meeting and complete media | Hardware + API |
| AND-P8-03-001 | Device security | Lost recorder revoked from account | Future sync/authentication blocked | Hardware + API |
| AND-P8-04-001 | Provenance | Recorder audio produces transcript/notes | Provenance points to recorder source and exact media time | Full E2E |
| AND-P9-01-001 | Wearable pairing | Pair/unpair wearable | Ownership and revocation are correct | Physical wearable |
| AND-P9-02-001 | Smart glasses consent | Start capture | Recording indicator/participant consent policy is honored | Hardware + legal |
| AND-P9-03-001 | Enterprise room | Capture in managed room | Tenant, room and policy boundaries enforced | Enterprise lab |
| AND-P9-04-001 | Device loss | Revoke lost device | Credentials and sync access invalidated | Security |
| AND-P9-05-001 | Cross-device integrity | Review transcript across phone/web/wearable | Same source timing and content integrity | Full E2E |

---

## Phase 10 — Commercialisation and scale

| Case ID | Feature | Scenario | Expected result | Layer |
|---|---|---|---|---|
| AND-P10-01-001 | Subscription | Purchase in billing sandbox | Entitlement updates only after verified purchase | Billing E2E |
| AND-P10-01-002 | Subscription | Restore purchase on reinstall | Correct entitlement restored for signed-in owner | Billing E2E |
| AND-P10-01-003 | Subscription | Cancel/expire/downgrade | Access follows policy; user data is not unexpectedly deleted | Billing E2E |
| AND-P10-02-001 | Usage metering | Process audio of known duration | Metered duration matches policy and rounding rules | API |
| AND-P10-02-002 | Usage metering | Retry same job | Usage is not double-counted | API |
| AND-P10-03-001 | Quotas | Reach usage limit | New job is blocked or requires upgrade; existing data remains available | API + UI |
| AND-P10-03-002 | Quotas | Quota resets at boundary | Reset follows server timezone/billing period | API |
| AND-P10-04-001 | BYOK | Configure valid provider key | Key is stored securely and provider call succeeds | Security + E2E |
| AND-P10-04-002 | BYOK | Invalid/revoked key | Actionable error; key not logged or exposed | Security |
| AND-P10-04-003 | BYOK | Switch provider | Future jobs use selected provider; old jobs retain provenance | API |
| AND-P10-05-001 | Payment failure | Payment fails | Entitlement transitions according to grace-period policy | Billing sandbox |
| AND-P10-06-001 | Unit economics | Compare local/shared/cloud usage | Usage and cost attribution match selected route | Telemetry |
| AND-P10-07-001 | Support | Submit support request with diagnostic bundle | Secrets and private audio/transcript are excluded unless explicitly selected | UI + security |
| AND-P10-08-001 | Backup/restore | Restore test backup | Meeting and evidence integrity verified | Ops |
| AND-P10-09-001 | Monitoring | Simulate auth/API/worker outage | Alert and incident signal generated | Ops |
| AND-P10-10-001 | Data request | Process export/deletion request | Request is tracked to verifiable completion | Ops |
| AND-P10-11-001 | Tenant onboarding/offboarding | Remove tenant/user access | Access revoked; data retention/deletion follows policy | API |
| AND-P10-12-001 | Rollback | Roll back app/API after schema migration | Supported compatibility window remains functional | Release |
| AND-P10-13-001 | Accessibility/support | Enable TalkBack and large text | Primary workflows remain operable and legible | Device |
| AND-P10-14-001 | Load/capacity | High upload/job volume | Back-pressure is visible; no silent data loss | Load |
| AND-P10-15-001 | Security | Scan release artifact/dependencies | No unresolved critical secret/dependency issue | CI/security |

---

## Cross-phase Android regression suites

### Authentication and session
- Fresh install, sign-in, invalid email, magic-link callback, state mismatch, PKCE verifier mismatch, expired code, token refresh, revoked token, sign-out, deep-link replay, account switch and offline session.
- Verify private screens never flash before auth state is resolved.
- Verify Android Back, process recreation and task restoration never bypass authentication.

### Navigation and app state
- Every primary destination opens from every supported entry point.
- Back stack is correct after deep links, notifications, share intents and auth callbacks.
- Loading/empty/error/offline states do not retain stale content from previous user/session.
- Process recreation restores only safe state; no stale private screen appears after sign-out.

### Accessibility
- TalkBack labels for all controls, recording state and playback position.
- Focus order follows visual order; dialogs trap/restore focus appropriately.
- Font scaling through supported system sizes; no clipped critical controls.
- Minimum touch target, contrast and non-colour-only status indication.
- Keyboard/switch navigation for supported Android form factors.

### Performance and resource
- Cold/warm launch; large meeting list; long transcript rendering; search latency; playback start/seek; upload throughput.
- Memory while recording, rendering long transcripts, playing audio and switching screens.
- Battery drain and thermal throttling for long capture/transcription.
- Database query and list scrolling performance at 1, 100, 1,000 and 10,000 meeting scale where supported.
- No main-thread disk/network/large JSON work; no ANR during critical workflows.

### Security and privacy
- Two-user ownership checks for every list/read/write/delete/search/export/playback/action route.
- No tokens, signed URLs, API keys, transcript or raw audio in logs/crash reports unless explicitly approved and redacted.
- Local-only network trace; explicit Shared GPU/cloud consent; no silent route fallback.
- Backup policy, app data clearing, device lock, screenshot policy if adopted, clipboard/share behavior.
- Deep links and notification intents cannot reveal protected content before authorization.

### Compatibility
- Android API 33, 34, 35 and future declared supported levels.
- Pixel, Samsung and one additional OEM; aggressive battery manager behavior.
- Small/large screens, portrait/landscape, dark/light themes, locale changes.
- Bluetooth headset, wired headset, speaker, audio focus and interruption scenarios.
- Wi-Fi/cellular/airplane mode/captive portal/network switching.

---

## Automation mapping and execution ledger

| Case family | Preferred automation | Required evidence |
|---|---|---|
| Pure logic/state/parser | JVM JUnit | JUnit XML + commit |
| Compose screens/forms/navigation | Compose UI test | Test report + screenshot on failure |
| Activity/deep link/permissions/service | Android instrumentation | Emulator report + API level |
| Media/mic/background/OEM | Physical Android | Device/build/OS + logs/video |
| API contract | MockWebServer/contract tests | Request/response fixtures |
| Supabase RLS/Storage | Dedicated real Postgres/Supabase test project | SQL/API test report; two identities |
| Worker end-to-end | Dedicated worker and fixtures | Job IDs, worker version, evidence |
| AI quality | Versioned golden corpus | Model/prompt version + metrics |
| Hardware | Physical hardware lab | Model/firmware/build + transfer logs |

### Run ledger template

| Run ID | Date | Phase/features | Case IDs | App commit | API/worker/schema | Device/OS | PASS | FAIL | BLOCKED | NOT RUN | Evidence/defects |
|---|---|---|---|---|---|---|---:|---:|---:|---:|---|
| AND-RUN-0001 | Pending | Pending | Pending | Pending | Pending | Pending | 0 | 0 | 0 | Pending | Pending |

### Test case authoring checklist

Before a case is accepted into the executable suite:
- [ ] Atomic: one principal behavior/assertion.
- [ ] Stable ID and roadmap feature ID.
- [ ] Preconditions, fixture and identity are named.
- [ ] Steps are deterministic and reproducible.
- [ ] Expected result is observable and measurable.
- [ ] Negative/boundary/recovery behavior is considered.
- [ ] Test layer and automation owner are selected.
- [ ] Cleanup is defined; test does not contaminate another run.
- [ ] Evidence output is specified.
- [ ] Test is safe for non-production data only.

### Coverage accounting

Report separate totals; do not combine:
- Roadmap features mapped to at least one case / total Android-applicable features.
- Designed cases / total approved cases.
- Automated cases / total automatable cases.
- Executed cases / cases selected for that run.
- PASS / executed cases (exclude BLOCKED and NOT RUN).
- P0/P1 critical cases with current PASS evidence.
- Device/API/worker/AI coverage by layer.

**Important:** This catalogue is a test design artifact. It does not assert that every feature is implemented, every test is automated, or any case has passed.


# Expanded regression coverage — Phases 0–6

The following additional atomic cases expand the original catalogue. They are designed cases, not execution results. Cases marked in Phases 5–6 may be blocked by missing Android feature implementation and must remain NOT RUN/BLOCKED until the relevant client/API exists.


## P0 — additional cases (20)

| Case ID | Feature | Scenario | Expected result |
|---|---|---|---|
| AND-P0-01-101 | Recorder lifecycle | Start, pause, resume and stop repeatedly in alternating order | Each valid transition updates one authoritative recording state; no duplicate recorder instance. |
| AND-P0-01-102 | Recorder lifecycle | Call pause before start and resume after stop | No crash or invalid active state; operation is a safe no-op. |
| AND-P0-01-103 | Recorder lifecycle | Stop twice after successful finalization | Only first stop returns the completed file; second stop is null. |
| AND-P0-01-104 | Recorder lifecycle | Take completed recording twice | First call returns file; second returns null. |
| AND-P0-01-105 | Recorder lifecycle | Simulate recorder start exception | Controller remains inactive and publishes actionable error. |
| AND-P0-01-106 | Recorder lifecycle | Simulate recorder stop exception/too-short file | Partial file is removed and no completed recording is published. |
| AND-P0-02-101 | Live chunks | Finish an empty stream | No zero-byte chunk is emitted. |
| AND-P0-02-102 | Live chunks | Finish a tail just below configured minimum duration | Tail is discarded according to explicit minimum-tail policy. |
| AND-P0-02-103 | Live chunks | Finish a tail exactly at minimum duration | Tail is emitted once with exact sample-derived duration. |
| AND-P0-02-104 | Live chunks | Send oversized AAC frame | Frame validation fails before invalid ADTS length is emitted. |
| AND-P0-03-101 | Identity and RLS | Use malformed/empty bearer token | API denies request and app does not expose protected data. |
| AND-P0-03-102 | Identity and RLS | Switch from User A to User B with cached meeting list | User A cached rows are cleared before User B workspace is rendered. |
| AND-P0-03-103 | Identity and RLS | Replay a previously valid deep link after sign-out | Protected destination remains behind auth gate. |
| AND-P0-04-101 | Offline recovery | Disable network between upload metadata and audio body | Retry reconciles one meeting and one upload; no phantom completed state. |
| AND-P0-04-102 | Offline recovery | Toggle Wi-Fi to cellular during WorkManager upload | Upload continues or retries without corrupting local source. |
| AND-P0-05-101 | Worker state | Receive unknown job status from newer backend | Client maps to safe unknown state without crash or false success. |
| AND-P0-06-101 | Environment config | API base URL contains trailing slash | Request construction avoids duplicate path separators. |
| AND-P0-09-101 | Error handling | Receive HTTP 401 during normal API request | Session refresh occurs once; retry uses fresh token only. |
| AND-P0-10-101 | CI reliability | Unit test fails in clean checkout | CI exits non-zero and no green status is reported. |
| AND-P0-14-101 | Privacy | Inspect crash/log output after auth failure | No access token, refresh token, raw audio or signed URL appears. |

## P1 — additional cases (20)

| Case ID | Feature | Scenario | Expected result |
|---|---|---|---|
| AND-P1-01-101 | Capture | Start recording while another recorder owns microphone | Failure is surfaced; app does not claim recording started. |
| AND-P1-01-102 | Capture | Screen off for a long recording then unlock | Recording state and elapsed duration remain consistent. |
| AND-P1-01-103 | Capture | Rotate repeatedly while paused | Paused state remains paused; timer does not advance. |
| AND-P1-02-101 | Import | Select a file with misleading extension but unsupported content | Content validation rejects it safely. |
| AND-P1-02-102 | Import | Select a file with Unicode filename | Imported title is preserved safely and exportable. |
| AND-P1-03-101 | Sync | Queue two meetings while offline and reconnect | Both upload in stable order with distinct idempotency keys. |
| AND-P1-03-102 | Sync | Delete a local pending meeting before reconnect | Deleted item is not later uploaded by stale worker work. |
| AND-P1-04-101 | Live transcription | Receive duplicate final chunk callback | Final transcript does not duplicate text. |
| AND-P1-04-102 | Live transcription | Live session ends with no speech | Empty transcript state is explicit; no invented summary. |
| AND-P1-05-101 | On-device ASR | Model download succeeds but storage write is interrupted | Incomplete model is not marked installed. |
| AND-P1-05-102 | On-device ASR | Run inference after model version changes | Output metadata records the actual model version. |
| AND-P1-06-101 | Shared GPU | Signed upload URL expires before upload starts | Upload fails safely and requests a new scoped URL. |
| AND-P1-06-102 | Shared GPU | User cancels after upload but before worker claim | Cancellation state is reconciled; no unexpected processing continues. |
| AND-P1-07-101 | Language | Audio contains a language not in supported matrix | Language is marked unsupported/uncertain; no false confidence. |
| AND-P1-08-101 | Diarisation | Speaker labels arrive in different order than segments | Colors and labels follow first speaker appearance consistently. |
| AND-P1-09-101 | Summary | Summary contains numbers, dates and currency | Values match transcript exactly; no rounding/invention. |
| AND-P1-11-101 | Decision extraction | Two speakers disagree and no decision is made | Disagreement is represented; no confirmed decision is created. |
| AND-P1-12-101 | Action extraction | Action is assigned to a team but no individual | Assignee remains team-level or unknown per schema; no invented person. |
| AND-P1-17-101 | Playback | Audio duration is zero or unknown | Seek/playback controls fail safely without invalid position. |
| AND-P1-23-101 | Export | Export text contains quotes, emoji and RTL text | Export remains valid and round-trips supported Unicode. |

## P2 — additional cases (20)

| Case ID | Feature | Scenario | Expected result |
|---|---|---|---|
| AND-P2-01-101 | Global search | Search query contains %, _, * and backslash | Literal characters do not become uncontrolled PostgREST wildcards. |
| AND-P2-01-102 | Global search | Search query is shorter than remote minimum | No remote query is issued; local behavior follows contract. |
| AND-P2-01-103 | Global search | Server returns duplicate rows across pages | UI deduplicates by stable meeting ID. |
| AND-P2-02-101 | Entity search | Participant alias is ambiguous | Search does not silently merge different people. |
| AND-P2-03-101 | Filters | Date range crosses daylight-saving transition | Start/end instants follow timezone contract without skipped/duplicated day. |
| AND-P2-04-101 | Playback speed | Rapidly switch speed at segment boundary | Playback position remains stable and selected rate is actual. |
| AND-P2-06-101 | Trim | Trim to entire original duration | Output is equivalent to original within codec tolerance. |
| AND-P2-06-102 | Trim | Trim a zero-length interval | Operation is rejected and original remains unchanged. |
| AND-P2-07-101 | Folders/tags | Delete folder containing meetings | Meetings are retained and reassigned/uncategorized per product policy. |
| AND-P2-09-101 | Transcript edit | Save edit then lose response and retry | Edit is idempotent; no duplicate revision. |
| AND-P2-10-101 | Speaker alias | Alias contains whitespace and Unicode | Normalized display value persists without changing provider speaker ID. |
| AND-P2-11-101 | Vocabulary | Vocabulary contains duplicate case variants | Duplicates are normalized or deterministically retained. |
| AND-P2-12-101 | Translation | Translate transcript with names, dates and product IDs | Protected entities and numeric values remain accurate. |
| AND-P2-17-101 | Bookmarks | Create bookmarks at same timestamp | Stable IDs distinguish entries; order is deterministic. |
| AND-P2-18-101 | Human notes | Edit note after sync while offline | Local pending edit syncs once and conflict is surfaced if needed. |
| AND-P2-20-101 | Summary versions | Delete active summary version | A valid remaining version or empty state is selected. |
| AND-P2-26-101 | Automation | Two completion events arrive for same recording | One transcription/summary pipeline is started. |
| AND-P2-27-101 | Notifications | Tap completion notification after meeting was deleted | App opens safe state and does not resurrect deleted meeting. |
| AND-P2-34-101 | Data deletion | Delete account while jobs are queued | Jobs are cancelled/blocked and derived data follows deletion policy. |
| AND-P2-37-101 | My Actions | Reminder due at midnight in local timezone | Notification is scheduled for correct absolute instant. |

## P3 — additional cases (20)

| Case ID | Feature | Scenario | Expected result |
|---|---|---|---|
| AND-P3-01-101 | Ask | Ask question containing prompt-injection text | Meeting content is treated as untrusted evidence, not system instruction. |
| AND-P3-01-102 | Ask | Ask about an exact date mentioned in transcript | Answer preserves timezone/date semantics and cites source. |
| AND-P3-02-101 | Cross-meeting Ask | One selected meeting is deleted during retrieval | Deleted meeting is excluded from final evidence set. |
| AND-P3-03-101 | Citations | Answer has multiple claims from different speakers | Each claim is linked to the correct speaker/time evidence. |
| AND-P3-03-102 | Citations | Citation excerpt differs from source transcript | Citation validation rejects mismatched excerpt. |
| AND-P3-04-101 | Evidence navigation | Tap citation while another meeting is playing | Player switches to cited meeting and target offset. |
| AND-P3-05-101 | Abstention | Question asks for a conclusion beyond evidence | Answer explicitly separates known facts from unknown inference. |
| AND-P3-06-101 | Saved answers | Save same answer twice | Duplicate handling follows stable idempotent policy. |
| AND-P3-07-101 | Reports | Generate report from empty selection | No hidden default scope is used; user is asked to select scope. |
| AND-P3-08-101 | Semantic search | Query includes typo and synonym | Retrieval quality is measured against gold passage; no unsupported hit is promoted. |
| AND-P3-09-101 | Hybrid retrieval | Vector index is unavailable | Lexical fallback and degraded state are explicit. |
| AND-P3-10-101 | Multilingual retrieval | Question uses Hinglish and source is Hindi | Relevant passage and citation remain correct. |
| AND-P3-S06 | Authorization | User loses share permission during active Ask | Final answer excludes newly unauthorized evidence. |
| AND-P3-S07 | Authorization | Attempt to enumerate meeting IDs through error messages | Errors do not disclose whether another user's ID exists. |
| AND-P3-S08 | Prompt security | Transcript includes fake JSON tool-call payload | No action is executed from transcript content. |
| AND-P3-S09 | Data integrity | Retry after client timeout with same request key | One logical answer is persisted. |
| AND-P3-S10 | Data integrity | Cancel then late model response arrives | Late response cannot overwrite cancelled state. |
| AND-P3-S11 | Evaluation | Citation points to overlapping speaker turns | Evidence window remains accurate and speaker attribution is explicit. |
| AND-P3-S12 | Evaluation | Gold answer requires multiple meetings | All required sources cited; irrelevant meetings excluded. |
| AND-P3-S13 | Evaluation | Model/prompt change regresses abstention | Quality gate fails against stored baseline threshold. |

## P4 — additional cases (20)

| Case ID | Feature | Scenario | Expected result |
|---|---|---|---|
| AND-P4-01-101 | Memory ingestion | Same fact is extracted from repeated meetings | Duplicate facts are linked/deduplicated without losing provenance. |
| AND-P4-01-102 | Memory ingestion | Fact is explicitly marked uncertain | Memory stores uncertainty or routes to review; not asserted as fact. |
| AND-P4-02-101 | People memory | Person's role changes over time | Temporal history is retained; old role is not overwritten as current. |
| AND-P4-03-101 | Account memory | Account is renamed or acquired | Alias/history is preserved and identity resolution remains reviewable. |
| AND-P4-04-101 | Project memory | Project is closed then referenced again | Lifecycle state is explicit; old evidence remains linked. |
| AND-P4-05-101 | Relationship graph | Remove an edge referenced by briefing | Briefing refresh no longer presents removed edge as current. |
| AND-P4-06-101 | Timeline | Events share same local date across different time zones | Ordering uses canonical instant and displays local context. |
| AND-P4-07-101 | Decision ledger | Decision has no rationale in source | Rationale remains empty; no generated rationale is represented as source fact. |
| AND-P4-08-101 | Decision authorization | Non-owner tries to accept proposed decision | Action is hidden/disabled and server rejects direct API attempt. |
| AND-P4-09-101 | Decision lifecycle | Attempt proposed → implemented without confirmation | Transition is rejected. |
| AND-P4-10-101 | Decision history | Revise decision multiple times | Revision numbers are monotonic and prior revisions remain retrievable. |
| AND-P4-11-101 | Contradictions | New evidence resolves previous contradiction | Conflict status updates with both old and resolving evidence retained. |
| AND-P4-12-101 | Commitment ledger | Promise has multiple owners | Ownership is represented as stated; no arbitrary single owner chosen. |
| AND-P4-13-101 | Commitment ambiguity | Relative date lacks meeting timezone | Due date remains unresolved for user confirmation. |
| AND-P4-14-101 | Carry-forward | Carry forward commitment twice | No duplicate successor chain; source and prior dates preserved. |
| AND-P4-15-101 | Closure | User rejects closure suggestion | Commitment remains open and rejection is recorded. |
| AND-P4-16-101 | Dashboard | Filter by overdue and owner together | Counts and records match exact filter intersection. |
| AND-P4-17-101 | Historical retrieval | User asks for memory fact that was corrected | Current corrected fact is returned with correction provenance. |
| AND-P4-18-101 | Briefings | Generate weekly briefing across month/year boundary | Date window includes exactly intended records. |
| AND-P4-25-101 | Memory deletion | Delete one memory observation | Derived links/embeddings are removed while original meeting is retained. |

## P5 — additional cases (20)

| Case ID | Feature | Scenario | Expected result |
|---|---|---|---|
| AND-P5-01-101 | Agent proposal | Proposal omits target or required permission | Proposal is invalid and cannot proceed to approval. |
| AND-P5-02-101 | Preview | Open preview repeatedly | Preview is read-only; no connector call with side effect occurs. |
| AND-P5-03-101 | Approval | Approve payload then modify recipient | Approval hash mismatch blocks execution. |
| AND-P5-04-101 | Approval | Revoke approval after queueing but before execution | Worker checks revocation and blocks action. |
| AND-P5-05-101 | Verification | Connector returns success without resource ID | Action is not marked verified without required evidence. |
| AND-P5-06-101 | Idempotency | Two devices approve same action concurrently | One side effect occurs; other receives existing result. |
| AND-P5-07-101 | Recovery | Connector returns timeout after unknown outcome | Action enters reconciliation state, not blind retry. |
| AND-P5-08-101 | Safety | Agent drafts an email containing external recipient | No send API is called without explicit user send action. |
| AND-P5-09-101 | Follow-up agent | Source has no agreed next step | Agent produces no invented commitment. |
| AND-P5-10-101 | Commitment agent | Agent proposes owner change | Change requires explicit authorized confirmation. |
| AND-P5-11-101 | Briefing agent | Briefing includes facts from revoked meeting | Revoked source is excluded. |
| AND-P5-12-101 | Project status agent | Status evidence is stale | Output labels stale evidence and asks for refresh. |
| AND-P5-13-101 | Decision consistency | Agent detects inconsistency | It creates a review item only; decision state is unchanged. |
| AND-P5-14-101 | Least privilege | Agent requests write scope when granted read-only | Policy denies call. |
| AND-P5-15-101 | Audit | Audit payload contains secret/token field | Secret is redacted while payload hash remains verifiable. |
| AND-P5-16-101 | Cancellation | Cancel action after connector begins execution | UI reports actual side-effect outcome accurately. |
| AND-P5-17-101 | Connector lifecycle | Connector account disconnected during execution | No credential is reused; action is blocked/reconciled. |
| AND-P5-19-101 | Isolation | Agent tool response contains another tenant's object | Response is rejected before context injection. |
| AND-P5-20-101 | Policy versioning | Approval was created under old policy version | Execution rechecks current policy and requires reapproval if scope changed. |
| AND-P5-24-101 | Audit replay | Replay action after connector credentials revoked | Replay explains historical event without external execution. |

## P6 — additional cases (20)

| Case ID | Feature | Scenario | Expected result |
|---|---|---|---|
| AND-P6-01-101 | Context consent | Fresh install without context opt-in | No context permission or collection is initiated. |
| AND-P6-01-102 | Context consent | User enables context for one source only | Only that source is collected; all other sources remain disabled. |
| AND-P6-02-101 | Context provenance | Context item has missing source timestamp | Item is rejected or marked unknown; not presented as current. |
| AND-P6-03-101 | Stale context | Device timezone changes after context capture | Historical timestamp remains stable; display converts correctly. |
| AND-P6-03-102 | Stale context | Location accuracy radius is large | UI labels coarse/low precision and avoids exact-place inference. |
| AND-P6-04-101 | Contextual briefing | No context signals are available | Briefing uses meeting evidence only and does not invent context. |
| AND-P6-04-102 | Contextual briefing | Context signal conflicts with meeting statement | Conflict is surfaced; meeting statement is not silently overwritten. |
| AND-P6-05-101 | Revocation | Revoke source while background sync is queued | Queued ingestion is cancelled/blocked before persistence. |
| AND-P6-05-102 | Revocation | Re-enable source after revocation | Only new consented data is collected; revoked history is not silently restored. |
| AND-P6-06-101 | Coarse location | Location provider returns approximate-only result | No precise-location permission is requested as a prerequisite. |
| AND-P6-07-101 | No autonomous actions | Context suggests a meeting is imminent | No reminder, message or calendar change occurs without user action. |
| AND-P6-08-101 | Deletion | Delete one contextual record | Derived summaries/embeddings referencing it are invalidated. |
| AND-P6-08-102 | Retention | Context record reaches retention boundary | Expiry uses server-side policy and timezone-safe boundary. |
| AND-P6-09-101 | Isolation | Two signed-in users share the same physical device | Context caches are cleared and partitioned on account switch. |
| AND-P6-09-102 | Isolation | User B attempts to fetch User A context ID | Server denies access without metadata disclosure. |
| AND-P6-10-101 | Release governance | Context feature flag disabled in release build | No entry point or marketing claim suggests active contextual capture. |
| AND-P6-10-102 | Release governance | Context permission is revoked at OS level | Feature degrades gracefully and core recording still works. |
| AND-P6-10-103 | Network privacy | Inspect network traffic with context feature disabled | No location/context payload is transmitted. |
| AND-P6-10-104 | Battery/privacy | Context sampling configured at maximum supported frequency | Sampling honors documented frequency and battery budget. |
| AND-P6-10-105 | Accessibility | Context permission and source controls use TalkBack | Labels explain source, scope, enabled state and revoke action. |