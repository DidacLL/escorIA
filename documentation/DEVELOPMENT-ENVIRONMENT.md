# AI-assisted development and collaboration environment

This document describes the **existing development collaboration environment** used to build escorIA. Its AI collaborators and coordination mechanisms are **not components of the escorIA product runtime**.

## 1. Motivation

escorIA is developed by one engineer with AI assistance for analysis, architecture, programming, review and documentation. Independent conversations can contribute bounded work, but each has its own context; decisions do not automatically propagate and generated reports may contain mistakes or unverified completion claims.

Depending exclusively on conversational history would make project continuity fragile. Building a separate agent-coordination framework would divert resources from the product. Instead, the environment reuses GitHub, versioned project instructions and reference documents.

## 2. Goals and design criteria

The environment should support contributions from independent AI collaborators while keeping decisions and final acceptance with the engineer.

- **Recoverable shared state:** essential work context exists outside the conversation that created it.
- **Explicit authority:** the engineer determines scope, accepts decisions and validates integrated outcomes.
- **Delegable execution:** bounded assignments can be completed independently without constant supervision.
- **Evidence-based verification:** claims are checked against actual files, changes and tests.
- **Proportional context:** collaborators read relevant instructions and files rather than loading the entire project.
- **Minimal infrastructure:** rely on existing development mechanisms instead of introducing bespoke coordinating services.

These are **development-harness properties**, not functional requirements for escorIA.

## 3. Implemented collaboration structure

Independent AI conversations operate against a GitHub repository containing recoverable shared state, versioned instructions and reference documents. Coordination is a role undertaken by a conversation, **not a permanently running software process**.

### 3.1. Interaction and work

The engineer uses conversations to discuss designs, authorize direct execution or coordinate delegated work. Conversations do not automatically share history or internal model state. Continuity depends on repository evidence and explicit handoffs.

### 3.2. Project context

| Source | Purpose |
|---|---|
| `AGENTS.md` | General instructions for AI collaborators |
| `NORTHSTAR.md` | Decision compass; not a replacement for technical definitions |
| `documentation/PRODUCT.md` | English canonical product definition and illustrative scenarios |
| `documentation/ARCHITECTURE.md` | English canonical accepted architecture and unresolved choices |
| `documentation/AGENTS.md` | Documentation-area instructions |
| `.agents/MVP.md` | Proposed first-release specification; not an accepted product amendment until reviewed by the engineer |
| `.agents/PRODUCT-EXPLORATION.md` | English, **non-normative** exploratory design context |
| `.agents/DRIFT.md` | Observations about AI-imported assumptions that caused genuine project drift |
| `documentation/tex/` | **Catalan academic P3CTeX artifacts**; not the primary runtime engineering context for agents |

Instructions do not replace engineering definitions. Each collaborator reads only what is needed for the authorized task. Formal academic documents may restate and explain the design in Catalan, but do not silently supersede accepted English technical references.

### 3.3. Version control and coordination

GitHub provides branches, commits, issues, pull requests, comments and checks. These preserve changes and make them inspectable by later conversations.

For coordinated Plans, one PR represents the Plan. Its description holds the objective, scope and acceptance criteria; progress is recorded in commits and comments, not by continuously rewriting the description. Workers contribute bounded outcomes to the Plan branch. A coordinating conversation inspects and integrates contributions, and the engineer approves the resulting PR.

### 3.4. escorIAdev skill guidance

The private **escorIAdev** plugin supplies project-specific instructions for five activities: project orientation, product discussion, orchestration, bounded worker execution and development-environment documentation. It is an optional aid to independent AI conversations, not a service running in the escorIA product or a substitute for the repository's versioned instructions. Each session must consult the current GitHub state; plugin reference material may become stale.

The roles are **ways to use a conversation**, not separate deployed agents:

