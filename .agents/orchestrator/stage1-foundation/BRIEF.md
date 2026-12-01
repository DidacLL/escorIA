# Plan A — Executable foundation

[Development roadmap](https://github.com/DidacLL/escorIA/blob/6a8dfca463217c8052bd8bf9d617de9528236dfe/.agents/pm-peer/stage1/ROADMAP.md). Follow AGENTS.md and workflows/ORCHESTRATOR.md; accepted SDD governs implementation. This brief is bounded working material, not another specification. Incorporate durable conclusions in their owning sources and remove consumed material at closeout.

## Responsibilities
- Establish Maven modules callable-api, local-protocol, core and dashboard, with the selected dependency directions and versions in the owning specifications. Resolve the common graph without unnecessary engines or build machinery.
- Implement the seven shared callable declarations, all concrete family interfaces and public domain request/result declarations. Compile representative typed compositions; use existing declaration evidence rather than reinventing types.
- Implement the agreed UTF-8 newline JSON message shapes, framing and request/response/event correlation. Coordinate actual boundary payloads needed by B and E; leave ordinary implementation choices to their owners where possible.
- Deliver an initial real Operation such as files.properties, with ordinary registration, invocation and frontend connection. Preserve it for C/B/E to extend; no duplicate implementation or isolated substitute proof.

## Verification and delegation
Use Java 25, check actual Maven dependency graph, compile public types and representative calls, run the real initial invocation and verify the actual result. Cohesion should examine producer/consumer interfaces before parallel implementation diverges. Keep shared API and bootstrap work coordinated; independent build and declaration work may proceed on isolated writes. Anti-Drift should reject machinery without an actual Stage 1 contribution. The merge of this Plan into stage-1 enables B–F; no need to wait for the full resident core.

Sources: documentation/design/CALLABLES-TECHNICAL.md, APPLICATION-TECHNICAL.md, operations/README.md and the six domain designs, READINESS.md and TECHNOLOGY.md (selected direction).
