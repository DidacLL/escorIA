# Investigation 1 — Application Experience

**Scope & Basis:** Derived strictly from `NORTHSTAR.md`, `STAGE-1.md`, `documentation/PRODUCT.md`, `documentation/PRODUCT-MAP.md`, `documentation/ARCHITECTURE.md`, `.agents/pm-peer/stage1/DECISIONS.md`, `.agents/DRIFT.md`, `documentation/design/APPLICATION.md`, `documentation/design/CALLABLES.md`, `documentation/design/INITIAL-REPERTOIRE.md`, `documentation/design/operations/README.md`, and `.agents/orchestrator/dashboard-design/BRIEF.md`.  
**Exclusions preserved:** No JavaFX widget library or CSS visual styling prescriptions (Stage 2), no Stage 2 companion UI/behaviour design, no conversation-first organizing, and no unilateral redefinition of shared IPC, registration, observation, or frontend infrastructure.

---

## 1. Owner Mental Model & Friction Analysis

escorIA's owner "may have any level of technical expertise" (`NORTHSTAR.md`) and uses the dashboard as the complete application GUI (`STAGE-1.md`, `DECISIONS.md`). Across `PRODUCT.md`, `STAGE-1.md`, and `APPLICATION.md`, the owner brings **seven distinct intents** to the dashboard:

| Owner Intent | Mental Model ("What I am trying to do") | Primary Basis |
|---|---|---|
| **1. Orient & verify readiness** | "Is escorIA running, what is waiting for me, what happened while I was away, and what can I run right now?" | `STAGE-1.md`, `APPLICATION.md`, `DECISIONS.md` |
| **2. Execute everyday / preferred work** | "Run one of my regular actions (or find an action by what it does) without caring whether it is built-in or a Routine, or which model/algorithm sits underneath." | `PRODUCT.md`, `DECISIONS.md` |
| **3. Discover & configure a specific call** | "Browse all built-in Operations, families, and saved Routines; supply files, text, or context; optionally pick a specific compatible implementation." | `STAGE-1.md`, `CALLABLES.md`, `INITIAL-REPERTOIRE.md` |
| **4. Author, activate & test Routines** | "Compose new behaviour in a Java execution-method body using available Operations, save/compile/activate it cleanly, and test it like any other Operation." | `STAGE-1.md`, `ARCHITECTURE.md`, `CALLABLES.md`, `DECISIONS.md` |
| **5. Monitor & inspect executions** | "Follow live or detached/reconnected runs, inspect actual inputs/outputs/nested calls/measurements/effects, and understand why something failed or gave a poor answer." | `STAGE-1.md`, `APPLICATION.md`, `operations/README.md` |
| **6. Answer pending owner questions** | "See when an Operation genuinely needs my input or choice, understand what run is asking, answer without halting unrelated work, and move on." | `PRODUCT.md`, `STAGE-1.md`, `APPLICATION.md` |
| **7. Govern settings, configs & retained data** | "Control preferences, implementation choices/resources, and owner-editable or prepared retained data according to what each item actually is." | `NORTHSTAR.md`, `STAGE-1.md`, `ARCHITECTURE.md`, `DECISIONS.md` |
| **8. Experiment & compare (Playground)** | "Try an Operation or Routine on test inputs, swap implementations or compositions, and compare results and measurements side-by-side." | `PRODUCT.md`, `STAGE-1.md`, `DECISIONS.md` |

*(Note: Intent 8 builds on Intents 3 and 5 while serving a distinct exploratory goal.)*

### Where Friction Arises When Poorly Organized

