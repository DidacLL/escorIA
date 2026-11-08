# escorIA — System architecture

escorIA is a resident, owner-controlled personal assistant. It exposes reusable functionality, supports owner interaction, retains information between activities, and can use ordinary computation or inference where useful. This document defines the architecture of that functionality. The product's intended experiences and illustrative use cases are described in [PRODUCT.md](PRODUCT.md).

## 1. System view

escorIA has two established runtime processes:

- **Resident core:** Holds the application functionality, invokes operations and routines, accesses retained information, and maintains activities across interface sessions.
- **Frontend:** Presents conversations, controls, activity information and owner-facing management facilities. It sends inputs to the core and renders results or interactions initiated by the core.

Communication between these processes is **bidirectional local IPC**. The core's lifetime is independent of a particular frontend instance; a restarted frontend can reconnect to a resident core and access its continuing activity. The concrete transport and reconnection protocol belong to implementation design.

The core uses the owner's ordinary computing environment. Files, installed programs, OS functions, scripts, algorithms, local models and optional remote computing services are resources that operations may use. They are not a predetermined set of architectural subsystems. A given operation may call an OS function directly, run an executable, query a file, invoke a model or combine techniques.

The core is designed to be **OS-portable**. Common functionality uses portable facilities where suitable; platform-specific functionality can expose native OS capabilities through operations. The frontend's separation permits different presentation technologies without requiring multiple initial implementations.

### Responsibility boundaries

| Element | Responsibility |
|---|---|
| Core | Maintain available functionality and continuity of work; serve invocations and owner interactions |
| Frontend | Render interactions, collect inputs, and expose inspection and management controls |
| Operation | Perform its exposed functionality for the supplied invocation arguments |
| Routine | Define reusable structural composition of operations and routines |
| Retained information | Hold data and definitions that remain available across invocations |
| Computational implementation | Produce the bounded contribution requested by a particular operation |
| OS and installed software | Provide ordinary functionality invoked through the owner's existing environment |

These are **functional responsibilities**, not a declaration of one class, process, registry or service per row.

## 2. Functional model

### 2.1. Operation

