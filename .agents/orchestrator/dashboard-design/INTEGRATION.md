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
- Edits to APPLICATION-TECHNICAL.md or CALLABLES-TECHNICAL.md: not made. The additions are collected in DASHBOARD.md section 5 for engineer acceptance.