1. **Raw test-utility friction (`DRIFT.md`)**: Treating the dashboard as an RPC/method-signature tester forces non-technical or everyday owners through internal IDs, raw Java type names, and ungrouped parameter forms just to trigger a preferred action. Conversely, hiding real inputs, outputs, and nested calls prevents debugging and experimentation.
2. **Framework-over-product fragmentation (`DRIFT.md`)**: Separating Operations, Routines, Retained Information, and Interactions into disconnected technical screens forces the owner to copy file paths or IDs manually between screens, or lose sight of which running Routine triggered a pending question.
3. **Saved-vs-active Routine ambiguity**: Because applying Routine edits may require compilation, reload, or restart (`ARCHITECTURE.md`, `STAGE-1.md`), an owner who saves Java code and immediately invokes the Routine without clear *Saved vs. Active* status can unknowingly run the stale installed version.
4. **Modal interruption on owner questions**: Popping up blocking modal dialogs for `Obtain owner answer or choice` / `AskForChoice` violates `STAGE-1.md` ("while unrelated work can continue") and blocks inspecting results, running other actions, or editing Routines while deciding.
5. **Conflating configuration, invocation inputs, and retained data (`DRIFT.md`)**: Mixing persistent preferences (e.g., default implementation for `Choose`), per-call arguments (e.g., a document path), and retained datasets (e.g., labeled examples, prepared E5 vectors, saved snapshots) blurs what affects only this run versus future runs.
6. **Detached-execution blindness**: If closing and reopening the dashboard loses visibility into runs that finished, failed, or paused for input while detached (`APPLICATION.md`), the owner cannot trust background or preparatory work (`PRODUCT-MAP.md`).
7. **Dual-mental-model duplication in Playground**: If Playground builds separate invocation forms or result viewers instead of reusing ordinary invocation and inspection components (`PRODUCT.md`, `DECISIONS.md`), insights from experiments do not carry smoothly back into everyday use.
8. **Conversation-first organizing (`DRIFT.md`, `DECISIONS.md`)**: Making a chat box the primary surface hides available Operations, complicates structured inputs/outputs, and conflicts with LLM-free operation (`PRODUCT.md`).

---

## 2. Startup, Welcome & Core Availability Journeys

Because the **resident core** owns execution and the **dashboard** attaches over local IPC (`ARCHITECTURE.md`, `APPLICATION.md`), startup must cleanly handle core lifecycle state before—and alongside—the Welcome experience.

### A. Core Attachment & Availability States on Launch

| Startup State | What the Owner Sees | Actions Available |
|---|---|---|
| **1. Core running & compatible (Fresh or Reconnected)** | Dashboard attaches immediately; silent connection indicator (`Core: Connected`). If work ran or completed while detached, an immediate summary banner/section surfaces ongoing runs, waiting owner questions, and completions/failures since last session. | Immediate full access to Welcome, preferred actions, Activity, and pending interactions. |
| **2. Core stopped / not running** | Clear, calm readiness notice (`Core: Not running`) rather than a hang or cryptic socket error (`ARCHITECTURE.md`: "offer to launch the core if it has stopped"). Local saved configuration and Routine source remain viewable if stored locally. | Primary action: **Start Core** (plus optional owner preference to auto-launch core when opening the dashboard). Once started, transitions seamlessly into State 1. |
| **3. Core incompatible / unreachable / launch failed** | Actionable **Core Recovery** state explaining the actual condition: protocol/version mismatch with an already-running process, IPC endpoint refusal, or core launch failure with captured diagnostic output. | **Retry Attach**, **Restart / Launch Core** (where safe), **View Startup Diagnostics**, and read-only access to local settings/Routine files so the owner is never trapped by a modal error. |

### B. Welcome View: What the Owner Sees & Can Do

Grounded in `STAGE-1.md` and `DECISIONS.md`, the Welcome view acts as the owner's low-friction home base rather than a bare menu or developer console:

1. **Preferred Functionality (Quick Launchpad)**
   - Displays owner-preferred built-in Operations and installed Routines with meaningful display names, concise descriptions, and readiness indicators (e.g., whether an optional implementation dependency is currently missing).
   - **No-input actions (`NoInput`)**: One-click run directly from Welcome, showing inline live progress and a concise outcome summary with a link to full inspection.
   - **Input-taking actions**: One-click opens the shared Invocation surface pre-targeted to that Operation/Routine (with sensible defaults or recent/contextual inputs).
   - Straightforward management to pin/unpin or reorder preferred items (syncing with Preferences).
