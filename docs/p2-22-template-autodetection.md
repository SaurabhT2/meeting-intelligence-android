# P2-22: local meeting-template suggestions

The Android workspace can suggest a built-in notes template from the meeting title and transcript using deterministic, on-device keyword rules.

## Safety and override behavior

- The recommendation is computed locally; meeting text is not sent to a classifier or external service.
- A suggestion is advisory only. It never changes the selected template automatically.
- The user must choose **Use suggestion** to apply it.
- The existing template menu remains available, so users can select any built-in or custom template instead.
- Generic or ambiguous meetings produce no suggestion.
- The SOAP template is deliberately excluded from automatic inference; it remains available for explicit user selection.

## Validation

Unit tests cover high-confidence title matches, transcript cues, custom-template exclusion, ambiguous matches, generic meetings and preservation of the current selection.
