# Product definition — escorIA personal AI-native assistant

**Scope:** Functional product direction. The situations below illustrate possible behavior, not an approved backlog, chosen MVP, architecture, or implementation commitment.

## 1. Purpose

escorIA is a **local-first, extensible, AI-native personal assistant** for everyday computer use. It allows its owner to invoke functionality, retain and retrieve information, establish reusable activities, and receive assistance on request or through established autonomous behavior.

Its objective is not to reproduce a large generalist assistant. **Small computational contributions combine with conventional software** to deliver practical assistance. Recognizing an intent among alternatives, associating two items, retrieving a value, selecting an existing command, or proposing a short sentence can be sufficient. A model need not understand the entire user's environment or offer human-equivalent answers.

The assistant is one product from the owner's perspective, **not one central intelligence that knows or decides everything**. Behavior emerges from data, operations, routines, algorithms and available computational methods. Owners have varying technical knowledge; everyday use should not require familiarity with models, prompts, scripts or implementation internals.

## 2. Product principles

- **Owner sovereignty.** Data, settings and established behaviors remain under effective owner control. Remote computation may supplement the assistant but must not be indispensable for its state, continuity or governance.
- **Incremental utility.** Small, limited functions can deliver value without waiting for more sophisticated capabilities.
- **Composition.** Ordinary functions, retained information, routines and bounded computation combine without delegating all logic to generative inference.
- **Adaptability.** Available hardware determines feasible methods; modest machines retain useful functionality even when advanced computation is unavailable.
- **Model-independent information.** Persistent information need not fit into a model's context window. Retrieving the relevant subset matters more than reducing all stored information to the context capacity of a small model.
- **Operational transparency.** The owner can inspect and modify relevant information, parameters, activities and results, including contributions from automation.

## 3. Interaction and use

### 3.1. Owner to assistant

Invocations may arrive through **chat, push-to-talk voice, keyboard shortcuts, context menus or dedicated UI controls**. Descriptions such as "ask" or "tell" refer to any suitable channel. Selecting text and pressing a shortcut, speaking a command or choosing an interface action should be able to invoke the **same underlying functionality**.

Ordinary immediate context—selected text, a file, active window, accessible tab, or established work topic—may be relevant. No global intelligent desktop-understanding subsystem is assumed.

### 3.2. Assistant to owner

The assistant can **notify, suggest, ask questions, offer choices, request confirmations or present UI controls**. Interactions may remain pending until the owner responds. They need not be conversational messages or require continuous model execution.

### 3.3. Conversation and experiments

Chat should provide **short, natural, responsive exchanges**, with continuity where feasible. It need not answer arbitrary open questions or invent unknown facts. Recognizing an executable request and expressing a conversational response are different functions.

Playful and experimental modes may allow speculative conversation, free-form generation and direct use of computational capabilities. These must be distinguishable from established reliable functions; successful experiments may later be incorporated into ordinary use.

### 3.4. Owner interface

The owner uses the **same information and actions as autonomous functionality**: inspecting and editing settings, parameters, artifacts and intermediate results; viewing ongoing and completed activities; and **creating, inspecting, editing and running routines**. Editing a routine definition should not require writing application code for each new routine.

Everyday views provide relevant information without exhaustive logging. An advanced/development view can expose definitions, dependencies, activity results and diagnostic records at greater depth. A lightweight interface, possibly including a local-browser console, remains an option rather than an established UI technology.

## 4. Information, operations and activities

### Information

The assistant may retain records in any domain: lists, texts, links, files, definitions, preferences, history, configuration and computational results. The problem is often finding the relevant stored information, not storing it. Literal queries, identifiers, accepted associations, rules and ordinary database operations may suffice; probabilistic interpretation adds value where conventional mechanisms do not adequately resolve ambiguity.

### Functionality

An `Operation` exposes reusable functionality, whether conventional or computational. It may be implemented with ordinary code; its internal helper functions need not themselves be exposed. Available operations and routines are **discovered and indexed through ordinary software**, not through any intrinsic intelligence of the assistant.

A `Routine` is also an `Operation`, **structurally composed from other operations, including routines**. Its composition is maintained as a **lightweight, portable, persistent, inspectable and editable definition**, loadable and executable without hardcoding each new routine. The owner and eventual automated routine-construction functions use the same underlying definitions and editing facilities. A format has not been selected.

