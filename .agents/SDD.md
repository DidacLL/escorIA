# escorIA — Stage 1 experimental foundation: detailed design

**Status:** Working SDD draft under the Stage 1 design Plan; not an accepted architecture amendment or an implementation contract until reviewed and approved.
**Engineering references:** `NORTHSTAR.md`, `documentation/PRODUCT.md`, `documentation/ARCHITECTURE.md`, and the owner-approved staging decisions in `.agents/MVP.md`.
**Scope:** The experimental foundation of one escorIA product, not a second product, a general-purpose agent framework or a catalogue of domain applications.

## Purpose and acceptance boundary

Stage 1 must provide a resident assistant foundation and a usable **advanced dashboard** in which the owner can inspect and invoke Operations, define and edit Routines, compose and execute them, retain applicable information and observe relevant activity, results and interactions. It must support genuine experimentation with reusable functionality before the owner chooses Stage 2 use cases. A polished companion interface is not a prerequisite for Stage 1, **but its interaction semantics must already be drafted and exercised**. Early executable increments may present companion-facing messages and questions through a CLI; this must be a replaceable presentation of the same core interaction behavior that the later companion UI will use.

This document develops the implementation design for that scope. It does not assert that code exists, that the complete candidate MVP has been approved, or that every proposed integration test must pass before the first experimental increment. Its eventual implementation decisions require review against the accepted product/architecture and the project's resource constraints.

## Established design constraints

- **Runtime boundary:** An independently resident core and a separately running frontend communicate through bidirectional **local IPC**. The frontend can reconnect without stopping the core's continuing work. The transport and detailed exchange protocol are undecided.
- **Shared functionality:** An `Operation` exposes reusable callable functionality and defines its own inputs and outcomes. A `Routine` is also an `Operation`, defined as persistent, portable, owner-inspectable and owner-editable *composition* of Operations, including nested Routines. Its definition is ordinary loadable data; no general workflow DSL or universal serialization framework is required. Operation-valued invocation arguments, when used, do not become constituent Routine composition.
- **Owner access:** The advanced dashboard must use the same underlying functions and relevant information as automatic activity, rather than a parallel development-only execution path. Owner authoring, editing and inspection belong to Stage 1.
- **Companion interaction:** The owner-facing meaning of results, notifications, questions and choices belongs to the originating functionality, not to a specific screen or CLI renderer. A first skeleton may use a CLI frontend to show these messages and collect replies, while the SDD defines the information crossing the existing core/frontend IPC boundary so the graphical companion can later present the same interaction without changing Operation or Routine implementations.
- **Information and activities:** Retained information is independent of a model context and can be shared by separate activities at different times. The core may maintain activity while the frontend is closed. A pending interaction is associated with its originating functionality; receiving an answer and continuing are distinct behaviors. No arbitrary in-flight recovery across core restarts is implied.
- **Computation and OS integration:** Conventional code and native OS facilities are first-class resources. Bounded computation may use an algorithm, rule or model when useful; an unavailable inference implementation must not disable unrelated functionality. Concurrent Operations may share computational implementations whose model loading, residency and memory costs affect latency and feasibility. Their resource behavior requires explicit design and measurement; no global plugin, inference-governance, scheduler or security hierarchy is implied by the accepted architecture.

These are relationships and constraints, **not a required list of classes, modules or services**.

## Operation and Routine functional contracts — Stage 1 design proposal

**Status and authority.** The established contracts are the `Operation`/`Routine` relationship, operation-specific inputs and outcomes, owner-accessible discovery and editing, persistent structural composition and shared functionality (`PRODUCT.md` §4; `ARCHITECTURE.md` §§2, 6). Stage 1 owner authoring through the advanced dashboard is approved (`MVP.md` §1). The particular identifiers, definition fields, bindings, validation and execution order below are **proposed detailed-design choices**, not additional accepted product requirements or a selected file/API format. The `FUNC` and `MGMT` identifiers cited below belong to the *candidate* MVP.

### Available Operations and their invocation