- **Discussion reviewer:** examines product meaning, suspected misconceptions or unresolved decisions from accepted sources; does not publish repository changes by default.
- **Orchestrator:** only when explicitly invoked, proposes a bounded Plan for the engineer's acceptance, then coordinates its existing GitHub PR and verifies contributions.
- **Worker:** independently triggered by the engineer with a bounded assignment; contributes to the approved Plan's branch, then returns the commit identifiers, checks and unresolved matters for review.

A user may return a worker's handoff to the orchestrator, but the handoff is a pointer to evidence, **not itself evidence of completion**. The orchestrator must inspect the current PR, commits, changed files and relevant checks before deciding on correction, another worker assignment or closure. Sessions do not start one another or perform ongoing work automatically.

### 3.5. Checks and documentation

Verification depends on the work: inspecting diffs, running software, functional tests or relevant integration checks. The repository's GitHub Actions workflow runs on PRs and pushes to `main`; it selectively builds affected academic LaTeX documents using P3CTeX and TeX Live. This checks builds, **not the semantic correctness of documentation or an agent's claims**.

## 4. Working modes

### Discussion (default)

Research, compare, draft and review within chat or locally. A proposal or draft does not become a repository decision merely because an AI generated it. Publication requires explicit authorization, engineer approval or the scope of an already authorized execution task.

### Direct execution

An explicitly authorized task does not need a Plan. The collaborator reads the relevant references, completes the work, inspects results and reports verified changes and what remains.

### Coordinated Plan (explicit Orchestrator mode)

The engineer explicitly requests orchestration; ordinary product discussion is not enough to create a Plan. The coordinating conversation first proposes a **bounded Plan in chat**: objective, scope and exclusions, accepted source material, observable acceptance criteria, dependencies, verification and suitable worker assignments. The engineer accepts that specific Plan **before** a branch or PR is created.

After acceptance, the orchestrator materializes one GitHub branch and PR for the Plan, keeping the PR description as its objective, scope and acceptance criteria. Each worker is manually triggered by the engineer with a ready-to-send prompt identifying the Plan branch and a verifiable outcome. Workers contribute directly to that branch, without separate PRs.

On return, the orchestrator checks actual GitHub changes, tests and intervening commits against the Plan and established project definitions. If a contribution is incomplete, it issues a correction prompt for the same branch; otherwise it issues the next bounded worker prompt. If a material misunderstanding of product intent appears, a **read-only discussion agent** may examine it before more implementation is authorized. When all acceptance criteria have evidence, the orchestrator presents the integrated PR for the engineer's final review and merge decision.

This procedure describes the configured coordination workflow. Its full multi-session operation has **not yet been validated end to end** by an escorIA application development Plan.

## 5. Reliability and limits

Models may be incorrect. A completion statement is never sufficient evidence of a successful action. External persistence makes continuity possible after conversational context loss, but does not prove that all work was saved or correctly interpreted.

This environment does not provide continual execution, automatic context synchronization between conversations or transactional coordination of concurrent changes. The escorIAdev plugin does not introduce those mechanisms, nor does it add GitHub permissions beyond the user's connected tools. Such mechanisms are not part of the implemented harness.

The distinction between provisional content and accepted material is essential. Drafting or revising content does not itself authorize publication; authorized execution permits changes within the granted scope.

## 6. Implementation evidence

The versioned instructions, technical references and auxiliary repository mechanisms were integrated through the GitHub foundation work, including PR #2. Subsequent adjustments clarified the drift register and the discussion-versus-publication boundary.

The private escorIAdev skills plugin has been created and its skill files are available. This confirms configuration of the project-specific discussion, orchestration and worker guidance; it is **not** evidence that a coordinated development run has completed successfully.

The existing repository and CI demonstrate recoverable collaboration infrastructure. Neither they nor the plugin establish measured productivity, reliability or coordination performance during completed product implementation.

## 7. Relationship to escorIA

The collaboration harness is an engineering tool external to the product. High-capability models assisting development are not equivalent to the local inference resources escorIA will execute. Their capabilities must not be imported into the product architecture.

The academic description of the environment belongs to the development methodology. Claims about product functionality and experimental results must rest on implemented software and actual observations.
