# Phase 6 — Contextual and Location Intelligence (V2.3)

**Roadmap source:** Meeting Intelligence Combined Product Plan and Roadmap v3.0, 28 November 2026  
**Implementation branch:** `feature/phase6-contextual-location-intelligence`  
**Status:** Privacy baseline approved; Android, web, iOS and API first-pass implementations are in place. API schema/RLS and consent guards are deployed. Client CI verification and lifecycle refinements remain in progress.

## Scope

Phase 6 consists of the following roadmap capabilities:

| ID | Capability | Android implementation target |
| --- | --- | --- |
| P6-01 | Opt-in location tagging | Explicit per-user setting and per-meeting consent; no automatic enrollment |
| P6-02 | Approximate or exact precision | Approximate is the default; exact requires a separate explicit choice |
| P6-03 | Venue | Optional venue label associated with a user-approved location snapshot |
| P6-04 | Map | Display a saved location on a map; do not transmit coordinates to a third-party map by default |
| P6-05 | Start and end snapshots | Capture at explicit meeting start/end boundaries, not continuous tracking |
| P6-06 | Location search | Search user-owned meeting location metadata |
| P6-07 | Customer or project association | User-confirmed association only; do not infer customer identity from coordinates |
| P6-08 | Location-aware briefings | Include only explicitly saved location context in a briefing |
| P6-09 | Travel timeline | Show chronological meeting location snapshots; do not infer routes or stops between snapshots |
| P6-10 | Independent export and delete | Export and delete location metadata independently of recordings, transcripts, notes and ledgers |

## Approved privacy baseline

The roadmap gates Phase 6 on an approved privacy design. The product owner approved this baseline on 29 November 2026.

1. Location tagging is **off by default**. No location permission is requested during onboarding or ordinary recording.
2. Enabling location tagging requires a clear explanation and an affirmative user action in Settings.
3. Each meeting must independently opt in to location tagging. A global preference alone must not cause a meeting to collect location.
4. Android runtime permission is requested only when the user enables location for a meeting and starts the relevant capture action.
5. Request foreground/while-in-use location only. No background-location permission, geofencing, periodic polling or continuous route tracking.
6. Approximate location is the default precision. Exact location is a separate, explicit opt-in and can be disabled independently.
7. The app captures only the meeting-start and meeting-end snapshots. If permission or a fix is unavailable, the meeting continues normally and the snapshot is marked unavailable; recording/transcription must never be blocked.
8. A venue name is optional metadata. Reverse geocoding, if used, must be disclosed because coordinates may leave the device. The initial implementation should permit a user-entered venue label without any geocoding provider.
9. Coordinates are not used to infer health, religion, political activity, relationships, home/work address or other sensitive traits. Do not infer customer/project association from proximity.
10. Location metadata has its own retention, export and deletion controls. Deleting location metadata must not delete the meeting, audio, transcript, notes, decisions or commitments.
11. Location data is owner-scoped and must be protected by server-side authorization/RLS. Never expose service-role credentials in the Android client.
12. Maps are a presentation surface, not a reason to disclose coordinates. Any external map handoff must be a deliberate user action with a disclosure.

## Proposed data contract

A location snapshot is attached to a meeting and has a typed boundary:

- `id`: stable snapshot identifier
- `owner_id`: authenticated owner
- `meeting_id`: owning meeting
- `boundary`: `start` or `end`
- `precision`: `approximate` or `exact`
- `latitude`, `longitude`: nullable; populated only when the user has opted in and permission is granted
- `venue_label`: nullable user-entered label
- `captured_at`: timestamp
- `source`: `device_location` or `manual`
- `consent_version`: privacy notice version shown at capture time

Coordinates should be stored only to the precision selected by the user. Do not keep a hidden exact coordinate when the UI says approximate.

## Proposed API and security contract

The shared API must provide owner-scoped operations for:

- Create or replace a start/end snapshot for a meeting (idempotent by meeting and boundary).
- List location snapshots for the authenticated owner, with date, venue, and customer/project filters.
- Update user-confirmed venue and customer/project associations.
- Export location metadata independently.
- Delete location metadata for one meeting or all of the user's location metadata.

All operations must validate meeting ownership server-side. Database policies must deny cross-owner reads and writes. Deletion must be independently testable and must not cascade into meeting artifacts.

## Android architecture

- Add a dedicated location domain model/repository rather than putting GPS fields into transcript or recording models.
- Keep collection orchestration separate from the microphone recording service. Location failure must not fail recording.
- Use a one-shot foreground location request at the two explicit meeting boundaries; do not run a background service for location.
- Store pending snapshots locally until the authenticated sync path is available, with stable IDs to prevent duplicates.
- Put the location permission and consent UI behind a feature flag until the privacy gate and backend contract are approved.
- Keep map rendering and location search read-only with respect to capture; opening a map must not trigger a location request.

## Validation and release gates

- Unit tests: precision rounding, consent state, snapshot boundary/idempotency, unavailable permission/provider, offline queue and independent deletion.
- Instrumented tests: permission denied, approximate-only permission, precise permission after explicit opt-in, app backgrounding during meeting, and recording continues when location fails.
- Backend tests: owner isolation, meeting ownership validation, independent location export/delete, and no deletion of meeting artifacts.
- Privacy tests: no permission prompt on fresh install; no location collection when either global or per-meeting opt-in is off; no background location requests.
- Documentation: update README and architecture/data-flow documentation with the exact data leaving the device and any third-party processing.
- Do not call Phase 6 complete until implemented, integrated, validated and usable, consistent with the roadmap's definition of done.

