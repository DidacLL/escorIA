# escorIA — Functional Composition and Implementation Design

**Status:** Design supplement. Contains established requirements, a preferred direction still subject to evaluation, and unresolved engineering decisions. It does not select a technology stack.

## 1. Scope and product intent

escorIA is an open-source, AI-native personal assistant for the owner's computer. Its functionality is exposed as **Operations**, which the owner can invoke directly or compose into saved **Routines**. The resident core can also execute established activities independently of the frontend and retain information for later use. The ordinary interface provides convenient access to useful actions; the advanced interface supports constructing, inspecting, comparing, and changing functionality. Both interfaces use the same application and core.

The engineering objective is to obtain useful behaviour by arranging ordinary software, available computer resources, specialised computational contributions, retained information, and work performed at appropriate times. AI is a means of obtaining a contribution, not a required control centre. A complete installation can work without an LLM, including on machines without a dedicated GPU.

**Document scope:** This supplement concentrates on the meaning of Operations, possible families and specialisations, composing them into Routines, owner interaction, experimental observation, code authoring, and the constraints these impose on implementation. Other product commitments remain applicable; this document does not replace the broader architecture.

## 2. Functional model

### 2.1 Operation

An **Operation** is an exposed reusable capability with inputs and outcomes determined by its particular functionality. It may obtain information, perform an OS or application action, compute a result, retain data, or interact with the owner. Results, effects, absence of a result, and execution failure are distinct possibilities where relevant to the Operation. An Operation is not inherently conversational, AI-powered, interactive, or implemented as a workflow.

For example, a computational selection Operation may have the conceptual contract:

```text
choose(options, criterion) -> selected_position | unknown
```

It receives candidate options and a criterion, and supplies a candidate position or an explicitly recognisable unknown outcome. One implementation could use a small embedding model; another could use a different compatible technique. The example signature is explanatory, **not** a universal result type or required API. A completed selection can still be semantically wrong; successful execution is not a guarantee of answer quality.

Keep these concepts distinct:

- **Computational capability:** the contribution being supplied, such as choosing, extraction, or reformulation.
- **Implementation:** the particular algorithm, model, runtime, or other technique producing that contribution.
- **Operation:** callable functionality that exposes or uses the contribution.

A Routine decides what to do with an Operation's result. The chooser itself is not responsible for responding to an unknown outcome by questioning the owner, launching a program, or storing a preference.

### 2.2 Operation families and specialisations

Operations with compatible contracts may be grouped into **families**. A specialised Operation may supply fixed configuration, resolve certain arguments, or delegate to common family functionality. For example, `choose()` may be exposed as a method of a selector specialisation whose shared implementation invokes an underlying `run()` with the applicable configuration.

This describes a **promising design direction**, not a mandate for class inheritance, one particular `run()` signature, or a universal generic type system. The eventual stack will determine how operation discovery, argument binding, shared contracts, specialisation and method exposure are expressed. Generics, reflection, language type systems, metadata, adapters and other approaches may be evaluated. Compatible contracts matter; identical internal implementations are not required.

A family groups related callable capabilities. It must not be confused with a computational implementation: multiple implementations can serve a compatible computational role, and a particular Operation can expose or use one of them.

### 2.3 Routine

A **Routine is an Operation composed of Operations**, including other Routines. Its definition is saved, reopenable, inspectable, editable, intended to be portable, and usable without rebuilding escorIA. It may be invoked directly, made available as an ordinary action, or used as a constituent of another Routine.

The Routine defines how constituent results and effects are used. The particular mechanism for sequencing, passing values, branching, and repeating work has not yet been specified. Routine composition belongs to its saved definition; the arguments supplied when functionality is used are separate from that composition.

### 2.4 Invocation

**Invocation** denotes invoking an available Operation through an available means of access. It is a product-level action, not a prescribed runtime object or execution-management pattern. The core necessarily executes requested functionality, but that fact does not require a class named `Invocation`, a persistent invocation entity, or a universal execution envelope. Operations can also be initiated by other functionality or established conditions.

## 3. Representative composition: interpreting an instruction

Consider the request:

> Could you open my browser Firefox, please?

A possible saved Routine for identifying an action from an instruction could compose the following contributions:

1. Receive the instruction as text.
2. Use an **extractor Operation** to obtain an action (`open`) and subject (`my browser Firefox`).
3. Obtain the candidates that the available `open` functionality can act upon.
4. Use a **chooser Operation** with the candidates and the extracted subject. The example chooser returns a candidate position or `unknown`.
5. If a valid candidate is selected, invoke the appropriate **open Operation** for it.
6. If the chooser returns `unknown`, invoke a **promptUser Operation** that presents the relevant list and asks the owner to identify the intended candidate. Use the answer to complete the action.
7. Where appropriate, use an Operation to retain the owner's confirmed association so later functionality can reuse it.

Illustrative composition logic (not a prescribed language or API):

```text
request = extract(instruction)
candidates = candidatesFor(request.action)
selection = choose(candidates, request.subject)
if selection == unknown:
    selection = promptUser(candidates, request.subject)
    retainAssociation(request.subject, candidates[selection])
perform(request.action, candidates[selection])
```

