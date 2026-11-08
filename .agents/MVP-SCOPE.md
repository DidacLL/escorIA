# escorIA — First usable release (MVP scope)

**Status:** Working specification for engineer review; not an approved implementation baseline.  
**Purpose:** Fix the scope of the first usable escorIA application before AI-assisted implementation.  
**Companion:** [SDD.md](SDD.md) describes how to turn this scope into implementable contracts and acceptance tests.

## 1. Definition of the release

The MVP is **a usable, incrementally extensible local personal assistant**, not an isolated demonstration of one scenario and not an attempt to finish every future escorIA capability.

The owner should be able to use escorIA for several everyday functions, inspect and manage those same functions, combine them into reusable activities, and continue working with retained information. The common infrastructure makes additional functions inexpensive to add: small operations can be invoked directly or composed into routines; the assistant presents their owner-facing behavior.

**Release-level outcome:** A person can install/start the application, use the assistant for ordinary interactions and practical computer tasks, open an advanced dashboard to manage the same state and functionality, create a reusable routine without editing application code, and resume after an application or frontend restart.

A working assistant is the product. A file operation, command, routine, model inference or conversation input is only one contribution to the owner-visible result.

### Source of authority

- [NORTHSTAR.md](../NORTHSTAR.md): principles and product direction.
- [PRODUCT.md](../documentation/PRODUCT.md): accepted functional definition, including interaction, owner sovereignty and illustrative use cases.
- [ARCHITECTURE.md](../documentation/ARCHITECTURE.md): accepted system relationships, including core/frontend, Operation/Routine, persistence and computation.
- [PRODUCT-EXPLORATION.md](PRODUCT-EXPLORATION.md): design context; examples are non-normative.
- The PAC documents describe academic commitments and research hypotheses, **not verified model reliability or an authoritative software MVP**.

This document selects a **proposed first-release subset**. It does not supersede accepted definitions. The engineer must accept this scope before its proposed items become implementation requirements.

## 2. Keep the domains distinct

| Domain | What it defines | What it is not |
|---|---|---|
| **Owner experience** | What the owner can ask, do, inspect and accomplish with the assistant | A separate implementation for every utterance or scenario |
| **Presentation** | Companion/assistant UI and advanced dashboard as views onto the same functionality | A business-function catalogue |
| **Resident runtime** | Core process, local IPC, activity and invocation continuity | An agent supervisor or universal scheduler |
| **Functional model** | Reusable Operations, their contracts and composable Routines | A predefined list of intelligent verbs |
| **Information** | Ordinary files and retained data shared by operations, routines and owner | A compulsory semantic-memory model |
| **Computation** | Algorithms or models that supply bounded contributions to operations | The application authority or the complete assistant |
| **Execution triggers** | Requests, UI actions, other routines or established conditions | A requirement for unrestricted autonomy |

**Natural-language requests belong to the owner experience.** They may lead to routine or operation invocation and may use bounded interpretation, but are not a peer feature alongside Routines. Similarly, a dashboard is a way to expose and manage functionality, not another implementation of that functionality.

## 3. Owner-facing MVP experience

### UX-01 — Assistant / ordinary interface

A usable assistant frontend presents natural exchanges and results from the core. It should:

- Accept ordinary text requests and allow a practical direct way to select known functionality when interpretation is unsuitable.
- Present short conversational contributions in their own right, not only command-parsing responses.
- Display operation and routine results, useful stored information, notices, suggestions and owner-directed questions.
- Support follow-up interactions where the active activity or available context makes them meaningful; state when a request cannot be resolved rather than inventing a completed action.
- Provide access to several actual functions without requiring the user to understand the operation graph or open the advanced dashboard.

An accessible lightweight companion is the intended presentation. Floating/overlay behavior, voice, shortcuts, context menus and OS-specific integration are further interface choices, not prerequisites for the first build solely because they are listed as possible channels in PRODUCT.md.

**Acceptance UX-01:** The owner uses the same running assistant to retain and retrieve personal material, launch an available action and invoke a saved routine. The results are visible without editing configuration or using a terminal.

### UX-02 — Advanced dashboard

A second view exposes what the assistant can use and change:

