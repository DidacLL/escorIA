# escorIA — Stage 1 experimental foundation: detailed design

**Status:** Working SDD draft under the Stage 1 design Plan; not an accepted architecture amendment or an implementation contract until reviewed and approved.
**Engineering references:** `NORTHSTAR.md`, `documentation/PRODUCT.md`, `documentation/ARCHITECTURE.md`, and the owner-approved staging decisions in `.agents/MVP.md`.
**Scope:** The experimental foundation of one escorIA product, not a second product, a general-purpose agent framework or a catalogue of domain applications.

## Purpose and acceptance boundary

Stage 1 must provide a resident assistant foundation and a usable **advanced dashboard** in which the owner can inspect and invoke Operations, define and edit Routines, compose and execute them, retain applicable information and observe relevant activity, results and interactions. It must support genuine experimentation with reusable functionality before the owner chooses Stage 2 use cases. A polished companion interface is not a prerequisite for Stage 1.

This document develops the implementation design for that scope. It does not assert that code exists, that the complete candidate MVP has been approved, or that every proposed integration test must pass before the first experimental increment. Its eventual implementation decisions require review against the accepted product/architecture and the project's resource constraints.

## Established design constraints

- **Runtime boundary:** An independently resident core and a separately running frontend communicate through bidirectional **local IPC**. The frontend can reconnect without stopping the core's continuing work. The transport and detailed exchange protocol are undecided.
- **Shared functionality:** An `Operation` exposes reusable callable functionality and defines its own inputs and outcomes. A `Routine` is also an `Operation`, defined as persistent, portable, owner-inspectable and owner-editable *composition* of Operations, including nested Routines. Its definition is ordinary loadable data; no general workflow DSL or universal serialization framework is required. Operation-valued invocation arguments, when used, do not become constituent Routine composition.
- **Owner access:** The advanced dashboard must use the same underlying functions and relevant information as automatic activity, rather than a parallel development-only execution path. Owner authoring, editing and inspection belong to Stage 1.
- **Information and activities:** Retained information is independent of a model context and can be shared by separate activities at different times. The core may maintain activity while the frontend is closed. A pending interaction is associated with its originating functionality; receiving an answer and continuing are distinct behaviors. No arbitrary in-flight recovery across core restarts is implied.
- **Computation and OS integration:** Conventional code and native OS facilities are first-class resources. Bounded computation may use an algorithm, rule or model when useful; an unavailable inference implementation must not disable unrelated functionality. No global plugin, inference-governance, scheduler or security hierarchy is implied by the accepted architecture.

These are relationships and constraints, **not a required list of classes, modules or services**.

## Design work to complete in this Plan

The SDD needs coherent, implementable contracts and traceable verification across these connected concerns:

1. **Invocation and composition:** Operation discovery and callable interfaces; Routine composition and nested execution; load/edit/save of definitions; use of constituent inputs/results; distinction between definition membership and transient invocation arguments.
2. **Core, frontend and advanced dashboard:** Process lifetime, local IPC exchanges and reconnection; owner-facing access to discovery, invocation, definitions, relevant results, configuration and activity, without assuming a particular presentation toolkit.
3. **Retained information, activities and owner interactions:** Persistence sufficient for reuse and editing; independent activity and meaningful pending interactions; answer delivery/continuation when applicable; observable behavior while the frontend is absent.
4. **Ordinary resources and bounded computation:** How exposed functionality uses OS/software and available computational implementations, including operation-specific unavailability and resource-limited behavior.
5. **Implementation decisions and verification:** Technology selection justified by the contracts and hardware constraints, dependency/order of executable increments, and testable acceptance relationships to the approved staging and relevant MVP identifiers.

Design contributions must specify **observable outcomes, minimum necessary data/exchange contracts and important invariants**. Where a choice remains open, record its alternatives and actual consequences rather than silently imposing an implementation. No staged content here is a substitute for the engineer's acceptance of a consequential design decision.

## Verification reference

The candidate MVP's integration cases `INT-01`–`INT-12` are the product-level verification reference. Relevant Stage 1 evidence includes frontend reconnection, owner invocation and editing of saved nested Routines, information reuse, independent activities and interactions, and optional computation without loss of unrelated functionality. The SDD must relate proposed design decisions to these behaviors without copying their entire table or inventing domain-specific applications.

**Current state:** Design work is not yet completed in this draft. There is no claimed product implementation or executable verification.
