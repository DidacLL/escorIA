# Integrated Stage 1 SDD — coordination

Engineer approved the Plan prepared in [#56](https://github.com/DidacLL/escorIA/issues/56). Basis: main `ce1b58f483d8aa598eef46827315c85dc7a3e35c`; [BRIEF.md](BRIEF.md); [dashboard audit findings](../../maintenance/stage1-sdd/DASHBOARD-AUDIT-FINDINGS.md). The PR description is the accepted Plan. Use its comments for current assignments and verified progress.

The engineer's product clarification in [PR #57](https://github.com/DidacLL/escorIA/pull/57#issuecomment-7256275611) is now reflected in the current product, callable, application, Operation and dashboard specifications. Use those documents for system integration; the earlier worker handoffs describe their historical revisions. Retain their proof and dependency evidence. The integrated SDD remains the Plan outcome.

| Contribution | Required outcome and write ownership | Dependencies |
|---|---|---|
| Core and callable integration | Own APPLICATION-TECHNICAL.md and CALLABLES-TECHNICAL.md; resolve A1/A3 at the core boundary and all five proposed dashboard IPC seams, including saved/active Routine status, settings validation, observation fidelity/retrieval, shutdown. Concrete messages, identities, error/lifetime and selection semantics. | Merged basis |
| Repertoire integration | Own operations/ specifications; verify registered IDs, Java and direct/observed representations, configuration ownership, cross-contract composition, native/model dependencies and actual proof limitations. Identify necessary shared-contract corrections to coordinator. | Merged basis; independent of core contribution where write scopes do not overlap |
| Dashboard integration | Own DASHBOARD.md; consume agreed core/direct contracts, resolve A1–A4 on frontend side, preserve useful owner journeys and independent editors/viewers, generic fallback and section composition. Do not design core policy. | Integrated core and repertoire contracts |
| System integration and readiness | Orchestrator consolidates the preceding outputs; own coherent implementation module/dependency/packaging description and READINESS.md. Trace representative end-to-end paths through real contracts; identify implementation order and observable checks, including developing a further built-in and replacing a presentation component. Reconcile contradictions in owning docs, rather than duplicate specifications. | Previous contributions |

Dispatch actual bounded issues against verified branch revisions after approval. Core and repertoire contributions can proceed independently only with disjoint ownership; adjudicate cross-boundary changes before dashboard integration. Use shell only for unresolved material feasibility, not repeat existing proofs.

### Independent review
At a single fixed integrated revision, use four independent reviewers: product fidelity/owner experience; functional and computational engineering; software architecture/modularity (explicitly revisit A1–A4); implementation completeness/usability/packaging. Different AI providers/models where practical, no shared preliminary findings or proposed fixes. Each preserves a concise evidence-based report in .agents/maintenance/stage1-sdd/. A fifth contrarian reviewer tests their findings and underlying assumptions against governing evidence after the independent reports; does not seek defects for their own sake. The orchestrator adjudicates, resolves confirmed findings, verifies the final diff and checks, and presents the fixed revision for engineer acceptance. No reviewer expands scope.

### Launch
A strong repository-capable engineering agent coordinates this one Plan, with separate core/callable, computational and frontend engineering sessions and the independent review sessions described above. GitHub-capable chat suffices for design/review; use Codex/shell on the target Windows environment only if actual execution is needed. Engineer initiates sessions or explicitly authorizes delegation, and retains final acceptance.
