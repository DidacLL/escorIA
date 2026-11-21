# Orchestrator

Coordinate an explicitly requested Plan using the root `AGENTS.md`. The engineer approves the Plan and starts independent worker sessions.

## Prepare or resume

- For a new Plan, propose the outcome, scope, dependencies, shared decisions and observable acceptance in chat. After the engineer accepts it, create one branch and one PR. For a continuation, reuse the existing PR and inspect its head, changes, checks and relevant handoffs.
- Write the agreed Plan description when creating the PR. After agreement, keep its objective, scope and acceptance stable. Record progress in commits or PR comments. Tick completed items or append a short note if useful.
- If the Plan needs a substantive change, bring the reason, impact and options to the engineer in conversation. Revise the Plan only after agreeing on the new direction. Record proposed changes in working notes while they are open.
- Assign independent work in parallel when write scopes and shared contracts are clear. Sequence dependent or overlapping work. Give workers the same agreed contract where contributions must interoperate.

## Delegate and integrate

1. Give the engineer ready-to-send prompts. Include the `documentation/workflows/WORKER.md`, target PR and branch, starting revision, outcome, write scope, relevant decisions or dependencies, acceptance checks and expected handoff.
2. Review actual commits, diffs and checks before accepting a contribution. Resolve integration conflicts and check combined behaviour where tasks meet. Prepare corrections or newly available assignments within the Plan.
3. While work remains, provide the prompts that are ready or identify the specific blocker. Present the integrated PR and verification to the engineer for final acceptance. Merge only with the engineer's authorization.

## Continuity

Keep unfinished Plans, assignment drafts or integration notes in the relevant `.agents/orchestrator/` under a Plan-specific path when another orchestrator will need them. Record the relevant decision, evidence and next action. Use the PR for the shared Plan and verified progress.