- Browse the available operations and routines, inspect their inputs and invoke them directly.
- Create, edit, inspect, save and execute a routine through ordinary UI controls.
- Browse and edit retained information that the core uses.
- Inspect activity state, results and relevant intermediate information.
- Manage relevant settings, available computational implementations and diagnostics as implemented.

The dashboard and assistant view **share the same core, invocation paths and information**. The dashboard is not a separate business backend.

**Acceptance UX-02:** A routine defined and saved in the dashboard appears as invocable functionality in the assistant. Information created through either view is visible and editable through the other where that information is exposed.

## 4. Runtime and functional foundation

### CORE-01 — Resident process and IPC

The accepted architecture requires two processes: a resident **core** responsible for functionality and continuity, and a **frontend** responsible for presentation. Communication is bidirectional and local. Restarting or closing the frontend does not terminate the core or erase retained state.

**Acceptance CORE-01:** Close and reopen the frontend; reconnect to the existing core, inspect previously saved data and invoke an operation. A completed or continuing activity exposes its current state on reconnection.

### CORE-02 — Shared invocation

Owner UI actions, assistant requests, routines and established triggers ultimately invoke the **same underlying Operation**. The core makes available functions discoverable through ordinary software.

**Acceptance CORE-02:** A basic operation performs equivalent work for equivalent arguments when invoked from the dashboard and from a routine; the assistant can invoke that same operation through an appropriate owner-facing interaction.

### FUNC-01 — Elementary Operation

An `Operation` is an exposed, independently invocable piece of functionality. It can use ordinary code, the OS, scripts, algorithms or a computational implementation. Every operation owns its input/result and failure/unavailability behavior. Internal helper functions are not automatically exposed.

The MVP begins with **small useful operations**, not specialized monolithic features. Implemented operations must be discoverable for UI access and composition. How discovery works is an implementation choice, not an excuse to introduce a new plugin or provider hierarchy.

### FUNC-02 — Routine composition

A `Routine` **is an Operation** whose persistent definition consists of other Operations (including Routines). Its definition is inspectable, portable and owner-editable without writing new application code. It specifies how constituent calls and their inputs/results are used.

A reference to an Operation supplied as a temporary argument is **not** structural membership in the receiving Operation. Conditional selection can be an ordinary Operation receiving candidate Operations as arguments. Do not invent a separate "composite operation" category or require a universal retry/error wrapper.

**Acceptance FUNC-02:** In the dashboard the owner creates a multi-step routine using available operations, saves it, invokes it from both interfaces, edits it and executes the changed version. Restarting the application preserves the definition. A saved routine can include another routine.

### FUNC-03 — Incremental functional extension

The first release must allow **another small Operation to be added** without redesigning the core, the dashboard or the assistant. Once available, it can be invoked directly and used in a routine.

**Acceptance FUNC-03:** An additional ordinary Operation implemented after the first build can be discovered and used through existing invocation/inspection/composition facilities. This test does not require runtime hot-loading or a plugin framework.

### DATA-01 — Shared retained information

The owner and operations work with the same persistent information. It includes user records and routine definitions, and may include activity data, settings, aliases and results as needed. Ordinary files remain ordinary owner-controlled files; information is not automatically imported into a global knowledge store.

**Acceptance DATA-01:** Create and edit a retained item, retrieve it from a different interaction or routine, stop and restart the application, and recover the accepted content and routine definitions.

### ACT-01 — Continuing work and owner interactions

A routine may be invoked by the owner, another operation or an established condition. Operations can ask, offer choices or notify the owner through the frontend. Work that needs an owner answer can retain the relevant continuation while unrelated direct work remains usable.

**Acceptance ACT-01:** An activity can present a question or choice, receive the answer through the frontend and continue accordingly. The owner can inspect pending or completed activity. This does not prescribe a general-purpose concurrent-workflow platform.

### COMP-01 — Bounded computation

An Operation may request a contribution such as selecting among known alternatives, making an association, extracting a value, producing a short expression or revising text. Implementations can be conventional code or local models.

**Inference reliability is unknown and must be measured, not assumed.** A syntactically valid model output can still be wrong. Operations decide how to treat their results; no global confidence threshold, approval gate or success envelope follows from using AI.

**Acceptance COMP-01:** At least one local bounded computational Operation runs offline with inspectable input/output and records failures or unresolved results as appropriate. With that implementation unavailable, all unrelated conventional operations and routines remain functional. Semantic accuracy is an experimental measurement, not a precondition for the application's basic operation.

