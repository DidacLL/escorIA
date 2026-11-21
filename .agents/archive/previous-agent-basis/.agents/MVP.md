# escorIA — MVP functional specification

**Status:** First-release functional scope remains a candidate for owner acceptance. The implementation staging and narrow interpretation decisions below are owner-approved; they do not independently approve every proposed release requirement or the SDD.
**Source of this proposal:** The owner-retained Product MVP draft from the current discussion, reconciled against the accepted references on main.
**References:** NORTHSTAR.md; documentation/PRODUCT.md; documentation/ARCHITECTURE.md.
**Scope:** One integrated, first usable escorIA product. Not an academic demonstration scenario, a catalogue of applications or an implementation plan.

## 1. Product and release boundary

escorIA is a local-first, extensible personal assistant for everyday computer use. It integrates with the owner's existing computing environment, uses ordinary software, retained information, reusable functionality and available computational contributions, and remains under the owner's control.

The proposed first release brings together seven functional areas: a resident application; an ordinary assistant interface; an advanced management interface; Operations and owner-editable Routines; persistent information; independent activities and owner interactions; and bounded computation.

These are **parts of one product**, not independent applications, a development sequence or seven autonomous services. They share a resident core, its available functionality and relevant information.

No universal conversation, language generation or inference capacity is presumed. A function may cause an effect, return data, retain state, initiate an interaction or complete without any generated response. The particular application an owner constructs from available functionality is not part of escorIA's predefined product catalogue.

### Owner-approved implementation staging

The implementation is organized into two stages. These are **development priorities within one escorIA product**, not separate products, mandatory internal modules or an additional feature catalogue.

- **Stage 1 — Experimental foundation:** Establish a working resident assistant foundation and an **advanced dashboard** through which the owner can discover, invoke, inspect, create, compose, save, reopen and edit Operations and Routines, examine relevant information, results and activities, and experiment with the available execution, interaction and computational facilities. The outcome must be genuinely usable for experimentation, not merely headless primitives or an isolated technology demonstration. A polished everyday companion interface and predetermined useful domain features are **not** prerequisites for this stage.
- **Stage 2 — Useful functionality and companion experience:** Using the Stage 1 environment, the engineer explores different Routine compositions and selects useful owner-facing behaviors based on what actually works. During that feature exploration, independently triggered AI development work can advance the **companion UI, UX, integration and hardening** against the same established core and interfaces. The eventual feature selection is deliberately open; illustrative situations in PRODUCT.md and the PAC1 scenario are not an imposed backlog.

Owner control and advanced inspection/editing are **Stage 1 foundations**, not later UX enhancements. Stage 2 does not require the engineer's experimental work and the AI team's UI/hardening work to be serialized. The SDD and bounded GitHub Plans must define testable increments and dependencies; the integrated MVP verification remains the product-level target, not a claim that every case must pass before initial experimentation.

## 2. MVP-01 — Resident assistant application

The application consists of a resident core and independent frontend connected through bidirectional local IPC. The core maintains functionality and continuing activities independently of one interface instance.

| ID | Functional requirement |
| --- | --- |
| APP-01 | The resident core makes the application's functionality available independently of any particular frontend instance. |
| APP-02 | The frontend connects to an existing core instance and provides access to its available functionality and information. |
| APP-03 | Closing the frontend does not terminate activities maintained by the core. |
| APP-04 | Reconnecting restores access to retained information, established activity and applicable pending interactions. |
| APP-05 | The core uses ordinary OS facilities and installed software for functionality that requires them. |
| APP-06 | The architecture remains portable across operating systems; individual Operations may expose platform-specific functionality. |

**Acceptance:** The owner can access an operating resident assistant, close its interface and reconnect without replacing or losing the core's continuing state.

**Basis:** ARCHITECTURE.md §1; PRODUCT.md §§2–3.

## 3. MVP-02 — Assistant interface

The assistant interface is the owner's ordinary access to escorIA. It presents accessible functionality, applicable information, activity and interactions without requiring knowledge of models, prompts or the internal composition of Routines.

| ID | Functional requirement |
| --- | --- |
| UI-01 | Present accessible assistant functionality using suitable ordinary controls. |
| UI-02 | Accept the inputs required by the functionality being invoked. |
| UI-03 | Support applicable contextual inputs, including owner selections, accessible files, application context and retained information. |
| UI-04 | Present relevant results, available activity information and interactions initiated by the core. |
| UI-05 | Support interactions requiring owner input and interactions requiring no response. |
| UI-06 | Make applicable pending interactions accessible after frontend reconnection. |
| UI-07 | Expose saved owner-authored Routines through the same ordinary functional access as other available Operations. |
| UI-08 | Allow the owner to access and modify retained information through the interface. |

