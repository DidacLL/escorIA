# escorIA — First usable release

**Status:** MVP specification proposed for engineer review, not yet approved or implemented.  
**Established references:** [PRODUCT](../documentation/PRODUCT.md), [ARCHITECTURE](../documentation/ARCHITECTURE.md), [NORTHSTAR](../NORTHSTAR.md).  
**Implementation process:** [SDD](SDD.md).

## 1. The application

escorIA's first release is a **resident local-first personal assistant**, usable through an ordinary assistant interface and an advanced management dashboard. It retains information, carries out available functionality, supports natural exchanges and can execute reusable activities composed from that functionality.

This is **one application**. The assistant presents the owner's experience; the dashboard exposes and manages the same information and functionality; the resident core maintains it. A model, an individual Operation, or a chosen use-case demonstration is not the MVP.

The first release need not implement all the illustrative situations in PRODUCT.md. It does need enough connected functionality to be useful in ordinary computer use, beyond exhibiting the framework itself.

## 2. Behavior available to the owner

The descriptions below specify application behavior, not classes or inventories of Operations.

### A. Start, leave, return

On starting the frontend, the owner reaches the running local core (starting it if necessary). The current assistant interaction and available activities can be viewed. Closing the frontend leaves the core alive; reopening the frontend reconnects to it. A complete application restart preserves saved information, routines and any activity state that its functionality requires to be retained.

The interface must distinguish current work from completed work and make pending owner interactions accessible.

### B. Talk and request assistance

The assistant accepts ordinary text and responds with a short natural exchange, a result from available functionality, an appropriate question or a clear unresolved outcome. Conversation is useful in its own right; every utterance is **not** presumed to be an executable command.

When a request corresponds to known functionality, the assistant can invoke that same functionality that the dashboard exposes directly. Recognition may use explicit choices, known associations, simple matching or bounded computation. Where the available evidence does not determine the intended action, the assistant must not claim it performed one.

The interface makes direct invocation possible without relying on successful natural-language interpretation. It need not promise general-purpose knowledge, broad desktop comprehension or reliable long-form generation.

### C. Keep and use information

The owner can give escorIA information worth retaining (for example, a short text, link, reference or list entry), find it later, inspect it and change it. Relevant source or context can be kept as ordinary information when available. Saving does not require a global semantic interpretation of the item.

The same retained information is accessible through the assistant's appropriate requests, the dashboard and other functionality that uses it. It survives restart. Unknown or ambiguous retrieval does not produce invented contents.

The existing filesystem remains an ordinary source and destination of information: escorIA can act on a file or folder chosen by the owner without taking ownership of all files or importing the directory tree into a private data model.

### D. Use the computer

The owner can request an available action such as opening a file, folder or program, and receive its real outcome. A known action is also directly invocable from the dashboard. Such functionality uses the owner's ordinary OS environment and permissions.

The assistant's part is to help the owner access functionality; it is not a separate implementation of OS functions. Model interpretation is optional for direct invocation. Failure to find a target or execute a command is reported as the outcome of the actual action.

### E. Build and reuse activities

In the dashboard, the owner can find available functionality, inspect its inputs and outputs, and **create a Routine without writing application code**. A Routine's editable definition composes existing Operations, supplies inputs, uses results and can include another Routine.

The owner can save, reopen, modify and execute that Routine. It is invocable through the assistant as well as directly in the dashboard, and its definition survives restart. The resulting functionality can use the same retained information as other activities.

A Routine is itself an Operation. Passing an Operation as an invocation argument (for example, alternatives to a conditional) is not the same relationship as including that Operation as a constituent of a Routine.

### F. Participate in continuing work

An established activity can communicate back to the owner: present a notification or result, ask a question, or offer a choice. The owner can answer through the frontend; the activity uses the response according to its functionality. An activity waiting for a response does not prevent unrelated functions from being used.

