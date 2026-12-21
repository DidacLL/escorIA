# escorIA — visible product review

**Date:** 21 December 2026  
**Perspective:** owner with basic Java knowledge and a light understanding of computational techniques  
**Purpose:** map friction in the implemented product, including UI, functionality and shared backend boundaries. Suggestions identify outcomes to explore, not approved designs or new architectural requirements.

## Scope and evidence

Used the existing Windows Core and Dashboard as separate processes with a new isolated application root. The checkout's Core, Dashboard and protocol source match the local `origin/main` Stage 1 integration (`a04ac01`); the launched JARs were existing build artifacts dated 20 December, not freshly rebuilt in this session. Their exact correspondence to the source revision has not been independently established. The review therefore distinguishes what was seen from source analysis. No installed MSI or clean host was tested.

Interactive journeys: Home; Playground discovery; Exact Similarity (`café`, `CAFE`) and its result; switching to Edit-Distance Similarity; structured extraction input and switching implementations; unconfigured Extractive QA; OCR with its optional page empty; Activity and Comparison; creating and compiling a `Greeting` Routine using `String` and `return input.toUpperCase();`, restarting Core separately, discovering it in Playground and running it successfully (`escorIA` → `ESCORIA`); selecting the `Rank` family and inspecting its contract. Inspected the relevant Java input, editor, endpoint and Operation code. Test data and the Routine are confined to the isolated root.

The wider product is not exhausted by these journeys. Retained-information editing, installed startup/restart, long-running work, multi-window/DPI accessibility and real model-backed results were not fully exercised here. Existing prior reports are useful evidence for their own revisions, but are not a substitute for testing the present build.

## Findings

### P1 — Optional OCR input cannot be represented

**Observed:** Select OCR Recognize and press Run with the `page` field empty. The bottom status reports `page: For input string: ""`; no Run starts. The form provides no explanation that page is optional or how to leave it unspecified. This validation occurs even if the required file path is also empty.

**Trace:** `OcrRecognize.Input` declares `Integer page` and its two-argument constructor supplies `null`; OCR accepts that value for all pages. `OperationInput` parses an empty boxed integer with `Integer.valueOf` before calling `CoreClient.run`. `TypeDTO` describes a Java type and fields but does not state nullability or defaults. Thus the user cannot express this valid input through the existing form. A UI representation for absence must preserve the difference between blank strings, zero and `null`; a shared metadata change may or may not be needed after reviewing actual contracts.

**Impact:** a valid, intended Operation path is inaccessible through the visible product. A more descriptive error alone would not restore it.

### P1 — Result and failure visibility is lost inside nested scrolling

**Observed:** Run Exact Similarity. The screen shows Run ID, caller, class name, timestamps and input; the `score: 1.0` output is below the visible portion of the inner execution pane. The outer Operation pane also has its own vertical scroll. On the longer QA form, the Run pane begins near the bottom of the outer viewport; scrolling over the result changes the inner scroll while lower sections are still clipped by the outer scroll. It takes careful movement between two scroll regions to see the actual outcome.

**Trace:** `PlaygroundView` wraps all details, form and execution in one `ScrollPane`; `RunDetails` has another scrolling area with a preferred height. Metadata precedes output and exception.

**Impact:** the primary purpose of running an Operation—seeing what happened—is harder than inspecting implementation metadata. The same layout obscures failures, not just results. Review the complete execution/comparison layout, not merely scrollbar styling.

### P1 — Model availability and recovery are discovered only after failure

**Observed:** Extractive QA is offered with a normal Run button in a fresh isolated root. Enter a source and question and run. The resulting exception says `Configure qa.onnx.model in .../configuration/models.properties`; it is inside the nested Run details and is not immediately visible. There is no visible indication before running that the resource is missing, what files are needed, where to obtain compatible ones, or how to get from this Operation to its configuration.

**Trace:** `OnnxQaExtract` loads `ModelConfig` on execution; the configuration template describes paths and options. The generic Operation discovery DTO provides names, descriptions and types, but no resource readiness or setup information. The exception accurately identifies a setting; the product does not yet turn that into an understandable setup/retry journey.

