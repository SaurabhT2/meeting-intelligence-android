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
