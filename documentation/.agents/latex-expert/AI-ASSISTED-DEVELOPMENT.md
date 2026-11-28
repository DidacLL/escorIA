# AI-assisted development — findings for the TFG

**Academic source notes, 28 November 2026.** This is a retrospective of the development and design of escorIA, not a product specification, agent workflow, new research objective or implementation assignment. It records observations and methodological decisions already made. Use it when preparing the Catalan academic reports, particularly the existing [development-environment report](../../tex/development/InformeEntornDesenvolupament.tex). Its sources are versioned engineering records; the report itself should reflect the evidence available at the time of writing.

## Central insight: system thinking

The engineer identified the common principle behind both the application and its development: **system engineering can compensate for limitations of individual AI models.** This is consistent with the original [PAC0 research framing](../../tex/PAC0/DidacLlorens_TFG_PAC0.tex), which examines the relationship between model capability, system engineering and owner sovereignty.

In the application, the intended contribution comes from composing ordinary software, specific computations, retained information and work performed at suitable times. In development, independent AI sessions are combined with Git, shared decisions, task decomposition, persistent evidence, technical tools and human judgement. The useful unit is the engineered system of collaboration, not an isolated model response. More capable individual models do not remove the need for these relationships.

This is an explanatory parallel, not an equivalence between the application and its development environment. The collaboration harness is external to escorIA; its agents, Plans and GitHub coordination are not runtime components. The primary TFG investigation remains the personal application. The methodological findings arise naturally from developing it, rather than constituting a separate experimental research programme.

## How the method evolved

