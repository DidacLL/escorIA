# escorIA — First usable release (MVP scope)

**Status:** Working proposal awaiting engineer approval; not an implementation baseline.
**References:** [Product](../documentation/PRODUCT.md), [Architecture](../documentation/ARCHITECTURE.md), [NorthStar](../NORTHSTAR.md), [SDD](SDD.md).

## Purpose and boundary

The MVP is the **first usable version of the escorIA assistant**, not a stand-alone demonstration of file indexing, capture, model inference or another isolated scenario. It exercises the shared architecture through multiple practical uses. An additional capability should normally be provided by adding or composing functionality, not by creating a separate application path.

The product definition is the source of intended experiences; the architecture is the source of system relationships. The sixteen examples in PRODUCT.md are exploratory, **not a mandatory MVP backlog**. PAC1 records academic research questions and provisional plans; it does not establish reliable semantic inference or replace either engineering reference.

## What is being delivered

### Resident application

The **core** is a resident process that owns invocable functionality, retained information and ongoing activity. The **frontend** is a separate process that communicates with it over bidirectional local IPC. Closing or restarting the frontend does not stop the core; reopening it restores access to the current information and activity.

The frontend presents two views of the **same underlying application**:

- **Assistant UI:** ordinary interaction, including short conversation, owner requests, direct access to known functionality, results, questions, suggestions and notifications. Its job is to present a useful assistant experience, not a list of internal operations.
- **Advanced dashboard:** discover, invoke, inspect and manage available operations, routines, information, activity and settings. The owner can edit and compose routines here without writing code.

Natural-language interaction is part of the **owner's experience**. When a request calls for action it may result in an invocation of existing functionality; when it calls for conversation, conversational expression is useful on its own. Natural-language requests are not a kind of Routine and do not define a second implementation of business functionality.

Other access channels mentioned in PRODUCT.md (voice, shortcuts, context menus) can reuse the same functionality when implemented. Listing them in the product vision does not make every channel compulsory in the first release.

### Invocable functionality and composition

An `Operation` is **any exposed invocable functionality**, implemented by whatever ordinary software, algorithm, OS facility, script or model fits its contract. The contract belongs to that operation: its inputs, results and how it handles absence, failure and continuation. Internal helper functions are not automatically exposed.

A `Routine` **is an Operation** with a portable, persistent, inspectable and owner-editable composition of constituent Operations, including other Routines. Composition is a structural relationship. Passing an Operation reference to another Operation for one invocation is not the same thing as making it a constituent of the receiving Operation.

This is **one functional model, without operation families or special classes based on technique**. For clarity:

- Moving a file can be an Operation. It is not an owner interaction merely because an owner initiated it through the UI.
- Retrieving a value is functionality: it may read an ordinary file, record or other suitable store. It does not justify a second "retained-items operation" family separate from "file operations".
- Semantic evaluation can be an Operation if exposed for invocation, or an internal calculation within another Operation. Using a model does not create a separate "computational Operation" category.
- Asking the owner a question is an **interaction** between the application and the owner, rendered by the frontend. An Operation or Routine can initiate that exchange and use the reply. The interaction is not the same as moving a file or evaluating a phrase, although each may be part of the same Routine.

The owner can invoke and inspect the same underlying functionality available to autonomous activity. A direct dashboard action, an assistant request and a Routine do not need duplicate implementations.

### Information and ongoing work

Ordinary owner-managed files and other retained information remain available across calls. Operations and Routines may share information without invoking one another. The owner can inspect and modify applicable data and routine definitions through the UI. No global semantic store or compulsory data hierarchy is assumed.

Operations may be initiated directly, from another Routine or by an established condition. An activity may need an answer from the owner or may defer a computation; this does not justify a universal scheduler, concurrency manager, retry policy or authorization layer. Only behavior required by actual operations belongs in the implementation.

### Computation

Computation is **how functionality is implemented or assisted**, not another product feature category. Conventional algorithms and local inference can contribute bounded results; the receiving Operation determines how to use them. An incorrect but well-formatted model result remains incorrect. Unavailable inference does not disable unrelated ordinary functionality.

The TFG can integrate and measure local inference without turning its speculative semantic reliability into the acceptance criterion for basic software behavior.

## Practical first-release coverage — selection pending

The first release needs enough **actual, independent useful functionality** to behave as an assistant rather than a single scenario. Candidate owner experiences already described in PRODUCT.md include invoking known computer actions, capturing/retrieving owner information, retaining lists, working with existing files, and reusing composed activities. These are examples for choosing coverage, **not a set of invented operation families or five mandatory applications**.

Choose the actual initial functionality from these established use cases according to its usefulness and composability. Then specify the exposed Operations from the concrete behavior, **without deciding their types by storage medium, UI channel or computational technique**. An ordinary `readFile` or `execute` operation may unlock many useful activities, but it does not impose a plugin framework.

The exact initial capability selection and operation signatures are **not yet approved**. AI workers must not silently fill the gap by inventing a taxonomy, feature backlog or platform stack.

## MVP acceptance — application-level evidence

These are proposed acceptance conditions, subject to engineer review. They describe observable properties of the **running application**, not isolated demonstrations or fixed operation categories.

| ID | Evidence |
|---|---|
| MVP-01 | A running assistant UI exposes several genuinely useful behaviors through the shared core; at least one is also invocable directly without semantic interpretation. |
| MVP-02 | The advanced dashboard can inspect and invoke the same available functionality and manage its applicable information and definitions. |
| MVP-03 | The resident core remains active when the frontend closes; reconnection restores access to current information and activity over local bidirectional IPC. |
| MVP-04 | The owner can create, inspect, edit, persist and execute a Routine composed of existing Operations; a Routine can include another Routine. |
| MVP-05 | Information retained by one invocation is available to another and survives an application restart, using suitable ordinary storage. |
| MVP-06 | An Operation or Routine can request an owner response through the frontend, receive it and continue when appropriate. |
| MVP-07 | An additional exposed Operation becomes usable through existing invocation and composition mechanisms without building a new application or modifying the architectural model. |
| MVP-08 | A bounded local inference contribution can be exercised and measured offline; incorrect or unavailable inference does not prevent unrelated ordinary functionality. |

Acceptance of these structural behaviors does not imply semantic accuracy or require that the entire product vision be implemented.

## Decisions needed before implementation contracts

1. **Approve or adjust the MVP experience and useful initial functionality.** This document deliberately does not invent a catalogue from words such as "filesystem", "interaction" or "computation".
2. **Select implementation technologies** for the resident core, frontend, local IPC and storage, against the accepted requirements.
3. **Specify only the interfaces actually needed** by the first concrete functionality: exposed Operation contracts, Routine representation, frontend/core exchanges and persistence.
4. **Implement and verify the running application** against the agreed behavior, then add functionality incrementally.

See [SDD.md](SDD.md) for the rule that agents work from accepted contracts and actual tests, not conversational assumptions.
