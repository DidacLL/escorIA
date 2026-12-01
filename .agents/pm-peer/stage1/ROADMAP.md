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
| G | plan/project-documentation | Practical public, developer and owner documentation | Immediately; finish against actual delivered application |
| H | plan/tfg-documentation | Catalan academic reports, PACs, memory and defence material | Immediately; consume implementation and evaluation evidence |
| I | plan/tfg-evaluation | Experimental cases, comparisons, measurements and analysis | Preparation immediately; execute as relevant functionality becomes available |

A is a short production contribution, not a separate feasibility study or empty framework. B–F are prepared independently against the accepted baseline; incorporate A's actual merged outputs before implementing against them. B–E advance concurrently where contracts and writes are compatible. F prepares packaging alongside them. G/H/I advance without waiting for A; documentation and experiments that depend on implemented behaviour use the relevant actual revision. Stage 1 completion requires F's integrated acceptance, not merely acceptance of separate components. Stage 2 companion behaviour, everyday functionality and presentation remain subsequent authorized Plans, informed by Stage 1 and experimental evidence.

## Git integration

Keep main as the accepted predevelopment software baseline. A–G have their own PRs targeting stage-1; integrate each accepted Plan there and remove its completed branch. The stage-1 integration PR targets main and represents the whole Stage 1 software delivery, including practical documentation. F owns final technical integration. H and I have separate PRs targeting main, outside stage-1, and are not prerequisites for merging the software. Academic changes may be accepted independently; synchronize accepted main changes into stage-1 where needed and reconcile actual overlapping changes before final integration. Use the actual Stage 1 revisions for academic and experimental evidence; do not merge unfinished software into academic branches to obtain it. The engineer retains acceptance and merge authority. No additional administrative review gate or standing orchestration service.

## Ownership and seams

A establishes four Maven modules, the public callable/domain API, local protocol and shared build basis. B owns common registration, execution, observation, process lifetime, startup compilation, direct argument conversion, owner.ask/owner.choose and ordinary settings access. C/D own domain implementation and domain settings semantics; C owns configured application and recognition behaviour, actual document/image acquisition, and OS effects. D owns compatible shared lexical, E5 and Qwen implementations. E owns input controls, outcome presentation and dashboard state, consuming the core's actual protocol and domain settings. F owns packaging and final application integration, including shared dependency resolution and native assembly; reconcile changes to the common POM/registration/bootstrap with their owners rather than independently changing them. B and E agree actual inspection, routine and settings payloads as implemented; C produces actual domain values, B observes them and E presents them. Reuse A's production initial Operation rather than implementing a duplicate. No competing intermediate API or extra contract-design Plan.

G owns practical Markdown/public documentation, not accepted design decisions. H owns academic TeX and bibliography; I owns experimental cases, configurations and results. Implementation authors supply evidence and keep affected owning specifications accurate; coordinate overlapping edits. I consumes real Operations/Routines and existing inspection facilities, not a new benchmark subsystem in escorIA. F owns installed product verification; I owns research comparisons. H incorporates their evidence without claiming unobserved results.

## Agentic execution

Use the seven escorIAdev skills and repository workflows. Each Plan orchestrator owns its integrated outcome, chooses bounded assignments from its brief and actual outstanding work, and uses authorized delegation with isolated worktrees for compatible concurrent writes. The PM peer addresses project-level decisions and cross-Plan dependencies. Cohesion examines shared producer/consumer boundaries and combined behaviour; Anti-Drift examines the need for consequential obligations before propagation; Maintenance examines actual defects and regressions. Use the relevant specialist when useful, not every specialist for every commit. Native/desktop verification requires actual suitable Windows access; distinguish independent review from self-review, and actual tests from static inspection. LaTeX experts use original sources and implementation evidence. Give workers relevant owning specifications, revision, outcome, write scope and verification, not the entire history. Resolve in-scope findings within the Plan; escalate changed scope, consequential design choices or unavailable necessary capabilities. Prefer coherent local commits, then publication; recover status from PRs and actual revisions. Remove consumed working briefs and temporary material at completion; preserve historical evidence by immutable links.

## Material risks

| Risk | Where to address it |
|---|---|
| Independent agents redefine common contracts | A/B and affected consumers; Cohesion at consequential seams |
| Duplicate shared computation or mandatory model dependencies | D; F checks actual offline CPU-only availability |
| Native-library conflicts or developer-only installation | C/D/F; apply #81's tested arrangements and verify actual assembled application |
| Headless evidence mistaken for Windows desktop behaviour | C/E/F; real OS and interface checks |
| Locally correct contributions fail to form useful software | F; existing owner journeys and READINESS.md |
| Feasibility mistaken for necessity; replacement machinery; useful detail lost | Each orchestrator, targeted Anti-Drift using evidenced precedents |
| Semantic validity mistaken for quality; incomparable measurements | D/I; paired cases, preserve measurement scope and negative results |
| Academic claims exceed evidence or silently impose historical requirements | H/I; distinguish accepted design, implementation and observed results |
| Accumulating completed branches or temporary working material | Close accepted or superseded Plans; preserve Git history without active clutter |

PAC1 originally planned PAC2 for 22 November, an internal functional milestone on 8 December, PAC3 on 20 December, PAC4 on 10 January, and presentation/defence in January. The accepted SDD is now complete but production implementation has not begun. PAC1's document-work scenario and interrupted-work recovery do not exactly match the current Stage 1 boundary. H/I must reconcile the academic account with actual scope and evidence, not reinstate discarded infrastructure. Current tutor agreements, PAC2 submission state and amended deadlines remain unverified. Confirm applicable requirements before committing academic delivery claims or dates.
