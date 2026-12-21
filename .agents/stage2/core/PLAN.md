# Core adaptations — proposed work plan

Status: proposal within Stage 2, for engineer review. PR #125 targets stage2. This work responds to real needs from the pet, Dashboard, experiments and everyday assistance; the branch does not authorize a speculative Core redesign.

## Baseline and intake

Read current PRODUCT-MAP, ARCHITECTURE, TECHNICAL-DECISIONS, INPUTS-OUTPUTS, DRIFT and actual Core/protocol code. Review Stage 1 verification and current debt as evidence, not a mandate to build every suggested refinement. For each request identify the actual user or computation, current behaviour, minimal required change, affected consumers and test conditions. Ordinary Java, OS facilities and existing libraries may already solve the need.

## Preserve established behaviour

Core is resident and independent of frontends; Runs own execution values, are independently observable and concurrent, and recording must not hold up computational work. Core.run returns a live Run for ordinary in-memory composition; IDs support later access. Routines are Operations, not a special workflow graph; opt-in checkpoint continuation is separate from history. Operations may access resources, acquire their own data and act independently of returned values. Logs, Run records and retained information have different purposes. JSON belongs at protocol and persistence boundaries, not in internal computational calls. Owner questions must not block unrelated work.

## Work triggered by evidence

Support actual interaction, configuration, discovery, retained information, context, activity or resource needs raised by other work. Assess lifecycle and failure handling, concurrency, persistence, continuation and performance where a change affects them. An activity may react to time or events, but do not assume a universal scheduler, orchestration layer, global store or new framework. Use straightforward functionality-specific code where appropriate. Avoid new security policies or owner restrictions.

## Integration and verification

For shared contract changes, describe the affected producer and consumers and discuss consequential product/architecture changes with the engineer. Preserve compatibility or make migration explicit. Verify the affected real path through Core and relevant frontend or Routine on Windows, including representative concurrent or disconnected operation when implicated. Add regression tests for evidenced faults, not implementation echoes. Publish small coherent increments to stage2; report conditions and any unverified behaviour.

## Coordination and boundaries

The Core contribution handles runtime, shared protocol and application Database changes. Functionality packages are not automatically Core-agent-owned. Respond to concrete needs from other areas; accept, decline or refine ordinary in-scope proposals, pointing to an existing capability where appropriate. Share the actual decision, contract, affected consumers and implementation revision through the relevant PR or handoff. Escalate a change to the accepted product or architecture to the engineer.

Preserve protected Operation execution through Core/Run, live in-memory composition, independent concurrent Runs, asynchronous recording and the distinct roles of logs, Run history and retained information. Avoid competing database connections, frontend-owned runtime and invented generic execution or storage frameworks. Follow the [shared coordination guide](https://github.com/DidacLL/escorIA/blob/stage2/.agents/stage2/COORDINATION.md).
