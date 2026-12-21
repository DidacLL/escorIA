# Stage 2 coordination

## Work independently

Use the current branch, code and PR for the task. The engineer's decisions express product intent; code shows actual behaviour. Project documents and prior reports are useful context, but may contain AI-introduced drift. Investigate contradictions against the engineer's decisions and relevant implementation; do not treat any single document, old plan or example as infallible.

- **Design:** coherent product experience across the visible application and owner journeys; coordinate with implementation areas.
- **Companion:** desktop pet with specific assigned Routines; not a reduced Dashboard. Its interaction and possible responses are undesigned. The Dashboard is not required for it to run.
- **Dashboard:** advanced interface, authoring, configuration, observation and experiments.
- **Core:** resident runtime, shared protocol and application database.
- **Experiments:** develop and test functionality, Operations and Routines under existing contracts; no Core permission is needed for ordinary work.

Areas coordinate directly through their PRs or scoped handoffs when actual work intersects. Include the need, current behaviour, evidence and affected code or consumer; no mandatory template or queue. Coordinate shared-file edits and integrate verified changes to `stage2`.

## Shared Core changes

If a UI or other contribution needs a change to the shared runtime, local protocol, application Database or schema, bring the concrete need to Core #125. Core can accept, decline or refine an in-scope request, including identifying an existing solution. Communicate the actual result and revision to the requester; verify the producer and consumer together. Continue independent work. The engineer decides consequential changes to product or accepted architecture.

## Preserve the implemented foundation

Inspect the affected code and its decisions before changing a shared boundary. In particular:

- Core runs independently of the Dashboard and Companion. Closing a frontend does not interrupt Runs.
- Core manages Operation execution. A Run owns execution values; `core.run(...).await()` composes ordinary Java values in memory. Concurrent work must not wait on unrelated Run recording. A Routine is an Operation; checkpoint continuation is optional and separate from history.
- Run recording, ordinary logs and functionality's retained information are distinct. JSON is used at the local protocol and database boundaries; do not introduce JSON or SQLite round trips into in-memory composition. Use the existing application Database for its shared SQLite schema; ordinary files and OS resources remain directly available where appropriate.
- Inputs are what the caller supplies, not every resource the Operation uses. An Operation can obtain information and perform actions. A family represents interchangeable functionality, not just identical Java shapes.

Do not turn examples, isolated test conditions or earlier rejected implementations into requirements. Avoid unneeded frameworks and shortcuts that alter these relationships. If the implementation, documentation and engineer's intent disagree, surface the actual discrepancy instead of silently rewriting shared architecture. Validate the affected behaviour in its real environment and report material limits.