An **\`Operation\`** is an invocable, reusable piece of functionality exposed by the application. Its implementation can be an ordinary function, a system action, a calculation, an inference call or another suitable procedure. Internal helper functions need not be exposed as operations.

The operation determines its **own invocation contract**: applicable inputs, result and any behavior concerning absent results, failures, retries or continuation. These can take many forms. For instance, a question operation might return a Boolean once, accept a retry count, or offer separate variants. An unsuccessful attempt can be a meaningful result of an operation. There is no application-wide recovery rule attached to the \`Operation\` or \`Routine\` types.

**Operations may receive other operations as invocation arguments.** An ordinary conditional operation illustrates this:

\`\`\`text
conditional(condition, ifTrue: Operation, ifFalse: Operation)
\`\`\`

The conditional receives a value or condition input and references to two alternative operations, then invokes the selected argument according to its own implementation. These references are **temporary call inputs**, not constituent parts of the conditional operation's definition. The receiving operation remains an ordinary \`Operation\`. A condition can be evaluated through deterministic rules or suitable computation depending on the operation offered.

A routine may call such an operation and pass its own constituent operations as arguments. **Which objects belong to a routine** and **which references a call receives** are separate relationships.

### 2.2. Routine and structural composition

A **\`Routine\` is an \`Operation\`** whose definition consists of other \`Operations\`, including other \`Routines\`. This is the recursive **Composite** relationship. A routine can be invoked anywhere the corresponding operation functionality is accepted.

A routine's composition is held as a **portable, persistent, inspectable and editable definition**. It can be created or changed by the owner through the interface and then loaded and executed without programming a separate hardcoded routine. The precise representation has not been selected.

The definition describes the constituent operations and how their inputs and results are used together. Ordinary operations can supply conditional selection, repetition, data access and other execution behavior. A routine is **not intelligent by virtue of being a routine**: its behavior is the behavior of its constituents and their composition.

When automated functionality eventually constructs or modifies a routine, it uses the same underlying definition and editing mechanisms available to the owner.

### 2.3. Availability and invocation

Available operations and routine definitions can be **discovered and indexed through ordinary software**. The interface and other invocation mechanisms use this information to expose available functionality. A routine can also reference a known operation directly.

The same functionality may be invoked from the owner's UI, a conversation, a shortcut, a contextual action or another routine. This is a shared invocation model, not separate implementations for each interface.

A basic operation can expose extensive existing software functionality. Examples are \`openFile(path)\`, \`readFile(path)\` and \`execute(command, args)\`. These examples represent ordinary callable functions; they do not prescribe particular API signatures. Invoking another script or executable requires no distinct architectural provider category for each program. Additional built-in operations may be implemented when their behavior warrants it.

## 3. Information and cooperation

Information is retained independently of the duration of one operation call and independently of any model's transient context. It may consist of ordinary files, application records, lists, configurations, routine definitions, associations, intermediate values and saved results. A given operation uses the information and representation appropriate to its functionality.

The **owner and automated operations access the same underlying information**. Files and other owner-managed resources remain ordinary, inspectable and editable resources. A routine's ability to use a record does not make that record its exclusive property.

Two relationships govern how activities share work:

- **Vertical composition:** A routine's definition includes operations or other routines. Invocations execute that established structural composition and pass ordinary values or operation references as required.
- **Horizontal cooperation:** Independent activities use retained information at different times. One activity may produce or modify data that another later reads, without either routine invoking the other.

For example, one routine may write an index of a managed folder and a later routine may update it using the folder's current contents. Both operate on the same ordinary file. The first does not supervise the second. When computation is expensive, a later activity can prepare results for a subsequent interaction rather than keeping the user-facing invocation open.

Immediate context can also be ordinary information: selected text, a filename, accessible window or browser information, OS events and currently held records. The operation handling that context determines whether literal lookup, a rule, an association or inference is useful.

## 4. Computation and functional capabilities

A **computational capability** describes an elementary contribution an operation can request. An **implementation** is the specific technique used to obtain that contribution, such as an algorithm, rule system, statistical method, specialized model or generative model. **Product behavior** is the functionality exposed by operations and routines, which may combine several such contributions with conventional code.

One implementation may supply multiple capabilities; different implementations may supply one capability at different costs and quality. A capability label describes intended functionality, not an execution engine, class hierarchy or mandatory inference technique.

The initial, extendable catalogue is:

| Capability | Input | Contribution |
|---|---|---|
| **Bounded Interpretation** | An expression or signal, bounded alternatives and relevant context | Relate the input to a known alternative or leave the interpretation unresolved |
| **Semantic Association** | Items for which a particular relationship or relevance is sought | Return related candidate items, optionally ranked |
| **Information Extraction** | A source and requested values or fragments | Obtain available information and distinguish missing values |
| **Contextual Judgment** | A bounded criterion and relevant information | Evaluate the criterion, allowing an indeterminate result |
| **Conversational Expression** | A communicative contribution and turn context | Express the contribution in a natural conversational form |
| **Textual Reformulation** | Existing text and transformation conditions | Propose alternative wording for the supplied content |

These are **possible functional contributions**, not permanent components that must run for every activity. For example, the semantic association capability can support a particular operation that seeks related items; it does not imply a semantic representation for the filesystem or for all persistent information.

Computational output is handled as an **operation result**. A probabilistic value or generated text may be useful, uncertain or incorrect; how it affects subsequent behavior is determined by the operations using it. There is no model-level authority over application state.

## 5. Execution, time and resources

An invocation may be initiated directly by the owner, by a constituent routine or by a pre-established condition. Available OS events, clocks, ordinary queries and operations can supply the relevant triggers.

An operation may finish immediately, take longer, or interact with the owner before continuing. A deferred activity may retain whatever information its functionality needs for later execution. Other independent activities continue according to their own needs. Repetition, waiting and branching are behaviors expressible through ordinary operations.

The application is designed for **general-purpose personal computers**, including machines with limited GPU resources. Operation implementations can use inexpensive conventional computation or more costly algorithms or inference. Relevant runtime costs include memory, CPU/GPU use, loading time, latency and the impact of simultaneous work.

Computational resources can be reused across operations. A loaded model, for instance, may serve multiple invocations; another implementation may run only when its particular functionality needs it. An operation can remain useful with a simpler technique when sophisticated local inference is unavailable.

## 6. Owner interaction and control

The owner can initiate work using chat, voice, shortcuts, contextual OS interactions and dedicated controls. The assistant can initiate notifications, questions, suggested actions and other UI interactions. Natural conversation is a product function in its own right, separate from recognizing an executable command.

An operation defines an interaction's content and expected answer, when any. The frontend renders it and returns the answer to the core. An activity that depends on the answer can continue when it arrives; independent activities do not depend on that exchange.

**Every operation and routine accessible to automated activity is accessible and manageable by the owner through the UI.** The owner can inspect and edit routine definitions, relevant data, settings, results and ongoing activity. Everyday controls display practical information; an advanced view can expose deeper execution details and diagnostics.

Execution uses the **owner's existing OS permissions**. A script or program the owner chooses to expose can act with the authority already available in that environment. The core does not introduce another security authority over those owner-selected actions.

## 7. Architectural examples

The scenarios below demonstrate the relationships above. They illustrate product capabilities rather than specifying a chosen first implementation.

**Available command.** A direct UI action or a flexible request such as "open Firefox" reaches an existing operation. An interpretation operation may associate natural language with a known available command; selecting a command directly needs no such interpretation. The chosen operation invokes the corresponding program or script and exposes its result.

**Form completion.** An operation associates a form field with information already available to the owner. If a mapping is established, the corresponding value can be retrieved directly. If the operation needs clarification, it asks the owner, and an accepted mapping can be retained for later use.

**Managed folder.** The owner establishes a folder activity. One routine lists the files in a readable \`INDEX.md\`. A separate deferred routine may revisit the ordinary folder and update the index, with brief descriptions where useful. Both routines operate on files the owner can also view and edit.

## 8. Technical implementation boundaries

The architecture determines **responsibilities and relationships** while leaving technology-specific decisions to the implementation that needs them. The resident core/frontend boundary calls for local IPC, while transport, message format and recovery details depend on the selected runtime. Portable routine definitions need a representation adequate for the actual composition and invocation requirements. Retained information needs storage appropriate to the operations that use it. Local computation needs engines that function within the chosen hardware budget.

No additional machinery is implied by those responsibilities. The implementation is free to use ordinary code and existing facilities wherever these already satisfy the intended behavior.
