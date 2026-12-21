# Dashboard — Stage 2

**Outcome:** Improve the advanced interface through actual use: discovering and executing functionality, authoring Routines, inspecting activity, editing configuration and information, and comparing experiments.

## Work

- Walk through the current Dashboard with real Operations and Routines. The 19 December Windows review and fix queue identify useful history; several findings were subsequently addressed. Check current behaviour before treating any as open.
- Refine navigation, readable inputs and outputs, Run inspection and comparison, and the Routine edit/save/compile/restart loop. Explore editor assistance or completion where it solves a real need; do not assume an IDE or new dependency is required.
- Exercise meaningful workflows on Windows, including window sizes, owner interaction and disconnected Core where relevant. Preserve owner-written Java, drafts and diagnostics.

The Dashboard is an independent Core consumer and can access ordinary local files directly. Use existing CoreClient capabilities for shared app actions. When a real UI need requires a shared runtime, protocol or application Database change, coordinate it with Core #125; continue independent work. Coordinate actual experience and data needs with Companion #123 and experiments #126.

Use the current code and relevant project sources and reports as evidence, not as unquestioned specifications. See [Stage 2 coordination](https://github.com/DidacLL/escorIA/blob/stage2/.agents/stage2/COORDINATION.md) for shared boundaries. Report observed improvements and limitations.
