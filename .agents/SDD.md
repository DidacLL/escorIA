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

**Current state:** Design work is not yet completed in this draft. There is no claimed product implementation or executable verification.
