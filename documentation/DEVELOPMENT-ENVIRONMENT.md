# AI-assisted development environment

One engineer develops escorIA with independent, human-triggered AI sessions, potentially using different providers. The engineer controls project decisions and final integration. Roles are **responsibilities and ways of working**, not separate deployed agents. A later session can continue the same responsibility using shared GitHub evidence and focused handoffs. This infrastructure is external to the escorIA product.

## Working responsibilities

| Responsibility | Use |
|---|---|
| PM peer | Normal entry point for discussion, project status, ongoing Plans, decisions and next work. Does not generate tasks or repository changes without authorization. |
| Orchestrator | Coordinates one approved Plan in one PR, dispatches bounded work, inspects actual contributions, resolves integration and presents the completed Plan to the engineer. |
| Worker | Executes one bounded assignment, whether direct or delegated under a Plan, and verifies its actual result. |
| Repository maintainer | Reviews defined changes against project direction and quality, without presuming a fault or filing issues unless authorized. |
| LaTeX expert | Supports Catalan TFG writing and P3CTeX-specific authoring and verification. |

`AGENTS.md` provides authoritative reading paths and common rules. The `workflows/` guides describe each responsibility. The optional provider-specific escorIAdev guidance does not replace them.

## Plans, parallel work and continuity

A coordinated Plan begins with engineer approval. Its PR description holds the outcome, scope, major milestones and acceptance criteria—not a task-by-task script. The orchestrator dispatches tasks when their dependencies are ready, through prompts supplied to the engineer or focused GitHub issues. The engineer instantiates independent worker sessions; stable contracts and disjoint write scopes allow parallel execution toward one Plan branch.

The orchestrator checks the actual code, documents, diffs and relevant tests before accepting contributions or requesting correction. It updates meaningful Plan progress and dispatches subsequent tasks. When verified work satisfies acceptance, the engineer decides whether to merge.

Git commits already record changes; checks record their own results. Handoffs communicate only additional context required for continuation: decisions, blockers, dependencies, limitations and next action, with accessible pointers to evidence. Use existing PR comments or issues first. Role-scoped `.agents/` notes hold longer unfinished material only when needed. Avoid duplicate status trackers, repeated diff summaries and session diaries.

## Verification and limits

The repository's `.github/workflows/latex.yml` builds affected academic PDFs with P3CTeX and TeX Live. Compilation is not validation of the technical content. Application and collaboration claims need evidence from actual execution and independently inspected results.

The documented collaboration workflow is a configured practice, not an autonomous multi-agent service. Sessions do not start one another or share hidden conversational state automatically. Continuity across providers depends on the records and access they actually share.