1. The core exposes an ordinary, inspectable index of callable Operations, including saved Routines. Each entry identifies the **same callable functionality** regardless of caller, by an identity stable enough for subsequent invocation and saved Routine references. It presents an owner-readable purpose, the inputs the Operation actually accepts (names or other applicable input descriptions, required/optional values and constraints), and the applicable outcomes or effects, including operation-specific absence, errors and unavailability. An Operation with no input or no returned value is valid. These descriptions need only be detailed enough for an owner-facing control or another Operation to supply valid arguments and understand relevant outcomes; this is **not** a mandatory universal schema for every value.
2. An invocation identifies the available Operation and supplies the arguments it declares. The core checks that it can identify the target and supply its required inputs before calling it; the Operation remains responsible for its own semantic validation, processing and outcome. Contextual information is passed as an applicable input when the Operation needs it, not inferred by a universal implicit context service. Where a call continues or initiates an owner interaction, the core can associate subsequent outcomes/interactions with the originating invocation; the interaction details and reply correlation are designed in the adjacent companion/activity contracts.
3. Results retain the **originating Operation's meaning**: returned data, an effect with no returned value, a meaningful absence or unsuccessful result, an operation-specific error/unavailability, or continued work/interaction when applicable. The shared invocation path transports or makes relevant outcomes inspectable, but does not impose a success/error envelope, a generated acknowledgment, automatic retry, rollback or a global failure policy. A saved Routine exposes its own input/outcome contract in this same index.

**Operation-valued arguments are separate.** An Operation that explicitly accepts another Operation as an input can receive its identity/reference for that invocation; receiving it does **not** add a member to the receiver's persistent definition or turn the receiver into a Routine. The initial executable foundation need not include such an argument-taking Operation. When one is provided, its own input contract must explain how it uses those references (`ARCHITECTURE.md` §2.1; candidate `FUNC-03`/`INT-05`).

### Minimal Routine definition and execution

A saved Routine is **data describing an Operation**, not a distinct implementation class generated for each owner-authored behavior. The proposed minimum definition contains:

| Definition content | Meaning |
| --- | --- |
| Routine identity and owner-facing description | A persistent identity usable for invocation and as a constituent of another Routine; its editable purpose/name. |
| Exposed inputs and outcome | The Routine's own callable contract; what its caller supplies and what applicable result or effect the Routine exposes. |
| Constituent occurrences | An ordered set of local member identities, each referring to an available Operation identity (which may denote a Routine). Separate occurrences can invoke the same Operation with different arguments. |
| Arguments for each occurrence | Explicit mappings from a literal value, one of the Routine's inputs, or a declared result (or declared part of it) of an earlier occurrence to the constituent's accepted inputs. |
| Routine result mapping | The applicable result or part of a constituent result exposed to the caller; a Routine may instead expose an effect without a return value. |

**Proposed minimum execution semantics:** on invocation, the core resolves the saved definition and constituent references and invokes occurrences in their declared order. Each receives the values defined by its bindings, not an implicit collection of all earlier results. The declared result mapping determines what the Routine exposes. A nested Routine is invoked as an ordinary constituent Operation; its internal members are determined by its own definition. A member's result can feed a later member, including a nested Routine, or the enclosing Routine's result. To obtain retained information, a constituent can invoke a suitable information-reading Operation; the definition does not invent a second generic data-access language.

For illustration only (not a chosen serialization syntax): a Routine with input `source` has member `a` invoking Operation A with `value ← source`, followed by member `b` invoking saved Routine B with `item ← a.result`; the enclosing Routine exposes `b.result`. Both member identities and their argument mappings are inspectable and editable. Real input and result fields must follow A's and B's own declared contracts.

This is intentionally **not a workflow language**. The definition does not introduce generic expressions, loops, conditions, scheduling, retries or error handlers. If a composition needs selection, repetition or transformation, an applicable ordinary Operation supplies that behavior under its own contract. The first implementation need not offer every such Operation. Sequential evaluation and simple value/declared-field forwarding are a proposed sufficient starting realization, not a restriction on future capabilities.

If a constituent returns an operation-defined absence or unsuccessful **value**, it remains a result usable wherever the next constituent's input contract accepts it. If a required binding cannot be resolved, the dependent constituent must not be invoked with fabricated data; the Routine's invocation remains visibly incomplete or unavailable as applicable. Any error, continuation or retry behavior beyond this follows the participating Operations' declared contracts, not an automatic Routine policy. Previously performed effects are not implicitly rolled back.