2. **Attention & Activity Snapshot**
   - **Pending Owner Interactions**: Any calls currently waiting for an owner answer/choice appear prominently at the top of Welcome so the owner can answer immediately or jump to the originating execution's context.
   - **Ongoing & Recent Activity**: Compact summary of active background runs, recent completions, and recent failures (especially valuable after reattaching to a core that continued working while the dashboard was closed), linking directly into full Activity inspection.
3. **Useful Application Information (Readiness & Capabilities)**
   - Core status (Connected / Stopped / Reconnecting; uptime; other attached frontends if any).
   - Machine & implementation readiness summary: CPU-only vs. detected GPU availability, and readiness of installed Operation capabilities (e.g., whether optional OCR, speech transcription, multilingual encoder, or local text generator implementations are installed/ready vs. unavailable—without promising performance guarantees, `PRODUCT.md`).
   - Summary counts of available built-in Operations and owner Routines, flagging any saved Routine that has uncompiled edits or failed last activation.
4. **Direct Pathways**
   - Clear entry into **All Functionality**, **Activity & Outcomes**, **Playground**, and **Configuration & Information** (including Routine Authoring).

---

## 3. Navigation & Workspace Structure

### Comparison of Candidate Organizations

| Candidate Structure | Description | Alignment with Owner Journeys & `DRIFT.md` | Key Tradeoffs |
|---|---|---|---|
| **A. Single-Window Multi-View Shell + Persistent Status/Interaction Strip + Contextual Split Panes** | One main window with top-level navigation across purpose-oriented views (**Welcome**, **Functionality**, **Activity & Outcomes**, **Playground**, **Configuration & Information**). A compact persistent strip shows Core status, active run count, and a non-blocking **Pending Interactions** drawer. Complex views (Routine Editor, Playground, Functionality Runner) use internal contextual split panes (e.g., editor + callable reference + test run). | **High.** Progressive disclosure keeps Welcome clean for everyday use while giving full depth in Routine Authoring, Inspection, and Playground. Resists "raw test utility" and "framework over product" (`DRIFT.md`). Non-blocking interaction drawer satisfies `STAGE-1.md`. | Cross-view workflows (e.g., launching a run in Functionality and inspecting its full history) require clear "Open in Activity" / inline outcome handoffs. |
| **B. Always-Visible Multi-Pane IDE Workbench** | Permanent sidebars (tree of Operations/Files), center editor/runner, bottom console/activity log, and right inspector visible simultaneously. | **Low–Medium.** Suits Routine debugging, but pushes non-technical everyday owners into developer-IDE chrome ("raw test utility", `DRIFT.md`) and crowds smaller commodity laptop screens (`PRODUCT.md`). | High cognitive load on startup; mixes everyday action execution with Java code authoring chrome. |
| **C. Multi-Window Task Architecture** | Separate OS windows per capability (Launcher window, Activity window, Routine Editor window, Playground window). | **Low–Medium.** Allows free desktop window tiling on multi-monitor setups, but fragments the "complete application GUI" (`STAGE-1.md`), creates window-management clutter on single-screen laptops, and complicates focus/lifecycle management in Stage 1. | Harder onboarding and orientation; more frontend state synchronization overhead across windows. |
| **D. Conversation-First / Prompt Shell** | Primary chat stream interpreting requests and inline cards for runs/questions. | **Rejected.** Explicitly violates `DECISIONS.md` ("Conversation is only a possible capability, not a priority or an organizing principle") and `DRIFT.md` ("Mandatory AI"); fails LLM-free and direct-action requirements (`PRODUCT.md`). | Hides available functionality and structured data inspection. |

### Functional Selection Criteria & Recommended Organization

The dashboard should adopt **Candidate A (Single-Window Multi-View Shell with Persistent Non-Blocking Strip & Contextual Split Panes)** based on five functional criteria:
1. **Intent separation with shared components**: Everyday launching (**Welcome**, **Functionality**), monitoring/debugging (**Activity & Outcomes**), experimentation (**Playground**), and governance/authoring (**Configuration & Information**) stay distinct at the top level while embedding the **same** reusable Invocation, Execution Inspector, and Interaction Prompt components.
2. **Non-blocking responsiveness**: Core status, running-job count, and the Pending Interactions drawer remain reachable from every view without modal interruption.
3. **Progressive disclosure**: Non-technical owners can stay in Welcome + Functionality + Activity; Routine authors and experimenters get split-pane depth inside Routine Authoring and Playground without polluting everyday views.
4. **Clean Stage 1 modularity**: Each top-level view and shared sub-component maps to a replaceable presentation unit (`STAGE-1.md`, `ARCHITECTURE.md`) without requiring Stage 2 visual polish.
5. **Faithfulness to accepted grouping (`DECISIONS.md`)**: Routine authoring lives within **Configuration & Information** conceptually, while direct cross-links (e.g., "Edit Routine" from Functionality or Activity) avoid hiding authoring behind deep menus.

