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


## Implementation status — first Android increment

- Added global opt-in, per-meeting consent and exact-location opt-in, backed by the authenticated API.
- Added foreground one-shot location capture. Approximate coordinates are rounded by the client and API; exact coordinates require separate global and per-meeting consent and foreground fine permission.
- Added start/end snapshot actions, optional user-entered venue labels, explicit map handoff, API-backed location search, account/project association, location-aware briefings, travel timeline, JSON export and independent per-meeting/all-location deletion.
- Declared only coarse and fine location permissions. No background location permission, location foreground service, geofence or polling has been added.
- The UI is currently surfaced on the Overview screen and asks for an existing meeting ID. It is not yet automatically wired to the recorder's start/stop lifecycle.
- Snapshot data is stored in the shared Supabase-backed API and is available to authorized clients under owner-scoped RLS.
- The API repository/schema/RLS work, account-level export/delete, search, customer/project association, location-aware briefing and travel timeline remain outstanding. Do not describe Phase 6 as complete.

The first client increment requires an existing synced meeting ID. Start/end snapshots are explicit user actions rather than background or automatic continuous capture. The shared API validates meeting ownership, global and per-meeting consent, exact precision, account/project entity ownership and independent deletion.
