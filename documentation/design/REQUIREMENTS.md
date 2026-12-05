# Stage 1 use cases and requirements trace

[PRODUCT](../PRODUCT.md) defines the application and its intended owner experience. [NORTHSTAR](../../NORTHSTAR.md) defines its governing principles, and [STAGE-1](../../STAGE-1.md) defines the first delivery. This document maps those needs to the actual Stage 1 owner journeys and existing engineering specifications. The [requirement-to-verification map](READINESS.md#requirement-to-verification-map) owns the delivery checks; no second acceptance matrix is needed.

## Product scope and delivery

The product is a local personal companion whose owner can access useful established functionality, benefit from earlier work and retained information, and govern the application's behavior and resources. The dashboard gives access to callable functionality, Routine authoring and experimentation. Companion behavior, interaction and presentation remain Stage 2 work; examples of shortcuts, context, voice or text in the product definition do not select a Stage 1 activation mechanism.

~~~mermaid
flowchart LR
    Owner["Owner"]
    subgraph Product["escorIA product"]
        subgraph Everyday["Everyday assistance"]
            Direct(["Use selected functionality"])
            Result(["Receive useful outcome"])
            Prepared(["Benefit from earlier work"])
            Answer(["Answer when functionality needs input"])
        end
        subgraph Control["Control and experimentation"]
            Manage(["Govern behavior, information and resources"])
            Inspect(["Run and inspect actual Operations"])
            Author(["Compose Java Routines"])
            Compare(["Evaluate techniques and compositions"])
        end
    end
    Owner --- Direct
    Owner --- Result
    Owner --- Prepared
    Owner --- Answer
    Owner --- Manage
    Owner --- Inspect
    Owner --- Author
    Owner --- Compare
~~~

These are product capabilities from [PRODUCT](../PRODUCT.md), not a set of mandatory screens or separate services. A Routine author is the same owner acting with Java knowledge; the ordinary user need not understand implementation techniques. Normal execution of established behavior is autonomous. The owner is not a mandatory verifier of computational results.

## Stage 1 requirements trace

The first column follows the accepted delivery statements in [STAGE-1](../../STAGE-1.md). Technical realization and verification remain separate from the requirement itself.

| Accepted delivery capability | Owning design | Owner journey and verification |
|---|---|---|
| Working, extensible baseline; resident core and functional advanced dashboard run together on Windows | [Application technical architecture](APPLICATION-TECHNICAL.md), [dashboard](DASHBOARD.md) | [Launch and reattach](BEHAVIOURAL-MODEL.md#1-launch-attach-and-reattach); [installed Windows acceptance](READINESS.md#installed-windows-acceptance) |
| Discover and call real built-in Operations, using actual system functionality and computational contributions | [Initial repertoire](INITIAL-REPERTOIRE.md), [concrete domain contracts](operations/README.md) | [Invoke and inspect](#discover-invoke-and-inspect); [domain verification](operations/README.md) |
| Create, save, reopen and edit Java execution-method bodies with accessible callable information | [Routine authoring](CALLABLES-TECHNICAL.md#routine-authoring-and-saved-source) | [Author and apply](#author-save-and-apply-a-routine) |
| Run installed Routines directly and from other Routines, including an edited definition after reload or restart | [Callable model](CALLABLES.md), [compilation and loading](CALLABLES-TECHNICAL.md#compilation-loading-and-edits) | [Direct and nested calls](BEHAVIOURAL-MODEL.md#2-direct-invocation-and-nested-java-calls); [Routine activation](BEHAVIOURAL-MODEL.md#3-routine-source-and-activation) |
| Inspect all actual inputs and outputs, nested calls, measurements and reported effects | [Callable inspection](CALLABLES-TECHNICAL.md#invocation-and-inspection), [application inspection](APPLICATION-TECHNICAL.md#actual-call-inspection) | [Inspect and compare](#inspect-and-compare-techniques) |
| Continue execution while the dashboard is closed; reuse a result in a later execution | [Application model](APPLICATION.md), [saved source, settings and retained information](APPLICATION-TECHNICAL.md#saved-source-settings-and-retained-information) | [Detached work](#continue-work-and-answer-questions), [retained information](#manage-and-reuse-retained-information) |
| Receive and answer an interaction when needed, with answer delivered to originating functionality while unrelated work continues | [Owner replies](APPLICATION-TECHNICAL.md#owner-replies), [owner answer and choice](operations/computer-interaction.md#owner-answer-and-choice) | [Owner interaction sequence](BEHAVIOURAL-MODEL.md#4-owner-interaction-and-concurrent-execution) |
| Straightforward addition of built-in Operations using common contracts and modular implementations | [Callable registration](CALLABLES-TECHNICAL.md#registration-references-and-selection), [domain designs](operations/README.md) | [Practical extension verification](READINESS.md#integrated-use-and-extension-verification) |
| LLM optional | [Technology](TECHNOLOGY.md#11-final-technology-selection--accepted), [domain availability](operations/README.md) | [Installed Windows acceptance](READINESS.md#installed-windows-acceptance) |

## Owner use cases

These scenarios describe the accepted [dashboard journeys](DASHBOARD.md#6-representative-journeys) and [readiness checks](READINESS.md). They illustrate use of the designed application, not additional preinstalled Routines. The detailed functional design specifies presentation and controls; each Operation owns its contract.

### Discover, invoke and inspect

**Actor:** owner, without needing Java knowledge.

**Starting condition:** dashboard attached to the resident core.

**Interaction:** discover available functionality through Home or the Playground. Select a built-in or installed Routine. A family shortcut can follow the saved implementation preference; the Playground or Details can select an explicit compatible member. Supply the applicable input and run. The accepted direct invocation returns an execution ID; inspect its actual outcome and constituent calls, if any.

**Alternative outcomes:**

- Missing or unavailable callable, incompatible selection, or failure to construct the declared direct Java argument: report a request error without entering the callable. Preserve the editable input.
- Domain input fails validation inside the actual Operation: observe its actual thrown failure. Domain validation is not moved into the dashboard or a generic pre-call validator.
- Valid empty selection, false criterion, no recognized text or nonzero program exit: interpret the returned value under its actual contract, not as a transport failure.
- OS dispatch: present what the receipt establishes, without claiming external application success. Check actual effects independently where needed.

**Sources:** [dashboard invocation](DASHBOARD.md#3-everyday-use-home-activity-owner-questions-and-core-lifecycle), [local messages](APPLICATION-TECHNICAL.md#local-messages), [callable registration](CALLABLES-TECHNICAL.md#registration-references-and-selection), [domain designs](operations/README.md). See the [direct and nested sequence](BEHAVIOURAL-MODEL.md#2-direct-invocation-and-nested-java-calls).

### Author, save and apply a Routine

**Actor:** owner writing Java.

**Interaction:** choose an existing family or declare input/result classes, consult callable references and edit the execution-method body in Routines. Save and reopen the same definition. Apply through the accepted Stage 1 core restart. The UI warns that current work and pending questions will end without resumption. Core startup compiles and loads valid saved definitions. Inspect startup status and diagnostics, then invoke a successfully installed Routine directly or through another Routine.

**Alternatives:** an invalid saved body remains editable and is unavailable if startup compilation or loading fails; other valid definitions still load. Editing and saving do not replace the currently loaded class during that core lifetime. The compiler supplies actual diagnostics with body-relative locations where available. A changed callable signature can invalidate an existing caller, reported by typed lookup.

**Sources:** [Java model and authoring](CALLABLES-TECHNICAL.md), [dashboard configuration](DASHBOARD.md#4-configuration-retained-information-preferences-settings-and-routines), [startup compilation sequence](BEHAVIOURAL-MODEL.md#3-routine-source-and-activation).

### Inspect and compare techniques

**Actor:** owner experimenting with functionality.

**Interaction:** in Activity, open a live or recorded execution. Inspect actual input, result or failure, nested calls, elapsed times, explicit effects and deliberate logs. Select relevant runs for comparison in Playground. For example, rank the same candidates with lexical and configured E5 implementations, or compare raw-example classification with preparation and subsequent fitted classification. Compare actual outcomes and timing under their own semantics and measurement scope.

**Alternatives:** empty or incorrect computational outcomes are not necessarily execution failures. Different measures are not interchangeable confidence scores. An unfinished record from a stopped core has no recorded end; a logging failure is reported without changing the Java outcome. An observed value need not be directly invocable; a raster can be viewed without treating it as a new invocation argument format.

**Sources:** [dashboard Playground and Activity](DASHBOARD.md), [actual call inspection](APPLICATION-TECHNICAL.md#actual-call-inspection), [information model](INFORMATION-MODEL.md), [semantic selection](operations/semantic-selection.md), [learning and structural computation](operations/learning-structural.md).

### Continue work and answer questions

**Actor:** owner using established functionality.

**Interaction:** invoke a Routine that needs an answer at some point in its own code. While it waits, unrelated execution can proceed. Close the dashboard. Reopen, attach to the same core, and retrieve the outstanding question. Submit the exact string answer to its interaction ID. The waiting Java call receives the answer and proceeds according to its own code.

**Alternatives:** invalid answer type or duplicate/unknown interaction ID is rejected. Owner-choice interpretation is performed by owner.choose using the answer from owner.ask. An unresolved choice can be an ordinary result; prompting again is not implicit. Explicit core stop or OS termination ends current work and pending questions. Saved source, settings, retained information and existing inspection records survive; interrupted calls do not automatically resume.

**Sources:** [owner replies](APPLICATION-TECHNICAL.md#owner-replies), [computer and owner interaction](operations/computer-interaction.md#owner-answer-and-choice), [dashboard journeys](DASHBOARD.md#6-representative-journeys).

### Manage and reuse retained information

**Actor:** owner using or adapting established behavior.

**Interaction:** an Operation or Routine deliberately retains useful information in suitable ordinary storage. The owner can inspect or edit relevant files through the Information page and ordinary OS tools. A later invocation explicitly reads the representation it needs. For example, a saved mean state contains an exact sum and count; a later Operation computes a mean without the original observations. An edited example file affects a classifier that rereads it; a fitted model changes only when its producing functionality updates it.

**Alternatives:** missing, malformed or incompatible data is handled by the relevant functionality. Observation records are not an implicit source of retained information. Representations may be specific to their consuming computations.

**Sources:** [retained information](APPLICATION-TECHNICAL.md#saved-source-settings-and-retained-information), [dashboard Information](DASHBOARD.md#41-information-retained-files), [advance-preparation verification](READINESS.md#integrated-use-and-extension-verification).

### Configure functionality

**Actor:** owner governing installed behavior and resources.

**Interaction:** use Configuration to manage configured applications, choose compatible family implementations and edit Operation/engine settings. Save through the owning core code. The UI shows actual saved and effective values and any restart indication. A pinned family shortcut follows core resolution rather than a dashboard-selected default. Local presentation preferences belong to the dashboard.

**Alternatives:** unavailable saved choices remain visible and can be changed; no silent substitute is chosen. Validation problems leave the draft editable. Startup-loaded settings take effect through the deliberate restart flow, while immediate settings affect subsequent uses.

**Sources:** [settings](APPLICATION-TECHNICAL.md#saved-source-settings-and-retained-information), [dashboard Configuration](DASHBOARD.md#4-configuration-retained-information-preferences-settings-and-routines), [settings sequence](BEHAVIOURAL-MODEL.md#7-settings-preferences-and-owner-controlled-information).

## Non-functional requirements and design constraints

These are source references, not extra numerical targets or acceptance policies.

| Governing concern | Accepted source and engineering treatment |
|---|---|
| Owner sovereignty, editable information and trusted code | [North Star](../../NORTHSTAR.md), [authority and security](../ARCHITECTURE.md#authority-security-and-correctness) |
| Useful autonomy; interaction only when functionality needs input | [Product](../PRODUCT.md), [application model](APPLICATION.md) |
| Useful functionality on ordinary and CPU-only hardware; optional computational resources | [North Star](../../NORTHSTAR.md), [technology selection](TECHNOLOGY.md), [domain design and packaging](operations/README.md) |
| Portability with Windows as first delivery and verification platform | [Architecture](../ARCHITECTURE.md), [Stage 1](../../STAGE-1.md) |
| Actual observability and semantic fidelity | [Callable inspection](CALLABLES-TECHNICAL.md#invocation-and-inspection), [domain contracts](operations/README.md) |
| Responsiveness and independent work | [Process lifetime and concurrency](APPLICATION-TECHNICAL.md#processes-and-lifetime), [dashboard design](DASHBOARD.md) |
| Maintainable extension and appropriate complexity | [North Star](../../NORTHSTAR.md), [Java callable design](CALLABLES-TECHNICAL.md) |
| Installation and runtime compilation | [Application packaging](APPLICATION-TECHNICAL.md#installation-and-verification), [installed feasibility witness](READINESS.md#installed-windows-feasibility) |

Resource suitability and computational quality are empirical questions. The existing proof measurements are not product requirements. The [readiness specification](READINESS.md) owns observable verification, and the domain specifications own their detailed behavior.
