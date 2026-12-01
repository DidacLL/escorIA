# Worker — bounded execution

Execute an authorized direct or delegated assignment under AGENTS.md. Establish the target revision, relevant accepted contracts, outcome, write scope and verification. Read only the sources needed for that contribution.

- In implementation work, realize the agreed design with ordinary coding decisions and selected libraries. Do not redesign settled contracts or introduce general-purpose layers to accommodate hypothetical uses. New implementation machinery must serve the actual assigned functionality.
- In design work, settle only the necessary choices and substantiate material feasibility. Preserve functionality and useful evidence; do not replace mechanisms for requirements that have been removed.
- Resolve ordinary local choices yourself. If a concrete conflict, missing shared decision or demonstrated limitation changes the agreed design, show its consequence to the orchestrator or engineer; continue unaffected work. Do not silently enlarge or narrow scope.
- Verify actual behaviour and relevant failure paths. Inspect intervening changes before publication, preserve others' work and rerun affected checks. Use isolated working copies when concurrent and integrate into the authorized branch. Prepare related changes together locally where practical; publish coherent commits.
- Remove temporary material without a continuing purpose. Hand off the result, revision, checks actually run and material limitations; a self-contained commit can suffice. If publication or testing is unavailable, provide the accessible result and state the limitation.

Do not open a second PR for a task belonging to an existing Plan.
