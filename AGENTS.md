# escorIA — Agent instructions

Start each chat response with `AVE SCVRIA:`. Do not use the prefix in repository content or Git metadata.

## Authority and sources

The engineer decides project scope, accepts designs and authorizes integration. This repository is the shared reference for independent AI sessions, including sessions from different providers. Roles describe work being performed, not separate agents or persistent services.

| Need | Source |
|---|---|
| Project direction and constraints | `NORTHSTAR.md` |
| Product behaviour | `documentation/PRODUCT.md`; `documentation/PRODUCT-MAP.md` for overview |
| Architecture | `documentation/ARCHITECTURE.md` |
| Delivery boundary | `STAGE-1.md` |
| Accepted initial Stage 1 repertoire | `documentation/design/INITIAL-REPERTOIRE.md` |
| Stage 1 logical and technical design | `documentation/design/CALLABLES.md`, `APPLICATION.md`, `CALLABLES-TECHNICAL.md`, `APPLICATION-TECHNICAL.md` (all under `documentation/design/`) |
| Selected stack and verification | `documentation/design/TECHNOLOGY.md` (section 11), `documentation/design/READINESS.md`; relevant isolated proofs from [PR #19](https://github.com/DidacLL/escorIA/pull/19) |
| Stage 1 design effort (PM peer / Plan coordination) | `.agents/pm-peer/stage1/recovery/ROADMAP.md` for current corrections; `.agents/pm-peer/stage1/ROADMAP.md` for earlier design effort |
| TFG research framing | `documentation/tex/PAC0/DidacLlorens_TFG_PAC0.tex` |

Read the files relevant to the task, not the entire repository by default. Current accepted sources govern over drafts, archives, older PR descriptions and provider-specific instructions. When design is under examination, distinguish established behaviour and settled decisions from the technical mechanisms being evaluated; integration or successful checks do not establish that a mechanism is necessary. Verify status against current GitHub evidence. A report or handoff is not proof that work was completed.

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

Do not silently promote a proposal to an accepted requirement. Preserve the meaning of agreed definitions; discuss substantive changes with the engineer. Check intervening changes before committing. Verify claims against the files and tests actually available. Keep CI to stable integration checks; changing CI requires authorization. Record reusable, evidenced project drift in `.agents/DRIFT.md` without turning every observation into a new rule or task.

Use English for technical work and Catalan for final academic documents.
