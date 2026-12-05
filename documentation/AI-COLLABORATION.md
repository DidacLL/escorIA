# AI-assisted development collaboration

This document describes the actual collaboration environment used to engineer escorIA. It is separate from the software architecture and the [engineering methodology](DEVELOPMENT-METHODOLOGY.md). [AGENTS.md](../AGENTS.md) and [workflows](../workflows/) are the operational instructions; this is their design rationale and explanation, not another agent instruction set.

## Shared state and authority

The collaboration environment has one engineer, replaceable AI sessions, Git working copies, GitHub branches/PRs/issues and the evidence produced by development tools. It has no resident agent service within escorIA. Different providers can contribute when they have suitable repository access and execution capability. A session's conversational memory is neither the authoritative product specification nor durable integration state. The development environment uses Git and GitHub to extend individual session capabilities through shared knowledge, identifiable revisions, reproducible changes, evidence and integration. This is the engineering parallel to escorIA's product research: useful system-level behavior need not depend on a single model accomplishing every task. The [development methodology](DEVELOPMENT-METHODOLOGY.md) records the empirical limits of this comparison.

~~~mermaid
flowchart TB
    Eng["Engineer<br/>Product intent, scope, acceptance and integration"]
    Peer["PM peer session"]
    Orch["Plan orchestration session"]
    W1["Bounded worker session"]
    W2["Independent worker session"]
    Rev["Targeted review session"]
    subgraph Git["Git / GitHub"]
        Base["Accepted sources and identifiable revision"]
        Plan["Plan PR and branch<br/>Objective, scope, milestones, acceptance"]
        Issue["Bounded assignment / handoff"]
        Commit["Actual commits and evidence"]
        Merge["Engineer-accepted integration"]
    end
    subgraph Envs["Execution environments"]
        Chat["Repository access / technical research"]
        Shell["Local shell and compiler"]
        Win["Interactive Windows / installed verification"]
    end
    Eng <--> Peer
    Eng -->|"authorizes objective and scope"| Plan
    Base --> Peer
    Base --> Orch
    Plan --> Orch
    Orch --> Issue
    Issue --> W1
    Issue --> W2
    Base --> W1
    Base --> W2
    W1 --> Chat
    W1 --> Shell
    W2 --> Win
    W1 --> Commit
    W2 --> Commit
    Commit --> Rev
    Base --> Rev
    Rev --> Orch
    Orch --> Eng
    Eng --> Merge
    Commit --> Merge
    Merge -->|"accepted changes become current"| Base
~~~

This is a description of information and authority flows. The engineer accepts consequential decisions and integration; a peer or worker proposal is not an authoritative source simply because it has been published. It does not imply autonomous scheduling, persistent agent identities, direct inter-agent networking or simultaneous access by every session to all environments. Sessions can be launched directly by the engineer or delegated by an authorized orchestrator where their host supports it. The repository is the shared reference across sessions.

| Source | Role |
|---|---|
| Accepted product/technical sources | Authoritative requirements and contracts at the specified revision |
| Plan PR and branch | Coordinated outcome, scope, major milestones and integration candidate |
| GitHub issue or focused assignment | A concrete bounded contribution, relevant sources, output and checks |
| Commit/diff | Actual change, not a completion claim |
| Tool output, fixture, report and immutable revision | Evidence of the executed check and its limits |
| Handoff | Locates result, revision, checks and consequential blockers; not a new specification |
| Historical/working material | Research alternatives, past decisions, intermediate contributions and context for resolving disputes |

When a decision is accepted, the useful engineering knowledge belongs in its owning source. A historical document can remain accessible at its immutable revision without being read as an active specification. This distinguishes authority and relevance from mere availability of a large amount of text.

## Responsibilities and tooling

| Responsibility | Purpose and boundary |
|---|---|
| PM peer | Discuss product direction, decisions and project status; no automatic execution authority. |
| Orchestrator | Coordinate the integrated result of one authorized Plan; reconcile dependencies and actual contributions. |
| Worker | Deliver a bounded implementation, design, experiment or documentation contribution. |
| Cohesion | Trace actual owner journeys and shared contracts through combined contributions. |
| Anti-Drift | Evaluate whether mechanisms and obligations are justified by actual product needs. |
| Repository maintenance | Check real defects, regressions, maintainability and obsolete working material against evidence. |
| LaTeX expert | Prepare and verify Catalan academic material against the actual evidence and P3CTeX environment. |