**Impact:** technical resource configuration is required just to find out why a feature cannot run. Any readiness indication must reflect real resource compatibility and failures; file existence alone should not be advertised as guaranteed working inference. The right division between Operation-owned configuration, Core discovery and UI presentation needs investigation.

### P1 — Routine authoring starts from implementation mechanics rather than an understandable task

**Observed:** Configuration opens a blank editor with Class name, Title, Description, Family, Input type, Output type, Resumable, Imports, Shared Operations, Java body and a separate diagnostics/reference area. No initial guidance explains which fields a basic Routine needs, what a family means, or how to construct the body from existing Operations. The upper form itself scrolls, and the imports field is below the initial viewport. A basic Java user must infer the relationship among the form, generated class, Core and restart.

**Impact:** users with elementary Java experience must learn internal application conventions before composing functionality. Explore a clear first-use path and progressive access to advanced choices while preserving unrestricted Java and actual contracts; avoid replacing Java with a separate workflow language.

### P1 — Qualified names and class identities remain visible in the authoring path

**Observed:** Selecting the `Rank` family automatically fills disabled fields with `escoria.families.Rank.Input` and `escoria.families.Rank.Result`; the callable reference repeats fully qualified names and generic collection types. The imports box explicitly asks for one fully qualified Java class per line. `Shared Operations` asks for a typed declaration and cites `OnnxTextEncode` without explaining why the owner would use it. Activity lists `OnnxQaExtract` and `ExactNormalizedSimilarity` rather than the human-friendly Playground titles.

**Qualification:** not every Routine requires qualified names: the simple class name `Greeting`, `String` input/output and a plain Java body compiled successfully. The Operation import picker can generate imports. The finding is that qualification and implementation vocabulary are prominent and the UI does not make naming, imports and contracts easy to understand; it is not evidence that all simple names fail.

**Trace:** `RoutineEditor` uses actual type names and builds explicit imports. `RunSummary` exposes `operationClass` but not an Operation title, while discovery provides titles. Presenting an appropriate name may be possible in the frontend using discovery; historical/unavailable classes require care. It is not yet established that a protocol or database change is necessary.

### P2 — File and text input controls expose Java representation rather than the task

**Observed:** OCR presents `filePath`, `language` and `page` as text fields with `java.lang.String` or `java.lang.Integer` placeholders. There is no file chooser in the displayed form, no page/default explanation and no explanation of the language value. Extractive QA uses a single-line text field even for `sourceText`; optional strings look the same as required ones. Names such as `target`, `fieldName` and `patternHint` are shown as nested Java fields.

**Trace:** `OperationInput` generates controls recursively from `TypeDTO`, and most scalar inputs are `TextField`s; a path represented as `String` is indistinguishable by type alone from ordinary text. Some Operations supply descriptions and others do not.

**Impact:** reflection makes diverse inputs callable, but does not supply enough meaning to create an effective user interaction. Explore Operation-provided descriptions or appropriate contextual presentation without inventing meanings from field names or imposing a universal input framework.

### P2 — No immediate interpretation of execution outcome

**Observed:** Successful Exact Similarity and failed QA initially present the same metadata-heavy Run layout. The successful result is below the input; the failed Run's exception is farther down and not visible when the Run finishes. Activity does show `Failed` in its list, but the Playground does not provide an equally prominent result/failure summary at the point of execution.

**Impact:** an owner can miss that a Run failed or overlook the answer. Preserve full inspectable metadata and exceptions while making completion state and the actual output/error immediately legible. Distinguish an incorrect computational answer from an execution failure.

### P2 — Activity and Playground use inconsistent names and technical timestamps

**Observed:** Playground calls the same Operations `Extractive QA` and `Exact Similarity`; Activity calls their Runs `OnnxQaExtract` and `ExactNormalizedSimilarity`, followed by UTC timestamps with subsecond precision and `Called by: dashboard`. The relationship to the selected Operation is not obvious to a novice user.

