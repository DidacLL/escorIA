# escorIA — MVP: first usable assistant

**Status:** Working scope awaiting engineer approval.  
**Sources:** [NORTHSTAR](../NORTHSTAR.md), [PRODUCT](../documentation/PRODUCT.md), [ARCHITECTURE](../documentation/ARCHITECTURE.md).  
**Implementation guidance:** [SDD](SDD.md).

## 1. Application to build

The MVP is **the first usable escorIA application**. The owner interacts with an assistant, can open an advanced dashboard to inspect and change the underlying functionality, and can resume work across sessions. It is useful as an assistant rather than as a demonstration of one scenario or an inventory of built-in operations.

The accepted architecture determines how this works: a resident core, a separately running frontend, bidirectional local IPC, persistent information, reusable Operations and composable Routines. These are parts of one product, not competing MVP options.

The MVP establishes that these parts work together while leaving the broader product able to grow incrementally. The sixteen situations in PRODUCT.md illustrate possible value; neither all of them nor one arbitrary choice among them defines the MVP by itself.

## 2. What the owner uses

### Assistant interface

A lightweight everyday interface through which the owner interacts with escorIA. It:

- supports short natural exchanges, including conversation for its own sake;
- accepts requests and presents the results of the application's available functionality;
- can show the result of a file/system action, retrieve owner information, present a suggestion, ask a question or display a notification;
- makes unresolved requests and unavailable computation understandable instead of pretending an action was completed;
- does not require the owner to write technical prompts, select a model or understand implementation details.

Natural requests describe **what the owner experiences**, not a separate type of Operation or a requirement that an LLM select every action. The interface may reach an existing Operation or Routine, retrieve information, or simply respond conversationally.

### Advanced dashboard

A direct, inspectable and editable view of the **same core functionality and information**. The owner can:

- discover, inspect and invoke available functions;
- create, edit, save, inspect and invoke Routines without writing application code;
- inspect and manage pertinent data, settings, results and ongoing activity;
- examine additional technical details when useful.

The dashboard does not duplicate the assistant's business logic. Functionality available to autonomous activities is also available and manageable by the owner.

Other interaction channels (voice, shortcuts, contextual OS actions) can use the same functionality as they are implemented. They do not define separate products or mandatory initial subsystems.

## 3. What makes the application work

### Resident core and frontend

The core owns executable functionality, information access and continuing activity. The frontend presents assistant and dashboard interactions. They are independent processes exchanging requests, results and core-initiated interactions through **bidirectional local IPC**.

Closing the frontend does not terminate the core. Reopening it restores access to current work. Information and definitions that must persist are recoverable after a complete application restart.

### Operation and Routine

An **Operation** is any exposed, invocable functionality. Its behavior, inputs, results and relevant error/unavailability conditions follow its own contract. It may use ordinary software, OS facilities, scripts, algorithms or a model. These implementation techniques are not Operation subclasses.

A **Routine is an Operation** whose definition composes other Operations, including Routines. That definition is portable, persistent, inspectable and editable by the owner. A Routine uses inputs and results of its constituents and can be invoked wherever an Operation is accepted.

**Composition and invocation differ.** An Operation passed as an argument to a call (for example, a conditional selecting between two Operations) does not become a structural constituent of the receiver.

The most elementary Operations are deliberately straightforward. Opening or reading a file, executing an available command, returning a stored value, choosing between alternatives, and obtaining a brief inference result can be implemented as simple callable functions when needed. **None is itself an MVP, a product experience or an architectural category.** Their value comes from being reusable and composable into actual assistant behavior. They do not need a separate inventory-approval exercise before the MVP can be defined.

### Information and continuing activity

The owner and Operations use shared, retained information as required: ordinary files, records, configuration, routine definitions and results. One activity can create or update information that another later uses; neither needs to own the data exclusively or invoke the other.

Invocations can come from the owner, another Operation or an established condition. An activity can ask the owner for input, take time or resume later as appropriate to its functionality. This does not establish a universal workflow controller, mandatory retry policy or semantic-memory infrastructure.

### Computation and interactions

Computation supplies results to functionality. A semantic evaluation or short inference may be an Operation or an internal implementation detail; it is **not** a special product-feature family. A wrong model output is still wrong, even when its format is valid. Inference must not be a prerequisite for ordinary functionality that does not need it.

An **owner interaction** is an exchange with the owner: displaying information, asking a question or receiving a choice. It is distinct from performing an action such as moving a file, although both can occur during one Routine.

## 4. Usable end-to-end behavior

A person should be able to **use the assistant for several ordinary purposes, not just inspect infrastructure**. Existing product examples give the intended kind of coverage: save and later retrieve information; invoke existing computer functionality; converse briefly; combine actions into a reusable Routine; and receive an interaction from an established activity. These behaviors share one core and one body of functionality rather than five independently built applications.

Examples clarify the desired experience; they are not a mandate to construct a dedicated notes manager, file manager, command router or model framework. The assistant should expose what the underlying functionality can actually do, with the dashboard available for direct inspection and management. An additional elementary Operation can be introduced later without redesigning these interfaces or the architecture.

## 5. Acceptance: the actual application

Acceptance requires a running program and real owner-facing behavior, not just passing unit tests for basic Operations.

| ID | Verifiable behavior |
|---|---|
| MVP-01 | The assistant UI and advanced dashboard operate against one resident core and the same information and available functionality. |
| MVP-02 | The owner can complete distinct practical activities through the assistant, receive actual results, and use direct controls when interpretation is unavailable. |
| MVP-03 | The dashboard can inspect and invoke functionality and can create, edit, save and execute a Routine composed of Operations, including a nested Routine. |
| MVP-04 | A Routine created in the dashboard can be invoked through the assistant without a second implementation. |
| MVP-05 | Data retained by one activity is usable by another. Retained data and Routine definitions survive restart. |
| MVP-06 | The frontend can close and reconnect while the core continues and preserves its current activity. |
| MVP-07 | An ongoing activity can request an answer from the owner through the frontend and use the response. |
| MVP-08 | An ordinary exposed Operation can be used directly and within a Routine; adding another does not require a new application subsystem. |
| MVP-09 | Local bounded computation is executable and observable; inaccurate or unavailable inference does not disable unrelated ordinary functionality. |

Each implemented experience needs an additional concrete acceptance case stating what the owner did, what the application actually performed and the observable result. The existence of elementary functions alone cannot pass this release.

## 6. Scope and decision status

**Established:** the product and architecture in the linked accepted references: resident core/frontend separation, local IPC, shared information, Operation and Routine, owner-accessible functionality, interaction, incremental extension and bounded computation.

**Proposed for MVP acceptance:** the complete first usable assistant with ordinary interface and advanced dashboard, integrated practical behavior and the acceptance conditions above. These are not yet approved merely because the draft is committed.

**Implementation design to settle while building:** technology stack, IPC messages, routine representation, storage choices, UI flows and actual callable signatures. These are concrete technical details, **not a demand to redefine elementary Operations as product scope**.

The first release must be implemented against the accepted experience and architecture, without reducing it to a single experimental pathway or expanding it into an unneeded framework.
