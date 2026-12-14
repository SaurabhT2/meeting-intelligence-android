# Android ↔ Web workspace parity

This checklist maps the authenticated Web workspace destinations to the native Android workspace. The FastAPI backend remains the source of truth for shared meeting intelligence, workflows, commitments, delivery analytics, and assistant execution.

## Destination mapping

| Web destination | Android destination | Entry point |
| --- | --- | --- |
| Home | Engagements | Command-centre navigation → Home |
| New meeting | Transcribe / capture | Engagements → New; command-centre navigation → New meeting |
| Prior meetings | Meeting history | Engagements → Prior; command-centre navigation → Prior meetings |
| Actions | My Actions | Command-centre navigation → Actions |
| Insights | Executive memory | Command-centre navigation → Insights |
| Commitments | Commitment Ledger | Command-centre navigation → Commitments |
| Delivery | Promise to Delivery | Command-centre navigation → Delivery |
| Locations | Location intelligence | Command-centre navigation → Locations |
| Integrations | Integrations and webhooks | Header integration control or command-centre navigation |
| Privacy | Privacy centre | Command-centre navigation → Privacy |
| Profile | Profile settings | Command-centre navigation → Profile |

Android retains native-only Specialist Agents, local Whisper transcription, device recording, offline sync, and foreground-service behavior.

## Implementation contract

- The persistent command centre is present on every authenticated workspace destination.
- The navigation icon is embedded in the ask field and opens the full workspace destination list.
- The ask field submits to the authenticated assistant API; it does not run inference in the Android client.
- Commitments and Delivery deep-link into their corresponding Actions sub-panels.
- Shared data and workflow state continue to come from the same authenticated API and Supabase workspace as Web.
- Integrations remain available from the header on every screen.

## Release verification checklist

### Automated
- [ ] Android JVM unit tests pass on the current parity changes.
- [ ] Android lint passes on the current parity changes.
- [ ] Debug APK assembles from the current parity changes.
- [ ] Packaged native libraries satisfy 16 KB alignment checks.
- [ ] Emulator acceptance workflow passes.

### Manual device acceptance
- [ ] Sign in with the same account used on Web.
- [ ] Home shows only Engagements with New and Prior cards.
- [ ] New opens capture/transcription and supports device recording and file import.
- [ ] Prior opens shared meeting history and meeting detail tabs.
- [ ] Actions, Workflow, Commitments, and Delivery load and mutate API-backed data correctly.
- [ ] Insights and Locations load the same account-scoped intelligence as Web.
- [ ] Quick Ask returns a cited answer; the full Ask screen remains available for answer review/save.
- [ ] Integrations, Profile, and Privacy remain reachable from every workspace screen.
- [ ] Rotate the device and background/foreground the app during recording and processing.
- [ ] Verify offline/local transcription and subsequent idempotent sync.
- [ ] Verify no device-only inference or business orchestration has been added to the API-owned workflows.

A passing CI build is not a substitute for the manual device checks above. Record actual device model, Android version, app build SHA, and observed results before declaring parity complete.

## Code-level parity audit — 2026-12-14

Compared the Android workspace against the current `meeting-intelligence-web` main branch.

### Aligned capabilities found in source

- Executive Memory has the same nine work areas: overview, decisions, priorities, conflicts, risks, escalations, observations, entities and timeline.
- Commitment Ledger includes carry-forward suggestions, review states, closure evidence and lifecycle history.
- Promise to Delivery includes reporting windows, delivery outcomes, owner breakdown and repeated carry-forward analysis.
- Location intelligence includes global and meeting consent, approximate/exact precision controls, snapshots, search, travel timeline, entity association, briefings, export and deletion.
- Integrations include calendar export, Google Workspace OAuth, provider directory, signed webhook creation/removal and notification preferences.
- Reminder settings use the same lead-day choices (0, 1, 2, 3 and 7 days). Push delivery is not active in the Web product and remains unavailable unless Android Firebase configuration is present.
- Quick Ask and full Ask use the durable assistant job API; the Android client does not introduce a separate inference path.

### Parity corrections applied

- Android command-centre navigation now uses the same Workspace / Intelligence / Configuration grouping as Web. Ask and Specialist Agents remain additional Android destinations.
- Android Privacy Centre now discloses the same external-provider execution limitation as Web, alongside retention, participant-consent and account-wide export/deletion gaps.
- My Actions now shows the API-owned commitment summary, pending approval queue, approved-worker status, prepared/rolled-back workflow highlights and unread reminders on the default task view. Full audit history and reminder preferences remain available in the workflow sub-panel.
- Opening Actions and changing task state refreshes the dashboard summary from the shared API. Due dates use a native date picker rather than free-form text.
- My Actions task mutations, workflow approvals and rollback proposals share one busy state across the whole workspace, matching Web; mutation controls are disabled while a request is in flight to prevent duplicate or overlapping writes.
- Workflow approval and rollback mutations are also serialized behind a shared busy state; approve/reject/rollback controls and confirmation dialogs disable while a request is in flight, matching Web's action-busy behavior. Approval expiry and rollback eligibility are rechecked before the API mutation.
- Notification controls support both Mark read and Dismiss, matching the Web notification actions.
- Meeting annotations follow the same information architecture as Web: personal meeting notes are in Overview; bookmarks are in Audio; the Actions tab is reserved for confirmed commitments and suggested follow-ups. Timestamped notes and bookmarks load secure audio before seeking; adding a bookmark is disabled until audio is loaded, and notes created without loaded audio do not receive a fabricated zero-second timestamp.
- Meeting insight, commitment and template-specific sections render all returned items; Android no longer truncates these lists at fixed item counts. Follow-up draft extraction includes the same action/follow-up section matching and owner/due-date details as Web.
- Integrations refresh the API-owned provider directory when Android resumes after the external Google OAuth flow, matching Web's focus-return refresh.

