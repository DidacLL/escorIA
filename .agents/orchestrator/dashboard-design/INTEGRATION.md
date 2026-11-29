# Dashboard Plan #51 — integration notes

Working note for coordination; not part of the Plan text. Integrated design: `documentation/design/DASHBOARD.md`. Contributions (unchanged, at `8544718`): `.agents/worker/dashboard-design/` — OWNER-EXPERIENCE (#52), INVOCATION-AND-EXPERIMENTATION (#53), CONFIGURATION (#55). Review: #54.

## What was taken

- #52: destinations, Home, pinned actions in a dashboard-local file, Activity state table, nonmodal questions, attachment/detach/stop behaviour, frontend responsibilities.
- #53: one invocation path, callable browser, draft semantics, run protocol, input mappings, fidelity labels, inspector, Playground tray and comparison rules, renderer mapping, JavaFX component choices.
- #55: configuration pages and effect, preferences semantics, retained information, Routine editor and its states, diagnostics origins, concrete core exchanges.

## Conflicts and open points resolved

| Point | Resolution |
|---|---|
| Restart (#55) versus reload for Routine apply | Reload (`routine.apply`); restart only for startup-loaded settings. Reason: restart ends running calls and pending questions; proof P3. |
| `core.stop` (#52) | `core.shutdown`, the name used by the PR #19 core proof |
| Descriptor wire fields and direct-input shape (#52/#53/#55) | Core-supplied `name`, `description`, `family`, `inputShape`, `preferred`, `settingsPage` |
| Optional `implementation` in `operation.invoke` | Unused; the selected registered ID is the implementation |
| Historical addressing | `(sessionId, executionId)` |
| Names: pins / preferred / preference | "Pinned actions" (dashboard-local) versus "Implementation preference" (core setting) |
| `settings.*` generic versus concrete | Concrete typed pages with fixed keys; no schema interpreter |
| Editor fidelity and diagnostics | Proofs P1, P2: LF normalization rules, body-relative UTF-16 offsets from the core |
| Ordered tables | `SortedList` or not sortable (P4) |

## Not adopted or deferred

- #53's suggestion of frontend-held field mappings for built-in direct shapes: replaced by the core-supplied shape.
- #55's "do not keep a previous definition across restart": kept for restart, but reload keeps the previous definition.
- Size constants for recorded values/responses: left to implementation with Windows verification.
- Owning-contract reconciliation (after `#54` review): shared IPC and callable refinements are reconciled directly in `documentation/design/APPLICATION-TECHNICAL.md` and `documentation/design/CALLABLES-TECHNICAL.md` alongside `DASHBOARD.md` for engineer acceptance on Plan #51.

## Review `#54` evaluation and disposition

Reviewed against `.agents/maintenance/dashboard-design/REVIEW.md` (`1d2aa13`). All four material findings and both IPC clarifications were confirmed against the governing contracts and resolved:

| Finding | Disposition |
|---|---|
| **F1** — Unreachable retained calls/values under `callLimit` and batch response cap | Confirmed and resolved in `DASHBOARD.md` §§2 (D6), 5.3, 7.3, 14.2 and `APPLICATION-TECHNICAL.md`: `execution.inspect` exposes `totalRecordedCalls`, `nextCallCursor` paging for retained call records, `deferred:true` when a retained value is omitted from a batch page for response-size reasons (distinct from `fidelity:"partial"` at recording time), and single-call detail lookup via `callId` whose budget covers at least one call's maximum recorded representation. |
| **F2** — JavaFX CR/control-character loss outside the Routine editor | Confirmed and resolved in `DASHBOARD.md` §§2 (D9), 5.2, 7.1, 7.3, 14.1–14.2, verified by executed proof checks `E1`–`E7` (`DashboardProofs.java` / `evidence.txt`, 28/28 passed): draft models and viewers retain the authoritative `String`; `paste()` interception switches fields containing `CR` or stripped controls into lossless JSON-style Escaped mode; read-only viewers map UTF-16 `TextSpan`/`Judgment` ranges onto CRLF-mapped/Control-Picture display or escaped views; copy and **Use input** read the authoritative string directly. |
| **F3** — Missing `name` on configured applications; ranked chooser `lead` upper bound; optional stopword lists | Confirmed and resolved in `DASHBOARD.md` §§10.1, 10.2, 14.2: `applications` entries carry both unique non-empty `id` and independent unique non-empty `name`; `choosers` enforce `lead` no larger than score span (`<= 1` lexical, `<= 2` E5); optional per-language stopword files for `text.summarize.extractive` are accessed as ordinary plain-text files via the Information page path workflow. |
| **F4** — Required-nullable vs omittable shapes, Raw JSON toggle, and `Path`-input standalone Routines | Confirmed and resolved in `DASHBOARD.md` §§2 (D12), 5.2, 7.1, 11, 14.2 and owning technical docs: `inputShape` distinguishes `nullable` (`null` sent, covering `documents.text` `charset:null` and `ProgramRequest` optionals) from `optional` (key omitted); `InvocationPane` provides a **Form \| Raw JSON** switch for every directly invocable callable; standalone Routine `inputShape` derivation covers all standard direct-convertible types (`Path`, `URI`, `Charset`, `BigDecimal`, `Instant`, `Duration`, `byte[]`, enums, optionals, lists/maps and records of these). |
| **Clarification 1** — `routine.save` active-definition status | Resolved in `DASHBOARD.md` §§5.5, 11 and `APPLICATION-TECHNICAL.md`: `routine.save` returns `{routineId, savedRevision, definition:{state, loadedRevision}}` so saving over an active Routine immediately reports `older` without claiming activation. |
| **Clarification 2** — `api.reference` wire shape and owning-contract reconciliation | Resolved in `DASHBOARD.md` §5.8 (`generatedImports`, `families` including zero-implementation families, `types`, `utilities`) and reconciled across `APPLICATION-TECHNICAL.md` and `CALLABLES-TECHNICAL.md`. |
