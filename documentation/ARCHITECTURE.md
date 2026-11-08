# escorIA — System architecture

**Scope:** Established product architecture, its rationale and the engineering choices that remain open. See [PRODUCT.md](PRODUCT.md) for functional intent and examples. This is a design reference, not an implementation report or a list of mandatory product scenarios.

## 1. Purpose and design principles

escorIA is an **owner-controlled, primarily local, persistent, modular AI-native personal assistant**. It makes ordinary computer functionality and useful activities accessible to the owner, including established autonomous work, without concentrating all application logic in a generalist model.

The design derives **elaborate product behavior from modest computational contributions combined with conventional software**. Operations, routines, retained data and computational implementations cooperate, including across different times. AI-native refers to ordinary integration of computation into functionality, not the requirement that every operation uses AI or that an LLM governs the system.

**Owner sovereignty** preserves control of the application, information, established behaviors and means of continued use. Optional external computational services must not become dependencies for local continuity or governance.

The guiding principles are:

- **Owner Sovereignty:** Established activities, data and available functionality remain under owner control. Routine work should not require repeated confirmations simply because computation contributed.
- **Capability Adaptability:** Use available mechanisms on each installation, including useful functionality on machines with little or no GPU capacity.
- **Composability:** Ordinary operations, computational contributions and reusable routines may work together without any component monopolizing application logic.
- **Incremental Utility:** Small, practical functions should be useful without requiring the entire future product to exist.

## 2. Product behavior

### 2.1. Bidirectional interaction

The owner can invoke functionality using **chat, push-to-talk voice, keyboard shortcuts, context menus and dedicated interfaces**, without understanding the computational machinery. The same underlying operation can serve multiple access channels.

The owner can also **create, inspect, edit and execute routine definitions**. Operations exposed to autonomous activity remain accessible through the UI. Ordinary views display what is useful for the activity; advanced/development views make definitions, dependencies, activity state, results and diagnostic records inspectable to the required depth.

The application may initiate **notifications, questions, alternatives, confirmations, suggestions and UI interactions**. Some require an answer before their requesting activity continues; others do not. A pending interaction must not suspend unrelated activities. The meaning of the exchange belongs to application functionality, not the frontend rendering it.

**Natural, coherent conversation is intended product functionality**, not merely a way of invoking commands. It need not imply accurate general-purpose knowledge, unlimited reasoning or reliable long-form document generation. Conversational expression, continuity and the interpretation of an executable request are distinct concerns.

### 2.2. Information, activity and autonomy

The assistant retains records, configurations, decisions, results, preferences and other useful information, independently of model context and individual executions. Ordinary access and algorithms operate on it; inference is used when it contributes to functionality. Not all information is semantic or requires a vector representation.

Activities may begin through owner requests, other operations, observed events or temporal/environmental conditions. Established behavior can proceed autonomously, with its activity inspectable and manageable by the owner.

Routines may be conventionally defined, configured through the UI and eventually assembled through computational assistance. **Automated routine construction is compatible with the common editing mechanism but is not a prerequisite for running ordinary routines.**

## 3. Functional core: Operation and Routine

### 3.1. Exposed functionality and composition

An **`Operation`** is invocable, reusable functionality. It may expose an ordinary application/OS function, a bounded computation or a composed behavior. This is an exposure boundary, **not a different kind of programming**: internal helper methods do not each need to become operations.

A **`Routine` is an `Operation` structurally composed of other `Operations`, including `Routines`**. This is the **Composite** relationship: a routine is usable where an operation is accepted, and composition may be recursive. It is not a separate agent type, process or supervising intelligence.

A routine's **structural composition** is held in a **portable, persistent, inspectable, editable definition**, which the owner can create or modify through the UI and the application can load and execute. A new routine need not require handwritten application code. The concrete serialized representation is not yet selected. This does not establish a general-purpose workflow programming language, IDE or runtime framework.