This is a **reference scenario**, not a commitment to deliver a complete natural-language command interpreter in Stage 1. Its architectural significance is that extraction, candidate discovery, selection, owner input, acting, and knowledge retention are separate contributions assembled into useful behaviour. No constituent needs to be a general conversational agent.

The `unknown` outcome is part of the chooser's particular contract; its representation remains open. Returning a valid position and choosing the correct subject are also different questions. A known association can be reused as ordinary data rather than requiring an old conversation to be reconstructed or a model to be retrained.

### 3.1 Owner prompting is an Operation when it is the functionality

A capability such as `promptUser(options, question)` can be an Operation whose purpose is to obtain information from the owner. **Other Operations do not acquire a general obligation to prompt the owner.** A Routine uses the prompting Operation when its composition calls for owner input.

The resident core maintains the activity and originates the interaction; a frontend presents it and returns the response to the originating functionality. An activity waiting for an answer must not prevent unrelated activities from continuing. The exact implementation of waiting and response delivery remains open.

## 4. Routine authoring: preferred direction, not a stack commitment

For the experimental advanced interface, a **native-language scripted Routine** is the leading candidate. Instead of building a visual workflow editor or inventing a dedicated control-flow language, escorIA could let the owner select the Operations to use and edit the composition logic as the body of a `run()`-like method. The runtime would load or compile that definition and make the saved Routine available as another Operation.

This approach delegates variables, branching, iteration, expressions, and ordinary program structure to the selected language. It may substantially reduce the complexity of the Stage 1 editor and avoid duplicating mature language facilities inside escorIA.

The proposed interface can be simple: identify constituent Operations, edit the Routine body, save, reopen, invoke, and inspect its constituent Operation calls and results. A dropdown and code editor are illustrative interface choices, not requirements.

**The design is stack-agnostic.** Java syntax is a useful example, not an architectural choice. .NET, C++, Python, Java and other candidate stacks have different facilities for reflection, scripting, dynamic loading, compilation, type checking and discovery. Their suitability must be evaluated rather than assumed equivalent.

Allowing ordinary host-language code, potentially unrestricted, is a reasonable Stage 1 candidate. The owner is trusted to author code and use the operating-system permissions already available to them. A restrictive mini-language or mandatory sandbox solely to protect escorIA from its owner would not support the product intent. The exact bounds of code accepted as a Routine, and how its declared constituent Operations relate to arbitrary code it may execute, **remain undecided**.

The scripting proposal must still satisfy saved definitions, nesting, cross-platform intent, stable availability of Operations and compatibility between their contracts. It does not eliminate those design responsibilities.

## 5. Experimental observability versus infrastructure internals

escorIA has an **experimental layer** in which the owner evaluates computational Operations and their compositions, and an **application infrastructure layer** responsible for the resident core, execution, retained state, IPC and other internal mechanisms.

Stage 1 observation is concerned with **actual work performed by exposed functionality**: an Operation's inputs, produced values or effects, intermediate results passed among constituents of a Routine, outcomes and relevant execution measurements. This makes it possible to compare computational implementations and compositions and investigate failures or poor semantic answers.

It **does not require** exposing every internal variable of the resident core, instrumenting every line of a scripted Routine, or treating application infrastructure as an experimental subject. In code-authored Routines, Operation calls and their exchanged information are an important observation boundary. The precise representation and retention of observations remain implementation decisions, provided the owner can actually inspect what the specified functionality received and produced.

An Operation completing successfully can still produce an unhelpful or incorrect result. Execution failure is separate, and checks can be included in particular compositions when useful. No system-wide semantic correctness guarantee is implied.

## 6. Runtime reliability and owner authority

The owner controls available functionality, saved Routines, retained information, established activities and computational choices. Owner-authored code, deliberately selected scripts and imported Routines are trusted on that choice. The system is **not** designed to prevent an owner from deliberately modifying or breaking their own installation.

Validation remains useful for ordinary mistakes: unavailable Operations, incompatible contracts, invalid code, or explicit dependency cycles where the saved definition makes them detectable. Prefer mature facilities of the selected stack over custom validation machinery when they meet the need.

Static checking has limits: reflection or code analysis cannot generally prove that arbitrary code will terminate. In particular, dependency cycles and infinite loops are different problems.

**Operational failure is expected**, especially for inference and other resource-intensive computations. Insufficient memory, unavailable devices, crashed native libraries and similar conditions must be considered normal design cases. The failure of one Operation should not unnecessarily crash the resident core or unrelated functionality.

The containment mechanism is **undecided**. Threads, separate processes, runtime isolation, resource constraints, cancellation and supervision have different properties; a thread alone does not necessarily isolate a process-fatal failure. Select mechanisms according to the chosen stack and real failure modes. This is a reliability concern, not a reason to impose a security boundary against the owner.

## 7. Platform and development constraints

