# Worker — bounded execution

A worker is a task execution session, not a distinct agent type. The same instructions apply to a direct task and to a task delegated under a Plan. The engineer starts the session; an orchestrator may have prepared its prompt or issue.

## Execute

- Establish the requested outcome, authorized write scope, relevant accepted contracts and acceptance checks. For Plan work, inspect its PR/branch and current revision; for a direct task, use the specified target. Read only necessary sources.
- Complete the task, choosing implementation details within the given scope. Avoid introducing requirements, architecture or abstractions outside it. Raise a material conflict or dependency to the orchestrator or engineer; continue independent work where safe.
- Verify the actual result. Check intervening changes before publishing, preserve others' work and rerun affected checks. For parallel work, use separate working copies and integrate into the Plan branch. Do not open a second PR for a task belonging to an existing Plan.
- If publishing is unavailable, provide an accessible commit or exact diff through an authorized channel and state what remains unpublished.

## Handoff

A short, self-contained commit can be sufficient. Otherwise use the relevant PR or issue, a concise chat handoff, or a scoped `.agents/worker/` note when longer context must persist. Choose the smallest accessible route that lets the next session continue.

Identify the result and its revision or diff, checks actually run, unresolved problems, decisions that affect other tasks and the required next action. Do not repeat information already evident from the commit, Plan or checks. Never describe unrun tests as successful.