A direct control can invoke functionality without natural-language interpretation. Chat, voice and other channels are possible where supported. They are not required for every device, every Operation or every invocation.

The presentation of an outcome is governed by the invoked functionality. No universal generated acknowledgement, dialogue or response is required.

**Acceptance:** The owner can use available assistant functionality, inspect relevant information and respond to applicable interactions without accessing implementation internals.

**Basis:** PRODUCT.md §3; ARCHITECTURE.md §§1, 2.3, 6.

## 4. MVP-03 — Advanced management interface

The advanced interface provides direct access to the **same** functionality, information and established behavior used by automated activity. It is a different owner-facing access mode, not a second execution system.

| ID | Functional requirement |
| --- | --- |
| MGMT-01 | Discover and inspect available Operations and Routines. |
| MGMT-02 | Inspect inputs, applicable results and invocation requirements of exposed functionality. |
| MGMT-03 | Invoke exposed functionality directly. |
| MGMT-04 | Create, inspect, modify and remove saved Routine definitions. |
| MGMT-05 | Inspect and modify relevant retained information and configuration. |
| MGMT-06 | Inspect established activities, their relevant configuration and available outcomes. |
| MGMT-07 | Modify or disable established activities. |
| MGMT-08 | Inspect applicable computational capabilities and implementations made available to functionality. |

**Acceptance:** Functionality and information available to automated activity are accessible, inspectable and manageable by the owner through the UI.

**Basis:** NORTHSTAR.md, Owner sovereignty; PRODUCT.md §3.4; ARCHITECTURE.md §6. The explicit removal action (MGMT-04), inspection breadth (MGMT-08) and their first-release inclusion are **proposed MVP details**, not independent claims of prior acceptance.

## 5. MVP-04 — Operations and owner-defined Routines

An **Operation** exposes invocable, reusable functionality and defines its own invocation behavior. A **Routine is an Operation** structurally composed of Operations, including other Routines. Persistent composition differs from temporary Operation references supplied as invocation arguments.

| ID | Functional requirement |
| --- | --- |
| FUNC-01 | Expose available Operations through ordinary discovery and indexing. |
| FUNC-02 | Permit invocation through direct UI controls, other Operations and supported assistant interaction channels. |
| FUNC-03 | Distinguish Routine structural composition from Operation references passed as invocation arguments, when such arguments are used; an illustrative conditional Operation does not mandate a particular branching implementation. |
| FUNC-04 | Represent Routine composition in persistent, portable, inspectable and editable definitions. |
| FUNC-05 | Allow the owner to assemble and modify Routine definitions through the advanced interface without writing application code for each new Routine. |
| FUNC-06 | Support recursive composition: an existing Routine can be a constituent of another Routine. |
| FUNC-07 | Permit constituent inputs and results to be used according to the functionality and composition being defined. |
| FUNC-08 | Make saved Routines available for subsequent invocation and composition. |
| FUNC-09 | Preserve each Operation's own behavior for unavailable inputs, absence of results, errors and continuation. |
| FUNC-10 | Permit ordinary OS functionality, installed programs and scripts to be exposed as reusable Operations without a mandatory provider or plugin framework. |

The first release must contain functioning Operations sufficient to exercise direct invocation, composition, information access and applicable use of the owner's environment. Their number and domain are **not a prescribed catalogue**. An illustrative use case does not become a mandatory built-in application.

A portable Routine is a **loadable, editable definition of composition kept as ordinary data**, rather than functionality hardcoded afresh for every Routine. This does not mandate a cross-runtime interchange standard, universal serialization infrastructure or workflow language. Operation-valued invocation arguments remain distinct from structural membership, but the conditional example in the architecture is not a compulsory Operation implementation.

**Acceptance:** The owner creates a Routine through the interface, saves and invokes it as ordinary assistant functionality, incorporates it into another Routine and modifies it without changing application source code.

**Basis:** PRODUCT.md §4; ARCHITECTURE.md §§2.1–2.3.

## 6. MVP-05 — Persistent information and continuity

Relevant information is retained independently of one invocation, one model context or one frontend session. It can be ordinary owner-controlled data, not necessarily semantic or model-specific information.

