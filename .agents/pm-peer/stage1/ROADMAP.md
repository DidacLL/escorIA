# escorIA — Development roadmap

Basis: engineer-accepted Stage 1 SDD at [5561d74](https://github.com/DidacLL/escorIA/tree/5561d74537659bb94d6bbfbd4cd5253a244a7c93) after #69–#71. The engineer authorized this decomposition and Git preparation on 1 December 2026. This is a coordination reference, not a new product specification. Follow AGENTS.md, NORTHSTAR.md, STAGE-1.md and the current owning specifications and workflows.

## Plans and dependencies

| Plan | Branch | Deliverable | Start condition |
|---|---|---|---|
| A | plan/stage1-foundation | Executable shared Maven/Java/protocol foundation and real initial call | Accepted SDD |
| B | plan/stage1-core | Resident execution, callable resolution, Routines, settings, interactions and inspection | A integrated |
| C | plan/stage1-computer | Files, documents, computer and recognition Operations (owner Operations in B) | A integrated |
| D | plan/stage1-computation | Semantic, textual, learning and structural Operations | A integrated |
| E | plan/stage1-dashboard | Complete functional JavaFX dashboard | A integrated |
| F | plan/stage1-delivery | Windows distribution and integrated Stage 1 verification | A's real build outputs; final acceptance requires B–E integrated |
| G | plan/project-documentation | Product, engineering, developer and owner documentation | Immediately; finish against actual delivered application |
| H | plan/tfg-documentation | Academic investigation, cumulative memòria, PACs, reports and defence materials | Immediately; consume implementation and evaluation evidence |
| I | plan/tfg-evaluation | Experimental cases, comparisons, measurements and analysis | Preparation immediately; substantive evaluation after Stage 1 |

A establishes the production build, public declarations, shared protocol and one actual invocation path. B supplies the full execution, observation and resident lifetime behaviour; E supplies the functional dashboard. B–F are prepared independently against the accepted baseline; incorporate A's actual merged outputs before implementing against them. B–E advance concurrently where contracts and writes are compatible. F prepares packaging alongside them. G/H/I advance without waiting for A; documentation and experiments that depend on implemented behaviour use the relevant actual revision. Stage 1 completion requires F's integrated acceptance, not merely acceptance of separate components. Stage 2 companion behaviour, everyday functionality and presentation remain subsequent authorized Plans, informed by Stage 1 and experimental evidence.

## Git integration

Keep main as the accepted predevelopment software baseline. A–I have their own PRs targeting stage-1; integrate each accepted Plan there and remove its completed branch. The stage-1 integration PR targets main. F owns final technical integration. H and I can progress and be accepted independently of Stage 1 software acceptance; completion of their academic and experimental work is not a prerequisite for accepting the software. Use the actual Stage 1 revisions for academic and experimental evidence. Reconcile overlapping changes before integration. The engineer accepts the delivery into main and consequential changes to scope or design. No additional administrative review gate or standing orchestration service.

## Ownership and seams

A establishes four Maven modules, the public callable/domain API, local protocol and shared build basis. B owns common registration, execution, observation, process lifetime, startup compilation, direct argument conversion, owner.ask/owner.choose and ordinary settings access. C/D own domain implementation and domain settings semantics; C owns configured application and recognition behaviour, actual document/image acquisition, and OS effects. D owns the shared lexical and E5 implementations and the bounded textual and semantic contributions. The five former prompt-driven implementations are withdrawn as selected implementations. Recover their functional contributions using the [computational recovery](COMPUTATIONAL-RECOVERY.md) and owning domain contracts; preserve unaffected work. Owners select available, compatible Operations or Routines through the existing callable mechanism. E owns input controls, outcome presentation and dashboard state, consuming the core's actual protocol and settings. F owns packaging and final application integration, including shared dependency resolution and native assembly; reconcile changes to the common POM/registration/bootstrap with their owners rather than independently changing them. B and E use the accepted message semantics and settle the concrete shared payload representations needed by their respective implementations before dependent work; consequential unresolved design choices go to the engineer; C produces actual domain values, B observes them and E presents them. Reuse A's production initial Operation rather than implementing a duplicate. No competing intermediate API or extra contract-design Plan.

G owns product and engineering documentation, not accepted design decisions. H owns academic TeX and bibliography; I owns experimental cases, configurations and results. Implementation authors supply evidence and keep affected owning specifications accurate; deviations from accepted specifications require correction or an engineer-approved decision. Coordinate overlapping edits. I consumes real Operations/Routines and existing inspection facilities, not a new benchmark subsystem in escorIA. F owns installed product verification; I owns research comparisons. H incorporates their evidence without claiming unobserved results.

## Execution

Follow [AGENTS.md](../../../AGENTS.md) and the applicable responsibility guides. The approved PR and current branch define each contribution; use the relevant owning specifications and actual outputs of its dependencies. Native and desktop verification requires the appropriate Windows environment.

## Material risks

| Risk | Where to address it |
|---|---|
| Independent agents redefine common contracts | A/B and affected consumers; Cohesion at consequential seams |
| Duplicate shared computation or assumptions that a proof model is a delivery dependency | D checks the scope of each implementation. F verifies that the application ships and runs without an LLM. |
| Native-library conflicts or developer-only installation | C/D/F; apply #81's tested arrangements and verify actual assembled application |
| Headless evidence mistaken for Windows desktop behaviour | C/E/F; real OS and interface checks |
| Locally correct contributions fail to form useful software | F; existing owner journeys and READINESS.md |
| Feasibility mistaken for necessity; replacement machinery; useful detail lost | Each contribution; assess necessity against its assigned scope before implementation or repair |
| Semantic validity mistaken for quality; incomparable measurements | D/I; paired cases, preserve measurement scope and negative results |
| Academic claims exceed evidence or silently impose historical requirements | H/I; distinguish accepted design, implementation and observed results |
| Accumulating completed branches or temporary working material | Close accepted or superseded Plans; preserve Git history without active clutter |

H and I establish the applicable academic requirements, calendar and research evidence from their current sources. The academic account reports the actual scope and development; it does not reinstate superseded requirements.