### Explicitly incomplete / acceptance-gated

- Account-wide export and deletion are not implemented in either workspace.
- User-configurable audio, transcript and embedding retention still require an approved policy and backend acceptance.
- The in-product participant-consent kit and legal review remain incomplete.
- External provider OAuth and end-to-end execution are constrained; a provider appearing in the directory does not mean it is operational.
- Web Push / FCM delivery is not active in the Web product; Android push also requires configured Firebase credentials.
- Source-level parity does not prove runtime parity. Emulator acceptance and manual same-account cross-platform verification remain release gates.

Do not mark Android at Web parity until the current commit passes build and emulator acceptance, followed by the manual device checklist above.

## Meeting detail parity audit — 2026-12-14

Reviewed the current Android meeting-detail implementation against the Web meeting-detail flows and the shared API contracts.

| Capability | Android implementation | Web implementation | Source-level result |
| --- | --- | --- | --- |
| Transcript corrections | `WorkspaceBackend.updateMeetingTranscript` uses `PATCH /api/v1/library/meetings/{id}/transcript`; local-only transcripts remain on-device until sync. | `saveTranscript` uses the same PATCH route and `{ content }` payload. | Aligned |
| Speaker display names | `setSpeakerDisplayName` uses authenticated PUT/DELETE on `/api/v1/meetings/{id}/speakers/labels/{speakerId}`; server-provided `display_name` is parsed by `SpeakerTranscripts`. | Uses the same authenticated PUT/DELETE route; updates the current meeting from the API response. | Aligned |
| Speaker diarization display | Groups timestamped segments by speaker, preserves word timing/confidence, computes speaking share and explains when labels are unavailable. | Uses the server's segments and speaker metadata for the transcript view. | Android has additional native detail; verify same-account display on device |
| Transcript find | Supports transcript search, match highlighting and match-only view; history search also covers local text and server matches. | Provides workspace-wide meeting search and transcript editing. | Different surfaces; no source-level regression identified |
| Transcript export | Native Markdown, plain-text and JSON export includes speaker turns, timestamps and notes; tests cover edge cases. | No equivalent export action was found in the reviewed Web meeting-detail surface. | Android native enhancement, not a parity blocker |
| Audio playback | Native playback supports seek, speed, waveform, skip-silence and non-destructive trim. | Uses the browser audio player with native browser controls. | Android has additional native controls |
| Bookmarks and notes | Meeting-scoped annotations use API-backed records; timestamp navigation loads secure audio before seeking. | Meeting-scoped bookmarks and human notes use the same library API. | Aligned at API ownership level |
| Named audio highlights | Android creates a WAV from a selected range, obtains a signed upload URL, completes the API upload, and supports list/delete/share. | Web creates a WAV from the selected range, uploads through a signed storage session, completes the same API lifecycle, and supports list/delete/share. | Same API lifecycle; upload mechanics are platform-specific |

### Existing automated coverage reviewed

- Android: `SpeakerAliasesTest`, `SpeakerTranscriptTest`, `SpeakerTranscriptEdgeCasesTest`, `TranscriptFindTest`, `TranscriptExportTest`, `TranscriptExportEdgeCasesTest`, `AudioClipsTest` and audio-analysis tests.
- API: `test_speaker_labels.py` covers owner-scoped label upsert/reset and merging `display_name` into meeting detail; `test_library_api.py` covers library annotations and clip lifecycle.
- Web: transcript corrections and speaker labels call the same authenticated API routes as Android; audio highlight creation, completion, listing, deletion and sharing are wired to the shared library API.

### Findings and remaining acceptance

No concrete source-level endpoint mismatch was found in transcript correction, speaker label persistence, or named audio-clip lifecycle. Android's richer playback and export capabilities are native enhancements, not missing Web parity. Do not infer successful cross-device synchronization or playback from source inspection alone: those still require a same-account runtime check on a device. The current Android CI build is green; emulator/manual acceptance remains open.

## Integration and notification parity audit — 2026-12-14

- Android and Web use the same authenticated API contracts for provider directory, Google Workspace OAuth start, signed webhook creation/removal, calendar ICS export, notification preferences, unread notifications and notification status updates.
- Web refreshes provider state and notification preferences when the browser regains focus. Android now refreshes both its provider directory and API-owned My Actions/notification snapshot when the app resumes from the external OAuth flow, so changes made on another client are not left stale.
- Android's local reminder fallback now follows the shared reminder preferences: configured IANA timezone, selected lead days (0, 1, 2, 3, 7), reminder enablement and open-action status. When FCM push is enabled, local schedules are cancelled to avoid duplicate delivery. Updating reminder preferences immediately reschedules/cancels local work.
- Added unit coverage for timezone conversion, lead-day scheduling, disabled reminders, FCM/local-delivery separation, completed actions, unsupported lead times and past reminder times.
- Android FCM remains a platform-specific delivery option; Web Push/FCM is not active in the Web workspace. Without Firebase configuration, Android correctly reports push as unavailable rather than implying it is enabled.

### Latest hosted validation

- Android CI run #361 on code commit `2249dd386b4e387d34d0723258aba304f016fb68`: unit tests, lint, debug APK assembly, 16 KB alignment and artifact upload all passed.
- Emulator acceptance remains queued; manual same-account Android/Web verification is still required before declaring full parity.