Composition defines a routine's constituent operations. **References to other operations passed as invocation arguments are not structural composition** and do not redefine the operation receiving them. Thus a conditional operation can accept a condition and two alternative operations as inputs without becoming a routine.

Each operation defines its own inputs, results, unavailability and error behavior. Retry parameters or separate variants are both valid; no global routine retry policy or mandatory success/failure envelope is required. An operation can return a meaningful failure or absence as a valid result under its interface.

Routines may be activated by requests, established triggers or independent activity, reusing shared information over time. Computation may be deterministic, statistical, specialized or generative. There is no fixed catalogue of intelligent verbs and no obligation to send every action through a model.

Recognizing a flexible request and invoking an existing operation, OS command or script already adds value. Exposing ordinary capabilities through `openFile(path)`, `execute(command, args)` or similar operations does not require a separate plugin or integration layer for each external tool.

### Autonomy and adaptation

Established activities may respond to approximate times, events or observed conditions, retain results and interact with the owner where appropriate. The extent and viability of such autonomy are to be established incrementally.

Corrections and outcomes can become ordinary retained data: accepted aliases, field correspondences, rejected suggestions or preferred implementations. Queries, rules and conventional statistics may improve future behavior **without model training or a dedicated learning subsystem**.

## 5. Illustrative usage situations

These sixteen situations illustrate possible product behavior. **They do not define mandatory MVP requirements or a committed backlog.**

### 5.1. Capture study or work material

While studying in a browser, the owner asks to "save this", referring to selected text, the open tab or content from an accessible application such as NotebookLM. The assistant retains the original item under a work topic and distinguishes its nature: text, bookmark, possibly AI-generated material and so forth. The window title may suggest provenance, but uncertain inferences must remain correctable. Later, the material can be retrieved or relevant tabs and references discreetly suggested.

### 5.2. Personal glossary and grounded lookup

A student selects networking abbreviations and stores definitions. During later reading, "what is this?" retrieves the saved definition with its context or provenance instead of inventing knowledge. If no identifiable value exists, the assistant can report the absence or ask for disambiguation.

### 5.3. Possible reading or writing errors

Given selected text such as "God morning to all", modest computation may flag a term that appears inconsistent with the intended meaning. This is assistance with review, not a guaranteed corrector or compulsory rewrite.

### 5.4. Short replies with editable preferences

The owner selects a brief WhatsApp, Telegram or email message and requests a suggested reply. The assistant proposes a short text with **visible, editable** tone or content preferences. It is not an extensive-document generator or a universal automatic reply engine.

### 5.5. Managed folders and evolving documents

An ordinary folder contains the files of evolving work. The owner marks it as managed. The assistant maintains a readable, editable file such as `INDEX.md` listing the files and **a short descriptive sentence for each**. Global project comprehension or a reliable narrative summary is unnecessary.

A separate deferred activity may inspect changes and update the index periodically. Without inference, literal filenames and metadata still provide value. The folder, source files and index remain ordinary owner-editable filesystem objects. The folder might also be linked to a retrievable topic, enabling later suggestions from related browsing context. Incorrect associations can be corrected. Index descriptions are **navigation aids**, not certified facts.

### 5.6. Form completion

For poorly labeled forms, the assistant may associate fields with already retained owner data. It can ask about uncertain mappings and **remember accepted correspondences** for reuse. The value is retrieved normally; bounded computation contributes the mapping between field meaning and known data.

### 5.7. Extraction and personal collectors

The owner selects text or a file and requests specific values. A **form-like collector** may provide defined fields that the assistant tries to fill from the source and retain as queryable structured data. This is the reverse direction of form completion.

### 5.8. Approximate grouped reminders

"Remind me tomorrow morning" need not mean a precise time. An activity may examine the date, pending reminders and available owner-presence information, then present the relevant **group of morning reminders** at a suitable moment rather than issuing separate minute-accurate alarms.

### 5.9. Lists and learned equivalents

"Save this to the shopping list" adds an entry without creating a new topic. Later, "email the supermarket list" may refer to the same list. Ambiguous naming equivalences can be clarified and retained. Sending may use existing functions, scripts or tools; neither a dedicated mail client nor a comprehensive list manager is necessary.

