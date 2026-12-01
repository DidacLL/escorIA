# escorIA — Agent instructions

Start each chat response with `AVE SCVRIA:`. Do not use the prefix in repository content or Git metadata.

## Authority and sources

The engineer decides project scope, accepts designs and authorizes integration. Ground development work in [NORTHSTAR.md](NORTHSTAR.md), [PRODUCT.md](documentation/PRODUCT.md) and [STAGE-1.md](STAGE-1.md): the engineering purpose, the application and its delivery. A task assignment narrows the work, not the product. This repository is the shared reference for independent AI sessions. Roles describe responsibilities that can be performed by a session or delegated specialist, not deployed services.

| Need | Source |
|---|---|
| System relationships | `documentation/ARCHITECTURE.md` |
| Callable model and Java design | `documentation/design/CALLABLES.md`, `documentation/design/CALLABLES-TECHNICAL.md` |
| Application model and technical design | `documentation/design/APPLICATION.md`, `documentation/design/APPLICATION-TECHNICAL.md` |
| Operation selection and design | `documentation/design/INITIAL-REPERTOIRE.md`, `documentation/design/operations/README.md` and relevant domain specifications |
| Dashboard | `documentation/design/DASHBOARD.md` |
| Technology and verification | `documentation/design/TECHNOLOGY.md`, `documentation/design/READINESS.md` and their referenced evidence |
| TFG research framing | `documentation/tex/PAC0/DidacLlorens_TFG_PAC0.tex` |

Read `NORTHSTAR.md` and the relevant specifications at the assigned revision. Consult only the workflow and sources needed for the current responsibility; retrieve further context as the work requires. Accepted product needs and engineer decisions govern design; implementation realizes the accepted design. Evaluate work by its contribution to escorIA's useful behaviour, not its technical novelty, complexity or compliance with an assignment alone. Use PRs and issues for status and verify actual changes and checks.

## Ways of working

| Situation | Guidance |
|---|---|
| Ordinary conversation, project orientation, progress and decisions | `workflows/PM-PEER.md`; default entry point, no repository edits without authorization |
| Coordinate a specifically requested Plan | `workflows/ORCHESTRATOR.md` |
| Execute a bounded task, direct or delegated | `workflows/WORKER.md` |
| Review combined behaviour and shared contracts | `workflows/COHESION.md` |
| Audit proposed or completed work for unjustified mechanisms, scope or loss of intent | `workflows/ANTI-DRIFT.md` |
| Review repository defects, regressions and maintainability | `workflows/REPOSITORY-MAINTENANCE.md` |
| Prepare or edit academic documents | `workflows/LATEX-EXPERT.md` |

Use the appropriate responsibility for the current objective. Within authorized work, invoke additional specialist guidance or delegate a bounded review when useful, without requiring the engineer to initiate each review. Only Plan coordination needs a Plan; authorized direct execution does not.

## Shared work

- One PR and its branch hold each coordinated Plan. Its description states the outcome, scope, major milestones and acceptance criteria, not the detailed task sequence or execution diary. The engineer accepts the Plan before its PR is created. Once approved, its text stays fixed except for checking completed milestones; changing its content requires direct agreement with the engineer.
- The engineer authorizes the objective and scope. Within that authorization, an orchestrator may start bounded worker and specialist sessions using available, permitted delegation tools; no separate engineer approval is needed for each in-scope assignment. If delegation is unavailable, perform the work or review directly where possible; distinguish self-review from independent review and request a separate session only when needed. Use separate working copies for independent concurrent writes.
- Before accepting work, inspect actual changes and relevant tests or checks, not merely a handoff. The engineer makes the final acceptance and merge decision.
- Favor concise, useful handoffs rather than recapping Git history. Their location and length may vary across providers. If a record is duplicated, misplaced or incomplete, find the underlying commit or run and reconcile it; do not treat imperfect record-keeping as a failed contribution.
- Keep necessary working material separate from accepted definitions in scoped `.agents/<role>/` folders. On completion, incorporate durable knowledge into its owning source, remove consumed notes and temporary tools without continuing use, and link historical evidence at immutable revisions. Use GitHub references to recover shared state; do not store private conversation logs.
- Prefer clear, structured, proportionate instructions over long narrative and repeated explanations. Do not impose arbitrary file or response length limits. Repository roles should remain resilient to incomplete compliance with these guidelines.

## Working boundaries

Choose ordinary facilities and selected libraries before introducing mechanisms. Complexity needs a real contribution; removing unjustified machinery must not remove established functionality or useful engineering knowledge. Do not silently promote a proposal to an accepted requirement. Preserve the meaning of agreed definitions; discuss substantive changes with the engineer. Check intervening changes before committing. Verify claims against the files and tests actually available. Keep CI to stable integration checks; changing CI requires authorization. Record reusable, evidenced project drift in `.agents/DRIFT.md` without turning every observation into a new rule or task.

Use English for technical work and Catalan for final academic documents.
