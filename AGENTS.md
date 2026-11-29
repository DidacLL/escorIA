# escorIA — Agent instructions

Start each chat response with `AVE SCVRIA:`. Do not use the prefix in repository content or Git metadata.

## Authority and entry point

The engineer decides project scope, accepts designs and authorizes integration. Read [NORTHSTAR.md](NORTHSTAR.md), [PRODUCT.md](documentation/PRODUCT.md) and [STAGE-1.md](STAGE-1.md) before working on escorIA. Together they establish the engineering purpose, actual application and delivery. A task assignment narrows the work, not the product. This repository is the shared reference for independent AI sessions; roles describe work being performed.

| Need | Source |
|---|---|
| System relationships | `documentation/ARCHITECTURE.md` |
| Java classes, calls and Routine implementation | `documentation/design/CALLABLES-TECHNICAL.md` (logical relationships in `CALLABLES.md`) |
| Resident core, IPC, logging and installed application | `documentation/design/APPLICATION-TECHNICAL.md` (logical paths in `APPLICATION.md`) |
| Selected Operation contracts and concrete implementations | `documentation/design/operations/README.md` and the relevant domain specification |
| Dashboard | `documentation/design/DASHBOARD.md` |
| Implementation and verification | `documentation/design/READINESS.md`; selected stack in `TECHNOLOGY.md` §11 and relevant linked proofs |
| Stage 1 design effort (PM peer / Plan coordination) | `.agents/pm-peer/stage1/ROADMAP.md` |
| TFG research framing | `documentation/tex/PAC0/DidacLlorens_TFG_PAC0.tex` |

After the entry point, read the owning specification on the assigned revision. During a Plan use its branch and approved scope; on main use the accepted design. The selected technical specifications resolve the choices left open in earlier logical designs, repertoire selection and technology studies. Review reports and historical research provide evidence, not competing specifications. Verify status against actual changes and checks.

## Ways of working

| Situation | Guidance |
|---|---|
| Ordinary conversation, project orientation, progress and decisions | `workflows/PM-PEER.md`; default entry point, no repository edits without authorization |
| Coordinate a specifically requested Plan | `workflows/ORCHESTRATOR.md` |
| Execute a bounded task, direct or delegated | `workflows/WORKER.md` |
| Review repository alignment and quality | `workflows/REPOSITORY-MAINTENANCE.md` |
| Prepare or edit academic documents | `workflows/LATEX-EXPERT.md` |

A conversation may move between these responsibilities when the engineer requests it. Only Plan coordination needs a Plan. Authorized direct execution does not.

## Shared work

- One PR and its branch hold each coordinated Plan. Its description states the outcome, scope, major milestones and acceptance criteria, not the detailed task sequence or execution diary. The engineer accepts the Plan before its PR is created. Once approved, its text stays fixed except for checking completed milestones; changing its content requires direct agreement with the engineer.
- The engineer launches independent execution sessions manually or through an explicitly authorized tool. An orchestrator prepares bounded worker assignments; compatible independent tasks may run in parallel on separate working copies.
- Before accepting work, inspect actual changes and relevant tests or checks, not merely a handoff. The engineer makes the final acceptance and merge decision.
- Favor concise, useful handoffs rather than recapping Git history. Their location and length may vary across providers. If a record is duplicated, misplaced or incomplete, find the underlying commit or run and reconcile it; do not treat imperfect record-keeping as a failed contribution.
- Keep speculative drafts, intermediate analysis and verbose working notes in the appropriate `.agents/<role>/` area, separate from stable definitions and Plan descriptions. Use GitHub references to recover shared state; do not require perfect note placement or a single handoff format. Do not store private conversation logs.
- Prefer clear, structured, proportionate instructions over long narrative and repeated explanations. Do not impose arbitrary file or response length limits. Repository roles should remain resilient to incomplete compliance with these guidelines.

## Working boundaries

Preserve the meaning of agreed definitions; discuss substantive changes with the engineer. Design assignments settle concrete choices within scope; implementation assignments realize the settled design. Check intervening changes before committing. Verify claims against the files and tests actually available. Keep CI to stable integration checks; changing CI requires authorization. Record reusable, evidenced project drift in `.agents/DRIFT.md` without turning every observation into a new rule or task.

Use English for technical work and Catalan for final academic documents.
