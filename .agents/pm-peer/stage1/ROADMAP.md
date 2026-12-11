# escorIA — Development roadmap

Basis: engineer-accepted Stage 1 SDD at [5561d74](https://github.com/DidacLL/escorIA/tree/5561d74537659bb94d6bbfbd4cd5253a244a7c93) after #69–#71. The engineer authorized this decomposition and Git preparation on 1 December 2026. This is a coordination reference, not a new product specification. Follow AGENTS.md, NORTHSTAR.md, STAGE-1.md and the current owning specifications and workflows.

## Plans and dependencies

| Plan | Branch | Deliverable | Start condition |
|---|---|---|---|
| A | plan/stage1-foundation | Executable shared Maven/Java/protocol foundation and real initial call | Accepted SDD |
| B | plan/stage1-core | Resident execution, callable resolution, Routines, settings, interactions and inspection | A integrated |
| C | [#87](https://github.com/DidacLL/escorIA/pull/87) | Cancelled and discarded on 10 December; no integration | — |
| D | [#88](https://github.com/DidacLL/escorIA/pull/88) | Cancelled and discarded on 10 December; no integration | — |
| J | [#104](https://github.com/DidacLL/escorIA/pull/104) · plan/stage1-computer-functionality | Computer functionality and acquisition, excluding text-version edits and integrated owner interactions/file properties | A/B integrated |
| K | [#105](https://github.com/DidacLL/escorIA/pull/105) | Retired without integration. Its branch and trials are historical evidence. | — |
| Computation | [agentic/stage1-computational-baseline](https://github.com/DidacLL/escorIA/tree/agentic/stage1-computational-baseline) | Selected callable capabilities and retained information, derived from the owning specifications | A/B integrated |
| E | [#89](https://github.com/DidacLL/escorIA/pull/89) · plan/stage1-dashboard | Complete functional JavaFX dashboard | A integrated |
| F | [#90](https://github.com/DidacLL/escorIA/pull/90) · plan/stage1-delivery | Windows distribution and integrated Stage 1 verification | A's real build outputs; final acceptance requires the accepted repertoire and dashboard integrated |
| G | [#91](https://github.com/DidacLL/escorIA/pull/91) · plan/project-documentation | Product, engineering, developer and owner documentation | Immediately; finish against actual delivered application |
| H | [#92](https://github.com/DidacLL/escorIA/pull/92) · plan/tfg-documentation | Academic investigation, cumulative memòria, PACs, reports and defence materials | Immediately; consume implementation and evaluation evidence |
| I | [#93](https://github.com/DidacLL/escorIA/pull/93) · plan/tfg-evaluation | Experimental cases, comparisons, measurements and analysis | Preparation immediately; substantive evaluation after Stage 1 |

A establishes the production build, public declarations, shared protocol and one actual invocation path. B supplies the full execution, observation and resident lifetime behaviour; E supplies the functional dashboard. A and B are integrated. C and D are cancelled, not paused. J provides the replacement computer contribution. The computational work is derived from the accepted repertoire and the owning semantic selection, text transformation, learning and structural specifications. The clean computational checkout begins at stage-1. Retain independently useful pieces only after checking their owning capabilities. E and F continue their accepted assignments, reconciling only concrete changes to implementation-specific settings, dependencies or domain contracts. G/H/I advance without waiting for A; documentation and experiments that depend on implemented behaviour use the relevant actual revision. Stage 1 completion requires F's integrated acceptance, not merely acceptance of separate components. Stage 2 companion behaviour, everyday functionality and presentation remain subsequent authorized Plans, informed by Stage 1 and experimental evidence.

The 11 December recovery corrected shared image acquisition, Windows TCP observation of large values, recognition acquisition and native resource selection, and contract-aware presentation and comparison. J and E carry their corresponding implementation and witness updates. The current computational basis selects ordinary callable contributions that can be used, composed and retained independently. The current replacement draft supplies direct, prepared and composed behavior, including encoding-compatible dense retrieval and explicit wording edits. The draft still needs flexible reformulation, prose evidence judgment and criterion-based choice as specified in the owning contracts. Its verified primitives remain useful for those contributions. The linguistic trials are historical evidence. K provides historical code and measurements. F uses the corrected dependency and launcher basis. G, H and I use actual revisions and preserve the limits of earlier measurements.

The [11 December audit and disposition](https://github.com/DidacLL/escorIA/blob/7e3232f37cb0e50d75c68d8ce8b8c17c94936089/.agents/pm-peer/stage1/OWNER-SOVEREIGNTY-AUDIT.md) and [earlier computational recovery](https://github.com/DidacLL/escorIA/blob/7e3232f37cb0e50d75c68d8ce8b8c17c94936089/.agents/pm-peer/stage1/COMPUTATIONAL-RECOVERY.md) remain historical evidence. Current work follows the owning specifications and PRs.

## Git integration

Keep main as the accepted predevelopment software baseline. Active and replacement Plans have their own PRs targeting stage-1; integrate each accepted Plan there and remove its completed branch. The closed #87, #88 and #105 are historical sources. The stage-1 integration PR targets main. F owns final technical integration. H and I can progress and be accepted independently of Stage 1 software acceptance; completion of their academic and experimental work is not a prerequisite for accepting the software. Use the actual Stage 1 revisions for academic and experimental evidence. Reconcile overlapping changes before integration. The engineer accepts the delivery into main and consequential changes to scope or design. No additional administrative review gate or standing orchestration service.

## Ownership and seams

A establishes four Maven modules, the public callable/domain API, local protocol and shared build basis. B owns common registration, execution, observation, process lifetime, startup compilation, direct argument conversion, owner.ask/owner.choose and ordinary settings access. J owns the computer/acquisition/recognition implementation and associated settings; The computational contribution covers modular computations, text-version edits and applicable settings. The accepted application, repertoire and domain contracts remain the basis. Do not inherit the cancelled C/D implementation Plans. Use the owning computational specifications for the replacement source; consequential contract corrections require engineer acceptance. Ordinary acquisition, recognition, learning, structural computation and other unaffected specifications remain in force. Owners select available, compatible Operations or Routines through the existing callable mechanism. E owns input controls, outcome presentation and dashboard state, consuming the core's actual protocol and settings. F owns packaging and final application integration, including shared dependency resolution and native assembly; reconcile changes to the common POM/registration/bootstrap with their owners rather than independently changing them. B and E use the accepted message semantics and settle the concrete shared payload representations needed by their respective implementations before dependent work; consequential unresolved design choices go to the engineer; domain implementations produce actual values, B observes them and E presents them. Reuse A's production initial Operation rather than implementing a duplicate. No competing intermediate API or extra contract-design Plan.

G owns product and engineering documentation, not accepted design decisions. H owns academic TeX and bibliography; I owns experimental cases, configurations and results. Implementation authors supply evidence and keep affected owning specifications accurate; deviations from accepted specifications require correction or an engineer-approved decision. Coordinate overlapping edits. I consumes real Operations/Routines and existing inspection facilities, not a new benchmark subsystem in escorIA. F owns installed product verification; I owns research comparisons. H incorporates their evidence without claiming unobserved results.

## Execution

Follow [AGENTS.md](../../../AGENTS.md) and the applicable responsibility guides. The approved PR and current branch define each contribution; use the relevant owning specifications and actual outputs of its dependencies. Native and desktop verification requires the appropriate Windows environment.

## Material risks

| Risk | Where to address it |
|---|---|
| Independent agents redefine common contracts | A/B and affected consumers; Cohesion at consequential seams |
| Duplicate shared computation or assumptions that a proof model is a delivery dependency | Replacement domain Plans check the scope of each implementation. F verifies that the application ships and runs without an LLM. |
| Native-library conflicts or developer-only installation | Replacement domain Plans/F; use #81's evidence where applicable and verify actual assembled application |
| Headless evidence mistaken for Windows desktop behaviour | Replacement domain Plans/E/F; real OS and interface checks |
| Locally correct contributions fail to form useful software | F; existing owner journeys and READINESS.md |
| Feasibility mistaken for necessity; replacement machinery; useful detail lost | Each contribution; assess necessity against its assigned scope before implementation or repair |
| Semantic validity mistaken for quality; incomparable measurements | Replacement domain Plans/I; paired cases, preserve measurement scope and negative results |
| Academic claims exceed evidence or silently impose historical requirements | H/I; distinguish accepted design, implementation and observed results |
| Accumulating completed branches or temporary working material | Close accepted or superseded Plans; preserve Git history without active clutter |

H and I establish the applicable academic requirements, calendar and research evidence from their current sources. The academic account reports the actual scope and development; it does not reinstate superseded requirements.
