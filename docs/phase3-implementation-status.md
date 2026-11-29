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
- Save-answer action is integrated with the owner-scoped API; mobile saved-answer browsing, report UI and unanswered/contradiction analysis UI remain pending. Semantic/vector retrieval is provided by the local API worker; end-to-end GPU validation remains pending.
- Android CI and physical-device testing on the final branch head remain required.
