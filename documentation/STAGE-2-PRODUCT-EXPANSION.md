# escorIA — Stage 2 Product Expansion Interview

**Purpose:** Preserve the product knowledge, engineering reasoning, agreements and clarifications established during the Stage 2 development discussion.

**Scope:** Expand the understanding of the functionality to be developed using the established architecture. This document does not replace the architectural specification or prescribe unagreed implementation details.

**Implementation reference:** Stage 2 integration branch, commit `a03c80ed70b85b1dfc998ad215bdb4adc102679f`. Companion development branch, commit `e7321168441dac3827bbe26127c88f848a97f567`.

---

## 1. Development problem

Stage 1 established an application capable of executing, composing, developing and experimenting with computational functionality.

The missing work concerns making that functionality provide useful everyday assistance.

The current Dashboard is predominantly oriented towards the developer perspective: discovering Operations, authoring Routines, executing functionality and inspecting results.

These capabilities do not, on their own, establish the behaviour of an intelligent personal assistant.

The interview investigated the gaps from the perspective of a developer attempting to create useful escorIA functionality using the current implementation.

The principal areas identified were:

- Activation of established functionality.
- Acquisition and exploitation of contextual information.
- Convenient management of accumulated information.
- Learning capabilities.
- Ongoing computational assistance.
- Interaction with the owner.
- Configuration and everyday use through the Dashboard and Companion.

The discussion repeatedly established that sophisticated computational functionality does not necessarily require additional sophistication in the generic application architecture.

## 2. Triggers and established functionality

### 2.1 Sources of activation

Assistance can become relevant through multiple originating mechanisms:

- Events managed by escorIA itself.
- Events and capabilities available through the operating system.
- Dashboard interactions and events.
- Companion interactions and events.

Application startup, shutdown-related events, internal changes of state, shortcuts and keystrokes were mentioned as examples of the breadth of possible triggers.

No exhaustive trigger catalogue or mandatory initial set of triggers was established.

### 2.2 Associations

A Routine can be associated with multiple triggers.

Different associations can be activated and configured independently, including the information supplied when they invoke the Routine.

The trigger establishes the circumstances of invocation. The Routine establishes the functionality executed.

An important distinction was made between configuring a Routine invocation and defining different functionality.

For example, translation can constitute a particular Routine rather than being represented as a task-selection parameter within an artificially generalized Routine.

The existence of configurable inputs should not encourage unnecessarily combining distinct compositions into generic multifunctional Routines.

### 2.3 Architectural implications

Existing invocation mechanisms allow different origins to execute functionality.

The common product conception of associating triggers with Routines does not itself justify building a universal event engine, event bus or new execution mechanism.

Concrete triggers may use existing Java, operating system and application facilities. Any reusable support required by multiple trigger mechanisms should respond to their actual common needs.

### 2.4 Existing implementation

`escoria.application.DocumentInbox` demonstrates an existing background invocation mechanism:

- It obtains its configuration from `escoria.properties`.
- It uses an ordinary Java `WatchService`.
- It invokes `DocumentTextExtract` through `core.run(...)`.
- It operates without either frontend.

`escoria.application.Application` establishes this background functionality independently of the generic meaning of Core execution.

The existing implementation demonstrates background triggering. It does not yet provide the complete owner-configurable association capability discussed here.

Relevant evidence: PR #169 and `documentation/research/triggers-concept.md`.

## 3. Context acquisition and AI-native functionality

### 3.1 Information used by functionality

The information used by a Routine does not necessarily originate exclusively from its declared input.

A Routine can independently obtain information through available tools and resources.

Examples discussed include clipboard contents, files, application information, desktop context and the escorIA database.

Information acquired during execution can be combined with caller-supplied values, previously retained information and the results of constituent Operations.

### 3.2 AI-native meaning

An important clarification of the AI-native conception is the intelligent exploitation of context already available to the computer.

The owner should not repeatedly need to describe information or circumstances that functionality can appropriately obtain and understand through computational composition.

