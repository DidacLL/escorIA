# escorIA — Spec-driven development (SDD) working specification

**Status:** proposal for engineer review. Companion to [MVP.md](MVP.md). Neither document supersedes [PRODUCT.md](../documentation/PRODUCT.md) or [ARCHITECTURE.md](../documentation/ARCHITECTURE.md).

## 1. Purpose

AI collaboration must **implement the same escorIA**, rather than inventing a product on each task. The specification is a contract between the accepted product design, implementation and tests. It must describe the actual application to deliver, not a generic agent system, a single demonstration path or a collection of disconnected technical capabilities.

SDD does not add a framework or require a new format for every design thought. Keep the minimum versioned material needed for independent contributions to remain coherent.

## 2. Source and decision status

Follow this order when preparing or implementing work:

1. [NORTHSTAR.md](../NORTHSTAR.md), [PRODUCT.md](../documentation/PRODUCT.md) and [ARCHITECTURE.md](../documentation/ARCHITECTURE.md) remain the accepted source of product and system relationships.
2. The **engineer-accepted parts** of [MVP.md](MVP.md) determine the first-release target; until accepted, they remain working proposals.
3. Engineer-accepted implementation decisions and concrete interface contracts determine coding choices.
4. [PRODUCT-EXPLORATION.md](PRODUCT-EXPLORATION.md), prior prototypes and PAC documents can explain context and hypotheses. They do not create requirements automatically.

Distinguish four statuses in PR descriptions and handoffs: **established**, **proposed**, **accepted for implementation**, and **implemented/verified**. A draft becoming longer, being committed or passing an unrelated CI check does not change its status.

When there is a conflict, identify the exact statement and source. Do not quietly replace a definition by a model's preferred design pattern.

## 3. Specification boundaries must reflect the architecture

The application has different concerns, but these are **not classes of Operations**:

**User-facing behavior.** Specify what the owner can accomplish and observe in the assistant, how conversation and action coexist, what happens when a request is understood or unresolved, and how the dashboard exposes the same functions. This concerns the experience of the application; it does not dictate whether its result came from a Routine, algorithm or model.

**Core/frontend relationship.** Specify which process owns execution and information, and which bidirectional IPC exchanges are necessary for actual owner requests, core-initiated interactions and reconnection. Avoid a second business implementation in the frontend.

**Operation invocation.** Specify the signature and observable behavior of each **actual exposed Operation**, regardless of whether its implementation uses the filesystem, stored records, OS APIs or model inference. Internal helpers do not need public operation contracts. Error and retry behavior belong to the Operation's particular semantics.

**Routine composition.** Specify how an owner can assemble, persist, inspect and edit a Routine that itself satisfies the Operation relationship. Its constituent Operations define structure; temporary references passed as call arguments do not. Do not introduce a separate "computational operation", "interaction operation" or "filesystem operation" type hierarchy.

**Information and activity.** Specify what the selected functionality retains and when another Operation can reuse it; how owner inspection/editing works; and what state continuing activities actually require. Ordinary filesystem resources remain ordinary resources.

**Computation and interaction.** A computation supplies a result; an owner interaction exchanges information with a person. Either may be used within a Routine, but neither is a second functional model. Specify the computational task/implementation and the actual interaction separately when a feature requires them. Do not assume semantic correctness, a global confirmation gate or permanent inference.

These boundaries prevent one team from implementing “natural requests” as an isolated feature while another implements a disconnected Routine system. They also prevent storage mechanisms or computational methods from masquerading as product features.

## 4. Specify useful behavior before assigning code

For each selected owner outcome, write a short behavior contract:

- **Owner intention and available context:** what the owner is trying to do, with inputs actually available to the application.
- **Invocation path:** what exposed functionality is reached and how the assistant and dashboard can access it.
- **Observable result:** what the owner receives or can inspect, including when the result is unavailable or unresolved.
- **Information affected:** what changes, what persists and what remains an ordinary owner-managed resource.
- **Acceptance cases:** concrete inputs/actions and checkable outputs or state.

The contract then determines whether existing Operations already suffice, whether a new Operation is needed, and whether a Routine composed from existing ones supplies the behavior. **Do not begin by generating a catalogue of verbs and presenting it as the user experience.**

One source of behavior must serve UI invocation, assistant invocation and composition; otherwise the task is not integrated into escorIA.