## 5. Initial elementary operation repertoire — proposed

The categories below are a **candidate smallest useful repertoire**, not seven extra software modules. Their final signatures and explicit coverage are to be fixed in the operation contracts; do not expand them into whole dedicated applications.

| Family | Useful initial operations | Owner-visible value |
|---|---|---|
| **Files and paths** | Resolve/inspect a selected path, list directory entries, read a supported file, write a chosen file, open a file/folder through the OS | Work with existing materials without importing a private filesystem |
| **Computer actions** | Invoke a chosen executable or established command with arguments; access relevant time/system information | Carry out practical PC actions |
| **Retained items** | Create, retrieve, update, list and delete simple records such as text, lists and references | Keep and recover personal information |
| **Interaction** | Present a result, ask for text/choice/confirmation, issue a notification | Exchange information with the owner during a routine |
| **Composition/control** | Invoke an Operation, supply results to a later call, choose conditionally and repeat when the task needs it | Construct reusable behaviors from elementary functions |
| **Activity** | Start/inspect an established activity and retain necessary continuation information | Resume work without permanent chat context |
| **Computation** | Invoke a bounded local contribution and expose its actual result | Add assistance without making ordinary functionality model-dependent |

Example owner-facing behaviors drawing on the same repertoire (not separately hardcoded apps):

1. Store a short note/reference, retrieve it later and edit it through the dashboard.
2. Maintain a list and retrieve or modify entries through direct controls or an available assistant request.
3. Open a selected application or folder using an existing OS operation.
4. Build a routine that obtains an item, asks the owner a choice and acts on the selected branch; reuse it without new code.
5. Invoke bounded interpretation or a short text contribution as part of an existing operation, while handling unavailable or incorrect inference honestly.

These are **examples of integrated coverage**. A managed-folder index, broad form automation, multi-application desktop control, sophisticated scheduling, universal voice integration and automatic routine invention are not necessary to define the first usable release.

## 6. Acceptance evidence for a usable MVP

A completed first release needs **all** of these independently verifiable results:

| ID | Evidence required |
|---|---|
| E2E-01 | Assistant view runs and gives usable interactions for at least two different practical functions plus a saved routine |
| E2E-02 | Dashboard exposes the same available functions and retained data; user can invoke, inspect and change them as appropriate |
| E2E-03 | Core lives independently of frontend; frontend reconnection works over local bidirectional IPC |
| E2E-04 | Owner creates, edits, persists and invokes a Routine composed from available Operations, including a nested Routine |
| E2E-05 | Owner-managed information survives application restart and can be accessed by different Operations |
| E2E-06 | Ordinary OS/file functionality runs by direct invocation without interpretation or inference |
| E2E-07 | A routine can request an owner interaction, receive the answer and continue; the result is inspectable |
| E2E-08 | A bounded local computation runs without external services, exposes its real output and can fail without disabling unrelated functionality |
| E2E-09 | A new elementary Operation can join the existing discovery, direct invocation and routine composition paths without rewriting the architecture |

Tests must use the actual running app, not stand-alone demonstrations that bypass the core, shared functionality or owner interfaces. CI/unit evidence supports the app-level acceptance evidence; it cannot replace it.

## 7. Scope boundaries and decisions still required

**Already established:** Core/frontend separation and IPC direction; Operation/Routine relationship; owner-editable portable routine definitions; retained/shared information; owner access to the same functionality; flexible computational implementations; no dependency on reliable LLM reasoning.

**Proposed here, pending engineer acceptance:** First-release assistant/dashboard experiences; elementary operation families and exact minimum coverage; end-to-end acceptance set; first bounded computational implementation.

**Still to specify before coding the affected part:** Actual operation signatures and behavior; routine definition serialization; frontend/core IPC messages and reconnection rules; retained-record representations; activity/interaction continuation semantics; technology stack and local inference runtime; exact UI flows.

The MVP specification is not a commitment to a universal abstraction, arbitrary concurrency system, blanket confirmation rules or an exhaustive implementation of every scenario in PRODUCT.md.

**Review outcome required:** Engineer accepts or amends the proposed MVP. Only then may implementation specifications and agent tasks treat the proposed elements as binding. See [SDD.md](SDD.md).