**Composition is not invocation.** At call time, any operation may receive ordinary values or references to other operations as parameters. Those parameters **do not become structural constituents of the receiving operation** and do not make it a routine. For example, `conditional(condition, ifTrue, ifFalse)` may be an ordinary operation that evaluates a condition and invokes one of two operation-valued arguments. Other condition evaluations may be implemented deterministically, by assigned-value comparison or with an appropriate computational capability; their implementation is operation-specific.

Input, output and outcome semantics are determined by each operation. A failure may itself be a valid result where the exposed function defines it that way. Retry parameters, operation variants or no retry mechanism at all are equally valid. **There is no universal routine failure policy or generic recovery intelligence.** An operation need not expose an identical serialized argument/result signature merely to participate in composition.

### 3.2. Discovery, indexing and invocation

The available **operations and routine definitions are discoverable and indexable using ordinary software**. escorIA does not intrinsically "know" installed functionality through intelligence. A known operation may be invoked directly; discovery supplies access to available functionality through the UI and other interaction paths.

A minimal exposed description must be useful to its callers and to owner inspection, but that does **not** require a global function registry, plugin subsystem or single format for every heterogeneous operation.

Simple operations can already expose existing applications, files, commands and scripts (for example `openFile(path)` or `execute(command, args)`). External behavior can come from ordinary OS functionality; there is no architectural need to classify integration into several mandatory provider layers. Specialized built-in operations remain possible when justified.

### 3.3. Vertical composition and horizontal cooperation

**Vertical composition** is the structural relationship between a routine and the operations/routines included in its definition. During execution it invokes these components and uses ordinary logic to combine data, computations, conditions and results. Passing an operation as a temporary parameter to another operation is not, by itself, this structural relationship.

**Horizontal cooperation** occurs when independent routines, at potentially different times, use information that another activity created or improved. Neither needs to invoke or coordinate the other. This can distribute expensive work over time: an immediate response may use available material while other work prepares information for later use.

A speculative example is later consolidation of conversational context; this is **not a mandatory conversation-memory subsystem**. Shared information does not mean indiscriminately sharing every record. Ordinary data consistency mechanisms should suit the particular operations.

### 3.4. Computational capabilities, implementations and product behavior

Three concepts remain distinct:

1. **Computational capability:** A bounded reusable functional contribution, with intelligible inputs and results.
2. **Implementation:** A particular algorithm, statistical technique, rule system, specialized model, generative model or combination used to attempt that contribution.
3. **Product behavior:** Useful owner-facing functionality, generally produced through operations, routines and sometimes independent cooperating activities.

One implementation may provide several capabilities; several implementations may serve one capability with different quality, cost or limitations. A shared functional label does **not** prove interchangeability. Judge suitability from the concrete task, observed results and resource/integration cost.

## 4. Initial computational capability catalogue

This is an **open, revisable working set**, not a complete AI taxonomy, mandatory class hierarchy or model inventory. No TFG implementation is obliged to provide all six.

| Capability | Functional input | Useful contribution | Essential limitation |
|---|---|---|---|
| **Bounded Interpretation** | An expression/signal, known alternatives or references, pertinent context | Choose an interpretation among bounded alternatives, or leave it unresolved | Not unrestricted understanding or open-ended interpretation |
| **Semantic Association** | Elements whose relevance or relationship is to be examined | Associated or ranked candidate items | Relevance/proximity does not establish identity, equivalence or truth |
| **Information Extraction** | A source and the particular information sought | Values/fragments, provenance where appropriate, and recognition of absence | Missing information must not be fabricated |
| **Contextual Judgment** | A bounded criterion/question and relevant information | Assessment against the criterion, possibly indeterminate | Not a general reasoner or guaranteed judgment outside the evaluated domain |
| **Conversational Expression** | A communication contribution and turn context | Natural, context-appropriate wording | Does not by itself manage full conversation or ensure factual accuracy |
| **Textual Reformulation** | Existing content and linguistic transformation conditions | Alternative wording intended to preserve pertinent meaning | Meaning preservation must be evaluated, not assumed |