#### Top-Level Functional Map

```
+-----------------------------------------------------------------------+
| Persistent Shell Bar: Core Status | Active Runs (N) | Pending Qs (M)  |
+-------------------+---------------------------------------------------+
| Navigation        | Active View Workspace                             |
| - Welcome         |                                                   |
| - Functionality   |  (Reuses shared components:                       |
| - Activity        |   - Operation/Routine Invocation Panel            |
| - Playground      |   - Execution & Nested-Call Inspector             |
| - Configuration   |   - Owner Interaction Prompt Card                 |
|   - Settings/Pref |   - Non-blocking Pending Interactions Drawer)     |
|   - Impl & Res    |                                                   |
|   - Routines      |                                                   |
|   - Retained Data |                                                   |
+-------------------+---------------------------------------------------+
```

---

## 4. End-to-End Owner Journeys

### 4.1 Discovering & Calling Preferred vs. All Operations and Saved Routines

- **Preferred Path (Welcome)**:
  1. Owner scans **Preferred Functionality** on Welcome (showing display name, short summary, `Built-in` or `Routine` badge, and readiness).
  2. For `NoInput` callables (`operations/README.md`), clicking **Run** starts execution immediately and displays an inline running/result card (with **Inspect in Activity**).
  3. For callables needing inputs, clicking **Open / Run** opens the shared **Invocation Panel** (either in Functionality or a focused view) pre-selected to that callable.
- **Full Discovery Path (Functionality)**:
  1. Owner navigates to **Functionality** and searches/filters by keyword, category/domain (e.g., files/documents, computer/interaction, semantic selection, text transformation, learning/structural, recognition), **Operation Family** (e.g., `Choose`, `Compare`, `Extract`, `Summarize`), origin (`Built-in` vs `Routine`), or readiness (`Available` vs `Unavailable dependency`).
  2. Selecting an Operation displays its meaningful name, functional description, family contract (if any), declared input/output shapes, and available implementations (`CALLABLES.md`).
  3. **Implementation Selection**: Where multiple implementations satisfy the selected Operation/family (e.g., lexical vs. E5 vs. Qwen, or an owner Routine conforming to `Choose`), the owner chooses **Application Default / Preference** or picks an **Explicit Implementation**, with unavailable options clearly explained (e.g., optional model not installed) rather than failing opaquely.
  4. **Structured Input Entry**: The shared Invocation Panel renders input controls matching actual supported types (`INITIAL-REPERTOIRE.md`, `operations/README.md`)—plain/multiline text, file/directory pickers (`Path`), numeric/boolean/enum fields, list builders, image/audio file pickers or clipboard/screen-region capture triggers where relevant, and optional reuse of a path/value from a recent retained output.
  5. **Execution & Immediate Outcome**: Clicking **Run** dispatches to the resident core; the owner sees live status and, upon completion, a structured outcome preview (text, selectable entries like `ApplicationEntry` lists, spans, numeric estimates, image previews with partial-preview badge if bounded by IPC limits) plus one-click deep inspection and **"Save/Pin to Preferred"**.

### 4.2 Authoring, Saving, Compiling/Activating, and Testing a Routine