| ID | Functional requirement |
| --- | --- |
| DATA-01 | Retain information required by available functionality across invocations and application sessions. |
| DATA-02 | Preserve saved Routine definitions and established activity configuration. |
| DATA-03 | Permit different Operations and independent activities to use applicable retained information. |
| DATA-04 | Allow the owner to inspect and modify relevant information through the UI. |
| DATA-05 | Preserve the owner's ordinary filesystem objects and other existing resources as owner-controlled information. |
| DATA-06 | Permit applicable corrections, associations, preferences and prior outcomes to be reused by functionality that supports them. |

No universal semantic representation, knowledge ontology, common personal-object schema or dedicated model-training subsystem is implied.

**Acceptance:** Information produced or modified through one activity is available to the owner and to another applicable activity in a later invocation.

**Basis:** PRODUCT.md §§2, 4; ARCHITECTURE.md §3.

## 7. MVP-06 — Independent activities and owner interaction

Established activities can act without a permanent interface session or an immediate owner request. The originating functionality determines when and how it interacts with the owner.

| ID | Functional requirement |
| --- | --- |
| ACT-01 | Allow available functionality to be invoked directly, by another Routine or by an established activation condition. |
| ACT-02 | Support applicable activation through ordinary temporal conditions, events or observations. |
| ACT-03 | Maintain the information required by an activity that continues beyond an immediate invocation. |
| ACT-04 | Permit independent activities to reuse persistent information without requiring a common parent Routine or intelligent coordinator. |
| ACT-05 | Allow functionality to initiate a notification, question, choice, confirmation or other supported owner interaction. |
| ACT-06 | Preserve the association between a pending interaction and the functionality that initiated it. |
| ACT-07 | Allow unrelated activities to continue while an interaction awaits owner input. |
| ACT-08 | Make established activity inspectable and manageable through the owner interface. |

An interaction's meaning, applicable response and continuation belong to the originating functionality. A notification need not be answered. A pending question need not block unrelated work. When an answer is required, presenting and retaining an interaction is distinct from delivering the answer and allowing the originating Operation to continue according to its contract. Frontend reconnection does **not** imply arbitrary in-flight computation recovery after a core restart. An activity is not an autonomous goal-forming agent.

**Acceptance:** An established activity can be activated independently, retain applicable information, interact with the owner when required and remain manageable through the UI.

**Basis:** PRODUCT.md §§3.2, 4; ARCHITECTURE.md §§3, 5–6. The specific breadth of activation modes delivered in the first release remains part of this proposed scope.

## 8. MVP-07 — Computational contributions

Available computational implementations are resources Operations may use, not an authority or a required processing stage. Device-dependent computational capabilities need not exist on every installation.

| ID | Functional requirement |
| --- | --- |
| COMP-01 | Permit available Operations to use ordinary algorithms, statistical methods, specialized inference or generative computation where appropriate. |
| COMP-02 | Keep computational results available to invoking functionality according to its contract. |
| COMP-03 | Allow computational implementations to be reused by different Operations. |
| COMP-04 | Preserve ordinary functionality when a particular computational method is unavailable. |
| COMP-05 | Allow computational availability and resource limitations to constrain dependent functionality without disabling unrelated functionality. |
| COMP-06 | Permit computational work to be performed independently or deferred when required by the functionality using it. |
| COMP-07 | Keep authoritative application state and owner control independent of generative model output. |

The initial capabilities described in ARCHITECTURE.md §4 form an extendable vocabulary, **not an implementation checklist**. Natural language, generated expression and conversational continuity are dependent capabilities, not completion conditions for the assistant on every device.

**Acceptance:** An Operation can consume a real bounded computational contribution when such an implementation is available; removing that implementation does not disable unrelated Operations, Routines or owner management. Appropriate contributions may be supplied by conventional algorithms, rules, statistics or inference; a particular model is not compulsory. Evaluate the effect on real functionality and distinguish dependent unavailability from failures of the resident foundation.

**Basis:** NORTHSTAR.md, AI and computation; PRODUCT.md §§1–2, 4, 6–7; ARCHITECTURE.md §§4–5.

## 9. Functional relationships

| Relationship | Functional contract |
| --- | --- |
| Owner ↔ frontend | The owner invokes functionality, edits information and behavior, and handles presented interactions. |
| Frontend ↔ resident core | Bidirectional local IPC; the core does not depend on an individual frontend instance. |
| Owner interface ↔ automated activity | Both use the same underlying functionality and relevant information. |
| Routine → Operation | Persistent structural composition, including nested Routines. |
| Operation → Operation | Invocation arguments may include Operation references without changing structural membership. |
| Operation ↔ retained information | Functionality reads or modifies information according to its own requirements. |
| Independent activity ↔ retained information | Activities can cooperate using information retained between executions. |
| Operation ↔ computational implementation | Available computation contributes to the invoking functionality. |
| Core → owner interaction → frontend | Functionality initiates an interaction; the frontend presents it and conveys input only when required. |

