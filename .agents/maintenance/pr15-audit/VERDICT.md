# PR #15 — orchestrator's final architecture-audit verdict

**Review basis:** Design revision `69841fc`, PR #15 against `plan/stage1-foundation-sdd`, five independent reports (A–D and [contrarian](CONTRARIAN.md)) at audit head `37f351b`. Read the actual integrated specifications and their governing sources: `NORTHSTAR.md`, `documentation/PRODUCT.md`, `documentation/ARCHITECTURE.md`, `STAGE-1.md` and `.agents/DRIFT.md`. Auditors' interpretations are inputs, not authority. This review approves no merge or application implementation.

## Decision

**The logical architecture and selected Java/JavaFX direction are fit to retain. Final PR acceptance should wait for three bounded technical-specification corrections.** No evidence supports rearchitecture or additional subsystems. The design is *plausibly implementable*, not certified operational: the application is not implemented; successful CI is documentary, and Java 21 isolated proofs do not establish packaged Java 25/Windows behavior.

escorIA's distinctive product model survives: a local, owner-controlled assistant combining ordinary software, reusable owner-authored Java Operations/Routines, selective computational techniques, retained information and independent work. Families are **optional** contracts for a common functional contribution, not interchangeable job categories inferred from matching signatures. Stage 1 is the functional dashboard/core foundation; the companion's presentation remains Stage 2. An LLM, GPU, semantic store or generic agent/orchestration system is not required.

The resident core/frontend boundary is justified by detached work. The in-process Java callable boundary, targeted observation, compatible substitution, local IPC, normal file access and selective OS/native libraries have identifiable value. Keep these boundaries; do not remove them merely to reduce the number of classes or processes.

## Confirmed material corrections

**F1 — Owner interaction bypasses the exposed Operation contract.**
- **Evidence:** `CALLABLES-TECHNICAL.md`, *Java callable model*, gives every `Operation` (hence every `Routine`) a protected `requestOwner(...)` method. Its own prose and `ARCHITECTURE.md`, *Execution, information and interaction*, say a Routine obtains an answer by **calling an Operation**. A direct inherited call avoids that separate nested observed Operation boundary.
- **Decision:** **Accept D1 and the contrarian's finding.** Restrict the core delivery bridge to the built-in owner-input implementation; Routines obtain an answer by calling that Operation. Preserve correlation and independent progress. Do not introduce an interaction hierarchy or owner-code enforcement. A basic Stage 1 response type suffices unless actual functionality needs more.
- **Affected:** `CALLABLES-TECHNICAL.md`, and only directly inconsistent references in `APPLICATION-TECHNICAL.md` / `READINESS.md`.

**F2 — Routine editing is burdened with an unapproved activation/lifecycle policy.**
- **Evidence:** `STAGE-1.md` requires editable, saved, reopenable native Routine code and running edits after an allowable reload/restart. `CALLABLES-TECHNICAL.md`, *Routine authoring* and *Compilation, loading and edits*, mandates saved/active revisions, automatic successful save→activation, per-revision class loaders, live registry replacement and old-loader lifetime management, despite explicitly permitting core restart. `APPLICATION-TECHNICAL.md` and `READINESS.md` repeat parts of this as required behavior.
- **Decision:** **Accept the over-prescription identified by D2 and the contrarian; reject mandating restart as the only valid design.** Separate *saving editable source* from *making a compiled definition callable* in the stated contract; ensure the owner can tell what is active. One Stage 1 activation strategy is enough; restart is permitted, and live replacement must not be mandatory. Preserve compiler diagnostics, normal Java semantics and a usable saved source, without imposing a revision manager, automatic deployment or old-loader reclamation policy. Retaining a previous working definition can be useful, but is an implementation choice, not a new product invariant.
- **Affected:** `CALLABLES-TECHNICAL.md`, corresponding `routine.save/get` wording in `APPLICATION-TECHNICAL.md` and affected readiness checks.

**F3 — Core attachment fallback has an inconsistent live-core case.**
- **Evidence:** `APPLICATION-TECHNICAL.md`, *Startup, detachment and reattachment*, launches a new core when no **usable** core answers, yet a still-running incompatible core can hold the exclusive instance lock. The versioned handshake rejects that core, preventing the replacement from starting.
- **Decision:** **Accept C1, qualified by the contrarian.** Distinguish an absent/stale core from a reachable but incompatible core. Do not spawn another instance in the latter case; give the owner a clear error and ordinary stop/restart option. No supervisor, forced termination, seamless migration or update-management subsystem.
- **Affected:** `APPLICATION-TECHNICAL.md` only, plus the existing Windows startup verification case.

These are **specification corrections**, not authorization to implement code. They should be reconciled together in a single narrow correction assignment and independently checked against the accepted definitions before presenting the PR for merge.

## Auditor recommendations — decisions

