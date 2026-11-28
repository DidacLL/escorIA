# Stage 1 — design effort

**Outcome:** an implementable Stage 1 design with a useful experimental repertoire, ready for Stage 2 after implementation. The design contains enough knowledge to derive architecture, UML, sequence diagrams and a manual; producing those artifacts is not the objective.

**Basis:** [AGENTS](../../../AGENTS.md), [NORTHSTAR](../../../NORTHSTAR.md), [STAGE-1](../../../STAGE-1.md), [PRODUCT](../../../documentation/PRODUCT.md), [ARCHITECTURE](../../../documentation/ARCHITECTURE.md), [engineer decisions](DECISIONS.md). Architecture Plans [#13](https://github.com/DidacLL/escorIA/pull/13) and [#15](https://github.com/DidacLL/escorIA/pull/15) provide the current design basis. Their integration remains the engineer's decision.

## Plan relationships

| Plan | Inputs | Outcome | Environment |
|---|---|---|---|
| [Functional repertoire](../../orchestrator/functional-repertoire/BRIEF.md) | Shared basis | Accepted initial Operations and plausible implementations | Research + GitHub |
| [Technical feasibility](../../orchestrator/technical-feasibility/BRIEF.md) | Existing technical design | Targeted proof results and bounded design implications | Shell; Windows for target-specific proofs |
| [Operation detailed design](../../orchestrator/operation-design/BRIEF.md) | Accepted repertoire; relevant proofs | Concrete contracts, techniques and integration details | GitHub; shell for necessary experiments |
| [Dashboard functional design](../../orchestrator/dashboard-design/BRIEF.md) | Callable design and selected Operations | Functional owner interactions and concrete data/IPC paths | GitHub; shell for necessary proofs |
| [Integrated SDD](../../orchestrator/stage1-sdd/BRIEF.md) | Accepted preceding results | Coherent design, independent audit and engineer acceptance | GitHub; shell where verification demands |

The first two Plans can proceed independently from this prepared basis. Later Plans consume accepted outcomes, not all preceding reports. A dependency may be satisfied for a bounded investigation before the corresponding Plan finishes. Use one PR per Plan, the existing workflows, and scoped working folders. Activate subsequent Plans when their inputs are ready; reconcile bases with actual accepted commits. Do not merge on behalf of the engineer.

## Continuation

For project coordination: "Continue escorIA Stage 1 preparation." Read this roadmap and current GitHub PRs/issues, locate the next ready Plan or decision, and provide launch references and required environment. The engineer starts sessions. For Plan coordination: "Resume escorIA Plan PR #N." For a worker: "Execute escorIA issue #N." Each assignment identifies its branch, starting revision where relevant, task-specific sources, outcome, contribution scope and required environment. Orchestrators inspect actual results, integrate and dispatch subsequent work under the existing Plan. Preserve substantial intermediate evidence in role/Plan folders; selected conclusions belong in the relevant design documents. Avoid recap of historical debates or copying research into downstream context.

Use GitHub as status authority; the roadmap describes relationships, not live issue status. A new session should recover context from the repository alone. Distinguish GitHub/research-only work from shell work and Windows-specific work in the launch instructions. 
