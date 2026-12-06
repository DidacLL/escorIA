# escorIA — Development instructions

Start each chat response with `AVE SCVRIA:`; omit it from repository content and Git metadata. Use English for technical work and Catalan for final academic documents.

## Authority and purpose

The engineer defines the product, authorizes work, accepts consequential design decisions and final delivery. Read [NORTHSTAR](NORTHSTAR.md), [PRODUCT](documentation/PRODUCT.md) and [STAGE-1](STAGE-1.md) to understand the purpose and delivery boundary. The accepted specifications govern implementation; the authorized assignment determines which part to deliver.

| Subject | Owning sources |
|---|---|
| System relationships | `documentation/ARCHITECTURE.md` |
| Callable model and Java design | `documentation/design/CALLABLES.md`, `CALLABLES-TECHNICAL.md` |
| Application and technical design | `documentation/design/APPLICATION.md`, `APPLICATION-TECHNICAL.md` |
| Functionality and computation | `documentation/design/INITIAL-REPERTOIRE.md`, `operations/README.md` and owning domain designs |
| Dashboard | `documentation/design/DASHBOARD.md` |
| Technology and verification | `documentation/design/TECHNOLOGY.md`, `READINESS.md` and relevant evidence |
| TFG | `documentation/tex/PAC0/DidacLlorens_TFG_PAC0.tex` and applicable academic requirements |

Use current accepted sources and the actual working revision. Historical records substantiate particular claims; they do not supply current requirements.

## Work

Realize the authorized outcome using the accepted design and ordinary software. Implementation choices concern how to realize the specified behaviour; a design assignment may investigate the engineering decision it was given. A genuine missing or conflicting consequential decision belongs to the engineer. Continue unaffected work.

Before adding or repairing a mechanism, establish the required behaviour it serves and whether it belongs in the assignment. Preserve required functionality and useful evidence. Evaluate actual behaviour and the cost of the solution, not merely successful tests or completion claims.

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

## Shared work and publication

- The engineer authorizes the objective. Direct work needs no Plan. A Plan has one branch and PR with its approved outcome, scope, milestones and acceptance. Use the current branch and PR, not the original brief revision, to recover active work. Keep the approved PR description fixed except for verified milestone completion and corrections to active references; changes to its agreed content require engineer agreement.
- Perform work directly or delegate bounded contributions within the authorization when useful. Give contributors the necessary sources, revision, outcome and verification; isolate independent concurrent writes. Distinguish self-review from independent review.
- Inspect actual changes and relevant checks. Preserve verified progress, check intervening changes and publish coherent related commits on the authorized branch, preparing them locally where practical. Integrate verified contributions into their authorized integration branch and advance dependent work within the approved objective. The engineer accepts final delivery and decides changes to scope or consequential design. CI changes require authorization.
- GitHub PRs and issues locate work and status. Keep necessary temporary material in scoped `.agents/` folders; handoffs identify evidence and consequential limitations rather than repeating history. Remove consumed material when no longer needed for integration or recovery. Incorporate durable accepted knowledge in its owning source; link historical evidence at immutable revisions. Record reusable evidenced drift in `.agents/DRIFT.md`. Keep private conversation logs outside the repository.

These instructions apply to every contributor regardless of provider or available plugin.
