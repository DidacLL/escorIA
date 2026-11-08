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
| `.agents/PRODUCT-EXPLORATION.md` | English, **non-normative** exploratory design context |
| `.agents/DRIFT.md` | Observations about AI-imported assumptions that caused genuine project drift |
| `documentation/tex/` | **Catalan academic P3CTeX artifacts**; not the primary runtime engineering context for agents |

Instructions do not replace engineering definitions. Each collaborator reads only what is needed for the authorized task. Formal academic documents may restate and explain the design in Catalan, but do not silently supersede accepted English technical references.

### 3.3. Version control and coordination

GitHub provides branches, commits, issues, pull requests, comments and checks. These preserve changes and make them inspectable by later conversations.

For coordinated Plans, one PR represents the Plan. Its description holds the objective, scope and acceptance criteria; progress is recorded in commits and comments, not by continuously rewriting the description. Workers contribute bounded outcomes to the Plan branch. A coordinating conversation inspects and integrates contributions, and the engineer approves the resulting PR.

### 3.4. Checks and documentation

Verification depends on the work: inspecting diffs, running software, functional tests or relevant integration checks. The repository contains a path-filtered LaTeX GitHub Actions workflow using P3CTeX and a TeX Live environment for affected academic documents. This checks builds, **not the semantic correctness of documentation or an agent's claims**.

## 4. Working modes

### Discussion (default)

Research, compare, draft and review within chat or locally. A proposal or draft does not become a repository decision merely because an AI generated it. Publication requires explicit authorization, engineer approval or the scope of an already authorized execution task.

### Direct execution

An explicitly authorized task does not need a Plan. The collaborator reads the relevant references, completes the work, inspects results and reports verified changes and what remains.

### Coordinated Plan

A coordinating conversation maintains the broader work objective, delegates bounded outcomes, and reviews real changes for consistency and completeness. It does more than repeat worker reports. Contributions use the same Plan PR and are presented for engineer approval after integration.

## 5. Reliability and limits

Models may be incorrect. A completion statement is never sufficient evidence of a successful action. External persistence makes continuity possible after conversational context loss, but does not prove that all work was saved or correctly interpreted.

This environment does not provide continual execution, automatic context synchronization between conversations or transactional coordination of concurrent changes. Such mechanisms are not part of the implemented harness.

The distinction between provisional content and accepted material is essential. Drafting or revising content does not itself authorize publication; authorized execution permits changes within the granted scope.

## 6. Implementation evidence

The versioned instructions, technical references and auxiliary repository mechanisms were integrated through the GitHub foundation work, including PR #2. Subsequent adjustments clarified the drift register and the discussion-versus-publication boundary.

This demonstrates use of the repository as recoverable collaboration infrastructure. It is **not evidence of measured productivity, reliability or coordination performance during completed product implementation**.

## 7. Relationship to escorIA

The collaboration harness is an engineering tool external to the product. High-capability models assisting development are not equivalent to the local inference resources escorIA will execute. Their capabilities must not be imported into the product architecture.

The academic description of the environment belongs to the development methodology. Claims about product functionality and experimental results must rest on implemented software and actual observations.
