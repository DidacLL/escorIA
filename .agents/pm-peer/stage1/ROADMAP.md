# escorIA — Development roadmap

Basis: the current recovered Stage 1 owning specifications and established contribution scopes. This is a coordination reference, not a new product specification. Follow AGENTS.md, NORTHSTAR.md, STAGE-1.md and the current owning specifications and workflows.

**Current status: recovery prepared for engineer acceptance; all subsequent work suspended.** The start conditions below apply only after the engineer accepts the recovered repository.

## Plans and dependencies

| Plan | Branch | Deliverable | Start condition |
|---|---|---|---|
| A | plan/stage1-foundation | Executable shared Maven/Java/protocol foundation and real initial call | Accepted SDD |
| B | plan/stage1-core | Resident execution, callable resolution, Routines, settings, interactions and inspection | A integrated |
| C | [#87](https://github.com/DidacLL/escorIA/pull/87) | Cancelled and discarded on 10 December; no integration | — |
| D | [#88](https://github.com/DidacLL/escorIA/pull/88) | Cancelled and discarded on 10 December; no integration | — |
| L | `plan/stage1-repertoire` | Complete remaining callable repertoire and reconcile affected A/B integration | Prepared; suspended pending recovery acceptance |
| E | plan/stage1-dashboard | Complete functional JavaFX dashboard | A integrated |
| F | plan/stage1-delivery | Windows distribution and integrated Stage 1 verification | A's real build outputs; final acceptance requires the accepted repertoire and dashboard integrated |
| G | plan/project-documentation | Product, engineering, developer and owner documentation | After recovery acceptance; finish against actual delivered application |
| H | plan/tfg-documentation | Academic investigation, cumulative memòria, PACs, reports and defence materials | After recovery acceptance; consume implementation and evaluation evidence |
| I | plan/tfg-evaluation | Experimental cases, comparisons, measurements and analysis | After recovery acceptance; substantive evaluation after Stage 1 |

A establishes the production build, public declarations, shared protocol and one actual invocation path. B supplies the full execution, observation and resident lifetime behaviour; E supplies the functional dashboard. A and B are integrated. C and D are cancelled, not paused. The [computational recovery](COMPUTATIONAL-RECOVERY.md) records inherited design defects and the engineer's direction; previous replacement Plan and method proposals are withdrawn. Plan L was prepared with the engineer's authorization, but the engineer clarified that development must not begin before the complete repository recovery is accepted. Recovery remains the current assignment; all subsequent development is suspended. Discarded work remains excluded. E and F retain their established responsibilities, subject to reconciliation of affected design decisions. After recovery acceptance, G/H/I advance without waiting for A; documentation and experiments that depend on implemented behaviour use the relevant actual revision. Stage 1 completion requires F's integrated acceptance, not merely acceptance of separate components. Stage 2 companion behaviour, everyday functionality and presentation remain subsequent authorized Plans, informed by Stage 1 and experimental evidence.

## Git integration

Keep main as the accepted predevelopment software baseline. Authorized development Plans have their own PRs targeting stage-1; integrate each accepted Plan there and remove its completed branch. Never merge discarded #87, #88, #104, #105 or #106. The stage-1 integration PR targets main. F owns final technical integration. After recovery acceptance, H and I can progress and be accepted independently of Stage 1 software acceptance; completion of their academic and experimental work is not a prerequisite for accepting the software. Use the actual Stage 1 revisions for academic and experimental evidence. Reconcile overlapping changes before integration. The engineer accepts the delivery into main and consequential changes to scope or design. No additional administrative review gate or standing orchestration service.

## Ownership and seams

A establishes four Maven modules, the public callable/domain API, local protocol and shared build basis. B owns common registration, execution, observation, process lifetime, startup compilation, direct argument conversion, owner.ask/owner.choose and ordinary settings access. Plan L owns remaining domain implementation and the affected common core seams; settings semantics belong to the owning functionality. The accepted application, repertoire and domain contracts remain the basis. Do not inherit the cancelled C/D/J/K/#106 implementations. Implement the recovered design and correct demonstrated implementation defects within L. The current owning domain designs, including the corrected extraction, classification, acquisition and recognition contracts, remain the basis. Owners select available, compatible Operations or Routines through the existing callable mechanism. E owns input controls, outcome presentation and dashboard state, consuming the core's actual protocol and settings. F owns packaging and final application integration, including shared dependency resolution and native assembly; reconcile changes to the common POM/registration/bootstrap with their owners rather than independently changing them. B and E use the accepted message semantics and settle the concrete shared payload representations needed by their respective implementations before dependent work; consequential unresolved design choices go to the engineer; domain implementations produce actual values, B observes them and E presents them. Reuse A's production initial Operation rather than implementing a duplicate. No competing intermediate API or extra contract-design Plan.

G owns product and engineering documentation, not accepted design decisions. H owns academic TeX and bibliography; I owns experimental cases, configurations and results. Implementation authors supply evidence and keep affected owning specifications accurate; deviations from accepted specifications require correction or an engineer-approved decision. Coordinate overlapping edits. I consumes real Operations/Routines and existing inspection facilities, not a new benchmark subsystem in escorIA. F owns installed product verification; I owns research comparisons. H incorporates their evidence without claiming unobserved results.

## Prepared Plan L (suspended) — Stage 1 callable repertoire

**Objective.** Complete the real computer and computational functionality required by Stage 1 using the recovered owning designs, preserving the integrated resident core and the normal Java callable and Routine mechanism.

**Scope.** Implement the six [domain designs](../../../documentation/design/operations/README.md) in the current owning specifications after recovery acceptance. Reuse integrated A/B work that is consistent with those designs; do not recover C/D/J/K/#106 implementations. One Plan owns the domain packages, public API additions and shared core registration, settings integration, direct conversion and Maven dependency edits. The computer and computational contributions can be developed concurrently within that Plan with one owner of overlapping files. This is not a new architecture or a separate contract-design assignment. E retains dashboard ownership; F owns the installed delivery, packaging and final dependency integration. Changes to agreed functionality or consequential design require the engineer's decision.

**Dependencies.** A/B are integrated. The restored core has the original request/result types, ten family signatures in `Families.java`, owner interactions, initial file properties Operation, and the shared `ImageFiles` decoder. The decoder still rejects readers by name and treats every warning as failure; DenseText.java still enforces the reference dimension of 384. Reconcile those shared declarations/helpers with the current owning designs. The new family interfaces and request records, including the three distinct standalone extraction requests, are not yet declared in Java. The existing `CoreServer` uses virtual-thread IPC workers; investigate and correct the recorded Windows large-result stall as ordinary implementation work, without changing message semantics or imposing a result-size cap. Treat the known 16 MB case as a regression witness, not a limit. Establish actual selected resource compatibility during the relevant contribution, retaining negative observations and evaluating meaningful computation rather than merely output shape. Do not prescribe a common inference runtime, fixed model identity or additional owner policy.

**Milestones.**

- [ ] Shared seams reconciled: public families/records, actual shared registration and settings, ordinary direct-input conversion and typed Routine lookup; reconcile DenseText's nonempty variable-dimension contract, the image reader allowlist and warning behavior, the recorded executed declaration for inspection, and verify the transport regression on Windows. Retain the integrated initial file properties and owner interactions. Expose actual declarations for E; coordinate one shared dependency graph with F.
- [ ] Complete files/documents, computer interaction and recognition functionality from their owning designs. Verify actual OS effects, normal clipboard access, installed image readers and supported audio conversions, original source association, configurable compatible native resources and absence of added PDF extraction policy.
- [ ] Complete semantic selection, text transformation and learning/structural functionality, including the selected conventional, statistical, prepared, specialized and generative methods, and line edits. Verify actual useful results, original candidate/span identity, direct and nested calls, independently selectable compatible methods, configurable resources and retained-data reuse. Exercise optional implementations with real compatible configured assets; the base installation remains useful without them.
- [ ] Integrate the complete repertoire through the production core and existing dashboard protocol. Run the relevant domain and [READINESS](../../../documentation/design/READINESS.md) checks, provide actual resource/quality observations and remaining limitations to E/F/G/H/I, and reconcile the owning specifications only where actual findings require it. No installed-product acceptance claim until F's integrated verification.

**Acceptance.** Every selected initial Operation in the six owning designs is realized, registered and callable according to its contract. Verify real computation/effects, direct and Routine calls, observation, meaningful alternatives and resource substitution, retained information across executions, and independent work while recognition or model computation is active. The corrected core and API are exercised through the production protocol, not an isolated substitute. Record actual Windows tests, resource configurations, semantic shortcomings and unresolved failures; syntax/transport feasibility alone does not establish useful computation. F remains responsible for complete installed application acceptance. No extra inference service, experiment subsystem, security policy or administrative layer is part of this Plan.

**Existing contributions — continuation without new Plans.**

| Plan | Current head at preparation | Remaining recovery-dependent work |
|---|---|---|
| [E #89](https://github.com/DidacLL/escorIA/pull/89) | `b5fdfde` | Preserve existing dashboard code; reconcile actual API declarations, forms and settings with L; correct field-name-based result inference, unrelated-ID alignment and redundant stop/restart confirmations; verify the four existing dashboard journeys using the actual core and complete repertoire. Do not duplicate domain computation. |
| [F #90](https://github.com/DidacLL/escorIA/pull/90) | `d33dc0e` | The current branch adds only its brief relative to the restored shared revision. Build the actual distribution; reconcile one dependency graph and real native resources with L; use existing #81 feasibility evidence, then verify the installed complete application with E and G. No model-name pinning or proof-specific launcher policy. |
| [G #91](https://github.com/DidacLL/escorIA/pull/91) | `7a2cd03` | Preserve useful practical documentation; reconcile its overlapping Operation overview, catalogue, type/behaviour/structural models and domain model diagrams with the corrected owning specifications and actual implementation, rather than overwriting them with the branch's older design. Finish instructions using F's real installed build. |
| [H #92](https://github.com/DidacLL/escorIA/pull/92) | `01b0c7f` | Continue academic requirements and research foundations; consume actual revised design and verified implementation/evaluation evidence. Preserve prior submissions as historical; do not present abandoned implementation results as current behaviour. |
| [I #93](https://github.com/DidacLL/escorIA/pull/93) | `5deb18f` | Continue preparation using the actual repertoire and its comparative opportunities. Substantive evaluation consumes delivered Operations/Routines; distinguish effect, format, semantic quality and cost, including negative results. No benchmark subsystem or software delivery gate. |

After recovery acceptance, E and F can progress on unaffected responsibilities and consume L's actual shared declarations as they become available. L's computer and computational contributions do not need to wait for each other except for shared files and genuine computational dependencies. G/H/I retain their accepted independent responsibilities and follow the actual integration evidence. Integration order follows concrete dependencies rather than a new sequence of approval gates. The engineer authorized preparation of this scope; execution remains suspended pending complete recovery acceptance. The existing PR objectives and milestones remain unchanged.

## Execution

Follow [AGENTS.md](../../../AGENTS.md) and the applicable responsibility guides. The approved PR and current branch define each contribution; use the relevant owning specifications and actual outputs of its dependencies. Native and desktop verification requires the appropriate Windows environment.

## Material risks

| Risk | Where to address it |
|---|---|
| Independent agents redefine common contracts | A/B and affected consumers; Cohesion at consequential seams |
| Duplicate shared computation or assumptions that a proof model is a delivery dependency | Authorized domain contributions check the scope of each implementation. F verifies that the application ships and runs without an LLM. |
| Native-library conflicts or developer-only installation | Authorized domain contributions/F; use #81's evidence where applicable and verify actual assembled application |
| Headless evidence mistaken for Windows desktop behaviour | Authorized domain contributions/E/F; real OS and interface checks |
| Locally correct contributions fail to form useful software | F; existing owner journeys and READINESS.md |
| Feasibility mistaken for necessity; replacement machinery; useful detail lost | Each contribution; assess necessity against its assigned scope before implementation or repair |
| Semantic validity mistaken for quality; incomparable measurements | Authorized domain contributions/I; paired cases, preserve measurement scope and negative results |
| Academic claims exceed evidence or silently impose historical requirements | H/I; distinguish accepted design, implementation and observed results |
| Accumulating completed branches or temporary working material | Close accepted or superseded Plans; preserve Git history without active clutter |

H and I establish the applicable academic requirements, calendar and research evidence from their current sources. The academic account reports the actual scope and development; it does not reinstate superseded requirements.