A capability names the **contribution required by an operation**, not a neural architecture or a standard AI benchmark category. Bounded interpretation may use rules, classifiers or generative inference. Complexity within a routine (conversation continuity, context selection, state tracking, consolidation of data) should first be addressed through composition, ordinary state and algorithms. Only a genuinely reusable new elementary contribution justifies modifying the catalogue.

Ordinary file reads/writes, queries, sorting, clocks, state updates and command invocation remain useful operations **without an intelligence label**. More advanced reasoning or generation is not forbidden where feasible; it simply is not a structural dependency or an ability attributed automatically to small models.

## 5. Activation, time and resources

### 5.1. Execution and continuity

Operations can be invoked from interfaces, other routines or triggers based on available system state. Ordinary observation routines may check known information, time or conditions and initiate work. No intelligent scheduler or bespoke orchestration framework is required.

Deferred, repeated and concurrent execution are conventional programming options. Not every routine needs parallel execution, and horizontal cooperation does not imply simultaneous processes. Less urgent computation may run at other times and retain results.

Operation-specific error, absence and retry semantics remain with the exposed operation; pending owner interactions affect the requesting activity, not unrelated operations.

### 5.2. Constrained hardware

escorIA should work on general-purpose computers, including machines with little GPU capability. Distinguish frequent latency-sensitive work from costly or deferrable computation. Multiple available models **do not need to stay loaded or execute concurrently**.

Relevant costs include resident memory, cold loading, latency, CPU/GPU use, input preparation, interference between components and total integration cost. A small loaded model, occasional larger computation or an ordinary lookup may be preferable depending on the function.

Resource adaptation is a **design constraint**, not a commitment to a universal resource manager or automatic model selector.

## 6. Shared information and context

Application information exists **outside model context windows and individual executions**: literal data, structured records, files, settings, associations, activity-related state and computational results.

Information storage and retrieval follow functional needs, not one universal semantic memory, obligatory vector database or object representation. Ordinary files, queries, records, links and structures may be sufficient.

An item does not belong exclusively to the routine that produced it. Other relevant routines and the owner may inspect and modify it. Relevant results must remain recoverable; concurrent updates should use ordinary consistency mechanisms appropriate to actual data.

Computational output is **data or a proposal, not an instruction with inherent authority**. Whether an uncertain interpretation affects a consequential action is decided by the applicable functionality and established conditions; it is not decided by an LLM merely emitting text.

Useful context may come directly from selections, file paths, application/window titles, metadata, OS events, stored records, available text, or additional computation. OCR or image recognition may help identify information when appropriate; neither technique is globally required or prohibited. There is no mandatory intelligent `ContextOS` layer.

Ordinary retained corrections and correspondences may improve later routines without training a model or introducing a separate learning system. Source data, derived observations and owner-accepted changes remain distinguishable where functionally important, without mandating universal confidence metadata.

## 7. Processes, interfaces and platform integration

### 7.1. Resident core and independent frontend

The architecture specifies **two processes**:

- **Resident core:** functionality, operation/routine execution, continuity and access to shared information.
- **Separate frontend:** owner interaction, inspection and management of functionality.

Frontend termination should not itself destroy core-held activity, and a new frontend may reconnect. Exact fault-recovery and reconnect handling remain implementation choices.

Communication between these processes uses **local IPC**, not a required internal HTTP backend. Optional network integrations may exist for individual functions; they do not change the resident core/frontend boundary.

### 7.2. OS portability and owner authority

The common architecture is **OS-portable**. Initial Windows testing is acceptable, but the core must not depend on proprietary Windows APIs. Prefer the chosen runtime's normal abstractions for files, processes, time and concurrency; platform-specific adapters are legitimate when they provide useful platform-dependent capabilities.

