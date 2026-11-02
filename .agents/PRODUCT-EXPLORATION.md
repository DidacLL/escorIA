# escorIA — Product Exploration

**Working design context — non-normative**

This document preserves design intentions, functional relationships and exploratory examples discussed during escorIA's development.

Its purpose is to help future collaborators understand the thinking behind the product, particularly how computational capabilities, ordinary software, operations, routines, information and interaction might combine to produce useful behavior.

It is **not** a specification, backlog, instruction file or record of approved implementation decisions. It does not establish new requirements or commit the project to implementing its examples.

`documentation/PRODUCT.md` and `documentation/ARCHITECTURE.md` remain the references for established product and architectural decisions. This document provides context for interpreting and developing them, without overriding them.

## 1. Functionality emerges from composition

escorIA is intended to provide useful assistance without requiring a single computational component to understand an entire activity.

The relevant distinction is between:

- **Computational capability:** a bounded contribution, such as interpreting an expression, associating information, extracting a value, evaluating a condition or producing text.
- **Implementation:** an algorithm, conventional procedure, statistical method or model providing a particular capability.
- **Operation:** reusable functionality that the application can invoke. It can be an ordinary software action, a computational contribution or a composite behavior.
- **Routine:** an `Operation` that composes other operations, including other routines.
- **Information:** transient or persistent data that operations can read, create, modify and reuse.
- **Product behavior:** something useful that the owner experiences as a result of these contributions.

These concepts are related but not interchangeable.

For example, a computational capability might produce a short piece of text. A routine might obtain several such contributions, combine them using conventional logic and save the result as a file.

The routine provides the useful behavior. The text-generating capability neither owns the routine nor needs to understand why the file is being produced.

Likewise, recognizing an intended action among known alternatives is useful even when executing that action requires nothing more than an existing OS function or script.

The current architecture identifies six initial computational capabilities. They are a working set of reusable contributions, not a closed classification of intelligence. A difficult routine does not automatically justify creating another primitive.

### The underlying intention

**Computational contributions should be as small as useful, while operations and routines provide the practical functionality.**

More sophisticated inference is an available resource, not a structural prerequisite for useful behavior.

## 2. Operations should remain understandable and reusable

An operation is useful because something else can invoke it and work with its result.

Some operations are ordinary application functions: reading a file, retrieving a stored value, updating a record, invoking an installed program, presenting an interaction or writing an artifact.

Other operations expose computation, potentially implemented through different techniques.

A routine combines them through ordinary software logic. This composition need not be represented as a special agent, workflow language or universal data-processing pipeline.

An operation intended for composition needs a usable interface. The possibility of discovering and selecting available operations is relevant because it could eventually support automated composition.

However, **the possibility of automatically constructing routines is distinct from the ability to execute them**.

A routine might initially be implemented conventionally, configured by its owner or eventually assembled through computational assistance. Its usefulness should not depend on the last possibility being available.

The concrete representation of operation interfaces remains an architectural decision to develop, rather than something established by these exploratory notes.

## 3. Independent activities can cooperate through information

Composition is not limited to one routine directly invoking another.

An operation or routine can produce information that another routine uses later. The two need not run simultaneously, know about one another or be coordinated by a central intelligent process.

This permits different kinds of work to coexist:

- An immediate operation responds to the owner.
- A separate activity processes information when resources are available.
- Another activity later retrieves or benefits from that result.

The resulting behavior can be more useful than the individual computations performed at any one moment.

For example, a brief conversation might use compact, immediately available context. A separate routine could process previously recorded interactions at another time and retain useful information for subsequent exchanges.

This is an illustration of deferred computation and horizontal cooperation, **not a decision to implement a particular conversational-memory subsystem**.

Information remains usable independently of the routine that created it. It may be ordinary records, files, associations, calculations or intermediate results.

The central intention is to avoid forcing every interaction to perform all the computation it could ever benefit from.

## 4. Experience does not require a learning subsystem

The owner may repeatedly use escorIA for similar activities. Those activities can leave useful information behind.

A stored association, a corrected field correspondence, a preferred name or the outcome of an earlier action can affect subsequent behavior.

A routine could query stored records to obtain the most frequently used value. Another might reuse a correspondence previously accepted by the owner.

Neither operation necessarily involves model training or a special learning architecture. Ordinary persistence and algorithms can already produce adaptation.

Conversely, storing an observation does not automatically make the observation true, authoritative or suitable for every future context.

The relevant distinctions include:

- What was directly observed or supplied.
- What was inferred or suggested.
- What the owner subsequently accepted or corrected.
- What remains applicable when the circumstances change.

These distinctions matter when building actual functionality, but they do not imply that every stored item needs a universal confidence system or a dedicated semantic representation.

### An illustrative progression: a personal diary

The dream-diary example explored how a simple repeated activity might eventually support a more useful personal tool.

Initially, the owner records individual entries using an ordinary interaction. Over time, the stored records may reveal recurring structure: dates, titles, descriptions or other information relevant to the activity.

A more convenient interaction could eventually be proposed, such as a reusable form with fields for entering, saving and editing those records.

The important idea is not that escorIA must automatically generate this application, nor that it has demonstrated such an ability.

It is that **repeated use, retained information and reusable operations might support functionality that was not explicitly designed into the first interaction**.

This is a product aspiration and an example of possible evolution, not a committed feature.

## 5. Interaction is part of the functionality

The owner and escorIA can both initiate interactions.

Owner-initiated interactions might arrive through chat, push-to-talk voice, keyboard shortcuts, context menus, direct controls or another suitable frontend.

Assistant-initiated interactions might include a question, a suggestion, a notification, an acknowledgement, a yes/no decision or a choice between alternatives.

These are not necessarily conversational messages. A routine can request an interaction without requiring a language model to generate it.

