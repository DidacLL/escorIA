# escorIA MVP — first usable application

**Status:** proposed scope for engineer review. This is a working specification, not an approved change to the product definition.
**References:** [NorthStar](../NORTHSTAR.md), [Product](../documentation/PRODUCT.md), [Architecture](../documentation/ARCHITECTURE.md), [SDD](SDD.md).

## 1. What the MVP is

The MVP is the first **usable escorIA assistant**, not a proof of one chosen scenario. It provides the owner's ordinary assistant experience, an advanced management view and a working resident application whose functionality can be extended by implementing and composing Operations.

Its scope is determined by the accepted architecture and the usefulness of the resulting application, **not** by a quota of operations, an artificial division into operation families, or the need to showcase a particular model.

This proposal preserves the broader product direction. Features described as illustrative in PRODUCT.md remain available for later selection; their absence from an initial test does not reject them or narrow the product definition.

The TFG can study local computation through the application. It cannot assume that a small model reliably interprets intentions, maintains context or generates correct results. Experimental success and application correctness are separate questions.

## 2. The system the owner uses

### 2.1. Assistant interface

The owner interacts with the assistant as one application, with a natural conversational experience and access to functionality provided by its Operations and Routines.

The assistant can receive a request, continue a short exchange, present a result, ask a question, offer a choice or show a notification. The useful response might be text, a retrieved value, an OS action, a saved result, a configured Routine or an interaction initiated by ongoing work.

Natural conversation is useful in itself; not every input is a command. When the owner requests a known action, the assistant may invoke the relevant functionality. A request can also remain unresolved or lead to a choice if interpretation is insufficient. A direct control or the advanced dashboard can invoke that same functionality without language interpretation.

This describes **owner-perceived behavior**, not a new type of Operation or a model-based orchestration layer. The specific interface presentation and additional input channels are design choices to specify, not substitutes for application functionality.

### 2.2. Advanced dashboard

The dashboard is another view of the same application state and functionality. It exposes operations and routines that the assistant can use, with controls appropriate to each function.

The owner can discover, inspect and invoke available Operations; create, inspect, edit and invoke Routines; access and edit retained information, settings and relevant results; and examine ongoing work and its applicable state. The owner's access uses the same underlying functionality that an automated activity uses.

The dashboard does not implement a second set of business actions. It provides direct management and inspection where conversational interaction would be unsuitable.

### 2.3. Resident application

The accepted runtime design comprises two processes:

- **Resident core:** provides the application's operations, routines, retained information and continuing activity independently of a frontend session.
- **Frontend:** presents the assistant and dashboard, sends owner input and renders requests initiated by the core.

They communicate through **bidirectional local IPC**. The frontend can close and reconnect while the core continues. A complete application restart restores information and definitions that its functions retain.

Core lifetime, exchange protocol and reconnection behavior need concrete implementation contracts. No particular runtime language, transport or UI toolkit has been approved.

## 3. One functional abstraction, multiple implementations

An **Operation** is exposed, invocable functionality. It owns its inputs, output and any relevant behavior for unsuccessful or unavailable outcomes. It may be implemented by ordinary code, existing OS facilities, a script, an algorithm, a model or a combination. Those techniques do **not** define classes or families of Operations.

A **Routine is an Operation** with a persistent definition composed of other Operations, including other Routines. The owner can inspect, edit, save and execute this definition through the dashboard without implementing a new hardcoded Routine in application code.

The distinction between two relationships is essential:

- **Composition:** which Operations constitute the persistent definition of a Routine.
- **Invocation:** which inputs or references are passed to an Operation for a particular call. Passing an Operation reference to a conditional Operation does not make the conditional a Routine.

The system makes exposed functionality discoverable and directly invocable. Adding useful functionality normally means providing an Operation or composing existing ones, rather than changing the assistant, dashboard or core architecture.

**Examples, not a fixed catalogue:** opening a file, moving a file, reading a value, executing an installed command and evaluating an expression are all possible functionality. Retrieving a stored value can use a file, record or another suitable resource; it does not imply a separate storage-based Operation category. Semantic evaluation is a kind of computation an Operation may use or expose, not an alternative to the Operation concept.

### Interactions and computation are different relationships

An **owner interaction** is an exchange between an activity and the person, rendered by a frontend. For example, a Routine may ask for a choice and use the reply. That exchange is not the same thing as the file action or semantic evaluation that might surround it, and it does not establish a compulsory "interaction operation family".