| Source | Verdict | Rationale |
|---|---|---|
| **A1 — Integrated owner task** | **Accept as a verification improvement; not a new Stage 1 feature gate.** | One practical scenario using the already chosen real OS and computational Operations in a Routine can show that the foundation combines useful functionality, not just isolated demonstrations. Do not require a predefined feature, companion, scheduler or extra infrastructure. Add at most one concise scenario to `READINESS.md`. |
| **B1 — Generic type erasure** | **Defer new machinery.** | The three-argument `require` overload is explicitly restricted to reifiable types. Java erasure is real, but typed interfaces or actual contract-specific handling suffice unless a concrete standalone parameterized signature forces a decision. No mandatory family or universal reflection/metadata system. |
| **B2 — Cross-thread call attribution** | **Keep a verification obligation, not an architecture defect.** | Every actual installed Operation call should still be recorded even if its owner-created thread has no known parent. Propagate context for core-managed transfers and clear thread-local scope correctly; do not infer arbitrary parentage or instrument owner Java statements. |
| **C1 — Incompatible live core** | **Accept F3.** | Concrete failure path; smallest remedy is diagnostic plus ordinary owner action. |
| **D1 — Owner-input shortcut** | **Accept F1.** | Conflicts with accepted Routine composition/observation model. |
| **D2 — Live replacement** | **Accept F2, without forcing restarts.** | Implementation strategies are not cumulative requirements. |
| **Contrarian — persistent inspection/history** | **Reject as a further defect; retain cost discipline.** | Current design asks for ordinary records/logs, not replayable object history. Preserve actual inspectable values with honest representations; do not require universal snapshots, serialization or reconstructable execution histories. Test the cost of high-volume/large-value observation during implementation. |

## Explicitly rejected drift

Do **not** convert these reviews into: a universal workflow engine; Operation families based on common `Run()` signatures; mandatory AI/LLM, inference providers or model catalogues; a standard library of speculative families; arbitrary owner-code sandboxing; a persistent job/recovery scheduler; a generic semantic store; a plugin/service framework; a universal OS facade or result schema; a mandatory hot-reload manager; cross-OS feature promises without tests; or a blanket “best practice” redesign.

The `TECHNOLOGY.md` survey is research, not a dependency inventory or implementation backlog. Its length is not evidence that all evaluated alternatives must be built. The proposed Operation-family catalogue is nonbinding. No material defect is established merely by a pattern being familiar, by a hypothetical edge case, or by unmeasured performance.

## Exit and evidence limits

**Audit outcome:** product fidelity **preserved**; modularity **coherent**; implementation feasibility **credible with targeted proofs outstanding**; proportionality **acceptable after F1–F3**. **Recommendation:** hold final merge acceptance until the bounded corrections are verified. No new architecture decision or additional audit cycle is needed to resolve these findings.

Stage 1 execution still requires real packaged-Windows proof of Routine compilation/loading, core/UI independence, owner replies, actual OS and CPU computations, nested observation and resource behavior. Do not describe this design audit as those tests having passed.

All Plan milestone boxes can remain complete as delivery of the documents; audit follow-up is a post-milestone quality correction, not a rewrite of the approved Plan. Engineer retains final acceptance and merge. All audit records remain in files; no new PR comments.

## Correction verification and final disposition — 24 November 2026

Independently verified correction commit `cc9038d` against this verdict and the accepted architecture. Exactly the three scoped technical/readiness documents changed; commit `26f6e94` subsequently added only the worker's file handoff. The PR-head GitHub Actions run `45299026502` passed (document checks, **not** application tests).

- **F1 — resolved:** The inherited Routine/Operation `requestOwner` shortcut is gone. The built-in owner-input Operation alone receives its core delivery dependency; callers invoke its observed Operation boundary. The application and readiness documents agree.
- **F2 — resolved for design scope:** Saving owner-authored Java source is independent of compilation/activation. The design requires only one actual activation mechanism, allows reload or restart, and no longer mandates live replacement, revision lifecycle management or retention of an old installed version. The dashboard must identify what is callable and whether it matches saved source. Choosing the adequate activation mechanism during implementation is a bounded technical implementation choice, **not** authority to introduce a generic deployment manager or change Routine semantics.
- **F3 — resolved:** A live but incompatible core produces a diagnostic and owner-controlled stop/restart path rather than a competing launch; absent/stale endpoints and the exclusive instance lock have separate handling.
- **A1 — incorporated as a nonbinding example:** `READINESS.md` now illustrates one practical Routine combining real OS and computational Operations, without making a specific feature part of Stage 1 scope.

**Final orchestrator disposition: ready for engineer acceptance and merge as an architecture Plan.** The three confirmed design objections no longer block the PR. The accepted logical model, selected Java 25/JavaFX stack, provisional family decisions and Stage 1 boundary remain intact. This is an audited specification, **not** evidence that the Java application works: installed Windows compilation/loading, process detach/reconnect, owner replies, actual computational/OS Operations, nested inspection and resource budgets require implementation checks. No PR comments, merge or application code were produced by this verification.
