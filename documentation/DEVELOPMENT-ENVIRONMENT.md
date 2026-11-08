# Development environment and agentic harness

**Scope:** The engineering environment used to develop escorIA. It is external to the escorIA application and its runtime architecture. Repository settings and CI are documented separately in [Git and GitHub configuration](GITHUB-CONFIGURATION.md).

## 1. Components

| Component | Responsibility | Implementation |
|---|---|---|
| Engineer | Defines scope, accepts technical decisions, authorizes publication, reviews integration | Human maintainer |
| AI collaborators | Discuss, draft, execute authorized work, review and report evidence | Independent chat or tool sessions |
| Git repository | Stores project definitions, source files, instructions, changes and their history | `DidacLL/escorIA` |
| GitHub | Coordinates branches, PRs, comments, issues, reviews and checks | Existing hosted repository facilities |
| GitHub Actions | Runs configured repository checks | `.github/workflows/` |
| Local development environment | Editing, tests, builds and inspections appropriate to an assignment | Engineer's machine and available tools; no prescribed IDE or agent runtime |

A coordinating conversation is a **role**, not a service or process deployed alongside the product. Sessions do not automatically share their chat history, state or execution context. GitHub commits, PRs and versioned files provide the common record; they are not an autonomous coordination engine.

## 2. Project context

| File or location | Role |
|---|---|
| `AGENTS.md` | Repository-wide instructions for AI collaborators |
| `NORTHSTAR.md` | Project direction and decision criteria |
| `documentation/PRODUCT.md` | Accepted product definition and illustrative use cases |
| `documentation/ARCHITECTURE.md` | Accepted system architecture and open engineering choices |
| `documentation/AGENTS.md` | Additional instructions for documentation work |
| `documentation/DEVELOPMENT-ENVIRONMENT.md` | This engineering-harness description |
| `documentation/GITHUB-CONFIGURATION.md` | Versioned Git workflow, actual hosted settings and configuration boundaries |
| `.agents/PRODUCT-EXPLORATION.md` | Non-normative product exploration; not an implementation mandate |
| `.agents/DRIFT.md` | Recorded AI assumptions that have caused architectural drift |
| Other `.agents/` directories | Local drafts, investigations and unfinished work |
| `documentation/tex/` | Catalan academic sources using P3CTeX |

Read the relevant instructions and project definitions before doing work. Check the current repository and PR state rather than treating a previous agent's completion message as evidence. Academic submissions record what was submitted; speculative choices within them do not silently supersede later accepted engineering decisions.

The English product and architecture references are the working technical definitions for collaborators. Editing either requires the engineer's acceptance; producing a draft or a PR does not itself establish a decision.

## 3. Work modes

### Discussion

Default mode. Research, comparison, design review and drafting can take place without modifying the repository. A request to discuss or revise content does not by itself authorize publication. Identified decisions remain proposals until accepted by the engineer.

### Direct execution

An explicitly authorized task can be implemented without creating a separate Plan. Inspect existing files and prior changes, work on an appropriate branch, verify the result, and report the commit or PR together with tests and remaining limitations. Do not claim successful integration from a commit alone.

### Coordinated Plan

For a task divided among independent collaborators, **one PR represents the Plan**:

- The PR description records its objective, scope and acceptance criteria.
- The coordinating conversation delegates bounded work with sufficient context.
- Workers contribute to the Plan branch rather than opening competing PRs for portions of the same Plan.
- Progress and handoffs are recorded in commits or PR comments, not by repeatedly rewriting the PR objective.
- The coordinator checks actual diffs, tests and consistency before presenting the PR for the engineer's final review.

The coordinator's claims require the same verification as a worker's claims. There is no automatic arbitration, conflict resolution or guaranteed cross-session synchronization.

## 4. Change and decision boundaries

`main` contains integrated project material. A working branch carries a proposed change until the engineer accepts its integration. Git history and the PR discussion retain review evidence; neither branch names nor agent messages confer approval.

The engineer decides the accepted scope. An AI collaborator may discover ambiguities or propose alternatives, but must not convert common software patterns, speculative examples or its own preferences into escorIA requirements without agreement. In particular, the engineering harness must not be mistaken for a product-level agent orchestration architecture.

The repository uses ordinary Git/GitHub operations. It has no custom Plan database, agent scheduler, universal task protocol, background coordinator or semantic memory service.

## 5. Validation

Verification is specific to the change:

- Inspect the final diff, affected files and integration state.
- Execute relevant local tests or builds where possible; state when they were not run.
- Inspect the actual GitHub Actions job result rather than assuming a workflow succeeded.
- For academic LaTeX, use the existing P3CTeX setup and PDF build.
- Distinguish a compiled PDF from verification of its engineering claims or academic correctness.

CI configuration changes require engineer authorization. The accepted direction is to start CI for every PR and push to `main`, while each workflow decides whether expensive tasks are necessary. Its implementation and current merge status are tracked in [Git and GitHub configuration](GITHUB-CONFIGURATION.md).

## 6. Known limits

There is no continuously running collaboration service or automatic propagation of decisions between AI sessions. Repository records make work recoverable, but an incomplete, incorrect or conflicting contribution still requires inspection. The harness does not validate AI-produced reasoning and does not guarantee that a reported task was performed.

Local workstation, authentication and individual assistant integrations are not specified here: the repository does not contain a reproducible machine setup or evidence sufficient to document them as shared infrastructure.

A standalone harness repository has **not** been established. The present instructions and records remain project-local; a possible extraction would need a separately accepted scope and must not break the in-repository entrypoints.