## 5. Specify actual implementation interfaces

Write only contracts needed by approved implementation work. The first set of decisions must resolve the dependencies of a runnable, extensible application:

| Contract/choice | What must be unambiguous | Status |
|---|---|---|
| Core and frontend technologies | How the resident core starts, what frontend runs and how they are deployed on the initial OS | Open |
| Local IPC | Request, result, core-initiated exchanges, connection/reconnection and correlation when needed | Open |
| Invocable Operation interface | How exposed functionality accepts arguments, returns results and is made discoverable to callers and the dashboard | Open |
| Routine definition | How nested constituent Operations, invocation arguments and result use are represented, edited, loaded and executed | Open |
| Retained information | Representations and locations needed by the actual chosen owner outcomes, including saved Routines | Open |
| Assistant interaction | How owner input, short conversational responses, known actions and unresolved requests reach the shared functionality | Open |
| Owner-directed interaction | How a running activity asks, notifies or receives an answer through the frontend | Open |
| Local computation | Initial useful bounded contribution, actual implementation, input/output, resources and evaluation | Open |

“Open” here means **a decision to make**, not a missing subsystem to invent. These choices have no accepted language, schema or transport yet. When selected, record the choice once where the implementers will find it and write tests against it.

Avoid universal input/output envelopes, special capability registries, workflow DSLs, broad concurrency support or permission hierarchies unless an approved behavior actually calls for them.

## 6. Test structure

A specification is ready for implementation when another collaborator can determine **what observable result would pass** without guessing.

Use three levels of evidence, as applicable:

1. **Operation-level:** invoke the actual exposed Operation with concrete data; check its declared result and relevant changes. Do not test hidden implementation details as though they were user features.
2. **Composition and process integration:** exercise persisted Routines, shared data, core/frontend exchanges and continuity from the real application boundary.
3. **Owner-facing end to end:** perform the specified owner action in the assistant or dashboard and inspect the actual result from the same core. Validate real useful outcomes, not synthetic demo screens.

Map these tests to [MVP.md](MVP.md)'s A-01–A-09 integration evidence **and** the selected owner-outcome contracts. Passing a mechanism test alone does not establish a usable application.

When inference is involved, record the literal input, output, implementation details and resource use appropriate to the experiment. Test whether the software handles the result according to the Operation's contract; measure semantic correctness separately. A wrong model result is data for evaluation, not automatic proof that the entire application failed or succeeded.

## 7. Work across AI sessions

Each implementation task must supply only the details necessary to act:

- The accepted owner outcome and exact contract or requirement it serves.
- The relevant existing files/interfaces and branch or Plan PR.
- Observable acceptance cases to execute, and any constraints from the accepted architecture.
- The change's scope and any unresolved **blocking** implementation decision.

A worker changes the relevant code, runs checks, records actual results and commits to the intended branch. A coordinated Plan uses the existing PR branch and GitHub records under [AGENTS.md](../AGENTS.md). There is no need for another task-state system or new roles beyond the established collaboration process.

A worker must not silently choose a different runtime, introduce a new Operation taxonomy, define product behavior from one scenario or make model intelligence an execution prerequisite. If a contract is insufficient for a public interface decision, return the smallest specific unresolved decision; do not redesign the architecture.

**Review criterion:** The changed code fulfills the accepted behavior, remains integrated with the common core and interfaces, and passes the relevant tests. More components or more documentation are not themselves progress.

## 8. Next executable handoff

The repository currently contains accepted product and architecture references but no escorIA application implementation. This working proposal advances two things: a coherent **application target** in [MVP.md](MVP.md), and a way to derive code contracts without losing its design.

The next specification work is **not** another architecture report. It is:

1. Engineer reviews the **complete** MVP proposal against PRODUCT.md and ARCHITECTURE.md, without arbitrary reductions or an invented initial taxonomy.
2. Select the concrete first useful outcomes and the minimum exposed Operations they actually need. Keep the assistant UI, dashboard, core, routines and information as one application rather than competing "feature families".
3. Select the technologies and define the few interface contracts needed to start the actual resident core and frontend.
4. Assign implementation against those contracts and verify owner-facing results as functionality accumulates.

This order does not require finishing the future product, or reducing the MVP to a single demonstration. It makes the **first usable application** the target of every subsequent implementation task.

**Do not call this draft approved or implemented until the engineer accepts it and code exists.**
