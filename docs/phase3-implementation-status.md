# Phase 3 — Conversational and Cross-Meeting Intelligence (V2)

Source of truth: `Meeting_Intelligence_Combined_Plan_v3.md`.

Target: 5–7 weeks; 75% cumulative planned Otter.ai feature-scope parity.

## Scope and sequencing

1. Per-meeting Q&A first.
2. Cross-meeting Q&A after retrieval permissions and evaluation are in place.
3. Evidence-linked answers with transcript citations and timestamp navigation.
4. Abstention when evidence is insufficient.
5. Saved answers/notes, reports from selected meetings, semantic search, hybrid lexical + vector retrieval, and multilingual retrieval.
6. Unanswered-question and cross-meeting contradiction detection.
7. Mandatory owner/tenant-scoped retrieval, evaluation harness, prompt versioning/output validation.
8. Interactive scheduler priority and optional opt-in cloud model only under the Phase 0 privacy/model-routing decision.

Real-time Q&A and asking while recording (P3-11/P3-12) remain Future and are not Phase 3 exit requirements.

## Release exit criteria

- Natural-language questions work over one meeting and permitted history.
- Answers cite the exact meeting and transcript/audio evidence.
- Retrieval respects owner, tenant and sharing boundaries; automated cross-user tests pass.
- Unsupported questions produce a clear abstention, not an invented answer.
- Evaluation measures correctness, citation precision, retrieval recall and latency.
- Saved answers/reports are private and deletable with their owning data.
- No production database migration, Edge Function, policy change or deployment is implied by branch commits.

## Android implementation status

- Initial Ask tab added to workspace navigation.
- Backend client calls authenticated per-meeting or cross-meeting Ask endpoints.
- Displays answer, confidence/abstention and citation quotes.
- Timestamp citations can open the signed source-audio URL at the cited offset.
- Ask requests now enqueue on the durable local-inference job API and poll for completion; no hosted API-to-PC Ollama connection is assumed.
- Save-answer and saved-answer browse/delete UI are integrated with the owner-scoped API. Semantic/vector retrieval is provided by the local API worker; end-to-end GPU validation remains pending.
- **Reports from selected meetings (P3-07):** the Ask tab has a Report mode. The user picks up to 20 synced, transcribed meetings (title filter, 20-meeting cap enforced client-side to match the API), chooses Overview, Decisions, Actions or Risks and an optional focus, and the report is generated on the durable local-inference job queue with `meeting_ids`. The result shows confidence or an abstention, cites its evidence with play-source-at-timestamp, and can be saved (stored with its title and source meetings), copied or shared as Markdown. Abstentions are never offered for saving.
- **Unanswered questions and contradictions (P3-13, P3-14):** the Ask tab has an Analyze mode that runs the same instruction as the API's `/assistant/analyze` over the selected meetings and lists unanswered questions and possible contradictions with their evidence. Ask answers also now render the `unanswered_questions` and `contradictions` the API returns. These are flagged by the model from cited evidence and are labelled as such; they are not ingestion-time detection (that remains an API/Web item).
- Tests: `AssistantReportsTest` covers meeting eligibility and de-duplication, the 20-meeting selection cap, question building and length limits, response parsing (missing fields, JSON nulls, negative timestamps, duplicate and blank list entries), save eligibility and Markdown export. Compose screens have no automated UI test yet.
- Android CI and physical-device testing on the final branch head remain required. Report and Analyze have not been exercised against a live local GPU worker.