escorIA is **cross-platform by definition**. **Windows is the first mandatory implemented and verified platform**; it does not determine the semantics of the common core or Operations. Platform-specific capabilities can be exposed through individual Operations. The initial implementation should exercise real Windows functionality while preserving portable common contracts.

Development is organised around **one developer coordinating AI implementation agents through specification-driven development (SDD)**. Architectural decisions with cross-component consequences must be explicit and shared before being delegated. Agents can choose local implementation details within accepted contracts but must not independently redefine Operations, Routine behaviour, retained information or core/frontend responsibilities.

Specifications should be precise where interoperability requires it and restrained elsewhere. Avoid creating generic workflow subsystems, universal result envelopes, elaborate permission frameworks or other infrastructure merely because such patterns are common. Evaluate a mechanism against concrete escorIA behaviour before adopting it.

## 8. Stage 1 obligations and scope limits

Stage 1 delivers the working experimental foundation of the **same application** that will become the everyday assistant:

- A resident core and advanced frontend operating together on the owner's computer; closing the frontend does not stop the running core.
- Discovery and direct invocation of real built-in Operations.
- Owner creation, saving, reopening, editing, invocation and nesting of Routines.
- Inspection of actual constituent inputs, intermediate and final results, and execution measurements.
- Established independent activity that can proceed without the frontend, plus retained information that later independent work can use.
- Owner interactions connected to their originating functionality, without blocking unrelated work.
- **Real computational techniques** providing usable contributions through real Operations, so their behaviour can be inspected and compared.

Stage 1 does **not** require a sophisticated visual Routine editor, automatic Routine authoring, a polished companion interface, predefined domain applications or an LLM. Restart recovery of interrupted execution is a separate design question, not a consequence of simply supporting frontend reattachment.

## 9. Decision register

### Established requirements or interpretations

| Area | Position |
|---|---|
| Product model | Operations are reusable exposed capabilities; Routines are composed Operations. |
| Invocation | Accessing/invoking available functionality, not prescribed execution machinery. |
| Computational contribution | Separated conceptually from its implementation and the Operation exposing it. |
| Owner interaction | A specific Operation may prompt the owner; a chooser does not inherently prompt. |
| Activity and knowledge | Established work and retained data enable reuse across independent interactions. |
| Observation | Actual experimental Operation inputs, outcomes, intermediate exchanges and measurements are inspectable; arbitrary core internals are not the target. |
| Owner authority | Owner-chosen code and tools are trusted; reliability checks are not an owner-adversarial security model. |
| Failure | Computational failures are expected; unrelated core functionality should remain available. |
| Portability | Cross-platform semantics, with Windows as first mandatory validated implementation. |
| Implementation process | Shared architectural contracts must be clear for SDD and multiple coding agents. |

### Preferred candidates, not yet architectural mandates

| Candidate | Rationale |
|---|---|
| Operation families and specialisations | Reuse compatible contracts and common behaviour while allowing distinct configurations or implementations. |
| Scripted Routine body using host-language facilities | Reuse established control flow, type systems and tooling; keep Stage 1 authoring UI small. |
| Allow ordinary owner-authored host-language code | Avoid constructing a restrictive language or an owner-adversarial sandbox without demonstrated need. |
| Runtime/native tooling for validation and discovery | Reduce custom implementation work where mature facilities are sufficient. |

### Open design decisions

| Question | Why it remains open |
|---|---|
| Stack and Routine source language | Must be assessed for portability, Windows integration, runtime authoring, computation, IPC and modest hardware. |
| Operation family representation | Inheritance, generic types, interfaces, metadata and binding vary by stack; no universal representation selected. |
| Constituent selection and exposure to scripts | Need a workable relationship between available Operations, declared dependencies and scripted calls. |
| Scope of accepted Routine code | Arbitrary host-language code is attractive; implications for reproducibility, compatibility and observation need evaluation. |
| Routine loading, editing and activation | Saving and later use are required; mechanisms and edit-effective timing are open. |
| Value and outcome representations | Functionality-specific contracts must be respected; no universal schema or outcome envelope selected. |
| Unknown selection representation | Must be distinguishable from a valid choice, but exact form belongs to the chooser contract. |
| Waiting for owner input | Required behaviour is defined; concrete scheduling and frontend response mechanisms are not. |
| Execution isolation and resource policy | Failure resilience is required; threads/processes and other measures must be chosen for actual failure modes. |
| Observation retention and storage | Actual values must be inspectable; how much is stored and for how long remains to be designed. |
| Interrupted-work recovery | Separate from continued resident-core operation and frontend reattachment. |

## 10. Design evaluation rule

New architectural mechanisms should be justified by **actual escorIA functionality**, not by conventions imported from chatbots, general agent frameworks or workflow systems. A useful evaluation begins with concrete Operations—such as extraction, candidate enumeration, selection, prompting, acting and retaining a confirmed association—and asks what minimum shared contracts are necessary to make them compose, remain inspectable and work in a resident cross-platform application.

Choose the simplest approach that meets those needs **without constraining useful future composition by accident**. Preserve undecided questions explicitly until evidence from scenarios, stack evaluation or working implementations supports a choice.
