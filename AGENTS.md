# escorIA — Agent instructions

Start each chat response with `AVE SCVRIA:`. Do not use the prefix in repository content or Git metadata.

## Authority and sources

The engineer decides project scope, accepts designs and authorizes integration. Ground development work in [NORTHSTAR.md](NORTHSTAR.md), [PRODUCT.md](documentation/PRODUCT.md) and [STAGE-1.md](STAGE-1.md): the engineering purpose, the application and its delivery. A task assignment narrows the work, not the product. This repository is the shared reference for independent AI sessions. Roles describe work being performed, not separate agents or persistent services.

| Need | Source |
|---|---|
| System relationships | `documentation/ARCHITECTURE.md` |
| Callable model and Java design | `documentation/design/CALLABLES.md`, `documentation/design/CALLABLES-TECHNICAL.md` |
| Application model and technical design | `documentation/design/APPLICATION.md`, `documentation/design/APPLICATION-TECHNICAL.md` |
| Operation selection and design | `documentation/design/INITIAL-REPERTOIRE.md`, `documentation/design/operations/README.md` and relevant domain specifications |
| Dashboard | `documentation/design/DASHBOARD.md` |
| Technology and verification | `documentation/design/TECHNOLOGY.md`, `documentation/design/READINESS.md` and their referenced evidence |
| TFG research framing | `documentation/tex/PAC0/DidacLlorens_TFG_PAC0.tex` |

Read the owning specifications on the relevant revision. Current accepted definitions and decisions govern over drafts, archives, older PR descriptions and provider-specific instructions. Plan branches contain proposed changes within their approved scope; use PRs and issues to recover development status. Verify work against actual changes and checks.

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