The explored design distinguishes between interactions that require a response and those that do not.

For example, a routine may require the owner to choose between two possible correspondences before continuing. That routine can remain pending without freezing the entire application or preventing unrelated routines from operating.

Another routine might simply display a suggestion and proceed independently.

The intention is a common, typed interaction mechanism that can be presented by interchangeable frontends. Its concrete interface has not yet been specified.

### Owner sovereignty in practical use

The owner is not merely supervising an autonomous agent.

The owner can work with the same underlying information, operations, configurations and results that escorIA uses. A person may inspect or modify information produced by a routine, and a routine may use information supplied directly by the person.

This also applies to intermediate results when they are relevant to the functionality.

The intent is **effective control without constant intervention**. Routine actions should not require unnecessary permission prompts merely because computation contributed to them.

Owners may organize their information unpredictably, experiment and make mistakes. The system is intended to assist ordinary owners rather than impose a supposedly correct way to use their computers.

## 6. Context can come from ordinary software

Useful context does not necessarily require intelligent observation.

A selected fragment of text, a filename, an application title, a folder location, an existing record, a timestamp or an OS event can provide enough information for an operation.

This is the rationale behind using ordinary OS facilities as part of escorIA's functional environment, rather than designing a special intelligent `ContextOS` component.

A file's existing location may already express the owner's intention. Moving, copying or organizing files need not imply that escorIA should reconstruct a global semantic model of their contents or relationships.

Likewise, identifying a piece of information might rely on its metadata, available textual content, OCR, image recognition or another suitable source of evidence, depending on what the actual functionality and available resources warrant.

The technique is not the feature.

**The intended contribution is making appropriate use of information already available, supplementing it with computation where useful.**

This avoids assuming that all context requires inference, that all available data must be semantically indexed or that the owner's existing organization needs to be replaced.

## 7. Illustrative paths from capabilities to behavior

These examples show the intended relationships between mechanisms. They do not define mandatory implementation pipelines.

### A. Recognizing a command

The owner asks escorIA to open an application or perform a known system action.

A bounded interpretation may relate the expression to an existing operation. Ordinary application or OS functionality performs the action.

If an expression is repeatedly used as an alias, an accepted association might be retained for later use.

The interesting contribution is connecting flexible expressions to available functionality, not implementing another comprehensive command or macro engine.

### B. Filling a field using stored information

The owner encounters a form field whose meaning is not immediately explicit.

An operation may compare its label or context with known information and propose a correspondence. The value itself can be retrieved through ordinary data access.

If the correspondence is uncertain, a typed interaction can request clarification. A subsequent use may reuse the accepted association.

This combines bounded computation, ordinary data access, interaction and persistence. It does not require a general-purpose form-understanding agent.

The reverse direction is also conceivable: extracting selected information into a structured collector.

### C. Capturing information for later use

The owner selects material while working and asks escorIA to preserve it.

The selection, source application, current topic and existing records may provide sufficient context to determine or propose a destination.

The content can be retained with its origin and other relevant information. Later, a different operation may recover it during an appropriate activity.

An initial implementation may be simple and mostly deterministic. More sophisticated association can be added when it contributes useful behavior.

The value lies in connecting an ordinary activity with reusable information, rather than requiring the assistant to remember everything through a conversation.

### D. Maintaining a managed folder

The owner identifies an ordinary folder as material that escorIA can help maintain.

A routine may inspect its contents and produce a readable index. Separate, deferred work might add short descriptions where sufficient evidence or computation is available.

The folder and its files remain ordinary filesystem objects. The owner can inspect or edit the derived index.

The intention is to make existing information easier to navigate and reuse, not to replace the filesystem with an application-specific knowledge system.

### E. Maintaining short interactions on limited hardware

An immediate interaction may only need a bounded decision, a retrieved response or a short generated contribution.

Other computations can be performed separately or deferred when they would otherwise interfere with responsiveness.

A later interaction may benefit from previously prepared information without repeating all the earlier work.

This illustrates how a useful experience can emerge from **resource-aware computation, persistence and cooperation between independent routines**, without demanding a continuously running generalist model.

## 8. Time, resources and autonomy

A routine may be activated by an owner request, another routine, an event or an observed condition.

Autonomy in this context means performing an established activity without requiring a new explicit request at every step. It does not imply independent goal formation or unrestricted agency.

Deferred, repeated and parallel computation are ordinary execution possibilities. They may help distribute work across time, but they are not inherently intelligent operations.

The available hardware affects which implementations are practical. A capability may use a small model, a conventional algorithm, a larger model invoked occasionally or an alternative implementation selected according to actual needs.

The same computational resource may serve multiple operations.

An expensive computation may be performed later rather than during an immediate interaction. Conversely, if a conventional lookup already provides the needed result, inference may contribute nothing.

The intended adaptation is to the **functional and computational conditions of the owner's computer**, not to a predetermined model architecture or a mandatory resource-management framework.

## 9. Boundaries of this exploration

This document records possible functional relationships, not promises about what escorIA can presently perform.

In particular, it does not establish:

- A mandatory implementation for any computational capability.
- A new class hierarchy, capability taxonomy or routine execution framework.
- Automatic routine generation or unrestricted executable-code generation.
- A global semantic-memory system or special learning component.
- Any particular model, inference engine, operating system or frontend.
- A commitment to implementing every illustrative product scenario during the TFG.

The examples are useful when they clarify why an existing architectural principle matters or suggest a viable way to realize product value.

If future implementation work reveals a better mechanism, the example does not constrain that decision. If an exploration leads to an actual accepted decision, that decision belongs in the corresponding product or architecture reference.

**The purpose of preserving this material is continuity of design intent, not the creation of another source of authority.**