The intellectual contribution can reside in:

- Knowing which information is relevant to a particular activity.
- Obtaining it from appropriate sources.
- Combining it with available information.
- Applying suitable computational functionality.
- Acting or interacting based on the resulting understanding.

This does not require routing all available information through a central intelligence or universal context representation.

### 3.3 Development convenience

Commonly useful context acquisition can be abstracted into shipped tools.

The motivation is convenience for people developing functionality, not establishing a compulsory intermediate representation of context.

### 3.4 Existing implementation

The Developer Toolkit already contains relevant contributions:

| Facility | Existing capability |
|---|---|
| `DesktopAccess` | Desktop capture and image-related observation |
| `DesktopSelection` | Supported selected-text acquisition |
| `ForegroundApplication` | Foreground application identification |
| `MouseButtons` | Mouse-button observation |
| `DesktopApplications` | Application discovery and invocation |
| `Documents` | Document-related facilities |
| `AudioCapture` | Audio acquisition |

These are available starting points, not a complete contextual assistance implementation.

Relevant evidence: PRs #164, #167 and #170.

## 4. Functionality-managed information

### 4.1 Identified gap

An important limitation is the convenience with which Routine and Operation authors can manage information that should remain useful across executions.

The author should be able to express activities such as:

- Store this information for subsequent use.
- Obtain previously retained information.
- Add newly obtained information.
- Update the previously used data source.
- Reuse the updated information during the next execution.

These are capabilities required by functionality, not proposed API method names.

The appropriate storage mechanism depends on the computational characteristics and needs of the particular functionality.

Database storage, files and in-memory information were explicitly identified as valid alternatives.

### 4.2 Responsibility for meaning

**The only responsible entity for the meaning of retained data is the Routine or Operation that manages it.**

The application does not need to understand whether particular information represents facts, preferences, associations, examples, learned parameters or another structure.

Retained data does not become an independently tracked escorIA object merely because it is stored.

Functionality determines its representation and how it retrieves, interprets, modifies and uses that information.

Consequently, making storage convenient does not require establishing a common semantic model, knowledge catalogue or registration obligation for all retained data.

### 4.3 Dashboard management of information

The possibility of independently inspecting and managing retained data sources through the Dashboard was discussed.

The engineer expressed uncertainty about making this a general capability.

Some retained information can be useful and understandable to the owner independently of its originating functionality. Other retained information may only be meaningful to the computation that manages it.

The discussion did not establish a requirement for comprehensive independent Dashboard management of retained data.

### 4.4 Distinction from application execution information

Functionality-managed information serves a different purpose from:

- Run history.
- Execution checkpoints.
- Logs.

The fact that functionality can use previous Run results does not mean that Run history supplies all the storage facilities needed for progressively accumulating information.

Checkpoint continuation likewise does not substitute for information intended to remain useful independently of a particular execution.

### 4.5 Existing implementation

`ComputationalStateStore` already provides named, file-backed computational artifacts, typed retrieval, metadata compatibility checking and caching of retained artifacts in memory.

Existing computational functionality already exploits it.

For example:

- `NumericBaselineFit` can append observations to a retained baseline.
- `BaselineDeviation` uses retained baseline information in subsequent computations.
- `PreparedLexicalRank` retrieves and uses a previously prepared lexical index.

These implementations demonstrate aspects of retaining and reusing computational information.

They do not establish that the wider storage and information-management needs identified during the interview are already resolved.

Existing file access, application database facilities and ordinary Java structures remain relevant alternatives.

## 5. Learning capabilities

### 5.1 Identified gap

Learning was identified as one of the most significant computational capability gaps.

The initial discussion risked treating learning as a singular application-level concern. The engineer clarified that its implementation depends on the kind of learning required by the functionality.

Possible examples include:

- Progressively storing known facts.
- Tagging and indexing information for convenient retrieval.
- Updating an algorithm.
- Applying a reinforcement strategy.
- Updating an information structure used by previous computations.

These are examples of the diversity of learning mechanisms, not requirements to implement all of them.