**Trace:** `RunSummary` carries the class identity, times, caller and failed flag. `ActivityView` formats that identity; current discovery has titles. Historic classes may no longer be discoverable, so verify fallback and identity collisions before proposing a shared representation.

**Impact:** switching from experimentation to history requires translating presentation names into class names. Full identifiers remain useful for inspection, but need not dominate the summary.

### P2 — Discoverability is organised primarily around implementation choices

**Observed:** Playground lists many Operations with short titles, but the initial screen gives little orientation about which activity to start, whether multiple items are alternatives, or which require configured models/prepared information. Descriptions appear after selection. Some names such as `NLI Evidence Judge`, `Fit Vector Centroids` and `Prepared Hybrid Rank` require more than the stated light technical understanding. Family filtering exists, but its value is not explained.

**Impact:** an owner may know the desired result without knowing the technique or preparation chain. The UI needs clearer task-oriented discovery and context while retaining the ability to explore computational techniques. Do not prescribe a closed list of scenarios or suppress the exploratory nature of the Dashboard.

### P2 — Comparison has structure but little experimental guidance

**Observed:** Comparison presents two empty Run selectors, generic `All Operations`/state filters and a text filter. It accurately reports two Runs, but does not explain how to choose comparable runs, whether their inputs match, or what a score means. Switching from Exact Similarity to Edit-Distance Similarity did preserve both text inputs—this is useful existing behaviour, not a missing feature.

**Impact:** the owner must know how to construct a meaningful comparison and navigate from execution to it. Explore clearer links and presentation around actual families, compatible inputs and results; do not infer that equal input types make two computations semantically comparable. Only elapsed duration was identified in the current Run details; CPU/memory comparison is a separate open capability.

### P2 — Configuration and retained information are not explained in context

**Observed:** Configuration offers buttons labelled `Configuration files` and `Retained information` above the Routine editor. Their relationship to a particular Operation, its required model files, its preferences or prior prepared results is not visible on the selected Operation screen.

**Trace:** `ConfigurationView` opens the respective local directories via the desktop. `ModelConfig` creates a properties template on demand. Some prepared computations use binary artifacts; ordinary owner information may also use normal files. Do not assume every artifact should be manually edited or that all information has one storage form.

**Impact:** the owner must discover paths and understand resource-specific settings independently. Examine how to find and edit the information relevant to a chosen activity while preserving ordinary files and functionality ownership.

### P2 — Product experience lacks a coherent visual and interaction design

**Observed:** Home is a plain list of status/buttons over a large empty recent-activity area. Playground presents a dense technical list next to a long stacked metadata/form/result column; Configuration places multiple technical controls in split panes. Labels, white space and hierarchy do not consistently distinguish the owner's next action, advanced details, work state and results. The screens rely largely on default controls and do not form a clear product experience.

**Impact:** incremental spacing changes alone will not answer how the product should support learning and experimentation. A product-design contribution should examine the whole visible experience, real workflows and visual language, then coordinate implementation with Dashboard, Core and functionality owners. Do not treat the current temporary Companion drawing or a mockup as an approved design.

## Follow-up and boundaries

1. Establish an evidence-based product-design direction across the visible application and owner journeys; explore alternatives with the engineer. The dedicated design branch should inform, not own or replace, the component branches.
2. Resolve the nullable-input blocker and make success/failure visible in realistic execution flows. Investigate metadata and Core/protocol changes only where existing contracts cannot support the chosen behaviour.
3. Address the Routine authoring and discovery experience as a coherent workflow, including actual Java contracts, while retaining advanced capability.
4. Investigate model/resource setup, meaningful comparison and information configuration with real Operations. These may involve implementation-specific information, Dashboard presentation and shared boundaries; ownership follows the actual need.
5. Test the resulting combined experience with the user's skill profile and the Windows distribution. Keep untested features and assumptions explicit. Further observation is needed before claiming this is a complete inventory of every friction point.