Activities can be initiated by the owner, another Operation or an established condition. The core can continue activity independently of an open frontend. The first release needs practical continuation and inspection of ongoing work, not a general-purpose agent scheduler.

### G. Use modest computation where it helps

An actual application behavior can use bounded interpretation, association, extraction, judgment or short conversational expression. The computational method may be conventional code or local inference. Its output contributes to an Operation's behavior; the model neither owns the operation nor obtains authority to act merely by returning text.

At least one local inference contribution should be integrated into an owner-visible behavior, so that its actual benefit, errors, latency and resource use can be observed. This is not a requirement that a model be semantically reliable. Unavailable or incorrect inference must not disable unrelated conventional functionality.

## 3. The two views

**Assistant UI:** an accessible ordinary interaction surface. It shows exchanges, results, pending owner questions, suggestions and available direct actions in forms meaningful to the owner. It is not a terminal or a developer-only operation inspector. Exact window style, voice integration and OS shortcut support are presentation choices, not implied separate application architectures.

**Advanced dashboard:** displays available invocable functionality, Routine definitions and editing controls, relevant owner information, settings, activity and results. It is capable of direct management, not merely diagnostics. Everything that automated activity can do must also be accessible and manageable by the owner through suitable UI controls.

Both views communicate with the **same resident core**. They may use different controls for the same function; they must not implement independent copies of it.

## 4. Functional foundations already settled

These relationships come from ARCHITECTURE.md and must not be redesigned while implementing the MVP:

- **Core and frontend** are separate processes with bidirectional local IPC. The core's lifetime is independent of a frontend instance.
- An **Operation** is invocable reusable functionality. Inputs, results, failures and retry/continuation behavior belong to that function's own contract.
- A **Routine is an Operation**, structurally composed of Operations, including nested Routines. Definitions are portable, persistent, inspectable and owner-editable.
- Exposed functionality can be discovered and invoked directly, by the assistant, or by another Operation/Routine.
- Information is retained independently of individual calls and model contexts; operations and owner interactions use the same underlying information.
- Ordinary OS resources, algorithms and models are implementation resources, not mandatory provider or Operation subclasses.
- Computation contributes ordinary results. Owner interactions are exchanges initiated by functionality and rendered by the frontend; neither requires a new kind of Operation.
- Existing OS permissions apply; the owner is not treated as an adversary requiring a separate authorization system.

Very small functions such as opening a file, reading a value, selecting between alternatives or obtaining a short inference are straightforward reusable building blocks. Their choice of implementation is subordinate to the application behavior above. No separate primitive catalogue is an MVP deliverable.

## 5. First-release limits

The first release is bounded by **useful integration**, not by pretending the future product has only one scenario. It does not require universal third-party application control, full desktop semantic awareness, autonomous invention of arbitrary Routines, a complete voice system, reliable general-purpose LLM reasoning, platform-wide support on day one or a full implementation of every PRODUCT.md example.

The architecture remains extendable to those capabilities where useful. Avoid a compulsory global semantic index, a bespoke agent framework, mandatory source-provenance machinery for every operation, a universal retry protocol or a generalized concurrency platform when no chosen behavior requires them.

## 6. What this specification fixes and what still needs a design decision

**This document proposes concrete user-visible behavior** for the first application: start/reconnect; ordinary assistance; retain and recover information; invoke real computer functionality; create and reuse owner-defined routines; participate in continuing activities; and incorporate bounded local computation. All share the same core and UI model.

**Established system relationships** are recorded in ARCHITECTURE.md. They do not need renewed approval.

**Implementation choices**, such as language, frontend technology, IPC messages, persistence representation and routine serialization, still require concrete designs. The exact callable signatures are implementation contracts derived from the behaviors above—not a product-scope exercise in listing elementary verbs.

The engineer must approve or amend the proposed first-release behavior before it becomes binding. [SDD.md](SDD.md) specifies how to move from that acceptance to implementable contracts and tests; no implementation or test is claimed here.
