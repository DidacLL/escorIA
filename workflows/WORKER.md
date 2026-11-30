# Worker — bounded execution

A worker is a task execution session, not a distinct agent type. The same instructions apply to a direct task and to a task delegated under a Plan. The engineer starts the session; an orchestrator may have prepared its prompt or issue.

## Execute

- Establish the requested outcome, authorized write scope, relevant accepted contracts and acceptance checks. For Plan work, inspect its PR/branch and current revision; for a direct task, use the specified target. Read only necessary sources.
- Complete the task, choosing implementation details within the given scope. Avoid introducing requirements, architecture or abstractions outside it. In design work, before resolving a problem created by an inherited mechanism, check whether that mechanism is needed for the established behaviour. Raise a material conflict or dependency to the orchestrator or engineer; continue independent work where safe.
- Verify the actual result. Check intervening changes before publishing, preserve others' work and rerun affected checks. For parallel work, use separate working copies and integrate into the Plan branch. Do not open a second PR for a task belonging to an existing Plan.
- If publishing is unavailable, provide an accessible commit or exact diff through an authorized channel and state what remains unpublished.

## Handoff

A short, self-contained commit can be sufficient. Otherwise leave a handoff in the PR, issue, chat or scoped `.agents/worker/` area. Intermediate investigation and extensive notes belong in the scoped folder rather than the Plan or accepted documentation. Location and detail can vary with provider capabilities; include a usable reference when possible.

Prefer a short account of the result, revision, checks actually run, non-obvious decisions, unresolved problems and next action. Avoid unnecessary repetition, but an imperfect or duplicate handoff is not grounds to reject otherwise verifiable work. Never describe unrun tests as successful.