### 5.2 Computational and tooling responsibilities

Learning concerns both the Operations and Developer Toolkit development areas.

Some useful learning functionality may be represented by Operations. Alternative implementations serving a common learning purpose might justify an Operation family.

The engineer explicitly left the Operation-family question unsettled.

Other aspects of enabling learning may be programming facilities for retaining, retrieving and modifying information or computational structures.

The division must depend on the actual functionality. Learning has not been established as a distinct application subsystem.

### 5.3 Routine-author experience

The important requirement from the Routine author's perspective is the ability to conveniently develop functionality that benefits from previous executions.

For example, the Routine should be able to update information used earlier so that its subsequent execution benefits from the update.

The author can select the appropriate computational technique and storage mechanism.

### 5.4 Underlying motivation

escorIA's computational capabilities can improve through accumulated information and previous work.

Learning need not imply training a general-purpose model or maintaining an application-wide representation of acquired knowledge.

A computational structure, retained collection or explicitly managed information source can progressively become more useful.

This directly supports escorIA's investigation into obtaining intelligent assistance through software engineering and computational composition on ordinary hardware.

## 6. Ongoing assistance and continuous execution

### 6.1 Architectural possibility

Ordinary Routines can remain running for extended periods.

They can observe conditions, execute loops and invoke other Routines when appropriate.

A continuous Routine describes a possible execution behaviour, not a newly established Routine type.

The engineer specifically clarified that continuous activity can be implemented through a loop.

### 6.2 Resource-conscious composition

The Companion active-listening example was introduced to investigate whether the existing architecture could compose a relatively complex ongoing activity.

The example involved:

- Initially performing inexpensive listening for a relevant keyword.
- Beginning preparation of computational resources once the keyword is recognized.
- Warming or creating a computational model instance for the ensuing interaction.
- Performing whatever subsequent computational functionality is needed.

This illustrates how lightweight ongoing work can activate more demanding computational functionality only when relevant.

The example establishes the compositional opportunity. It does not prescribe a speech recognition technique, keyword detector, chatbot design or model lifecycle mechanism.

### 6.3 Managing Routines

The discussion initially considered additional concepts for continuous execution management.

The engineer redirected the design towards a simpler composition: an ordinary managing Routine can implement the loop or repeated observation and invoke the other Routines required by the activity.

For Companion-related functionality, the Companion could establish its own internal Routines.

One such managing Routine could remain active according to conditions associated with the Companion and its configuration.

The pseudocode discussed during the interview expressed this concept through a loop conditioned on Companion availability and an active-listening setting.

**The engineer explicitly identified the Companion abstraction in that pseudocode as incorrect:** Core does not know about the Companion as an application-specific entity.

The example establishes conditional management of functionality, not an actual `companion` object available inside Core or a prescribed shipped Routine class.

### 6.4 Consequence of managing functionality terminating

The managing Routine decides when its constituent functionality is invoked.

If the managing Routine terminates, it no longer initiates subsequent executions.

This does not establish a generalized Core execution dependency graph or automatic cancellation of every previously invoked Routine.

Handling already-running constituent functionality remains part of the relevant Routine logic.

## 7. Activation, lifetime and resumability

### 7.1 Lifetime is not necessarily session lifetime

The engineer clarified that ongoing functionality should not automatically be understood as session-bound.

The owner can deactivate a continuous activity while the session continues, subsequently reactivating it without restarting the application.

The relevant relationship concerns the functionality, its initiating conditions and its activation by the owner.

The lifetime of a particular ongoing execution is therefore distinct from the lifetime of the Core session.

### 7.2 Existing resumable Routines

The existing resumable Routine architecture remains applicable.

The active-listening example concerns an ordinary nonresumable ongoing Routine. When activated again, or when appropriate conditions are established in a new session, it starts afresh.

It does not need to reconstruct an earlier listening execution from retained checkpoints.

Other ongoing functionality may use checkpoint continuation where appropriate.

Execution duration does not determine resumability.

