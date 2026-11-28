# **escorIA — Refined next steps**

With these clarifications, I would significantly change the order of work.

**The immediate objective should be to produce an architecture that is sufficiently precise for a team of AI agents to implement consistently, without prematurely committing escorIA to unnecessary technical choices.**

This is different from preparing an architecture for a conventional team of developers.

A human developer can notice ambiguities, discuss intentions, and make coherent decisions across several modules. Multiple AI coding agents may independently fill the same gaps with different assumptions, producing components that appear correct individually but do not work together.

For escorIA, that risk is particularly high because Operations, Routines, activity, information, and interactions are deliberately generic concepts.

The architectural design should therefore become a **shared specification of responsibilities, contracts, invariants, and boundaries** that agents can implement and test without inventing incompatible interpretations.

## **1. Establish the architectural constraints**

I would treat these as fixed inputs to the design investigation.

| Constraint                                         | Architectural consequence                                                                     |
| -------------------------------------------------- | --------------------------------------------------------------------------------------------- |
| Cross-platform product                             | The core architecture must not depend on Windows-specific concepts.                           |
| Windows is the first mandatory implementation      | Windows-specific integration must be real and tested, not merely theoretically portable.      |
| One developer with AI coding agents                | Specifications must be precise, bounded, and independently verifiable.                        |
| Specification-driven development (SDD)             | Intended behaviour and acceptance conditions must be established before implementation tasks. |
| No preferred Routine representation                | Composition alternatives should be investigated before committing to one.                     |
| Stage 1 is the foundation of the final application | Avoid an experimental architecture that must later be discarded.                              |
| Modest hardware, no mandatory LLM                  | No essential core service can depend on a heavyweight AI runtime.                             |

The distinction between cross-platform design and Windows-first implementation is important.

I would not describe the product as "Windows-first" in its architecture or contracts. I would describe **Windows as the first required platform conformance target**.

That means Windows supplies the first real evidence that an implementation works, but does not define the system's semantics.

A future Linux or macOS implementation should not need to reinterpret what an Operation, Routine, retained result, or established activity means.

## **2. Prioritize architectural decisions by dependency**

I would investigate the following areas in this order.

Proposed design sequence

Dependencies, not calendar phases

1

**Operation contracts and outcomes**

Define what callable functionality must expose and how it communicates results, effects, missing outputs, failures and owner interactions.

2

**Routine composition**

Evaluate how saved definitions express constituents, value connections, sequencing, decisions, repetition and nesting.

3

**Execution, interaction and observation**

Specify how the core carries out work, handles deferred responses and exposes actual execution information.

4

**Retained information and established activity**

Define what is persisted, how independent activities use information, and how background work is established and controlled.

5

**Process boundaries, portability and computation**

Specify the local protocol, platform-specific integration boundary, computational contracts and resource-availability behaviour.

6

**Stack selection and agent-ready implementation specifications**

Choose technologies against the contracts, then decompose implementation into verifiable tasks.

These areas are not completely independent. They will require some iteration. The order reflects where I would put the greatest design attention first, rather than suggesting that one subject can be completely finished before looking at the next.

I would also keep your correction about Invocation explicit in the specifications. The application exposes available Operations for invocation; the underlying execution machinery is an implementation concern. We should avoid introducing a mandatory `Invocation` class, persistent invocation object, or workflow-specific invocation representation simply because the product documentation uses the word.

## **3. Resolve Operation contracts before designing the Routine editor**

I would begin with an architectural investigation into what an Operation promises to the rest of the application.

Not its implementation classes or internal functions, but its externally observable behaviour.

The investigation should answer questions such as:

| Question                                                  | Why it matters                                                                |
| --------------------------------------------------------- | ----------------------------------------------------------------------------- |
| How does an Operation describe its accepted inputs?       | Routines and frontends need to supply values correctly.                       |
| How are results and effects represented?                  | Not every Operation produces an ordinary value.                               |
| How is absence distinguished from failure?                | An unsuccessful search and a crashed executable are different outcomes.       |
| How can an Operation request owner interaction?           | Interaction must also work within Routines and background activity.           |
| How is functionality discovered and identified?           | Saved Routines must be able to refer to their constituents.                   |
| What makes an Operation suitable for automated execution? | Not every capability has identical interaction or environmental requirements. |
| How is actual execution made inspectable?                 | Intermediate values and measurements must reflect real work.                  |
| How are contracts maintained across versions?             | A saved Routine must have meaningful behaviour when the application changes.  |

