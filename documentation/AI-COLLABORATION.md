# AI-assisted development collaboration

One engineer develops and maintains escorIA using independent AI sessions, potentially across providers. Git and GitHub provide shared versioned sources, assignments, changes and evidence. The engineer defines product scope, accepts consequential design decisions and final delivery. These collaboration facilities are external to escorIA.

[AGENTS.md](../AGENTS.md) is the common entry point. The [role workflows](../workflows/) are the operational instructions. This document explains the current collaboration environment and its use.

## Responsibilities and authority

| Responsibility | Purpose |
|---|---|
| PM peer | Product orientation and consequential decisions with the engineer |
| Orchestrator | Coordinate the realization of an authorized Plan |
| Worker | Realize a bounded contribution using accepted contracts and ordinary implementation choices |
| Cohesion | Verify shared contracts and combined owner behaviour |
| Anti-Drift | Assess necessity and fidelity within the authorized contribution |
| Repository maintenance | Identify evidenced defects, regressions, maintainability issues and consumed working material |
| LaTeX expert | Catalan academic writing and P3CTeX verification |

Responsibilities are performed by sessions or delegated specialists. The engineer can authorize direct bounded work or coordinated Plans. A Plan's PR contains its approved outcome, scope, milestones and acceptance criteria; its branch contains the actual contributions. An assignment can be communicated through a GitHub issue or focused instructions, identifying the relevant revision, outcome and scope.

## Shared context

~~~mermaid
flowchart TB
    Eng["Engineer"]
    Sources["Accepted product and engineering sources"]
    Plan["Authorized Plan PR and branch"]
    Worker["Contributing session"]
    Orchestrator["Coordinating session"]
    Review["Applicable specialist review"]
    Evidence["Actual commits and verification"]
    Eng -->|"accepts decisions"| Sources
    Eng -->|"authorizes objective"| Plan
    Sources --> Worker
    Sources --> Orchestrator
    Plan --> Orchestrator
    Orchestrator -->|"bounded assignment"| Worker
    Worker --> Evidence
    Evidence --> Orchestrator
    Sources --> Review
    Evidence --> Review
    Review -->|"supported findings"| Orchestrator
    Orchestrator -->|"integrated result"| Eng
~~~

This view represents the information relationships during coordinated work. The engineer can also assign work directly. Git identifies the working revision and preserves the actual changes. GitHub provides shared status, assignments and access to the relevant evidence. A handoff locates the actual contribution, checks and consequential limitations. Verified intermediate contributions are integrated within the authorized objective. The engineer accepts final delivery.

A session reads the applicable accepted sources and retrieves further context when needed. The repository instructions are complete for any contributor. escorIAdev is an optional aid to adherence to those instructions; it is not part of the development method.

## Coordinated contribution

~~~mermaid
sequenceDiagram
    actor E as Engineer
    participant O as Orchestrator
    participant G as Repository
    participant W as Worker
    participant R as Applicable reviewer
    E->>O: Execute authorized Plan
    O->>G: Inspect Plan, revision, accepted sources and checks
    O->>W: Assign bounded contribution with applicable context
    W->>G: Obtain assigned revision and sources
    W->>W: Realize and verify contribution
    W->>G: Publish coherent changes and evidence
    W-->>O: Identify contribution and verification
    O->>G: Inspect actual changes and checks
    opt Additional review is useful
        O->>R: Focused review of actual contribution
        R->>G: Inspect relevant sources, changes and evidence
        R-->>O: Supported findings
        O->>O: Reconcile findings and resolve in-scope deficiencies
    end
    O->>G: Integrate verified contribution within authorized scope
    O-->>E: Report progress and consequential limitations
~~~

This is a view of the [orchestrator responsibility](../workflows/ORCHESTRATOR.md). It is not a mandatory review sequence or number of sessions. Compatible independent contributions can proceed concurrently with isolated writes; dependent work consumes the necessary actual outputs. A session performs work directly where practical and delegates only when useful. Verification distinguishes direct self-review from independent review.

## Capability-aware execution and continuity

The development environment includes repository access, technical research, local shell and compiler access, and interactive target-platform verification. The engineer selects an environment appropriate to the work. Repository-connected sessions can inspect specifications and changes and prepare contributions. Local execution is needed for evidence that depends on the compiler, native libraries or filesystem. Windows desktop and installed application behaviour are checked in the relevant target environment. The [technical development environment](DEVELOPMENT-ENVIRONMENT.md) describes the actual reference toolchain and proofs.

The accepted specifications and actual revisions provide continuity between sessions. Necessary working material is scoped separately from accepted definitions. Durable accepted results are incorporated into their owning source, and consumed working material without continuing use is removed. Reproduction references identify the actual executed evidence.

## Review and limitations

Cohesion evaluates combined behaviour and shared contracts. Anti-Drift assesses whether the proposed contribution serves established needs and whether its mechanisms are proportionate. Maintenance checks actual defects and regressions. Reviewers ground findings in the relevant accepted design and actual changes or evidence; consequential decisions remain with the engineer.

Available tools, permissions and execution environments determine the work a session can actually perform. The approach is intended to reduce repeated context and manual coordination. Its effectiveness requires evidence from development; no quantified productivity, cost, context-saving or model superiority claim follows from the collaboration arrangement itself.