### 7.3 Recording clarification

The engineer referred during the discussion to the active-listening Routine as non-stored.

The current implementation distinguishes ordinary Run recording from checkpoint continuation:

- Ordinary and resumable Runs are recorded.
- Only eligible resumable executions with checkpoints are reconstructed after interruption.

The discussion clearly established that the listening example should not be resumed.

Whether particular ongoing executions should also be excluded from historical recording was not separately settled. The expression must not be interpreted as an approved change to the recording contract.

## 8. Computational integrity and Core integrity

### 8.1 Concurrent execution

The discussion considered whether additional execution policies were needed for repeated and concurrent Routine invocation.

The engineer rejected this concern as being outside the responsibility of the generic architecture.

The existing architecture allows independent concurrent instances of the same Routine.

The Routine author is responsible for the computational integrity of the functionality being developed.

The Core does not impose additional exclusion or concurrency policies merely because independent executions might interact with the same information or computational resources.

### 8.2 Results, exceptions and retries

The discussion also considered how continuous functionality should react to results, exceptions and unsuccessful attempts.

The engineer clarified that this is the responsibility of the functionality.

The Core does not know the meaning of a Run, whether a computational result is useful, whether another attempt is appropriate or what the invoking Routine should do next.

The Core provides the facilities through which functionality executes.

Computational decisions concerning constituent invocations and their consequences belong to the invoking functionality.

### 8.3 Continuation responsibility

The Core tracks the execution information necessary for its established continuation mechanism.

When functionality explicitly supports resumability, Core provides reconstruction after an eligible interruption.

This is different from recovering or interpreting the computational logic of the functionality.

The Core does not decide the meaning of previous invocation results, exceptions or attempts.

### 8.4 Genuine infrastructure concern

The engineer agreed that system integrity creates a genuine Core responsibility.

The termination of ongoing functionality and the circumstances under which the Core itself shuts down require appropriate infrastructure facilities.

This must be resolved without transforming computational management into a generic Core responsibility.

### 8.5 Existing implementation and concrete concern

In the inspected implementation:

- `Core.stop()` closes owner notifications and the optional background listener, stops the server and waits for active executions.
- `RunExecutor.awaitCompletion()` waits for execution threads to terminate, including additional executions started during that wait.
- `RunExecutor` already distinguishes resource ownership for class-instantiated Operations and caller-supplied Operation instances.

A correctly established ongoing Routine could remain active while Core waits for completion unless the relevant termination condition becomes observable or another appropriate termination facility exists.

This is a concrete infrastructure concern, not justification for introducing general Routine supervision.

No particular resolution or cancellation API was agreed during the interview.

## 9. Frontend availability and consumer registration

### 9.1 Original question

Managing Companion-associated functionality raised the question of how a Routine can observe whether its associated frontend remains available.

A possible consumer registry was considered.

The engineer questioned its necessity and requested that it be evaluated against the current architecture and other potential beneficiaries, rather than accepted merely because a registry could solve the immediate example.

### 9.2 Existing communication behaviour

The current architecture separates execution lifetime from frontend connection lifetime.

Relevant implementation findings:

- `CoreServer` manages socket connections and their worker threads.
- `CoreClient.disconnect()` closes a connection without interrupting ongoing Runs.
- `callerId` provides invocation attribution, not consumer liveness.
- The current Companion implementation establishes and closes connections when polling and responding to notifications.

Consequently, a frontend disconnecting from a socket cannot generally be interpreted as that frontend terminating.

Introducing persistent consumer identity and registration would establish additional relationships not required by the currently identified computational functionality.

### 9.3 Simpler alternative

The investigation identified ordinary process-related information as a possible way of establishing the required frontend availability condition.

A managing Routine could obtain sufficient information concerning its originating frontend process and determine whether that process still exists.

Process identity, process start time and ordinary Java `ProcessHandle` facilities were discussed as possible implementation details.

The project already uses process information in the Dashboard's Core shutdown handling. `HomeView.stopCore(...)` obtains the Core process identity and waits for its actual termination.