### Saving, loading, inspection and modification

The core provides the same definition-management behavior to the advanced dashboard and any future authorized automated authoring mechanism. The owner can create a definition, see and modify its input/outcome contract, member identities, references, order and argument/result mappings, save it, reopen it, and invoke it or use it as a constituent without writing application code. The saved form is readable/editable ordinary data; its actual format, storage location and IPC encoding are not selected here.

**Proposed save/load rules:**

- Saving a runnable definition checks that constituent targets can be resolved, references and bindings are structurally valid, required constituent inputs have sources, output references exist, and direct or indirect cycles in structural Routine membership are absent. Repeated use of the same Operation is valid; recursive *nesting* is not a self-referential execution cycle. Dynamic input validity still belongs to the invoked Operation.
- A rejected save reports the relevant defective member or binding and leaves the previous saved runnable definition intact. A saved valid definition is rediscoverable after loading/restarting the core and remains executable as an Operation. Reopening preserves its inspectable composition, rather than merely restoring a compiled procedure.
- Updating a Routine normally replaces the saved definition under the same identity; subsequent invocations use the update. When other Routines use it, the owner first sees the affected Routines and chooses **Update**, **Save as new version** or **Cancel**, as specified below. Keeping an already-running invocation on the definition it started with remains a **proposed invocation-consistency choice**.
- If a referenced Operation later becomes unavailable or a saved dependency cannot be resolved, the affected Routine remains available for owner inspection/correction but must not claim to execute successfully. No silent deletion, substitution or migration of constituents is implied. Definition deletion/dependency policy is outside this contribution and cannot be inferred from the proposed `MGMT-04` removal capability.

### One functional path for all callers

The resident core owns the available-operation index, invocation, and Routine definition loading/validation/execution. The advanced dashboard requests descriptions, presents input and edit controls, invokes Operations and inspects applicable outcomes **through the core**. A provisional companion CLI uses that same core functionality and the same logical invocation/result and owner-interaction exchanges across local IPC; the later companion UI replaces its presentation, not the Operation or Routine implementation. An Operation or Routine invoked internally uses the **same core invocation semantics** without needing to loop through frontend IPC.

At the logical boundary, discovery identifies the target and its applicable contract; invocation carries that target and its arguments; results or continuing interactions are associated with the originating call; definition management reads and writes the same saved Routine definitions the core executes. The precise request shapes, IPC transport, result presentation, pending-interaction lifecycle and persistent storage technology belong to their respective SDD work areas. The CLI must not depend on diagnostic stdout produced inside an Operation to obtain a meaningful result.

### Observable invariants and minimum integration evidence

These are **proposed design checks**, mapped to existing candidate MVP requirements and integration cases, not new product requirements or reports of executed tests.

| Check | Observable requirement for independent implementations | Trace |
| --- | --- | --- |
| OR-01 — Discovery/direct call | The dashboard lists an available Operation with its actual inputs/outcomes, accepts a valid argument set and invokes the identified functionality; missing required input does not result in a fabricated call or success. | `FUNC-01/02/09`, `MGMT-01/02/03` |
| OR-02 — Durable owner editing | Create, save, reopen and invoke a Routine; edit one member binding, save, reload and show that a later invocation uses the changed definition without a new compiled class. | `FUNC-04/05/08`, `DATA-02`, `INT-03` |
| OR-03 — Composition/results | A Routine forwards an input to one constituent and its returned value into another; its exposed result matches its declared mapping. Reusing the same constituent target twice remains two distinct occurrences. | `FUNC-06/07`, `INT-04` |
| OR-04 — Nested reuse | A saved Routine is discoverable as an Operation and is called as a constituent of another Routine; the outer input/result bindings work across the nested boundary. When that child is edited, the owner sees affected Routines: **Update** changes what they invoke next time, **Save as new version** leaves their references unchanged, and **Cancel** makes no change. | `FUNC-06/08`, `INT-04` |
| OR-05 — Structural distinction | Inspecting a definition shows only its saved constituent occurrences as membership. If an Operation-valued argument is implemented, passing it to an ordinary Operation leaves that receiver's membership/type unchanged. | `FUNC-03`, `INT-05` |
| OR-06 — Invalid/unavailable dependency | A dangling reference, membership cycle or missing required binding is reported with enough detail to fix it; a previous valid saved definition is not overwritten by a rejected edit. Operation-specific unsuccessful values are not silently converted into a global retry. | `FUNC-04/09`, `MGMT-04`, `INT-03/05` |
| OR-07 — Shared behavior | Direct dashboard, provisional CLI and internal invocation of the same Operation with the same applicable arguments reach the same core behavior and operation-specific outcome; only presentation differs. | `FUNC-02`, `INT-02`; Stage 1 companion draft |

