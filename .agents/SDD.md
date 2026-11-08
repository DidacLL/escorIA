# escorIA — Specification-driven implementation

**Status:** Working SDD approach, for engineer review with [MVP.md](MVP.md).  
**Established references:** [NORTHSTAR](../NORTHSTAR.md), [PRODUCT](../documentation/PRODUCT.md), [ARCHITECTURE](../documentation/ARCHITECTURE.md).

## 1. Why SDD here

Several AI sessions may implement escorIA independently. They need one agreed target and compatible interfaces instead of making their own assumptions about the assistant.

SDD means **accepted behavior → necessary design decisions and interfaces → verifiable contracts → implementation and tests**. It does not mean a new agent framework, a catalogue of mandatory primitive Operations, or engineering work devoted to producing specifications instead of software.

The [MVP specification](MVP.md) establishes a proposed **application** to deliver. Its owner-visible behaviors—not illustrative technical verbs—are the starting point for implementation.

## 2. Requirements and authority

The authoritative established references are:

- **PRODUCT.md:** intended functionality and owner experience; examples are illustrative.
- **ARCHITECTURE.md:** the resident core/frontend boundary and Operation, Routine, information, interaction and computation relationships.
- **NORTHSTAR.md:** delivery priorities, model uncertainty and owner sovereignty.

MVP.md is a first-release proposal until accepted by the engineer. An implementation decision becomes binding only after it is selected for that implementation. PAC1 records academic hypotheses, not demonstrated semantic competence or a compulsory software design.

A collaborator distinguishes these states: **established**, **proposed**, **accepted for implementation**, and **implemented and verified**. Committing a Markdown draft is not approval; running CI for documents is not product verification.

## 3. Close the MVP before designing its tests

The first decision is whether the **whole first-release behavior** in MVP.md is correct: ordinary assistant use, advanced dashboard, retained information, computer functionality, owner-editable Routines, continuing interaction and appropriate computation. The engineer can change scope or priorities without rewriting established architectural relationships.

Once those behaviors are accepted, specify their **observable contracts**. For an owner request, record:

1. What context or input the application has.
2. What the application does with that input, including access to existing functionality.
3. What the owner sees or can inspect.
4. What information or continuing work is changed.
5. What occurs when the relevant functionality or computation cannot complete.

Specify an end-to-end outcome from the owner's perspective. Do not start by inventing Operation categories, deciding a minimum count of primitives, or selecting a random one-scenario demonstration. It is legitimate for multiple owner outcomes to reuse one Operation or Routine.

**Only after behavior is explicit** should executable acceptance cases be written. Those cases check the agreed behavior, not assumptions supplied by an AI coding agent.

## 4. Make the shared contracts concrete

Before agents implement two sides of a boundary, settle the contract they will share. These are **interfaces**, not mandatory software modules.

**Core/frontend:** the selected platforms and process start/reconnect behavior; the bidirectional local IPC transport and message exchanges required for owner requests, results, core-initiated interactions and reconnection. Frontend code presents the information; core code retains application functionality.

**Invocable functionality:** how an exposed Operation is called, supplied arguments, returns a result and is discoverable for direct UI access and composition. Each actual function defines its own meaningful outcomes, including absence and failure. The callable interface must not classify functions by whether they touch files, consult a model or prompt a person.

**Routine definitions:** the portable persistent representation of constituent Operation references, nested Routines, arguments, results and any selected control flow; how the dashboard creates and changes it; how the core loads and executes it. Passing an Operation reference as a call argument remains different from including it in a Routine definition.

**Retained information:** storage and access appropriate to the agreed owner behavior and persistent Routine/activity data. Existing filesystem files remain ordinary files. Do not invent a universal semantic memory or a second storage subsystem for dashboard-only use.

**Owner interaction:** the exchanges required to display results, present a question or choice and return the response to an activity. Continuation semantics must be sufficient for the chosen behavior, without presupposing a generalized scheduler.

**Computation:** the bounded task, actual local implementation and the input/result consumed by a function. The implementation may be an algorithm or model; correctness and usefulness are measured on real data, not presumed from output format.

The core runtime, frontend toolkit, storage representation, IPC and inference integration have **not** yet been chosen. Select them against the application's actual needs and hardware constraints, recording decisions once so independent contributors cannot choose incompatible alternatives.

A straightforward elementary function can receive an ordinary contract and unit test during implementation. It does not need a product feature document or an approval cycle merely because it is callable.

## 5. Implement a complete application, incrementally

Use coherent integrated increments of the **same application**, rather than separate scenario-specific prototypes.

A sensible dependency order is:

1. Settle the MVP behavior in [MVP.md](MVP.md).
2. Decide the initial technology and shared interfaces required to run the resident core and frontend.
3. Establish a genuinely running assistant/dashboard connected to that core; expose and invoke real functionality.
4. Add the retained information, composition and owner-interaction behavior specified for the MVP, reusing the same invocation mechanism.
5. Integrate bounded local computation in real functionality and evaluate what it contributes.
6. Complete the specified user-facing behaviors, measure limitations and verify them end to end.

This describes dependencies, not separate mandatory PRs, agents or subsystems. Independent implementation can proceed in parallel once its common contracts are accepted. Nothing here demands sophisticated concurrency or full implementation of the future escorIA product.

## 6. Verification follows specification

After agreeing on behavior, verification should cover:

- **Owner result:** actual UI interaction produces the specified useful outcome, not a simulated success or console-only demo.
- **Shared behavior:** assistant, dashboard and Routines invoke the same functionality, rather than independently reproducing it.
- **Persistence and continuation:** the specific information or activity survives disconnect or restart when required by its contract.
- **Function behavior:** Operations return their declared results for representative inputs, including their operation-specific inability to complete.
- **Model uncertainty:** factual correctness is evaluated separately from whether the application invoked inference correctly. Incorrect model contributions must not be silently counted as successful semantic decisions.

The specification is not itself test evidence. Tests and results belong to the code changes that implement the agreed contracts.

## 7. AI development handoffs

An AI implementation task identifies the **accepted behavior and relevant interface**, the actual files and branch it owns, the completion condition and the checks to run. Read only the necessary established references and current contracts. Follow the existing PR/branch coordination in [AGENTS.md](../AGENTS.md); do not create duplicate project-state documents or another orchestration process.

When implementation reveals a genuine missing decision, identify the smallest decision that affects the agreed behavior or interface. Do not expand that into a new architectural taxonomy, a generalized recovery scheme, a redesign of the MVP or a speculative product requirement.

A contribution is complete only when its code is present, integrated and verified. Document proposals as proposals, and report failures accurately.

## 8. Immediate handoff

Review the **actual application behavior** in MVP.md. Correct it if needed, then accept it as the target for implementation. Next, settle the common technology and IPC/Routine interface decisions necessary to begin the running application. **Do not postpone this behind an arbitrary operation inventory or preemptively write tests for an undefined MVP.**
