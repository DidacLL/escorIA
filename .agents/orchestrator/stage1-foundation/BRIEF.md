# Plan A — Executable foundation

[Development roadmap](../../pm-peer/stage1/ROADMAP.md).

## Responsibilities
- Establish Maven modules callable-api, local-protocol, core and dashboard, with the selected dependency directions and versions in the owning specifications. Resolve the common graph without unnecessary engines or build machinery.
- Implement the seven shared callable declarations, all concrete family interfaces and public domain request/result declarations. Compile representative typed compositions; use existing declaration evidence rather than reinventing types.
- Implement the agreed UTF-8 newline JSON message shapes, framing and request/response/event correlation. Coordinate actual boundary payloads needed by B and E; leave ordinary implementation choices to their owners where possible.
- Deliver an initial real Operation such as files.properties through the production registration, invocation and frontend connection. Verify the actual result in the executed path. B supplies full execution, family resolution, inspection and resident lifetime; E supplies the functional dashboard. A implements only the part of these shared paths needed for the initial real call, without a separate interim runtime or execution storage policy. Preserve the production contribution for B/C/E to extend.

## Verification and delegation
Use Java 25, check actual Maven dependency graph, compile public types and representative calls, run the real initial invocation and verify the actual result. Check shared producer/consumer interfaces against their owning specifications. Independent build and declaration work can proceed on isolated writes. Assess necessity against A's assigned contribution, not the complete Stage 1 scope. The merge of this Plan into stage-1 enables B–F; no need to wait for the full resident core.

Sources: documentation/design/CALLABLES-TECHNICAL.md, APPLICATION-TECHNICAL.md, operations/README.md and the six domain designs, READINESS.md and TECHNOLOGY.md (selected direction).