## Dependencies and open decisions

The roadmap does not specify a detailed schema, retention period, geocoding provider, map provider, or exact consent wording. These must be decided and approved before implementing collection. The current Android architecture document describes the shared meeting API but does not define location endpoints. Confirm the backend repository and add the contract, migration and RLS tests there before wiring network sync in Android.


## Implementation status — Phase 6 cross-client implementation

### Shared API and database

- Added owner-scoped endpoints for global preferences, per-meeting consent, start/end snapshots, location search, account/project associations, location-aware briefings, travel timeline, export and independent deletion.
- Added five location-specific tables with owner-scoped RLS, composite owner/meeting/entity foreign keys, consent and entity-type enforcement triggers, indexes and a SECURITY INVOKER search RPC executable only by the server-side service role.
- Global location defaults to off. Exact precision defaults to off and requires separate global and per-meeting consent. Approximate coordinates are rounded to three decimal places and checked by a database constraint.
- Disabling global location revokes meeting consents; re-enabling it does not restore them. Deleting location data does not delete meetings, transcripts, notes, decisions, commitments or audio.
- Applied the additive Phase 6 migrations to the active Whisper Supabase project. API CI passed Ruff lint, Ruff format and pytest.

### Android

- Added a dedicated Places workspace and a synced-meeting picker.
- Added global and per-meeting consent, separate exact-precision opt-in, one-shot foreground location capture with a 15-second timeout, manual venue labels and explicit start/end snapshot actions.
- Approximate coordinates are rounded before upload. Exact precision is only labelled exact when fine permission is granted and the GPS provider is selected.
- Added map handoff, location search, account/project entity pickers, location-aware briefing, travel timeline, JSON export and independent per-meeting/account-wide location deletion.
- The app declares coarse and fine location permissions only. There is no background location permission, geofence, location service, polling or continuous tracking.
- Recording and transcription remain independent of location permission or capture failure.

### Web

- Added an authenticated `/locations` workspace using the same API and owner-scoped data.
- Added a synced-meeting picker, consent controls, one-shot browser location capture, manual venue labels, explicit start/end snapshots, OpenStreetMap handoff, search, account/project entity pickers, briefing context, travel timeline, JSON export and independent deletion.
- Browser location permission is requested only after an explicit snapshot action; there is no background tracking or geofencing.

### Phase 6 completion: venues, in-record map, conference/offsite mode (P6-03, P6-04, P6-08)

- **P6-03 Saved venues.** A venue is created from one of the user's own consented snapshots and stored at approximate precision only. "Suggest" lists only the user's own saved venues within their radius and applies nothing until the user taps "Use". No outside geocoder is involved.
- **P6-04 In-record map.** The API returns a tile-free plot (positions, scale bar, uncertainty, straight-line distance). The app draws it locally, so viewing a meeting contacts no map provider. A map app opens only after the user confirms the disclosure. The old per-snapshot "Open map" button, which opened a map without disclosure, was removed. A true basemap remains a product decision, because tiles reveal the viewed area to a third party.
- **P6-08 Conference and offsite mode.** A named event of up to 31 days with an IANA time zone. Only meetings the user attaches are included; nothing is inferred from dates or places. The briefing groups attached meetings by local day with consented venues.
- **Fix.** Device-location snapshots now send `captured_at`. The API rejects device-location snapshots without it, so GPS capture would previously have failed validation.
- **Fix.** A snapshot without a venue label no longer shows the text "null" (Android's `org.json` returns that string for JSON null).
- **Verification.** The parsing and formatting logic in `LocationContext.kt` is covered by JVM unit tests (`LocationContextTest`) whose fixtures come from the real API responses. The Compose screens in `LocationContextCards.kt` and the edits to `LocationIntelligenceCard.kt` were not compiled in the authoring environment. Android CI must pass before merge.

### Remaining release gates and known limitations

- Start/end snapshots are explicit user actions. They are not automatically attached to the recorder's start/stop lifecycle.
- Location capture currently requires an online authenticated API call; there is no offline location-snapshot queue.
- Venue labels are user-entered or chosen from the user's own saved venues. Reverse geocoding and third-party venue lookup are intentionally not implemented.
- Travel timeline distances are straight-line estimates, not driving or walking routes.
- API CI is green. Android CI is being rerun after a Kotlin compile correction; do not merge until its unit tests, lint, debug APK build and native-library alignment checks are green.
- Web CI jobs have repeatedly ended before runner allocation (`runner_id: 0`, with no executed steps). ESLint, TypeScript, production build and Playwright therefore remain unverified. The API workflow's optional cross-repository browser-acceptance job is also skipped because `PHASE5_CROSS_REPO_TOKEN` is not configured. Vercel preview deployment is separately blocked by the account's daily deployment quota.
- Keep the pull requests in draft until Android validation passes and Web CI can execute. Do not describe Phase 6 as release-complete until the client validation gates are green.

The implementation preserves the roadmap privacy gate: exact GPS is never enabled by default, and location is not used for sensitive inferences.
