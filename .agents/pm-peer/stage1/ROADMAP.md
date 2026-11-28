# Stage 1 — design effort

**Outcome:** an implementable Stage 1 design with a useful experimental repertoire, ready for Stage 2 after implementation. The design contains enough knowledge to derive architecture, UML, sequence diagrams and a manual; producing those artifacts is not the objective.

**Basis:** [AGENTS](../../../AGENTS.md), [NORTHSTAR](../../../NORTHSTAR.md), [STAGE-1](../../../STAGE-1.md), [PRODUCT](../../../documentation/PRODUCT.md), [ARCHITECTURE](../../../documentation/ARCHITECTURE.md), [engineer decisions](DECISIONS.md). Architecture Plans [#13](https://github.com/DidacLL/escorIA/pull/13) and [#15](https://github.com/DidacLL/escorIA/pull/15) and design preparation [#17](https://github.com/DidacLL/escorIA/pull/17) are integrated. The [callable](../../../documentation/design/CALLABLES.md) and [application](../../../documentation/design/APPLICATION.md) models, their [callable](../../../documentation/design/CALLABLES-TECHNICAL.md) and [application](../../../documentation/design/APPLICATION-TECHNICAL.md) technical designs, [selected technology](../../../documentation/design/TECHNOLOGY.md#11-final-technology-selection--accepted) and [readiness checks](../../../documentation/design/READINESS.md) provide the design basis.

## Plan relationships

| Plan | Inputs | Outcome | Environment |
|---|---|---|---|
| [Functional repertoire](../../orchestrator/functional-repertoire/BRIEF.md) | Shared basis | Integrated [#18](https://github.com/DidacLL/escorIA/pull/18): initial selection and rationale, consolidated with #33 | Research + GitHub |
| [Technical feasibility](../../orchestrator/technical-feasibility/BRIEF.md) | Existing technical design | Integrated [#19](https://github.com/DidacLL/escorIA/pull/19): [isolated proof evidence and bounded design implications](https://github.com/DidacLL/escorIA/pull/19#issuecomment-7241719962) | Shell; Windows for target-specific proofs |
| [Computational discovery](../../orchestrator/computational-discovery/BRIEF.md) | Shared purpose and technical context; #18 for subsequent comparison | Integrated [#33](https://github.com/DidacLL/escorIA/pull/33): source-led discovery and consolidated [accepted initial repertoire](../../../documentation/design/INITIAL-REPERTOIRE.md) | Research + GitHub; shell for necessary experiments |
| [Operation detailed design](../../orchestrator/operation-design/BRIEF.md) | [Accepted repertoire](../../../documentation/design/INITIAL-REPERTOIRE.md); relevant #19 proofs | Integrated [#38](https://github.com/DidacLL/escorIA/pull/38): concrete contracts, techniques and integration details | GitHub; shell for necessary experiments |
| [Dashboard design](../../orchestrator/dashboard-design/BRIEF.md) | Accepted product direction, callable and application designs, selected Operations | Complete functional GUI design, modular presentation and concrete data/IPC paths ([#50](https://github.com/DidacLL/escorIA/pull/50)) | GitHub + research; shell for necessary proofs, Windows for actual desktop checks |
| [Integrated SDD](../../orchestrator/stage1-sdd/BRIEF.md) | Accepted preceding results | Coherent design, independent audit and engineer acceptance | GitHub; shell where verification demands |

Functional repertoire and technical feasibility proceeded independently from the prepared basis. Computational discovery complemented repertoire research, comparing its findings with #18 after independent discovery. Later Plans consume accepted outcomes, not all preceding reports. A dependency may be satisfied for a bounded investigation before the corresponding Plan finishes. Use one PR per Plan, the existing workflows, and scoped working folders. Activate subsequent Plans when their inputs are ready; reconcile bases with actual accepted commits. Do not merge on behalf of the engineer.

## Remaining design effort

The engineer approved two remaining Plans. Activate dashboard design on `plan/stage1-dashboard-design` from the integrated preparation; then integrated SDD on `plan/stage1-sdd` from the accepted dashboard result. The respective briefs contain the approved PR wording. Link actual PRs when created. The dashboard brief identifies independent investigations, synthesis and candidate proofs; the SDD brief retains the independent review arrangement. Implementation decomposition follows the accepted SDD, rather than a speculative module layout.

## Continuation

For project coordination: "Continue escorIA Stage 1 preparation." Read this roadmap and current GitHub PRs/issues, locate the next ready Plan or decision, and provide launch references and required environment. The engineer starts sessions. For Plan coordination: "Resume escorIA Plan PR #N." For a worker: "Execute escorIA issue #N." Each assignment identifies its branch, starting revision where relevant, task-specific sources, outcome, contribution scope and required environment. Orchestrators inspect actual results, integrate and dispatch subsequent work under the existing Plan. Preserve substantial intermediate evidence in role/Plan folders; selected conclusions belong in the relevant design documents. Avoid recap of historical debates or copying research into downstream context.

Use GitHub as status authority; the roadmap describes relationships, not live issue status. A new session should recover context from the repository alone. Distinguish GitHub/research-only work from shell work and Windows-specific work in the launch instructions. 
