# escorIA — Stage 1 implementation architecture view (ongoing discussion draft)

**Status:** Ongoing discussion draft. This is **not** an approved architecture, not an amendment to the accepted references, and not implementation-ready. Its presence in the repository implies no approval and no merge decision.
**Author:** Instinct (AI assistant collaborating with the engineer), written at the engineer's request on 2026-11-18.
**Provenance:** Derived from `NORTHSTAR.md`, `documentation/PRODUCT.md`, `documentation/ARCHITECTURE.md`, `.agents/MVP.md` and `.agents/SDD.md` on branch `plan/stage1-foundation-sdd` (PR #13). Those contracts constrain this view, but the decomposition, naming and conceptual classes below remain **proposals under discussion**, even where they are consistent with the contracts. Rejected PRs #8/#9 were used only as failure evidence (see `.agents/DRIFT.md`), never as design input.

**Reading key:**

- **[established]** — from the accepted references (`ARCHITECTURE.md`, `PRODUCT.md`, owner decisions recorded in `.agents/MVP.md` / `.agents/SDD.md`).
- **[proposed]** — detailed-design proposal from `.agents/SDD.md`, or a decomposition/naming proposed *by this document* for discussion.
- **[open]** — a genuine unresolved decision; nothing here settles it.

## 1. Process view [established]

- **Resident core** (Java 25 LTS/OpenJDK): owns all exposed functionality, invocation, definitions, retained information, continuing activity, pending interactions and computational residency. Runs with or without any frontend.
- **Frontends** (Swing/AWT advanced dashboard; provisional CLI): presentation and owner input only. Both use the same persistent bidirectional Java NIO local socket IPC and the same logical exchanges. A frontend never executes functionality itself, never substitutes for an unavailable core, and its exit never stops the core.
- **Reconnection:** on attach, the frontend reads the core's authoritative state and subscribes to live updates; a core-incarnation reference distinguishes a restart from a reconnect.

## 2. Core responsibility view [proposed decomposition of established behavior]

Responsibilities the core must account for. These are **responsibilities, not a demand for eight Java manager classes**; how they package into modules, interfaces and classes is implementation work that this view deliberately does not do.

| Responsibility | What it must do | Trace |
| --- | --- | --- |
| Operation index | One inspectable catalogue of callable Operations, including saved Routines: stable identity, purpose, real input requirements, outcomes/availability. No second UI-specific catalogue; no Operation families. | `OR-01`, `FUNC-01/02` |
| Invocation | Resolve the target, check required inputs are supplied, execute, issue an opaque invocation reference when results/continuations must be correlated. Identical semantics for dashboard, CLI, nested Routine and activated activity. | `OR-03/07`, `IPC-02` |
| Routine definition management | Load/save/validate definitions as ordinary data; reject cycles, dangling references and unresolvable bindings while preserving the last valid saved definition; apply the owner-decided **Update / Save as new version / Cancel** choice; freeze a running instantiation's nested definitions until it finishes. | `OR-02/04/06`, D3 |
| Activity establishments | Saved identity, target, configured inputs, activation condition bound to a real clock/event source, enabled flag; evaluation with a defined occurrence edge; no unbounded tight loops. | `RI-03/04` |
| Pending interactions | Record a question before presenting it; accept a reply at most once; survive frontend disconnect; invalidate on core restart. | `IPC-04/08`, `RI-06` |
| Retained information | SQLite-backed application records plus ordinary owner files by reference; truthful saves; nothing durable unless functionality explicitly retains it. | `RI-01/02/08` |
| Computational residency | Shared loadable model handles with lifecycle states; admission policy open (D4). Unrelated core behavior never waits on it. | `CR-01–07` |
| IPC | Attach/detach, core-incarnation reference, per-request technical correlation, core-initiated delivery, authoritative state read plus live updates. | `IPC-01/08` |

## 3. Conceptual class view [proposed]

Concepts, not final Java types. Ownership and lifetime are stated because they are what implementation workers most often get wrong.

| Concept | Kind | Owned by | Lifetime |
| --- | --- | --- | --- |
| `Operation` | [established] | core | While the functionality is available |
| `Routine` | [established] | core | A specialization of `Operation`; behavior defined by loadable data, never a generated class |
| `OperationDescriptor` | [proposed] | core index | Long-lived while the Operation is available |
| `RoutineDefinition` | [proposed] | core; durable in SQLite | Persistent; owner-editable; a running instantiation sees a frozen view (D3) |
| `ConstituentOccurrence` / `Binding` | [proposed] | part of a `RoutineDefinition` | As durable as the containing definition |
| `Invocation` | [proposed] | core | Duration of the call; inspectable while relevant; references invalid after core restart |
| `PendingInteraction` | [proposed] | core | Until resolved/withdrawn, or core restart (D2) |
| `Establishment` | [proposed] | core; durable | Survives frontend and core restarts as configuration (not as running work) |
| `ActivationCondition` | [proposed] | part of an `Establishment` | Bound to a real clock/event/observation source with a defined occurrence edge |
| `ModelHandle` | [open — D4] | core residency; borrowed by invocations | Transient; never persisted; admission policy undecided |
| Core-incarnation reference | [proposed] | core | One per core process run; distinguishes restart from reconnect |

```mermaid
classDiagram
    Operation <|-- Routine : specializes
    Routine ..> RoutineDefinition : defined by (loadable data)
    RoutineDefinition *-- ConstituentOccurrence
    ConstituentOccurrence ..> Operation : references (may be a Routine)
    ConstituentOccurrence *-- Binding
    OperationDescriptor ..> Operation : describes
    RoutineDefinition ..> OperationDescriptor : exposes own contract in same index
    Invocation ..> OperationDescriptor : targets
    PendingInteraction ..> Invocation : originated by
    Establishment ..> OperationDescriptor : target
    Establishment *-- ActivationCondition
    ModelHandle ..> Operation : borrowed access (D4 open)
```

## 4. Behavioral flows [proposed, conceptual]

**Invoke.** Frontend attaches, reads state, discovers, invokes with declared arguments. The core acknowledges and returns an invocation reference; results/progress arrive under that reference. A transport failure is visibly distinct from an operation-defined unsuccessful result.

**Pending choice across reconnect.** An Operation emits a question; the core records it *before* presenting. The CLI disconnects; the dashboard attaches and sees the same pending question. An invalid reply leaves it pending; a valid reply is accepted exactly once; a duplicate or stale reply cannot continue twice.

**Clock activation.** An enabled establishment's condition reaches a real occurrence edge; the core invokes the target through the ordinary invocation path; the association is inspectable on the dashboard. A core restart reloads establishments but never claims interrupted work resumed (D2).

## 5. Open decisions this view must not settle [open]

- **D4 — model residency/admission policy.** Isolated inside the computational residency responsibility. Nothing else in the design depends on its outcome; no queue limits, timeouts, idle-retention or one-model policy are assumed.
- **D6 — simultaneous frontends.** Stage 1 proves one frontend with reconnect; reply deduplication lives core-side regardless. This view does not require reopening D6.

## 6. Explicit exclusions (guardrails)

From `.agents/DRIFT.md` and the rejection rationale of PRs #8/#9. This view must not introduce, and reviewers should reject any refinement that adds:

- Operation families or taxonomies; a separate "composite routine" type.
- A universal retry/failure envelope, workflow controller, scheduler or plugin/provider/security layers.
- A workflow DSL or generic expression language in Routine definitions.
- A universal semantic schema for retained information, or persistence of everything.
- Any claim that this document is approved, implementation-ready, or that code exists.

## 7. Pending discussion

1. Does the responsibility decomposition in §2 match the engineer's intended abstraction level, or is it already too close to implementation structure?
2. Which concepts in §3 deserve to become named interfaces/types in code, and which should stay design vocabulary?
3. Should this view eventually merge into `.agents/SDD.md` as a structural section, or remain a companion document?