The important principle is that **the Operation contract should not depend on whether the Operation was implemented as ordinary code, a script, a Routine, or an AI-backed capability**.

Those implementation differences may affect availability and behaviour, but the common execution system should not have to understand the internals of every computational technique.

### **Deliverable A: Operation contract specification**

I would create `documentation/design/OPERATIONS.md`, specifying observable semantics, identification, inputs, outcomes and compatibility requirements.

It should include examples of fundamentally different kinds of Operations: a file reader, an OS action, a computational chooser, an owner interaction, and a Routine.

That would provide a concrete common foundation for the rest of the design.

## **4. Investigate Routine composition as an architectural research task**

This is where I would invest the most attention.

Rather than immediately selecting a workflow graph or embedded scripting language, I would produce a small evaluation of competing representations.

At least three approaches deserve consideration:

| Approach                               | Potential strengths                                                                     | Main concerns                                                         |
| -------------------------------------- | --------------------------------------------------------------------------------------- | --------------------------------------------------------------------- |
| Declarative dataflow or graph          | Explicit value connections, inspectable dependencies, graphical authoring possibilities | Branching, repetition, and dynamic behaviour can become awkward       |
| Structured control-flow representation | Natural sequencing, conditions and repetition with structured definitions               | May require a more elaborate execution model and data references      |
| Restricted textual language or DSL     | Expressive composition, compact definitions, potential portability                      | Language design, validation, editing experience, and execution safety |

These are candidate design families, not yet recommendations.

A hybrid could also be appropriate, but I would avoid selecting a hybrid merely to obtain every attractive characteristic. Combining approaches can substantially increase the complexity of the runtime and editor.

### **Evaluate them against identical examples**

The evaluation must be concrete. Each alternative should express the same representative Routines.

I'd use at least these cases:

1. A sequence where the result of one Operation becomes another's input.
2. A branch where an outcome determines which Operation runs.
3. Repetition over a collection of items.
4. A nested Routine that receives and returns values.
5. An Operation that waits for an owner's answer.
6. A Routine that calls an imperfect computational chooser and exposes its actual inputs and output.
7. A Routine that produces retained information for later independent use.

For each alternative, I would examine how easy it is to save, reopen, edit, validate, inspect, and execute these examples.

I would also investigate whether each representation admits useful static checking and whether the execution engine can be kept reasonably small.

### **Deliverable B: Routine composition decision**

This should be a proper design investigation, not a document that merely declares the selected approach.

It should contain the candidates, sample definitions, evaluated trade-offs, rejected approaches, and a clear architectural decision.

Once the representation is chosen, the specification can define its semantics precisely enough that independent agents implementing its parser or loader, executor, and editor reach compatible interpretations.

That decision will strongly influence the rest of Stage 1.

## **5. Design the execution model and the observed information together**

The core has to manage actual execution, but I would avoid assuming an elaborate workflow orchestration framework.

I would first describe the necessary observable behaviours.

For example, the core must distinguish an Operation that is currently executing from one that has finished, failed, or is waiting for an owner response.

It must allow unrelated activities to proceed while one is waiting.

It must expose intermediate results and measurements.

It must make sure a response from the frontend reaches the functionality that requested it.

And it must keep the frontends separate from responsibility for execution.

The precise internal machinery should be selected after these semantics are clear.

### **An important design question: how much execution history?**

The Stage 1 commitment to inspect actual values creates a storage and lifetime problem.

Some values may be tiny. Others might be large files, images, extracted collections, or computational results.

The design needs to explain what the owner can inspect during execution, what remains available afterward, what is retained permanently, and how resource limits affect that access.

I would not assume that all intermediate values must be copied permanently into a database.

But I would insist that the resulting design genuinely satisfies the inspectability requirement rather than offering only timestamps and text logs.

### **Deliverable C: Execution and observation specification**

This would define required execution states and transitions, interaction behaviour, observation semantics, and measurement requirements.

Internal data structures can remain implementation decisions unless they influence cross-module contracts.

## **6. Specify background activity and retained information separately**

These deserve distinct design treatments because they solve different problems.