`INT-06` (cross-activity information), `INT-08` (pending owner interactions) and `INT-12` (real OS use) are related integration cases but require the separate information, interaction and resource contracts; this section does not claim to complete them. No executable application or integration tests are present for these checks at the SDD-only stage.

### Owner decision — editing a reused Routine

When the owner saves changes to a Routine used by other Routines, the advanced dashboard lists the affected Routines and offers **Update / Save as new version / Cancel**:

- **Update:** replace the existing definition; affected Routines use that change on their next invocation.
- **Save as new version:** save the edited definition as another reusable Routine; the original definition and existing references remain unchanged.
- **Cancel:** make no changes.

If no other Routine uses it, the edited definition can be saved normally. This is the **owner-selected behavior for reused Routines**, resolving the earlier open decision. It requires inspecting existing Routine references, not an automatic version-history system or a new class per version. The separate question of changes during an already-running invocation remains the proposed invocation-consistency choice above.

## Companion interaction draft: CLI first, UI later

Stage 1 must **design** the ordinary companion interaction alongside the advanced dashboard. The first runnable skeleton can render that interaction through CLI messages and prompts; the later companion UI may provide richer presentation. The CLI is a provisional **frontend/presentation**, not a console-output dependency of the resident core, an additional runtime authority or a separate execution engine.

The detailed design must make at least these user-observable paths implementable:

- **Direct invocation and result:** The owner invokes available functionality; the presentation conveys the operation-specific result or outcome only as appropriate to that functionality. A universal conversational acknowledgment is not required.
- **Core-initiated communication:** Functionality may initiate a notification, question or choice. Presentation receives enough information to display it meaningfully without deciding what the originating functionality meant.
- **Response and continuation:** When an answer is required, the presentation can convey the reply back to the originating functionality; the core associates the reply with the pending interaction and continues according to that Operation's contract. Other activities are not blocked.
- **Disconnect and reconnect:** Closing a CLI or later graphical frontend does not stop the resident core. The next frontend can discover relevant retained results and pending interactions, rather than depending on messages printed during a previous session.

The SDD must identify the **necessary exchange content** (such as the invoked functionality, relevant result, interaction origin, expected input and correlation of a pending reply) without inventing a global message taxonomy, mandatory chat format or generic exception/retry envelope. The advanced dashboard and the provisional companion presentation must reach the **same underlying core functionality** through the accepted local IPC boundary.

A simple first-skeleton walkthrough is sufficient to validate the concept: start the resident core, connect a CLI presentation, invoke an available Operation, display its applicable outcome, present an interaction originating in the core, send an answer when needed, then disconnect and reconnect to access pending/relevant state. This is a **design validation path**, not evidence it currently works.

## Computational resource contention and model residency: required design work

**Status: SDD problem statement, not an adopted implementation policy.** Shared bounded computation is already part of the accepted architecture (ARCHITECTURE.md §§4–5). The engineer has explicitly identified an implementation-critical gap: multiple Operations may invoke the same or different computational implementations while model instances occupy scarce RAM/VRAM; loading on every invocation can make repeated interaction unacceptably slow. Stage 1 experimentation must make these costs observable, not hide them behind a generic "call model" interface.

The detailed design must determine **who owns and reuses an actual loaded implementation**, independently of any individual Operation or frontend session, and what happens under resource contention. It must address:

- **Cold versus warm execution:** distinguish initial load and setup time from actual inference time; determine when an implementation remains resident for subsequent Operations and when it is released. A Routine must not need to manage model life cycles itself.
- **Shared use:** specify what happens if two independent Operations need the same loaded implementation, or different implementations competing for the same constrained RAM/VRAM. Avoid unbounded duplicate loads and uncontrolled memory growth; do not assume all models fit concurrently.
- **Admission, waiting and alternatives:** define the relevant behavior when computation is busy or cannot be loaded: reasonable waiting/queuing, operation-specific fallback, explicit unavailability, cancellation or deferred execution as applicable. An Operation that does not depend on the constrained implementation must remain usable. Do not introduce a universal retry or activity scheduler.
- **Latency and responsiveness:** include resource-acquisition wait, cold/warm setup and execution in owner-perceived latency. Companion interactions and advanced dashboard controls should not be blocked merely because a separate computational activity is expensive.
- **Observability and experiments:** establish how the advanced dashboard or diagnostics can show applicable loaded/idle/busy state and the resource/latency measurements required to compare policies on actual target hardware.

**Candidate baseline to evaluate, not an approved architecture:** Reuse a loaded implementation across interested Operations; serialize or bound requests where the engine/device cannot support safe parallel inference; keep frequently reused implementations warm for a measured idle period; release or replace them when the resource budget requires it; and allow an Operation to return its own unavailable outcome or use a cheaper method when appropriate. Test the cost of keeping models resident against cold reloads and pressure from competing workloads before committing to a particular policy or manager.

The SDD must produce a **selected, justified realization** or a concrete engineer decision question, not merely restate "support concurrency." In particular, provide testable behavior for (1) consecutive cold/warm invocations of one implementation, (2) two independent Operations requesting a shared implementation, (3) contention between different implementations on memory-limited hardware, and (4) normal non-model Operations and frontend interactions while computation is busy. Record what can be verified before an inference engine exists and what needs actual device measurements. Do not infer that PAC1's preliminary hardware or timings are already verified current benchmark results.

## Design work to complete in this Plan

The SDD needs coherent, implementable contracts and traceable verification across these connected concerns:

1. **Invocation and composition:** Operation discovery and callable interfaces; Routine composition and nested execution; load/edit/save of definitions; use of constituent inputs/results; distinction between definition membership and transient invocation arguments.
2. **Core, frontend, advanced dashboard and companion interaction:** Process lifetime, local IPC exchanges and reconnection; owner-facing access to discovery, invocation, definitions, relevant results, configuration and activity; **draft the companion-facing interaction contract with a CLI presentation path for the first working skeleton**, allowing later graphical presentation without new core execution semantics.
3. **Retained information, activities and owner interactions:** Persistence sufficient for reuse and editing; independent activity and meaningful pending interactions; answer delivery/continuation when applicable; observable behavior while the frontend is absent.
4. **Ordinary resources and bounded computation:** How exposed functionality uses OS/software and available computational implementations, including operation-specific unavailability, **model residency, shared engine reuse, concurrent resource contention, cold/warm latency, memory limits and measurement-driven selection of the simplest workable policy**.
5. **Implementation decisions and verification:** Technology selection justified by the contracts and hardware constraints, dependency/order of executable increments, and testable acceptance relationships to the approved staging and relevant MVP identifiers. Distinguish proposed resource policy and actual measured resource behavior.

Design contributions must specify **observable outcomes, minimum necessary data/exchange contracts and important invariants**. Where a choice remains open, record its alternatives and actual consequences rather than silently imposing an implementation. No staged content here is a substitute for the engineer's acceptance of a consequential design decision.

## Verification reference

The candidate MVP's integration cases `INT-01`–`INT-12` are the product-level verification reference. Relevant Stage 1 evidence includes frontend reconnection, owner invocation and editing of saved nested Routines, information reuse, independent activities and interactions, and optional computation without loss of unrelated functionality. The provisional CLI path should exercise the same result and interaction exchanges intended for a later companion UI; merely printing core diagnostic logs does not demonstrate this contract. The SDD must relate proposed design decisions to these behaviors without copying their entire table or inventing domain-specific applications.

**Current state:** Operation/Routine functional contracts are proposed above; the remaining connected design work is not yet complete. There is no claimed product implementation or executable verification.