The engineer preferred the process-related direction over consumer registry complexity.

### 9.4 Decision

**A consumer registry is not presently justified.**

The process-related approach is a preferred direction for the discussed lifetime requirement, not a prescribed shared consumer-management API.

The Core need not recognize the Companion or any other particular frontend.

Frontend-dependent functionality establishes its own relevant availability conditions while unrelated Core functionality remains independent.

## 10. Owner interaction

### 10.1 Responsibility for choosing interaction

The engineer clarified that the selection of an interaction mechanism is a decision of the Operation or Routine.

The application should supply facilities that functionality can exploit directly.

The discussion identified three mechanisms:

1. Direct on-screen text presentation.
2. Caller-defined popup forms.
3. Queries or notifications published through the Core for consumption by interested interfaces.

This does not establish a central interaction dispatcher that decides where every computational interaction should appear.

### 10.2 Direct desktop interaction

Functionality may display configurable text on screen independently of a specific interface being open.

This provides useful opportunities for contextual and minimally invasive presentation.

Existing `DesktopText` functionality already provides configurable on-screen text and suggestion presentation.

### 10.3 Forms

The engineer explicitly corrected the interpretation of popup interaction as native confirmation dialogs.

The requirement is for an Operation-defined basic form that can be constructed according to the particular computational case.

The Routine author should have a convenient way to display such a form and use the user's responses directly in the executing code.

A form is not restricted to:

- Confirmations.
- Approval requests.
- Single textual questions.
- A predetermined collection of interactions.

Its content and the meaning of its responses are determined by the functionality.

No new form-description language, native-popup requirement or specific form construction API was agreed.

### 10.4 Existing form facility

`DesktopForms` already provides caller-built forms independently of Dashboard and Companion.

Its current implementation uses:

- Caller-supplied Swing components.
- A typed answer supplier.
- Validation through the answer supplier.
- An optional result on submission, cancellation or expiration.

This is directly relevant to the intended capability.

The remaining question concerns the convenience and expressiveness of defining and using forms from Routines and Operations.

Its current implementation technology must not be confused with a product requirement established by the interview.

### 10.5 Core notifications and responses

The engineer referred to the existing simple notification approach used in earlier development:

Functionality sends a notification or query to the Core server, and interested consumers receive it.

Dashboard and eventually Companion consume these notifications.

The current implementation already provides:

- `core.notifyOwner(String)`.
- `core.askOwner(String)`.
- `getNotifications`.
- `respondNotification`.

`OwnerNotifications` maintains pending notifications and questions in memory.

`askOwner` waits on a response while unrelated executions can continue. The pending question survives frontend disconnection and reconnection during the Core session.

The current mechanism is intentionally simple.

### 10.6 Identified limitation

The engineer agreed that the existing approach is simple but gives the publishing functionality insufficient control.

In the inspected implementation, `OwnerNotifications.post(...)` does not return the generated notification identifier to the publishing code. A question blocks until a response or termination of the wait.

Possible facilities for identifying, updating, withdrawing and obtaining responses to notifications were raised during the discussion.

Those capabilities remain proposals for resolving the identified limitation, not an accepted API specification.

The existing producer-consumer relationship does not need to be replaced merely to improve control of published interactions.

## 11. Dashboard: configuration of intelligent behaviour

### 11.1 Current perspective and missing functionality

The engineer identified that the current Dashboard largely represents the developer's perspective.

The Operation catalogue is acceptable and valuable for certain purposes, but browsing the complete catalogue is not what the normal owner needs to do to use established assistance.

The owner expects to configure the intelligent tool.

A significant missing section is the representation of active Routines:

- Which Routines have active triggers.
- Which events will cause them to execute.
- Which functionality is configured and enabled.

Normal use then occurs through running Routines and established triggers, with minimally invasive interaction through the Companion.

### 11.2 Activation versus execution

The active functionality of escorIA cannot be represented solely by its current Runs.

A configured trigger association can be active without currently producing an executing Run.