### 5.10. Flexible folder organization

The owner selects a messy folder and asks to "organize by topic" or "these are university assignments; organize them by semester." A routine may suggest or apply subfolders based on available evidence and resources. The goal is useful partial organization, **not perfect classification of arbitrary unknown files**. Review or control depends on the actual operation.

### 5.11. Name suggestions

When naming a file, folder or trivial grouping, the assistant may use a selection, title, image or other available context to suggest a sufficiently good name quickly. Unblocking a small decision is already useful.

### 5.12. Commands through existing operations

Requests such as "open Firefox", "open mail" or "maximize the window" can select and invoke an existing command, operation or script. The goal is not to compete with comprehensive macro tools such as VoiceMacro, but **to connect flexible expressions with existing actions** and make them available to routines.

### 5.13. Short conversation on limited resources

The owner chats informally and receives brief coherent replies within local capabilities. Unanswerable questions can be declined. If resources do not support generation, the assistant can use **prepared, retrieved or selected short responses**. Independent routines might prepare personalized alternatives at less resource-sensitive times.

### 5.14. Accessible experiments

Developing capabilities may be exposed as playful or experimental functionality: choosing among alternatives, free-text generation, testing conversational variants or directly invoking a computational operation. They remain distinguishable from reliably established functions.

### 5.15. Inspection and correction

The owner can inspect ongoing and completed routines, parameters, data, intermediate files and artifacts, and can contribute or edit them. **The same information can participate in functionality whether supplied by the owner or produced by a routine**, subject to that functionality's actual requirements.

### 5.16. Experience-derived preferences

Correct associations, mistakes and corrections may be retained. If several routines or implementations can serve a similar task, previously successful choices may progressively be preferred in comparable conditions. This is **usage-evidence-based adaptation**, using ordinary data and software where sufficient, not compulsory training or guaranteed automatic learning.

## 6. Useful contributions from modest computation

| Need | Sufficient bounded contribution |
|---|---|
| Save a selection | Associate with a likely destination or ask for one |
| Retrieve information | Find and show a stored entry without invention |
| Execute a command | Select among known operations |
| Manage a folder | List files and provide one sentence per file |
| Review a phrase | Flag a potentially unusual word |
| Complete a form field | Associate its meaning with existing information |
| Suggest a name | Quickly offer an acceptable option |
| Reply on limited hardware | Retrieve or select a prepared short answer |

Utility depends on the concrete result, cost and continuity for the owner, **not on frontier-model quality or resemblance to human intelligence**.

## 7. Boundaries and expectations

- **Not universal knowledge.** Personal-information answers should use existing sources; speculation should be distinguishable.
- **Not a complete document editor or macro engine.** Conventional tools can be reused.
- **Quality varies.** Imperfect suggestions may still help, with behavior appropriate to their consequences.
- **Missing inference should not disable ordinary functionality.** Lists, records, rules, commands and interfaces remain usable.
- **Autonomous activity is a developing product objective**, not a demonstrated capability simply because a scenario describes it.
- **Context access is platform-dependent.** Selections, tabs and third-party controls may not be universally accessible.

## 8. TFG scope and candidate first increments

The product vision exceeds the bounded proof of concept. PAC1 proposed a local-inference contribution combined with conventional functionality, an inspectable persistent result and comparison with a simpler direct solution; its technical path was provisional and does not fix the eventual architecture.

Two illustrative candidate increments are **contextual capture and grounded retrieval** and **managed folders with incremental file indexing**. Neither is approved as the MVP here. Selection requires considering usefulness, feasibility, measurable computational contribution and TFG resources.

## 9. Established and open scope

**Established product direction:** Local-first owner-controlled assistant; discoverable operations and portable editable routines; shared persistent information; bidirectional interaction; resident presence; possible autonomy and progressive adaptation; utility from modest computation without a generalist-LLM dependency.

**Illustrative only:** The sixteen scenarios, particular third-party integrations and possible advanced personalization.

**Open engineering choices:** First implemented functionality, technology stack, data models, local IPC, concrete inference and execution mechanisms. No universal schema, special agent engine, bespoke security hierarchy, plugin system or service hierarchy is established here.