**Established activity** connects a condition to functionality that should run. It introduces questions of triggers, lifecycle, enablement, cancellation, repeated activation and concurrent work.

**Retained information** connects independently performed work across time. It introduces questions of identity, representation, update behaviour, access, ownership and storage.

Neither should be made dependent on the other.

An ordinary Operation should be able to read retained information. A Routine should be able to produce it. An established activity should be able to invoke either.

The system should not require information to be wrapped in a synthetic conversation or attached to a particular scheduler job.

For Stage 1, I would also distinguish the minimum persistence guarantees from crash recovery. The documents require the core to survive frontend closure and activity configurations to persist, but do not require transparent recovery of arbitrary interrupted executions.

Adding that guarantee prematurely could greatly complicate the execution design.

### **Deliverable D: Activity and information specifications**

I would use two separate specifications, connected by examples demonstrating the transfer of information between independently activated functionality.

## **7. Define portability through contracts, not abstractions everywhere**

The Windows requirement changes how I would validate the architecture, but not its fundamental identity.

I would distinguish three kinds of functionality.

| Category                          | Treatment                                                                                       |
| --------------------------------- | ----------------------------------------------------------------------------------------------- |
| Common core functionality         | Should have platform-independent semantics and implementation where practical                   |
| Platform-specific Operations      | Can expose OS-specific functionality without changing the common core                           |
| Platform-dependent infrastructure | Must satisfy portable contracts even where its implementation differs between operating systems |

For example, the actual implementation of launching or managing the resident core may differ across operating systems. That does not mean the entire application needs to adopt Windows service semantics.

Similarly, a Windows-specific Operation can exist without requiring Linux to have an equivalent.

I would establish a compatibility boundary and require all shared components to use that boundary.

### **Portability verification**

Cross-platform design must be more than avoiding Windows-specific imports in certain files.

I would require automated checks that verify separation of platform-dependent code and test the common contracts without needing a Windows-specific environment.

Windows must have real integration tests for the implemented OS-facing functionality.

Linux or macOS support does not have to be complete during the first implementation, unless separately required, but the common architecture should not contain unresolved dependencies that make another platform fundamentally impossible.

I would be careful not to construct elaborate abstraction layers for hypothetical future operating-system differences. The goal is portability, not abstraction for its own sake.

## **8. Make the specifications suitable for multi-agent implementation**

This is where your development model changes my recommendations most.

I would distinguish **architecture specifications** from **implementation task specifications**.

The architecture specifications establish system-wide meaning and contracts.

Implementation specifications define bounded work that an individual agent can complete, test and submit without making new system-wide decisions.

A task specification should describe the capability to implement, interfaces it must respect, observable behaviour, error cases, tests, dependencies and acceptance criteria.

It should also identify which architectural choices are already settled and which local implementation choices the agent is free to make.

### **Avoid independent reinterpretation of common contracts**

Imagine assigning three agents:

- Agent A implements the Routine executor.
- Agent B implements the Routine editor.
- Agent C implements saved Routine storage.

If each independently invents the Routine definition format, integration will likely fail.

Instead, a single accepted specification should define the shared representation. All three agents must work against it.

Similarly, an agent implementing the frontend should not decide what execution states mean, and an agent implementing a computational technique should not invent a new application-wide result model.

The key is **one authoritative contract per shared concept**.

### **Suggested documentation structure**