escorIAdev exposes the seven responsibilities as discoverable OpenAI skills. Each short entry point selects the corresponding repository guide at the working revision rather than embedding a duplicate, potentially outdated design. Repository-only sessions can work from AGENTS and workflows without the plugin. This follows progressive disclosure: obtain the relevant owning specifications and deeper evidence when needed rather than loading all historic research into every session. See the [provider guidance on skills and prompts](https://developers.openai.com/blog/rethinking-skills-and-prompts-for-gpt-6-astra) and [skill construction](https://developers.openai.com/plugins/build/skills). Provider-specific delegation and tools are capabilities of the development host, not product dependencies.

## Contribution and integration

~~~mermaid
sequenceDiagram
    actor E as Engineer
    participant P as PM peer
    participant G as GitHub
    participant O as Orchestrator
    participant W as Worker
    participant R as Reviewer
    E->>P: Discuss desired result and consequential decisions
    P-->>E: Grounded proposal
    E->>G: Authorize Plan with objective and acceptance
    E->>O: Execute authorized Plan
    O->>G: Read Plan, actual revision and owning specifications
    O->>W: Bounded outcome and applicable sources
    W->>G: Recover assigned revision and relevant evidence
    W->>W: Realize and verify contribution in suitable environment
    W->>G: Publish coherent change and relevant evidence
    W-->>O: Handoff to actual commit and checks
    O->>G: Inspect actual changes and compatibility
    opt Material independent review useful
        O->>R: Focused review at identified revision
        R->>G: Inspect applicable sources and evidence
        R-->>O: Supported findings and uncertainty
        O->>W: Resolve in-scope confirmed issue if needed
    end
    O-->>E: Integrated result and evidence
    E->>G: Accept/merge, or request bounded correction
~~~

The sequence describes a coordinated Plan, not a mandatory number of sessions or review rounds. For a direct authorized task, the engineer can launch a single appropriate session. Disjoint writes can proceed in isolated working copies when their contracts and dependencies agree; dependent work consumes the actual accepted artifact. Read the actual diff and tests, not only the handoff. If local verification or delegation is unavailable, the evidence limits matter. The engineer need not launch every in-scope specialist review; they retain scope and integration authority.

## Designing the context and investigative question

The [historical decision record](https://github.com/DidacLL/escorIA/blob/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/pm-peer/stage1/DECISIONS.md) and [harness investigation](https://github.com/DidacLL/escorIA/blob/e9a98fbab5e23c0a4389827b57937b9dd4e7f1fe/.agents/orchestrator/stage1-redirection/HARNESS.md) establish an important distinction: independent write scopes and independent reasoning starting points are not the same. A worker asked to implement an already accepted contract should use that contract. An investigator asked to discover alternative techniques should not be required to take a speculative catalogue as its premise. A reviewer asked to verify an existing mechanism should distinguish correctness within it from the separate question of whether the mechanism is needed.

This was observed in the comparison between [#18](https://github.com/DidacLL/escorIA/pull/18) and [#33](https://github.com/DidacLL/escorIA/pull/33): independent reports using a common candidate starting point gave useful but correlated discovery; a source-led complementary investigation broadened the selected repertoire. In [#57](https://github.com/DidacLL/escorIA/pull/57), accepted intermediate representation choices became downstream requirements and technically coherent implementation obligations. Correcting only visible downstream issues would have preserved the speculative premise. The engineer's correction changed the originating engineering question.

The collaboration method therefore relies on contextual authority, problem-specific decomposition, useful synthesis and evidence-based judgement. More warnings or compulsory reading alone cannot demonstrate that a design is sound. The engineer's [#17 decisions](https://github.com/DidacLL/escorIA/blob/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/pm-peer/stage1/DECISIONS.md) also illustrate the importance of wording: a categorical ban on hardcoding could invite a speculative configuration system, while unrestricted permission could invite hardcoded owner information. The accepted direction prefers straightforward owner-editable information and configuration. Similarly, ordinary programming, runtime and OS facilities establish execution behavior without an invented activation mechanism. These are concrete project corrections, not measured general properties of every model. Positive product intent and concrete accepted constraints are preferable to an exhaustive list of earlier errors. The [historical drift record](../.agents/DRIFT.md) is a source of examples, not an automatic defect checklist.

## Capability-aware execution and continuity

The actual assignments in [#19](https://github.com/DidacLL/escorIA/pull/19) distinguished repository/technical research, Java shell and interactive target-platform verification. For example, [#24](https://github.com/DidacLL/escorIA/issues/24) required a Java callable proof, [#26](https://github.com/DidacLL/escorIA/issues/26) independent processes and IPC, [#25](https://github.com/DidacLL/escorIA/issues/25) packaged compiler and [#27](https://github.com/DidacLL/escorIA/issues/27) actual JavaFX desktop behavior. Provider capability, permissions, OS, toolchain, hardware and availability determine the execution environment; model quality alone does not establish the ability to verify a claim.

The [28 November academic source notes](.agents/latex-expert/AI-ASSISTED-DEVELOPMENT.md#incidents-responses-and-observed-outcomes) record a local Codex usage interruption during the #38 design work, illustrating the distinction between versioned knowledge and unpublished evidence. Independent repository review and coordination could continue, but unpublished local runs could not be treated as observed results until recovered and published. A long peer conversation may also contain tacit understanding beyond repository state; concise handoff and source inspection support continuity, but the next session's actual performance is the evidence of successful recovery. The [#18 assignments](https://github.com/DidacLL/escorIA/pull/18) used repository/technical-research sessions for classical, neural, generative and computer-functionality research ([#20](https://github.com/DidacLL/escorIA/issues/20)–[#23](https://github.com/DidacLL/escorIA/issues/23)); #19 separately required executable Java and Windows desktop environments. This decomposition was tied to the actual question and needed tools, not fixed agent identities.

## Limits and ongoing evaluation

The process has demonstrated useful contributions, technical proofs, design corrections and cross-session integration, as well as recurrent scope drift and context problems. The more recent cohesion and anti-drift responsibilities address different failure modes; they are not mandatory administrative gates. The intended benefit of concise skill entry points and authorized delegation is lower repeated context and intervention, but no controlled productivity, cost, context-saving or model superiority measurements have been established. The actual history and limitations belong in engineering and academic accounts; product runtime behavior is verified separately.