A Routine can also have multiple associations and multiple independent executions.

The configuration of established assistance and the observation of execution are related but distinct concerns.

### 11.3 Transparency and organization

All functionality should remain transparent, including shipped Routines and lower-level functionality associated with product behaviour.

However, making functionality transparent does not require presenting the entire repertoire in one undifferentiated list.

The discussion considered marks, lists, favorites and visibility filters as possible ways of organizing functionality.

These could help distinguish shipped functionality, owner-authored Routines, high-level Routines and lower-level supporting compositions.

The engineer did not establish a particular classification scheme or hierarchy.

The organization is intended to make functionality understandable and accessible, not to determine its execution behaviour.

### 11.4 Existing implementation findings

The Dashboard already provides:

- Routine authoring.
- Operation discovery and direct execution.
- Structured input representation.
- Run observation.
- Local configuration and information file inspection.

Relevant distinctions in the existing protocol:

- `getOperations()` obtains discovered executable functionality, including compiled Routines.
- `getRoutines()` obtains saved editable Routine sources.
- `getSessionRunSummaries()` obtains current-session execution information.

These facilities represent different things.

The editable Routine-source collection is not necessarily a complete representation of all shipped and executable Routines.

The Run summary collection does not represent every configured trigger assignment.

The existing facilities are useful foundations, but should not be mistaken for the missing active-assistance management experience.

## 12. Companion functionality

