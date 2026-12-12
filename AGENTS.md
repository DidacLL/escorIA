# escorIA contributor guidance

Start chat responses with `AVE SCVRIA:`. Use that prefix for chat only. Write technical work in English and final academic documents in Catalan.

## Start from the requested result

The engineer sets scope, accepts consequential design decisions and decides integration. State the outcome the work needs to achieve. Use the relevant current decisions to derive the behaviour before taking a proposed design, historical solution, Plan or test as the starting point. Use [North Star](NORTHSTAR.md) for the purpose, [Product](documentation/PRODUCT.md) for owner behaviour, [Architecture](documentation/ARCHITECTURE.md) for application boundaries and [Stage 1 and Stage 2](STAGE-1.md) for delivery.

Use [research](documentation/RESEARCH.md) and [drift records](.agents/DRIFT.md) to understand observations and their limits. The withdrawn Stage 1 SDD, its implementation and its assignments are historical. The detailed design and working Stage 1 application are pending. Use the [academic index](documentation/tex/README.md) for versioned TFG sources and preservation.

## Work and verify

- Work directly on the authorized outcome. Use ordinary Java, libraries and OS facilities where they serve it. For a consequential mechanism, identify what the owner or experiment gains and how the work will establish it.
- Use current accepted decisions and actual repository state. Treat a useful proof as evidence for what it exercised. If an inherited assumption conflicts with the purpose or a decision, show the concrete consequence and continue unaffected work. Resolve ordinary choices within scope.
- Verify what the request actually needs. For application work, exercise the relevant owner behaviour, values or effects. For a computational claim, check the result against the task and state the conditions and limits. For a change to guidance, check what a new contributor would actually read and infer.
- Use a focused independent contribution when it brings a different source, skill or evidence. Give it the outcome, scope and relevant decision sources. Review the actual result and keep concurrent writes separate.
- Keep publication and integration within the engineer's authorization. A coordinated Plan uses one branch and PR with the agreed outcome, scope and milestones. Keep its agreed description stable, update verified milestones and agree substantive changes with the engineer. CI changes require authorization. Preserve public history and academic records.

Use the relevant [workflow](workflows/) when the task needs it. The guides cover [discussion](workflows/PM-PEER.md), [bounded work](workflows/WORKER.md), [an authorized Plan](workflows/ORCHESTRATOR.md), [necessity](workflows/ANTI-DRIFT.md), [combined behaviour](workflows/COHESION.md), [maintenance](workflows/REPOSITORY-MAINTENANCE.md) and [academic writing](workflows/LATEX-EXPERT.md). Leave durable decisions in their owning source. Record recurring drift with evidence in the drift record. Keep private conversation material in its private context.