The owner can expose scripts and installed programs through operations. Execution uses the **owner's existing OS authority and configured permissions**. escorIA does not add an independent permission hierarchy, adversarial-owner threat model or sandbox to protect the owner from deliberately supplied scripts. This is separate from uncertainty or errors produced by computation.

The frontend may eventually be replaced without requiring multiple first-version frontends. No privileged service, container or extra server process is automatically required.

## 8. Design boundaries

The following are not prerequisites:

- A central LLM controller or general-purpose agent.
- A bespoke agent framework or orchestration layer.
- An application-specific security hierarchy over the owner's OS permissions.
- A universal workflow execution engine, proprietary programming language or single protocol for heterogeneous operations.
- A universal function registry or plugin/service system when simple operations already expose functionality.
- Mandatory semantic memory, embeddings or reconstruction of application state from conversational history.
- A preselected inference engine, language, UI framework or additional long-running process.
- Automatically invented routines, open-ended planning or general intelligence as a condition for initial usefulness.

These boundaries do not prohibit future techniques when a concrete functional need justifies them.

## 9. TFG implementation relationship

The product vision is broader than the bounded academic deliverable. An initial proof of concept should demonstrate useful functionality with identifiable computational and conventional software contributions, an observable owner-controlled result, and persistence/continuity where the selected function needs it.

PAC1 proposed comparing a direct local-inference route against a solution with only justified engineering mechanisms: decomposition, data, context, tools or checks. That plan was provisional; it is not authority for freezing architecture or choosing the product's first feature. Evaluation should examine outcome quality, visible errors, integration/execution cost and resource usage rather than assuming a more elaborate solution is better.

Reference hardware includes a CPU and **NVIDIA GTX 1050 Ti 4 GB**; this limits particular experiments, not the whole product. Earlier AAAAT and MADRE investigations are exploratory precedents, not architectures to reproduce. The first bounded behavior remains to be selected.

## 10. Accepted architecture and open engineering decisions

### Established

| Concern | Architecture |
|---|---|
| Functional model | `Operation` as callable functionality; `Routine` as a recursive composite `Operation` |
| Routine representation | Portable, persistent, editable and inspectable composition definitions accessible through the UI |
| Invocation | Input/output and error semantics belong to each operation; operation-valued arguments do not imply composition |
| Availability | Ordinary discovery and indexing of operations and routine definitions |
| Owner access | Shared underlying functionality for owner and routines, with advanced inspection |
| Capabilities | Six bounded, revisable computational contributions distinct from implementations |
| Cooperation | Independent routines may use shared persistent information and deferred results |
| Governance | Model-independent data; computational outputs lack implicit authority; existing owner/OS permissions |
| Autonomy | Ordinary triggers through interaction, routines, events and observations |
| Processes | Resident core and independent frontend, linked by local non-HTTP IPC |
| Portability | OS-independent core with optional specific integrations |
| Resources | Heterogeneous, hardware-aware computation without universal-LMM or concurrent-model requirements |
| Interaction | Natural conversation plus typed bidirectional exchanges, including pending replies |

### Open for concrete design

| Concern | Remaining decision |
|---|---|
| Main runtime | JVM versus .NET, considering resident service behavior, OS integration, resource cost and local inference |
| Exposed contracts | Operation identifiers, usable descriptions, discovery/indexing, per-operation inputs/results and portable routine definition format |
| Execution continuity | Actual mechanisms for pending exchanges, deferred work and interruption where required |
| IPC | Transport, message representation, reconnection and failure handling |
| Persistence | Appropriate storage structures, access and consistency guarantees |
| Computation | Local inference integration, engine choice, loading and availability on test hardware |
| Initial implementation | Specific bounded owner-facing feature and evidence required to evaluate it |

Technology decisions should respect the established relationships. Open details are not a reason to reopen settled architectural intent.