A **computational capability** is a bounded contribution (such as interpretation, association, extraction, judgment or expression). Its **implementation** might be conventional logic, a model or some other method. If callable to the application, it is exposed through an ordinary Operation; otherwise it can remain an internal detail. Computational outputs are ordinary results handled by their receiving functionality, not instructions with general authority.

## 4. Information, activities and time

Retained information is available across invocations and may be ordinary files, records, references, settings, routine definitions, intermediate data or results. Its representation follows the needs of the functionality. The owner and Operations may use the same information; separate activities may cooperate simply by reading and writing it at different times.

A Routine can run in response to an owner request, another Operation or an established condition. An Operation can request owner input, finish immediately, take time or defer work as required by its own behavior.

The MVP needs enough continuation to make its selected ongoing activities genuinely usable. It does **not** require an invented universal scheduler, global semantic memory, agent coordinator, shared retry policy, special OS authority or blanket approvals. Such mechanisms would need concrete functional justification.

## 5. Useful end-to-end behavior, not invented operation categories

The first application must be **useful through both interfaces**. The established product definition gives practical behavior to select and specify:

- Work with information that the owner chooses to retain, and retrieve or edit it later.
- Invoke selected, existing computer functionality and obtain an understandable result.
- Use those abilities together through a Routine the owner can create and modify in the dashboard.
- Interact with the owner during work and expose the result through the assistant, without requiring the owner to know the implementation.
- Use bounded computation when useful, while preserving useful behavior that does not require it.

These are **owner outcomes**, not a prescription to implement a notes app, list manager, file manager, intent router or model host as separate products. The same small set of well-chosen callable functions may support multiple outcomes and future extensions.

Before coding individual Operations, the engineer selects their **actual initial set and contracts** from the accepted product behavior. A list of technical verbs fabricated in this document would falsely appear to settle that decision. Illustrative examples in PRODUCT.md are available as design input, but do not become mandatory features by being copied into an MVP checklist.

No end-to-end behavior is complete if its owner-facing path is simulated while its underlying functionality is inaccessible, or if the dashboard shows state that the assistant cannot use.

## 6. Initial acceptance conditions

These conditions describe **integration properties** that follow from the established design. They are not a substitute for acceptance tests for the selected concrete owner outcomes.

| ID | Observable acceptance evidence |
|---|---|
| A-01 | The actual assistant interface and advanced dashboard connect to the same running core and can use the same exposed functionality and retained information. |
| A-02 | The core runs independently of the frontend; closing and reconnecting the frontend restores access to its current activity and available data. |
| A-03 | A callable Operation can be invoked directly through the dashboard and through another Operation or Routine, with behavior determined by the Operation's own contract. |
| A-04 | The owner creates, inspects, edits, persists and executes a Routine assembled from existing Operations; nested Routines are supported. |
| A-05 | Information produced or changed through one activity can be inspected and reused through another, and appropriate retained information survives an application restart. |
| A-06 | An activity can initiate an owner interaction, receive an answer through the frontend and continue when the Operation's behavior requires it. |
| A-07 | The assistant presents actual results from different useful tasks, not merely a demo of one scenario or a dashboard of internal concepts. |
| A-08 | An additional exposed Operation becomes available for direct use and composition without a new architectural subsystem or hardcoded UI implementation of its behavior. |
| A-09 | At least one bounded local computation can be run and measured without a remote service. Incorrect or unavailable inference does not disable unrelated ordinary operations. |

The actual functional acceptance cases must additionally state **what the owner asked, what ran and what useful result appeared**. Tests for general architecture cannot replace those cases. A syntactically valid model response is not evidence of semantic correctness.

## 7. What is decided and what remains a decision

**Established and carried forward:** The intended product experience in PRODUCT.md; owner sovereignty; separate resident core and frontend; local bidirectional IPC; one Operation abstraction; Routine-as-Operation recursive composition; portable owner-editable definitions; shared information; owner access to functionality; operation-specific behavior; useful conventional computation and optional bounded inference.

**Proposed release integration:** Make the assistant UI and advanced dashboard usable over the common core, with several practical owner outcomes and working routine composition. This proposal needs engineer review, rather than being treated as approval by an AI author.

**Still to decide for implementation:** Which concrete owner outcomes constitute the initial usable repertoire; which first Operations implement them and their signatures; how owner requests map to functionality; runtime and UI technologies; IPC protocol; routine serialization; storage for actual retained data; mechanisms for ongoing work and computational execution where needed.

These are the next **specific design decisions**, not a reason to reopen the system architecture or arbitrarily trim its functions. The accompanying [SDD.md](SDD.md) records how they become accepted, testable contracts.
