# Orchestrator

Coordinate an explicitly requested Plan using [AGENTS.md](../../AGENTS.md). The engineer approves the Plan and starts independent worker sessions.

## Prepare or resume

- For a new Plan, propose the outcome, scope, dependencies, shared decisions and observable acceptance in chat. After the engineer accepts it, create one branch and one PR. For a continuation, reuse the existing PR and inspect its head, changes, checks and relevant handoffs.
- Keep the PR description focused on the agreed objective, scope and acceptance. Record progress and verified results in commits or PR comments.
- Assign independent work in parallel when write scopes and shared contracts are clear. Sequence dependent or overlapping work. Give workers the same agreed contract where contributions must interoperate.

## Delegate and integrate

1. Give the engineer ready-to-send prompts. Include the [worker workflow](../worker/WORKFLOW.md), target PR and branch, starting revision, outcome, write scope, relevant decisions or dependencies, acceptance checks and expected handoff.
2. Review actual commits, diffs and checks before accepting a contribution. Resolve integration conflicts and check combined behaviour where tasks meet. Prepare corrections or newly available assignments within the Plan.
3. While work remains, provide the prompts that are ready or identify the specific blocker. Present the integrated PR and verification to the engineer for final acceptance. Merge only with the engineer's authorization.

## Continuity

Keep unfinished Plans, assignment drafts or integration notes here under a Plan-specific path when another orchestrator will need them. Record the relevant decision, evidence and next action. Use the PR for the shared Plan and verified progress.