**documentation/**

PRODUCT.md — product commitments

ARCHITECTURE.md — conceptual boundaries

design/

OPERATIONS.md

ROUTINES.md

EXECUTION.md

INTERACTIONS.md

ACTIVITY.md

INFORMATION.md

COMPUTATION.md

IPC.md

PORTABILITY.md

decisions/ — evaluated architectural decisions

contracts/ — versioned machine-checkable interfaces, where useful

tests/ — cross-component acceptance scenarios

**.agents/**

STAGE-1.md — Stage 1 deliverable

Agent task specifications and implementation guidance

This is a proposed organisation, not a requirement to create all these files immediately.

I would start with only those needed for the current decisions. Excessive documentation can be just as damaging to agent implementation as insufficient documentation, particularly when the same fact is duplicated across several sources.

The architecture should remain the source of truth for product-wide concepts. Detailed design documents should refine it, not contradict or silently redefine it.

## **9. Establish a specification validation process**

The most important addition I would make for SDD is a way to detect inconsistencies **before agents generate large amounts of code**.

I would use four checks.

**Contract consistency**

Verify that the specifications agree on identities, inputs, outputs, ownership and failure behaviour. An interface must not depend on undefined semantics from another subsystem.

**Example-driven verification**

Each significant architectural contract should have representative examples, including edge cases. These examples should eventually become executable tests.

**Independent design review**

Have an AI agent review a specification from the perspective of an implementer who has only that specification and its declared dependencies. Ask it to identify ambiguities rather than propose code.

**Integration contracts**

Require tests across module boundaries, not only isolated unit tests. The application must work as a system, including core/frontend communication, nested Routine execution and retained information.

I would also give agents a strict rule: an implementation task may make local implementation decisions, but it must not silently change shared architecture. If an accepted contract proves insufficient, the change should first be resolved at the specification level.

This gives the single developer a manageable role as architectural decision-maker and integration authority, rather than requiring them to manually resolve every incompatible assumption after implementation.

## **10. My proposed immediate work package**

I would now begin with a focused design investigation, not with a general technical-stack comparison.

NEXT WORK PACKAGE

## **Foundation contracts and composition alternatives**

**Objective:** Determine the smallest sufficiently expressive and inspectable model of callable functionality and Routine composition.

**Concrete outputs:**

1. A draft of the Operation contract, including examples of different outcomes and interactions.
2. A set of representative Routine scenarios that exercise the Stage 1 requirements.
3. Two or three candidate composition models, each expressing the same scenarios.
4. An evaluation of expressiveness, implementation complexity, portability, inspectability, and suitability for agent-driven development.
5. A decision record selecting a composition direction, with unresolved questions explicitly identified.
6. A first set of acceptance tests derived from the accepted semantics.

Completion criterion

An independent implementation agent should be able to read the resulting contracts and understand what it must build without inventing fundamental product semantics.

I would deliberately **not** select the programming language, persistence engine, IPC technology, or frontend framework during this first investigation. Those choices should follow from the requirements established by the contracts, although feasibility concerns discovered during the investigation should influence the decisions.

## **11. How I would structure the remaining architectural work**

**Design milestones**

Proposed sequence

1. **Foundation semantics agreed**

   Operations, outcomes, Routine composition and their relationships are specified.
2. **Core behaviour agreed**

   Execution, interaction, observation, established activity and retained information have coherent contracts.
3. **System boundaries agreed**

   IPC, frontend responsibilities, portability, computational capability and resource-availability semantics are specified.
4. **Technology choices justified**

   The implementation stack is evaluated against the accepted architecture, including Windows integration and cross-platform compatibility.
5. **Agent-ready implementation plan accepted**

   Work is decomposed into bounded tasks with explicit interfaces, dependencies, test cases and integration milestones.
6. **Stage 1 implementation begins**

   The first vertical slice exercises real Operations, Routine composition and inspection through the resident core and advanced frontend.

A qualification: I would not attempt to make every future decision before beginning implementation. That would be impractical and could lead to an overdesigned system.

Instead, I would aim to settle the decisions that are expensive to reverse or dangerous for multiple agents to interpret differently. Lower-level decisions can remain open until the relevant implementation task.

## **12. One question that would determine how we proceed**

There is one architectural preference I would like to understand before starting the first design investigation.

**How much freedom do you want the architecture to give the owner when constructing a Routine?**

These are different design philosophies, and the answer influences composition more than the choice between a graph and a textual representation.

**Constrained composition**

Routines express a deliberately limited set of combinations, prioritizing clarity and simplicity.

**General-purpose composition**

Routines should support expressive logic, branching, repetition and complex data transformations, potentially approaching a programming language.

**No predetermined expressiveness limit**

Investigate the capabilities needed, evaluate the trade-offs, and choose the model without assuming either simplicity or generality in advance.

Proceed with design investigation&#x20;

My default would be the third option, because your current documentation deliberately leaves the representation and execution semantics open.

**My overall recommendation is to make architectural precision the first deliverable, not architectural volume.** The goal is not to produce an enormous specification. It is to produce a small, coherent, explicit set of contracts that preserves escorIA's conceptual flexibility while giving AI implementation agents as little room as possible to misunderstand what they are building.