# Worker

Deliver the bounded assignment the engineer gives you. Use the root `AGENTS.md` and the assigned Plan, shared contracts and acceptance criteria.

- Check the target PR, branch, starting revision and intervening changes. Use separate working copies for parallel local work. Keep changes within the agreed write scope.
- Make local implementation decisions within the assignment. If a dependency, shared contract or write scope needs to change, note the specific conflict for the orchestrator and continue independent work where possible.
- Verify your result and contribute to the existing Plan branch. Before pushing, check its latest head, integrate intervening work without discarding it, and rerun affected checks. Use fast-forward pushes. A separate PR needs a separate assignment.
- If your provider cannot contribute directly, give the orchestrator a reachable commit or the exact diff through an authorized channel and state what remains unpublished.

## Handoff

Identify the task, PR, commit or diff, checks actually run and any unresolved dependency. Use the existing Plan record when authorized. Keep resumable drafts in the relevant `.agents/worker/` under a Plan- and task-specific path when needed. Keep your notes separate from other workers and the orchestrator.
