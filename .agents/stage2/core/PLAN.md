# Core — Stage 2

**Historical assignment:** PR #125 is merged. See [current Stage 2 work](../PLAN.md#current-work) and the specific subsequent Core contributions. Do not start new work from this historical assignment.

**Outcome:** Adapt the resident Core, shared local protocol and application Database to concrete needs arising from the product and its contributors. Do not prescribe a speculative redesign.

## Work

- Inspect the actual runtime and affected consumers when a need arises. Determine whether the existing CoreClient, Java, ordinary files or OS facilities already solve it.
- Accept, decline or refine in-scope shared change requests and communicate the outcome, affected contract and revision through the relevant PR or handoff. The engineer decides consequential product and architecture changes.
- Preserve independent frontends and concurrent Runs, in-memory Java composition, asynchronous recording and the different roles of logs, Run history and retained information. Check lifecycle, persistence, continuation and failure behaviour where affected.
- Verify the changed path with its consumers; integrate coherent work to `stage2`.

Functionality packages in the Core module are not automatically owned by this work area. Experiments can develop Operations and Routines directly under existing contracts.

Use current code, the engineer's decisions and task-relevant project sources and evidence; documents may contain drift. See [Stage 2 coordination](https://github.com/DidacLL/escorIA/blob/stage2/.agents/stage2/COORDINATION.md) for the shared boundaries.