**27 December clarification:** The Companion is escorIA's visible embodiment from the owner's perspective; Dashboard is its control panel and Core its engine. The subsequently agreed [Companion interaction and behaviour direction](PRODUCT-MAP.md#companion) supersedes the earlier open discussion where it establishes concrete interactions (lifecycle and mouse events, window association, contextual menu, search/prompt box and animated expression). Owner configuration and AI-assisted Routine development shape each installation's experience; shipped Operations do not integrate third-party AI services. The earlier interview below remains the basis for computational composition and for the possibilities that are still exploratory, such as a particular listening or inference technique.

The original discussion identified the Companion as providing minimally invasive everyday interaction.

Its responsibilities are not restricted to launching Routines and displaying notifications.

It may establish its own ongoing activities that react to owner interactions and available context.

Chat, push-to-talk, active listening and association with a particular desktop window were discussed as possible directions.

Window association could provide contextual information for functionality focused on the activity occurring in that window.

The engineer explicitly presented these examples as speculative directions rather than specified functionality.

The Companion's precise interaction design and computational repertoire remain to be established.

Its functionality can exploit the existing architecture through assigned Routines, available tools and its communication with the Core.

It does not require the Core to acquire Companion-specific semantics.

### 12.1 Expressive contextual assistance — follow-up illustration

The engineer proposed an example linking the Companion's visual direction to the computational functionality of escorIA as a whole. A Companion related to the frame of an application window could express information about that application or the activity occurring there with minimal occupation of the desktop. It could also communicate through a limited repertoire of emojis or geometric expressions.

The value is not merely decorative feedback. When the relevant context and available responses are known, many interactions, responses and even conversational turns can be resolved by **selecting an appropriate existing expression rather than generating language**. Acknowledgement, attention, affirmation, negation, uncertainty, requests for information and indications of activity are illustrative possibilities; the exact meaning depends on the circumstances. Whether a particular response is sufficient or correct is a computational and interaction-design question, not a property of the emoji itself.

An ordinary computation can derive a response from observed application state, contextual information, known facts, accumulated experience or the result of another Operation. A deterministic rule, lookup, comparison, classifier or constrained model-based selection may be sufficient for the actual problem. This exploits information already shared with the owner through the desktop and through the ongoing interaction. It does not imply a compulsory interpretation or classification stage.

The example also illustrates two computational tempos: lightweight functionality can keep observing, communicating and responding while further work takes place independently, reserving an LLM for the more demanding thinking when useful. The slower work might instead use ordinary software or another computational technique, and not every interaction requires it. Concurrent Runs and ordinary Routine composition already permit such overlapping activity; ongoing work can be expressed by a managing Routine as discussed in §6. The two lanes describe behaviour in the example, not new execution tiers, a scheduler, a compulsory pipeline or a requirement to use an LLM. Acknowledging an interaction or showing ongoing work must not imply a substantive result that has not been established.

The same idea applies to geometric animation. A Routine could convert observed context into a selection from the Companion's available expressions. The computational functionality determines the appropriate expression; the Companion renders the corresponding geometric animation using its parameterized morphology. A concrete Routine may use ordinary typed return values (an enum is one possible implementation), without knowing how the shape is rendered. Straightforward frontend reactions to known events need not be Routines at all. No universal expression vocabulary, enum, protocol extension, mandatory mapping layer or new Core responsibility was agreed.

The design opportunity is a useful expressive vocabulary that includes brief nonverbal communication as well as readable surfaces for information that needs them, with the geometry operating in relation to the owner's actual desktop activity. The computational opportunity extends beyond the Companion: obtaining available alternatives, selecting a suitable result, using retained information and doing more costly work only where it contributes. This is a concrete illustration of the established AI-native conception in §3, rather than a new architectural feature.

The exact repertoire, window integration, temporal composition and rendering remain open to actual design, implementation and experiments. The example is not an assigned feature list. Established geometric rendering, interaction facilities, configurable activation, tooling and other ordinary engineering work can progress independently of experiments on computational interpretation or response quality.

## 13. Development responsibilities

The discussion identifies the following contributions to Stage 2.

| Area | Contribution |
|---|---|
| Operations | Develop useful computational capabilities, particularly missing learning capabilities. |
| Routines | Compose contextual, triggered and ongoing assistance using the available functionality. |
| Developer Toolkit | Make information acquisition, retention, modification and owner interaction convenient for functionality authors. |
| Core | Resolve genuine shared execution, infrastructure, persistence and communication deficiencies revealed by development. |
| Dashboard | Provide configuration and understanding of established assistance while preserving advanced functionality. |
| Companion | Develop the computational creature's configurable interactions, contextual and ongoing behaviour, and expressive geometry using existing functionality. See the [27 December interaction direction](PRODUCT-MAP.md#companion). |

These responsibilities complement one another. They do not establish additional mandatory architectural layers or development branches.

## 14. Decisions still requiring investigation

| Subject | Unresolved question |
|---|---|
| Triggers | Concrete implementations and convenient configuration of assignments. |
| Context | Which acquisition helpers meaningfully simplify actual compositions. |
| Retained information | Additional convenient storage, retrieval and update facilities. |
| Learning | Useful computational techniques and whether particular capabilities justify Operation families. |
| Information management | Which functionality-managed data benefits from independent Dashboard access. |
| Ongoing assistance | Concrete infrastructure facilities for termination and cleanup. |
| Frontend availability | Practical realization of the preferred process-related direction. |
| Forms | Convenient construction and use from Routines and Operations. |
| Notifications | Exact control required by publishing functionality. |
| Dashboard | Organization and presentation of active assignments and available Routines. |
| Companion | Concrete realization of the [agreed interaction direction](PRODUCT-MAP.md#companion), expression vocabulary and initial functional repertoire. |

## 15. Conclusions against architectural drift

The discussion identified several cases where introducing generalized machinery would have shifted responsibilities away from the functionality that actually possesses the relevant meaning.

Retained information does not require a universal semantic store.

Learning does not require an application-wide learning subsystem.

Continuous execution does not require a distinct Routine type or generic management of computational loops.

Concurrent invocation does not require Core to establish computational exclusion policies.

Computational results and exceptions do not require Core to determine retry or recovery semantics.

Frontend-associated functionality does not presently justify a consumer registry.

Owner interaction does not require Core to select presentation surfaces.

These conclusions follow from the existing ability of functionality to express its own logic through ordinary programming and computational composition.

The objective is not to restrict the richness of functionality. It is to preserve the established architectural simplicity while developing the capabilities that make escorIA useful.