1. **Create or Open**: From **Configuration -> Routines** (or "Edit Routine" from Functionality/Activity), the owner creates a new Routine or opens an existing saved Routine.
2. **Define Identity & Contract**: Owner specifies a meaningful display name, Routine identifier/class name, description, and callable contract (inputs/output or conforming to an existing Operation family such as `Choose`, `CALLABLES.md`).
3. **Edit Execution-Method Body**:
   - The editor displays the surrounding class context read-only (package/imports, class/family signature, injected/available Operation references, method signature) so the author sees exact types without boilerplate clutter (`ARCHITECTURE.md`, `CALLABLES.md`).
   - Below/within that frame, a plain-text Java editor lets the author write the execution-method body using ordinary Java, standard libraries, and Operation calls (`DECISIONS.md`).
4. **Browse Callable Reference Alongside Editing**:
   - A collapsible **Available Operations & Families** side pane in the editor lets the author search built-ins and installed Routines, inspect exact parameter/return types and contracts (`NoInput`, `DocumentPart`, `TextPart`, etc.), and insert/copy call snippets cleanly (`STAGE-1.md`).
5. **Save vs. Compile / Activate Lifecycle**:
   - Explicit status indicator tracks the Routine across four clear states:
     - **Unsaved edits** (modified in editor, not written to source file)
     - **Saved (Inactive / Stale)** (source saved on disk, but not yet compiled/installed—or core reload/restart pending—so invocations still run the previous active version if one exists)
     - **Compile Error** (compilation failed; clear diagnostics list with line/column mapped to the editable method body and clickable jump-to-line)
     - **Active & Up-to-Date** (compiled and installed in core; ready for direct invocation and composition by other Routines)
   - If activation requires reloading classes or restarting the core (`ARCHITECTURE.md`, `STAGE-1.md`), the UI states this explicitly and offers a guided **Activate / Reload** action rather than silently running old code.
6. **Test & Inspect**: Once Active, clicking **Run / Test** opens the shared **Invocation & Execution Inspector** right alongside or linked from the editor—reusing ordinary invocation (`DECISIONS.md`)—so the author immediately sees returned values, nested Operation calls, author-logged values, and timings.

### 4.3 Monitoring Live/Detached/Reconnected Activity, Inspecting Nested Calls & Resolving Failures

1. **Unified Activity Stream**: **Activity & Outcomes** lists all executions known to the core—filterable by *Running*, *Waiting for Owner Input*, *Completed*, and *Failed*—preserving both live runs and runs that finished or failed while the dashboard was closed (`APPLICATION.md`, `STAGE-1.md`).
2. **Nested Call & Observation Inspection**:
   - Selecting any execution opens the shared **Execution Inspector**, showing:
     - **Summary header**: Callable name, implementation/Routine used, origin (direct owner run vs. test vs. Playground), status, start time, total duration, and top-level input/output.
     - **Nested Call Tree**: Expandable hierarchy of every Operation call made inside a Routine (including nested Routines, `CALLABLES.md`). Selecting any node shows **that call's actual inputs, actual outputs, execution measurements, reported effects** (e.g., files moved/written, process exit code, launched app receipt), and **Routine-author log messages** (`STAGE-1.md`, `APPLICATION.md`).
     - **Bounded Payload Clarity**: When large inputs/outputs (e.g., `BufferedImage` rasters or large document text) are truncated for IPC observation (`operations/README.md`), the inspector explicitly labels previews as *Partial* and surfaces full-data access where retained or saved to path.
3. **Failure & Imperfect-Result Triage**:
   - Clearly distinguishes **execution failures** (error message, failing node highlighted in the nested call tree, preserved partial observations from earlier successful steps) from **completed non-match outcomes** (e.g., `Choose` finding no answer, allocation search stopping without proof of infeasibility—both ordinary outcomes per `CALLABLES.md` and `operations/README.md`).
   - Offers contextual recovery actions: **Re-run with adjusted inputs**, **Try a different implementation** (links to Functionality/Playground), or **Edit Routine** (jumps to the Routine editor if the failing top/nested node is an owner Routine).

### 4.4 Receiving & Answering Pending Owner Interactions Without Blocking Unrelated Work

1. **Non-Blocking Arrival**: When a running Operation/Routine calls `Obtain owner answer or choice` / `AskForChoice` (`APPLICATION.md`, `INITIAL-REPERTOIRE.md`), only that requesting call pauses in *Waiting for Owner Input*. All other executions and dashboard views remain fully responsive (`STAGE-1.md`).
2. **Multi-Surface Awareness**:
   - The persistent shell bar updates `Pending Questions (M)` immediately.
   - Welcome and Activity highlight waiting items; if the dashboard was closed while a run asked a question (or used a supported native notification channel, `APPLICATION.md`), reattaching surfaces the pending request immediately.