| Period / evidence | Development observation and response |
|---|---|
| Early design, [original product definition](https://github.com/DidacLL/escorIA/blob/dbe722f1a7ced69a8231bc5a7c6f766d1d583186/documentation/PRODUCT.md) | The engineer used examples to explain a novel product and functional relationships. The 16 situations were explicitly exploratory, not committed features. Such examples were subsequently misread as implementation requirements. The design needed to preserve intention without promoting speculative solutions. |
| [PR #3](https://github.com/DidacLL/escorIA/pull/3), [#5](https://github.com/DidacLL/escorIA/pull/5), [#7](https://github.com/DidacLL/escorIA/pull/7) | Early collaboration mechanisms were established and documented: versioned references and GitHub-backed shared state, distinguish discussion from authorized execution, and separate product design from academic reports. PR #7 established the existing Catalan development report; these notes complement it, not replace it. |
| 8 November, [PR #8](https://github.com/DidacLL/escorIA/pull/8), [#9](https://github.com/DidacLL/escorIA/pull/9) | Both closed without merge. #8 introduced unsupported Operation taxonomies and conflated responsibilities. #9 was rejected because successive revisions continued to depart from accepted intent. Repairing only visible defects risked retaining the assumptions that generated them. Rejected drafts were excluded as specification inputs. |
| 15 November, [PR #10](https://github.com/DidacLL/escorIA/pull/10), [#12](https://github.com/DidacLL/escorIA/pull/12) | Reconciled a source-traced MVP proposal without reusing rejected contents; separated the experimental foundation from subsequent feature selection. These were steps in the evolving design, not the current delivery specification. |
| 15–22 November, [PR #13](https://github.com/DidacLL/escorIA/pull/13) | Consolidated project definitions and collaboration responsibilities. Replaced the previous MVP framing with a bounded Stage 1. Separated working notes, historical material, accepted knowledge and delivery scope. A stakeholder interview captured intent in the engineer's own explanations rather than relying solely on repeated AI-generated specifications. |
| 22–24 November, [PR #15](https://github.com/DidacLL/escorIA/pull/15) | Developed logical and technical architecture, evaluated technology alternatives, selected Java 25/JavaFX with the engineer, and conducted five independent architecture reviews. Three material specification problems were corrected and independently verified; other suggestions were rejected or deferred. |
| 28 November, [PR #17](https://github.com/DidacLL/escorIA/pull/17) | Clarified the engineer's intent and established a context-aware multi-Plan roadmap. The Stage 1 objective became a sufficiently versatile experimental application for immediate Stage 2 development, not a minimal architecture demonstration. Agent-facing wording was corrected to express desired behaviour positively. |
| 28 November, [PR #18](https://github.com/DidacLL/escorIA/pull/18), [#19](https://github.com/DidacLL/escorIA/pull/19) | Created independent functional research and technical feasibility Plans, with eight executable GitHub issues. Remaining Plan briefs preserve future dependencies. This is a deployed coordination arrangement, not yet evidence that all those assignments succeeded. |

PRs #13, #15 and #17 were integrated into `main` on 28 November using merge commits to preserve the development history. #18 and #19 were retargeted to `main` and synchronized without rewriting their commits or changing issue references. The integrated baseline is [`d761cda`](https://github.com/DidacLL/escorIA/commit/d761cda4c97acd81cedcbb0ad9c64d9f1386451c). This made the current knowledge discoverable by a fresh session starting from the default branch.

## Methodological findings

### Context is engineered, not merely accumulated

- **Authority and relevance are distinct.** A detailed AI-generated document, a historical decision, a plausible example and an accepted requirement have different evidential status. Repetition and polish do not establish acceptance. Rejected sources can remain available as history without contaminating current specifications.
- **Progressive disclosure of context.** Shared project direction, product, architecture and scope are concise versioned sources. The roadmap relates independent engineering problems; each Plan and assignment selects the relevant sources and actual revision. Extensive research and alternative proposals remain in scoped working material. Agents obtain deeper evidence when necessary instead of loading the whole history.
- **Synthesis transforms knowledge.** An accepted result captures the selected contribution, contracts, relevant rationale and limitations. It is not a concatenation of research reports or a summary of all previous summaries. Later work can consume the decision and recover evidence on demand.
- **Prompt formulation affects engineering outcomes.** Ambiguous examples and permissive negative framing can be overinterpreted. In the 28 November discussion, saying that hardcoded values or opaque implementations were legitimate risked encouraging hardcoding; saying to avoid hardcoding categorically risked speculative configuration machinery. The clarified formulation was to prefer straightforward owner-editable information and configuration. Similarly, permission for future sophistication risked motivating premature infrastructure; the positive direction became using ordinary programming, runtime and OS facilities to establish the required behaviour. These are observed interpretive risks and engineer corrections, not measured general properties of every model.
- **Requirements should convey intended effects, not the history of misunderstandings.** The product corpus contains current accepted definitions; historical drift records support diagnosis when needed. A fresh worker should not need a full conversation or an exhaustive blacklist of past mistakes.

Evidence: [DRIFT.md](../../../.agents/DRIFT.md), [NORTHSTAR.md](../../../NORTHSTAR.md), [decision record](../../../.agents/pm-peer/stage1/DECISIONS.md), [PR #17](https://github.com/DidacLL/escorIA/pull/17). The current definitions supersede earlier examples.

### The repository is the shared state of collaboration

Git and GitHub are ordinary software mechanisms used to extend what independent AI sessions can accomplish together: persistent knowledge, identifiable revisions, assignments, dependency information, reproducible changes, verification records and integration. They do not depend on conversational memory or a particular provider's proprietary agent identity.

Roles are replaceable responsibilities, not persistent agents: PM peer for project discussion and decisions, orchestrator for coordinating a specific Plan, worker for bounded execution, maintenance for evidence-based independent assessment, LaTeX expert for academic writing and verification. The engineer launches the sessions and retains authority over scope, substantive design decisions and integration. Ordinary engineering choices are delegated within scope, avoiding needless supervision.

The unit of coordination is one Plan PR and branch; bounded assignments can be represented as GitHub issues. Compatible work proceeds independently with disjoint contribution scopes; dependent results are sequenced. Handoffs point to actual commits, checks, decisions and blockers, without repeating the repository or requiring perfect note formats. An orchestrator recovers the actual changes and prepares subsequent assignments rather than trusting a completion claim.

The resulting method is provider-independent by design: a short instruction identifying a Plan or issue can reconstruct the relevant task from the repository. This requires actual repository access and suitable tools. It does not imply continuous autonomous agents, direct inter-agent communication, or proven interoperability with every model or provider.

Evidence: [AGENTS.md](../../../AGENTS.md), [PM peer](../../../workflows/PM-PEER.md), [orchestrator](../../../workflows/ORCHESTRATOR.md), [worker](../../../workflows/WORKER.md), [maintenance](../../../workflows/REPOSITORY-MAINTENANCE.md), [PR #13](https://github.com/DidacLL/escorIA/pull/13), [PR #17](https://github.com/DidacLL/escorIA/pull/17).

### Task decomposition and capability-aware execution

The 28 November roadmap separates functional repertoire, technical feasibility, Operation detailed design, dashboard functional design and integrated SDD. Each consumes appropriate accepted outputs rather than all prior investigations. It retains parallel research perspectives, independent proposals and comparative synthesis; it avoids committing to detailed assignments before their inputs exist.

A key distinction is between the computational capability of an AI and its execution environment. The initial assignments were explicitly classified:

| Environment | Actual dispatched assignments |
|---|---|
| GitHub and technical research, no shell | [#20](https://github.com/DidacLL/escorIA/issues/20) classical computation, [#21](https://github.com/DidacLL/escorIA/issues/21) specialized neural computation, [#22](https://github.com/DidacLL/escorIA/issues/22) local generative computation, [#23](https://github.com/DidacLL/escorIA/issues/23) computer functionality. |
| Java 25 shell | [#24](https://github.com/DidacLL/escorIA/issues/24) typed callable model and Routine composition; [#26](https://github.com/DidacLL/escorIA/issues/26) independent processes, IPC and waiting calls. |
| Windows shell / interactive Windows desktop | [#25](https://github.com/DidacLL/escorIA/issues/25) packaged Routine compilation/loading; [#27](https://github.com/DidacLL/escorIA/issues/27) actual JavaFX desktop behaviour. |

Task-specific permissions, tools, hardware, dependencies and verification determine which session is appropriate. The method exploits AI for investigation, architectural reasoning, technical design, implementation and criticism, not only code generation. The intended benefit is to let the engineer initiate bounded sessions by reference and intervene at consequential decisions instead of repeatedly reconstructing their context. The assignments above establish the mechanism; their eventual results must be checked before claiming the intended benefit.

Evidence: [roadmap](../../../.agents/pm-peer/stage1/ROADMAP.md), [functional repertoire brief](../../../.agents/orchestrator/functional-repertoire/BRIEF.md), [technical feasibility brief](../../../.agents/orchestrator/technical-feasibility/BRIEF.md), [PR #18](https://github.com/DidacLL/escorIA/pull/18), [PR #19](https://github.com/DidacLL/escorIA/pull/19).

## Concrete case: independent architecture review (PR #15)

The project informally called this approach MoE. Academically, it is an application-level ensemble of specialized AI reviewers with independent reports and an integrating judgement; it is not the neural-network mixture-of-experts architecture.

Five independent reports examined product fidelity, callable design, application design, maintainability and a contrarian perspective against revision `69841fc`. Reports were inputs, not authority. The integrating session tested findings against the accepted definitions and actual specifications, distinguished defects from unverified assumptions, and identified the smallest justified corrections. The contrarian perspective was valuable both for identifying overengineering and for contesting unsupported objections.

| Confirmed problem | Accepted correction |
|---|---|
| Owner-input shortcut bypassed the separately observable Operation boundary. | Keep the core delivery dependency inside the owner-input Operation; Routines call that Operation. |
| Routine editing implied an unnecessarily elaborate live activation and revision lifecycle. | Separate saved source from callable class activation; permit one adequate reload or restart strategy without requiring hot replacement. |
| Startup fallback conflated absent/stale core with live incompatible core. | Distinguish the cases; present a diagnostic and ordinary stop/restart path instead of launching a competing core. |

Three confirmed corrections were implemented in the specifications in [`cc9038d`](https://github.com/DidacLL/escorIA/commit/cc9038d78e30f4738a0c2b9f5c6b353104437205) and independently checked. One integrated-use verification example was added without selecting a new product feature. Generic type-erasure machinery was deferred; cross-thread attribution remained a verification matter; universal replayable observation history was not required. The review retained the architecture and selected stack.

Primary evidence: [audit folder with five reports and verdict](../../../.agents/maintenance/pr15-audit/), [final verdict and correction verification](../../../.agents/maintenance/pr15-audit/VERDICT.md), [document CI run](https://github.com/DidacLL/escorIA/actions/runs/45299026502), [merged PR #15](https://github.com/DidacLL/escorIA/pull/15). The finding count is specific to this audit, not a statistically validated success rate. CI verified configured documentation checks, not packaged application behaviour. The audit established design coherence and feasibility with outstanding proofs, not a working application.

## Evidence and limits for academic writing

The project history documents concrete failures, corrections, governance decisions, design outputs and a functioning GitHub-mediated coordination process. The audit illustrates the benefit of independent perspectives plus evidence-based adjudication; its value includes declining unsupported changes, not just discovering problems. Design is part of development: the time spent discovering and resolving incorrect assumptions contributed to defining an implementable application rather than merely producing documents.

The work also shows limits: models can repeatedly amplify errors in shared context, invent requirements from examples, produce plausible but untested assertions, or mistake review suggestions for accepted decisions. Human judgement, source separation and engineering verification remain essential. Model diversity does not establish correctness by itself. Neither a merged PR nor a document build proves runtime behaviour.

At this cutoff, no controlled comparison of development productivity, token efficiency, cost, intervention rate or model superiority has been performed. Do not invent numerical improvements or imply that the newly dispatched Plans are complete. Existing commits, closed/rejected PRs, audit reports, issue results and actual checks supply evidence for the final reports as development advances. No new measurement protocol, separate literature study or research workstream is established by this note.

For later Catalan writing, retain the established development-environment report and incorporate these findings where appropriate to the assignment. The central synthesis is system thinking applied to both the software being developed and the engineering process used to develop it, while keeping their architectures, purposes and evidence distinct.
