# escorIA — Development instructions

Start each chat response with `AVE SCVRIA:`; omit it from repository content and Git metadata. Use English for technical work and Catalan for final academic documents.

## Project and responsibilities

The engineer defines escorIA, authorizes work, decides consequential product and architecture changes, and accepts final delivery. The [orchestrator](workflows/ORCHESTRATOR.md) assigns bounded work, resolves dependencies, reviews and integrates verified contributions within that authorization. [Workers](workflows/WORKER.md) own implementation and verification within their assignment.

For product intent, use [NORTHSTAR](NORTHSTAR.md) and [PRODUCT](documentation/PRODUCT.md). For Stage 2, start with the authorized outcome and the [Stage 2 landing](.agents/stage2/PLAN.md) on the current `stage2` branch. Check the live domain PR and its diff when one exists. A review or repository cleanup does not authorize feature development.

[STAGE-1](STAGE-1.md) records the delivery stages.

Use the [product map](documentation/PRODUCT-MAP.md) for user-facing behavior, and [architecture](documentation/ARCHITECTURE.md) and [technical decisions](documentation/TECHNICAL-DECISIONS.md) for the applicable shared contracts. The technical decisions record engineer-approved refinements of shared contracts without rewriting the architecture.

[RESEARCH](documentation/RESEARCH.md) contains computational and technical knowledge. [.agents/DRIFT.md](.agents/DRIFT.md) records mistakes observed during development. Deferred engineering and owner-experience refinements belong in [TECHDEBT](documentation/TECHDEBT.md) and [UXDEBT](documentation/UXDEBT.md), respectively.

Consult [INPUTS-OUTPUTS](documentation/INPUTS-OUTPUTS.md) when working on Operation input and output contracts, their persistence or presentation.

The former Stage 1 SDD, implementation and associated Plans are historical. Their code, investigations and results remain useful material. Use the integration base for the assigned stage. For a new Stage 2 contribution that base is `stage2`. Historical branches and closed assignments do not supply current development instructions.

## Work

Develop the authorized functionality using ordinary Java, existing libraries and the resources of the computer.

For active Stage 2 work, use the [Stage 2 plan](.agents/stage2/PLAN.md) and the relevant sections of the [product expansion interview](documentation/STAGE-2-PRODUCT-EXPANSION.md). Examples and unresolved questions in the interview are not assigned requirements. Open issues are findings and work opportunities, not a mandatory release checklist or blanket authorization to implement their contents. Work on the authorized outcome.

Read only the sources and sections relevant to the assignment, together with the actual code. The links above are a map, not a required reading sequence. Make ordinary engineering decisions directly. Discuss changes to the product or accepted architecture with the engineer before implementing them.

Investigate alternatives where they offer useful possibilities or resolve actual engineering difficulties. Verify the resulting software in the appropriate environment.

Judge contributions by what they accomplish for escorIA.

The following guides describe responsibilities, not separate agents or mandatory stages. Any session can perform the relevant work.

| Responsibility | Guide |
|---|---|
| Project discussion and decisions | [PM peer](workflows/PM-PEER.md) |
| Coordinate an authorized Plan | [Plan coordination](workflows/ORCHESTRATOR.md) |
| Realize an assignment | [Execution](workflows/WORKER.md) |
| Assess necessity and fidelity | [Anti-Drift](workflows/ANTI-DRIFT.md) |
| Assess combined behaviour | [Cohesion](workflows/COHESION.md) |
| Assess defects and maintenance | [Maintenance](workflows/REPOSITORY-MAINTENANCE.md) |
| Academic writing | [LaTeX](workflows/LATEX-EXPERT.md) |

For Stage 2 findings, check existing issues before recording a new one. Keep issue descriptions focused on the observed problem. Coordinate runtime, protocol or database needs with the Core contributor. Ordinary experiments need no Core permission.

## Shared work and publication

- The engineer authorizes the objective. Direct work needs no Plan. A Plan has one branch and PR with its approved outcome, scope, milestones and acceptance. Its working brief is not another specification. Use the current branch and PR, not the original brief revision, to recover active work. Keep the approved PR description fixed except for verified milestone completion and corrections to active references; changes to its agreed content require engineer agreement.
- Perform work directly or delegate bounded contributions within the authorization when useful. Give contributors the necessary sources, revision, outcome and verification; isolate independent concurrent writes. Distinguish self-review from independent review.
- Inspect actual changes and relevant checks. Preserve verified progress, check intervening changes and publish coherent related commits on the authorized branch, preparing them locally where practical. Integrate verified contributions into their authorized integration branch and advance dependent work within the approved objective. The engineer accepts final delivery and decides changes to scope or consequential design. CI changes require authorization.
- GitHub PRs and issues locate work and status. Keep necessary temporary material in scoped `.agents/` folders; handoffs identify evidence and consequential limitations rather than repeating history. If a record is duplicated, misplaced or incomplete, find the underlying commit or run and reconcile it; do not treat imperfect record-keeping as a failed contribution. Remove consumed material when no longer needed for integration or recovery. Incorporate durable accepted knowledge in its owning source; link historical evidence at immutable revisions. Record reusable, evidenced project drift in `.agents/DRIFT.md` without turning every observation into a new rule or task. Keep private conversation logs outside the repository.

These instructions apply to every contributor regardless of provider or available plugin. Repository roles should remain resilient to incomplete compliance with these guidelines.