3. **Contextual Answering**:
   - Opening the **Pending Interactions** drawer (from any view) displays each waiting request card: question/prompt text, originating Operation/Routine name and run timestamp, link to **"Inspect run so far"** in Activity, and the exact input control matching what was asked (free-text entry vs. single-choice list preserving the original `ApplicationEntry`/alternative order and duplicate-distinguishing labels, `operations/README.md`).
   - Submitting sends the answer over IPC to the originating waiting call (`APPLICATION.md`). The card clears from pending (moving into the execution's inspection record), and the run resumes without disturbing whatever else the owner was viewing or editing.

### 4.5 Managing Settings, Implementation Configurations, Preferences & Retained Data

To avoid conflating distinct responsibilities (`DRIFT.md`, `BRIEF.md`, `DECISIONS.md`), **Configuration & Information** separates four areas according to their actual nature:

1. **Application Settings & Preferences**:
   - Core connection/startup preference (attach-only vs. auto-launch core on dashboard open).
   - **Preferred Functionality** curation (which Operations/Routines appear on Welcome).
   - **Default Implementation Preferences** per Operation family (e.g., prefer CPU-friendly lexical `Choose` vs. semantic E5 when available, `PRODUCT.md`, `CALLABLES.md`).
2. **Implementations & Computational Resources**:
   - Machine capability overview (CPU, optional GPU presence, OS environment).
   - Per-implementation status list (Installed & Ready / Missing Model or Binary / Disabled) and implementation-specific settings (e.g., configured executable paths, launchable application overrides, OCR language pack or model directories, resource/time limits, `INITIAL-REPERTOIRE.md`, `ARCHITECTURE.md`).
3. **Routines** (Authoring & installed Routine lifecycle—see §4.2).
4. **Retained Information (Access & Editing by Nature and Purpose)**:
   - Rejecting any universal store abstraction (`ARCHITECTURE.md`, `BRIEF.md`), retained items are organized by what they actually are:
     - **Owner-editable data & associations** (e.g., labeled classification examples, custom alias/preference files, owner notes/configs stored as ordinary files): viewable and editable in structured table/text editors inside the dashboard, plus **"Open file / Open folder"** for external tools (`PRODUCT.md`: "The owner can see and change the information being reused").
     - **Prepared computational artifacts** (e.g., prepared text representation vectors, fitted linear/Bayes classifiers, quantile/numerical baselines, `INITIAL-REPERTOIRE.md`, `operations/README.md`): read-only metadata inspection (profile/tokenizer tag, item count, size, timestamp, compatibility), with actions to **Refresh/Rebuild via Operation** or **Delete**—not misleading raw vector text editing.
     - **Retained execution outputs & ordinary files** (artifacts saved by an earlier run for reuse by a later run, `STAGE-1.md`, `APPLICATION.md`): browsable list/file browser showing file path, size, timestamp, preview (text/image/structured), and actions to **Pass to Operation**, **Open**, or **Delete**.

### 4.6 Experimenting & Comparing in the Playground

1. **Shared Foundation**: **Playground** reuses the **same** Invocation Panel and Execution Inspector as ordinary use (`STAGE-1.md`, `PRODUCT.md`, `DECISIONS.md`)—no parallel execution engine or separate data model.
2. **Setup & Multi-Variant Runs**:
   - Owner selects a target Operation, family, or Routine and sets an input fixture (typed text, chosen document/image/audio file, or cloned inputs from an earlier Activity run).
   - Owner creates **2+ comparison runs** on that input (e.g., comparing `LexicalChoose` vs. `E5Choose` vs. `QwenChoose`, or comparing Routine v1 vs. Routine v2, or comparing greedy vs. joint `Match`, `INITIAL-REPERTOIRE.md`).
3. **Side-by-Side Comparison & Visual/Structured Representations**:
   - Playground places the selected runs side-by-side (or in a comparison matrix), showing:
     - **Outcomes side-by-side** using straightforward representations suited to the actual data type (`STAGE-1.md`, `operations/README.md`):
       - Text / Summaries / Reformulations: side-by-side readable text and computed line-diff highlights (using `Identify edits between text versions` semantics).
       - Extracted Spans / Evidence: source text with highlighted UTF-16 span ranges and source attribution.
       - Ranks / Matches / Allocations / Quantitative Estimates: structured comparison tables (preserving IDs, scores, demands/capacities, feasibility vs. stopped search).
       - Images / PDF Pages / OCR: image viewer with overlaid word bounding boxes; Speech: transcript with word timestamps.
     - **Measurements & Effects comparison**: Execution time, resource/device used, call counts, and reported side effects side-by-side.
     - **Deep Drill-Down**: Clicking any variant opens the shared **Nested Call Inspector** to see *why* two Routines or implementations diverged.
4. **Carry Forward to Everyday Use**: Once satisfied, the owner can directly **Set implementation as family preference** or **Pin Routine to Welcome Preferred Functionality**.

---

## 5. Open Questions for Cross-Investigation Integration

The following dependencies and ambiguities must be reconciled with JavaFX engineering, technical contracts (`CALLABLES-TECHNICAL.md`, `APPLICATION-TECHNICAL.md`), and the remaining scoped investigations during integration:

1. **Routine Reload vs. Core Restart Semantics**:
   - `ARCHITECTURE.md` and `STAGE-1.md` state that applying Routine edits "may require reloading classes or restarting the application." Integration must determine whether the Stage 1 core supports hot class/module reloading of edited Routines or requires a core restart—and, if a restart is required, how active/detached runs and reattachment are handled without surprising the owner.
2. **Compiler Diagnostic Mapping & Class Wrapper Visibility**:
   - Since the owner edits only the execution-method body while the dashboard/compiler supplies the surrounding Java class (`ARCHITECTURE.md`, `CALLABLES.md`), integration must specify how compiler line/column diagnostics map accurately back to method-body lines and whether the owner can inspect the generated surrounding class read-only during debugging.
3. **Core Lifecycle, Handshake & Detached-History Hydration over IPC**:
   - Reconciling with `APPLICATION-TECHNICAL.md` and `#19` IPC proof: What handshake metadata confirms core protocol/build compatibility on attach? How does the core persist or buffer recent completed/failed runs and pending interactions across a dashboard disconnect so reconnecting populates Welcome and Activity reliably? How is core launch orchestrated cleanly from the dashboard on Windows?
4. **Generic Operation Metadata for UI Accessibility**:
   - `PRODUCT.md` and `DECISIONS.md` state that meaningful names and applicable context suffice without per-Operation custom UIs. Integration with `CALLABLES-TECHNICAL.md` and Operation Accessibility must settle where human-readable display names, descriptions, parameter labels/hints, and family/category tags live (core registration metadata vs. callable API annotations/descriptors) and how `NoInput`, optional parameters, and context inputs are surfaced uniformly.
5. **Observation Limits & Full-Payload Retrieval**:
   - `operations/README.md` notes IPC observation limits and partial previews (e.g., rasters/binaries). Integration must define the exact contract for streaming/polling live nested calls, measurements, reported effects, and author logs—and how the owner inspects full payloads when an IPC preview is marked *Partial*.
6. **Multi-Frontend & Native Interaction Synchronization**:
   - `APPLICATION.md` permits multiple frontends and optional native notifications. Integration must define how a pending owner interaction answered on one surface (e.g., native notification or a second frontend) is dismissed/reconciled across attached dashboards without race conditions or duplicate replies, and whether the owner can cancel a waiting call.
7. **Discovery of Retained Information & Playground Fixtures**:
   - Because there is no universal information store (`ARCHITECTURE.md`, `BRIEF.md`), integration with Configuration/Information must clarify how the dashboard discovers retained items (well-known app data folders, Operation-declared retained paths, or recent run outputs) so it can group them by nature (editable files vs. prepared artifacts vs. retained run outputs), and whether Playground comparison sets/fixtures are persisted as ordinary retained files.
