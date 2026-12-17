> **Historical branch — not an active development baseline.** The material below belongs to withdrawn or completed work. Preserve it as evidence, not current instructions. Start from the [current repository baseline](https://github.com/DidacLL/escorIA/tree/main) and the open Plans [#111](https://github.com/DidacLL/escorIA/pull/111) / [#112](https://github.com/DidacLL/escorIA/pull/112). The original historical tree is preserved at [`4177e6a`](https://github.com/DidacLL/escorIA/tree/4177e6a9ee3dc7c57e3387435792d21028f3e26d).

# escorIA — Development instructions

Start each chat response with `AVE SCVRIA:`; omit it from repository content and Git metadata. Use English for technical work and Catalan for final academic documents.

## Authority and purpose

The engineer defines the product, authorizes work, accepts consequential design decisions and final delivery. Read [NORTHSTAR](NORTHSTAR.md), [PRODUCT](documentation/PRODUCT.md) and [STAGE-1](STAGE-1.md) to understand the purpose and delivery boundary. Apply the owner-sovereignty execution model throughout implementation and verification: use the owner's ordinary environment and existing OS permissions, without additional restrictions, approval gates, guardrails or isolation. Correct inherited contradictions at their source rather than solving the problems they create. The accepted specifications govern implementation; the authorized assignment determines which part to deliver. A task assignment narrows the work, not the product. Examples and verification fixtures illustrate functionality; they do not define its scope or limit its design. Distinguish the functional contribution, its contract, the computational method realizing it and the resources used by that method. The same model can support distinct methods; a model choice or familiar AI-service interface does not settle the implementation.

| Subject | Owning sources |
|---|---|
| System relationships | `documentation/ARCHITECTURE.md` |
| Callable model and Java design | `documentation/design/CALLABLES.md`, `documentation/design/CALLABLES-TECHNICAL.md` |
| Application and technical design | `documentation/design/APPLICATION.md`, `documentation/design/APPLICATION-TECHNICAL.md` |
| Functionality and computation | `documentation/design/INITIAL-REPERTOIRE.md`, `documentation/design/operations/README.md` and owning domain designs |
| Dashboard | `documentation/design/DASHBOARD.md` |
| Technology and verification | `documentation/design/TECHNOLOGY.md`, `documentation/design/READINESS.md` and relevant evidence |
| TFG | `documentation/tex/PAC0/DidacLlorens_TFG_PAC0.tex` and applicable academic requirements |

Use current accepted sources and the actual working revision. Consult only the workflow and sources needed for the current responsibility; retrieve further context as the work requires. Historical records substantiate particular claims; they do not supply current requirements.

## Work

Realize the authorized outcome using the accepted design and ordinary software. Implementation choices concern how to realize the specified behaviour; a design assignment may investigate the engineering decision it was given. A genuine missing or conflicting consequential decision belongs to the engineer. Continue unaffected work.

Before adding or repairing a mechanism, establish the required behaviour it serves and whether it belongs in the assignment. Preserve required functionality and useful evidence. Evaluate actual behaviour and the cost of the solution, not merely successful tests or completion claims. Evaluate work by its contribution to escorIA's useful behaviour, not its technical novelty, complexity or compliance with an assignment alone.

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

- The engineer authorizes the objective. Direct work needs no Plan. A Plan has one branch and PR with its approved outcome, scope, milestones and acceptance. Its working brief is not another specification. Use the current branch and PR, not the original brief revision, to recover active work. Keep the approved PR description fixed except for verified milestone completion and corrections to active references; changes to its agreed content require engineer agreement.
- Perform work directly or delegate bounded contributions within the authorization when useful. Give contributors the necessary sources, revision, outcome and verification; isolate independent concurrent writes. Distinguish self-review from independent review.
- Inspect actual changes and relevant checks. Preserve verified progress, check intervening changes and publish coherent related commits on the authorized branch, preparing them locally where practical. Integrate verified contributions into their authorized integration branch and advance dependent work within the approved objective. The engineer accepts final delivery and decides changes to scope or consequential design. CI changes require authorization.
- GitHub PRs and issues locate work and status. Keep necessary temporary material in scoped `.agents/` folders; handoffs identify evidence and consequential limitations rather than repeating history. If a record is duplicated, misplaced or incomplete, find the underlying commit or run and reconcile it; do not treat imperfect record-keeping as a failed contribution. Remove consumed material when no longer needed for integration or recovery. Incorporate durable accepted knowledge in its owning source; link historical evidence at immutable revisions. Record reusable, evidenced project drift in `.agents/DRIFT.md` without turning every observation into a new rule or task. Keep private conversation logs outside the repository.

These instructions apply to every contributor regardless of provider or available plugin. Repository roles should remain resilient to incomplete compliance with these guidelines.