**Basis:** ARCHITECTURE.md §§1–6. These are functional relations, not required process/service/class allocations.

## 10. Integrated acceptance

The cases below define evidence for the **proposed** integrated MVP. Test fixtures can use simple real Operations and Routines; they do not prescribe domain applications.

| ID | Verification | Expected result |
| --- | --- | --- |
| INT-01 | Start the resident application; use the frontend; close and reconnect it. | The same core functionality and retained state remain accessible. |
| INT-02 | Invoke the same functionality through the ordinary and advanced UIs. | Both entry points reach the same implementation. |
| INT-03 | Create, save, reopen and modify a Routine through the UI. | The definition remains executable, editable and persistent. |
| INT-04 | Compose a second Routine using the first. | Recursive structural composition executes according to saved definitions. |
| INT-05 | Inspect a saved Routine's constituents and an ordinary Operation's transient invocation arguments, including Operation-valued arguments if supported. | Only the saved structural composition defines Routine membership; invocation parameters do not redefine the receiving Operation. |
| INT-06 | Retain information through one invocation and access it in another independent activity. | Applicable information is reusable without shared execution. |
| INT-07 | Establish an activation condition and close the frontend. | The resident core maintains the activity independently. |
| INT-08 | Initiate a response-dependent owner interaction, reconnect the frontend while it remains pending, answer it, and exercise another independent activity during the wait. | The interaction remains linked to its origin; its answer reaches the originating functionality and enables its defined continuation without blocking unrelated work. |
| INT-09 | Inspect and modify an established activity through the owner UI. | Changes affect the activity used by the core. |
| INT-10 | Invoke functionality using available bounded computation. | Its contribution is used under the Operation's contract. |
| INT-11 | Make a computational implementation unavailable. | Unrelated functionality, information and owner management remain usable. |
| INT-12 | Exercise an Operation over ordinary OS or installed-program functionality. | It accesses the real owner environment, not a simulated integration. |

This section establishes expected evidence for review, **not a report that the tests have been executed**.

## 11. SDD boundary

The SDD must design the realization of accepted MVP requirements within the existing architecture. Coverage needed for this candidate specification includes core/frontend lifecycle and IPC; ordinary and advanced UI access; invocation and composition; persistent definitions and information; established activity and typed owner interactions; computational availability; and use of OS and installed software.

The SDD must **not** derive a domain-application catalogue from illustrative scenarios, introduce an unapproved Operation taxonomy, require universal conversation or impose an agent, plugin, security, scheduler or semantic-memory framework absent a specific functional need.

The content of this proposal does not itself authorize implementation decisions or claim that an SDD has been accepted.

## 12. Exclusions and source traceability

The MVP does **not** prescribe lists, reminders, collectors, managed folders, document editors or other domain applications that an owner might build; automatic Routine generation; universal desktop understanding; a central LLM controller; compulsory text/voice responses; or a mandatory global semantic database.

| Requirement group | Accepted definition supplying the behavior | New proposal made here |
| --- | --- | --- |
| APP | ARCHITECTURE.md §1 | Verify resident usage and reconnection as first-release acceptance |
| UI | PRODUCT.md §3; ARCHITECTURE.md §§1, 6 | Set the breadth of ordinary assistant controls for this release |
| MGMT | NORTHSTAR.md Owner sovereignty; PRODUCT.md §3.4 | Select the first-release management breadth, including removal and capability inspection |
| FUNC | PRODUCT.md §4; ARCHITECTURE.md §2 | Require end-to-end owner authoring within the first release |
| DATA | PRODUCT.md §4; ARCHITECTURE.md §3 | Require independent cross-invocation reuse in the first release |
| ACT | PRODUCT.md §§3–4; ARCHITECTURE.md §§5–6 | Include established activity and pending interactions in the first release |
| COMP | NORTHSTAR.md AI and computation; ARCHITECTURE.md §§4–5 | Require evidence of an available computational contribution, without requiring universal inference |

The accepted architecture and product definition remain unchanged. This document selects a **candidate first-release subset and its verification**, subject to the owner's approval; it does not supersede their general product direction.
