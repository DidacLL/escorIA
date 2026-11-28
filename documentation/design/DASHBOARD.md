# Stage 1 dashboard functional and technical design

This document is the authoritative functional and technical specification for escorIA's Stage 1 dashboard as its complete application GUI. It reconciles the dashboard's user experience, JavaFX 25 engineering architecture, reusable presentation components, workspace workflows, and end-to-end repertoire traceability against the accepted Stage 1 foundation and verified technical proofs, exposing escorIA's accepted functionality without redefining core application behavior.

---

## 1. Purpose, Basis & Scope Boundaries

### 1.1 Accepted Basis & Ownership Split

| Concern | Authoritative Source | Relationship to This Document |
|---|---|---|
| Product direction, owner authority & AI-native principles | [NORTHSTAR.md](../../NORTHSTAR.md), [PRODUCT.md](../PRODUCT.md), [PRODUCT-MAP.md](../PRODUCT-MAP.md) | Governs direct functionality access, LLM-optional execution, and owner control over data and configuration. |
| Stage 1 delivery boundary & capabilities | [STAGE-1.md](../../STAGE-1.md), [DECISIONS.md](../../.agents/pm-peer/stage1/DECISIONS.md), [DRIFT.md](../../.agents/DRIFT.md) | Defines the 8 Stage 1 dashboard capabilities and guards against framework-over-product, conversation-first, and Stage 2 scope drift. |
| Logical architecture & selected stack | [ARCHITECTURE.md](../ARCHITECTURE.md), [TECHNOLOGY.md](TECHNOLOGY.md) (§11) | Fixes Java 25 LTS (OpenJDK HotSpot), JavaFX, Maven, `jlink`/`jpackage`, local TCP/JSON IPC, `jdk.compiler`, and `java.util.logging`. |
| Java callable, Routine & observation contracts | [CALLABLES.md](CALLABLES.md), [CALLABLES-TECHNICAL.md](CALLABLES-TECHNICAL.md) | Owns `OperationCall`, `OperationLookup`, `RuntimeBindings`, `Operation`, `Routine`, `final call` boundary observation, Routine generation/compilation/loading, and `RoutineDiagnostic` semantics. |
| Process, IPC, interaction & inspection contracts | [APPLICATION.md](APPLICATION.md), [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md) | Owns the two-JVM resident core boundary, `core.lock`/endpoint descriptor, loopback TCP/NDJSON envelopes, IPC methods/events, `ObservedValue` transport bounds, `owner.ask` `CompletableFuture` delivery, and JUL persistence. |
| Initial 62-Operation repertoire & domain contracts | [INITIAL-REPERTOIRE.md](INITIAL-REPERTOIRE.md), [operations/README.md](operations/README.md), [files-documents.md](operations/files-documents.md), [computer-interaction.md](operations/computer-interaction.md), [semantic-selection.md](operations/semantic-selection.md), [text-transformation.md](operations/text-transformation.md), [learning-structural.md](operations/learning-structural.md), [recognition.md](operations/recognition.md) | Owns all 62 built-in Operation IDs, 10 concrete family interfaces, Java record/enum definitions, direct JSON input conversions, and semantic invariants. |
| Verification baseline & feasibility proofs | [READINESS.md](READINESS.md), [#19 core-ipc](../../.agents/worker/technical-feasibility/core-ipc/REPORT.md), [#19 packaged-routine](../../.agents/worker/technical-feasibility/packaged-routine/RESULT.md), [#19 javafx-windows](../../.agents/worker/technical-feasibility/javafx-windows/REPORT.md), [#19 resources](../../.agents/worker/technical-feasibility/resources/REPORT.md), [#19 callable-java](../../.agents/worker/technical-feasibility/callable-java/REPORT.md), [#38 windows-proof](../../.agents/worker/operation-design/windows-proof/REPORT.md), [Dashboard Candidate Proofs CP-1..CP-3](../../.agents/worker/dashboard-design/proofs/REPORT.md) | Supplies empirical single-host Windows 10 verification metrics for core IPC, Routine compilation, native backends, `CodeArea`, `TreeTableView` coalescing, `ValueEditor<T>`, and OCR overlay geometry. |

**Contract ownership rule:** The dashboard JVM communicates with the resident core exclusively over loopback TCP/NDJSON IPC. [CALLABLES-TECHNICAL.md](CALLABLES-TECHNICAL.md) and [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md) remain the normative owners of core Java APIs and IPC wire schemas; this document specifies the dashboard's functional behavior, UI state, JavaFX 25 presentation components, and exact UI-to-IPC/callable mappings.

### 1.2 Explicit Stage 1 Scope Exclusions

To preserve clean boundaries for Stage 1 delivery and Stage 2 evolution, the following are explicitly **excluded** from this design:

1. **Stage 2 companion UI and behaviour:** Transparent/always-on-top companion stages, companion opacity/drag behavior, and Stage 2 companion interaction surfaces. *(Only the zero-JavaFX `escoria.client` session layer is shared so Stage 2 can reuse it without coupling into Stage 1 views.)*
2. **Stage 2 visual polish and theming:** Custom theme packs (`AtlantaFX`), icon font packs (`Ikonli`), animated transitions, and preview window chrome (`StageStyle.EXTENDED` / `HeaderBar`).
3. **Routine sharing, export, or package distribution:** Routines persist strictly in per-user local app-data (`routines/<id>/definition.json` and `routines/<id>/execute.body`).
4. **Conversation-first organizing or mandatory AI:** Chat streams are neither the primary shell nor an organizing principle; all baseline functionality runs without an LLM.
5. **Bespoke per-Operation UIs or DSLs:** Invocation forms and result renderers are driven dynamically from core-supplied `TypeDescriptor` metadata and Java types.
6. **Universal object/artifact handle stores or core result-export caches:** Cross-execution reuse uses explicit Routine/Operation file writes (`files.write-text`, `files.write-bytes`, `ImageIO.write`) read via `Path`, or copying/reusing an already-observed `EXACT` JSON value on the client—never an implicit server-side result cache or object registry.
7. **Routine sandboxing, AST restrictions, or bytecode statement debugging:** Owner Java code runs with ordinary owner OS permissions; observation captures installed `Operation.call` boundaries, `reportEffect` strings, and deliberate JUL logs only.
8. **Speculative implementation module/package trees:** Component contracts specify responsibilities, public boundaries, and JPMS constraints without prescribing an unimplemented package-by-package directory tree.

---

## 2. Application Experience & Shell Organization

### 2.1 Single-Window Multi-View Shell

The dashboard adopts a **Single-Window Multi-View Shell** (`StageStyle.DECORATED`) paired with a **Persistent Status & Interaction Strip** and **Contextual Split Panes** inside complex views:

```text
+------------------------------------------------------------------------------+
| Persistent Strip: [Core Status] | [Active Runs (N)] | [Pending Questions (M)]|
+-------------------+----------------------------------------------------------+
| Primary Nav       | Active View Workspace (swapped Region root)              |
| - Welcome         |                                                          |
| - Functionality   |  Embedded reusable Region components:                    |
| - Activity        |   - OperationInvocationPane (ValueEditor<T> / Raw JSON)  |
| - Playground      |   - ExecutionActivityList                                |
| - Configuration   |   - ExecutionCallInspector (Tree + 4-facet Detail)       |
|   - Settings/Pref |   - TypedValueView + pluggable OutcomeRenderers          |
|   - Avail & Sys   |   - PendingInteractionCard / PendingInteractionQueue     |
|   - Routines      |   - RoutineBodyEditor + GeneratedWrapperPreview + Diags  |
|   - Retained Data |                                                          |
+-------------------+----------------------------------------------------------+
| Optional Non-Modal Pending Interactions Drawer / Non-Stealing Notification   |
+------------------------------------------------------------------------------+
```

1. **Five top-level workspace views:**
   - **Welcome:** Owner home base with **Welcome Pinned Callables**, **Attention & Activity Snapshot**, **Availability Summary**, and direct pathways into the other four views.
   - **Functionality:** Full catalog discovery across all 62 built-in Operations, 10 concrete family contracts, and loaded owner Routines, paired with `OperationInvocationPane`.
   - **Activity & Outcomes:** Multi-session execution stream (`ExecutionActivityList`) and nested call/effect/log inspection (`ExecutionCallInspector`).
   - **Playground:** Multi-slot side-by-side experimentation and comparison reusing ordinary `operation.invoke` calls, `TypedValueView` comparison renderers, and synchronized `ExecutionCallInspector` drill-down.
   - **Configuration & Information:** Four structured sub-areas—*(1) Settings & Family Preferences*, *(2) Availability & System Info*, *(3) Routines* (contextual split pane: Declaration + `RoutineBodyEditor` + Diagnostics | Collapsible Callable Reference | Embedded Test `OperationInvocationPane` & `ExecutionCallInspector`), and *(4) Retained Data & Operational Files*.
2. **Persistent Status & Interaction Strip:** Always visible at the top of the shell regardless of active view. Binds to coalesced FX observable properties:
   - **Core Status:** `CONNECTED` (with `sessionId` tooltip), `STARTING`, `DISCONNECTED`, or `INCOMPATIBLE_CORE`, plus quick connect/stop/refresh controls.
   - **Active Runs (`N`):** Count of `RUNNING` + `WAITING_OWNER` executions in the active session; clicking navigates to **Activity & Outcomes** filtered to active runs.
   - **Pending Questions (`M`):** Count of open `interaction.pending` items; clicking toggles the non-modal **Pending Interactions Drawer** (`PendingInteractionQueue`) without modal blocking (`Alert.showAndWait()` is strictly forbidden) and without stealing keyboard focus when new `interaction.requested` events arrive.

### 2.2 Startup, Core Attachment, Incompatible-Core Handling & Shutdown

On dashboard launch, a background non-FX startup task executes the attachment sequence against `%LOCALAPPDATA%\escorIA` (Windows; OS user app-data location elsewhere), strictly preserving [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md):

1. **Read endpoint descriptor (`core.json`):** Contains `protocolVersion`, `host` (`127.0.0.1`), `port`, `sessionId`, and `secret`. Presence of `core.json` is not proof the process is alive.
2. **Probe live core (`hello`):** If `core.json` exists, attempt loopback TCP connection and send `hello(protocolVersion, secret)`:
   - **Compatible core answers (`ok: true`):** Attach to `sessionId`, hydrate `operation.list(includeUnavailable: true)`, `execution.list`, `interaction.pending`, and `routine.list` concurrently, and enter **Welcome** (`CONNECTED`). If ongoing, waiting, or recently completed/failed runs exist from while detached, surface a concise Attention banner on Welcome.
   - **Handshake rejected (`INCOMPATIBLE_PROTOCOL`):** Transition shell to the non-modal **Attachment Error** state (allowing read-only inspection of local `dashboard-ui.json`, `routines/<id>/`, and logs). Display exact protocol mismatch and endpoint details, offer **Retry Attach**, and instruct the owner to stop the existing core and restart using compatible launchers. **Never** launch a second core or terminate the live process automatically (and never inspect or kill processes by stored PID).
3. **No live endpoint answers (`ConnectException` / absent `core.json`):**
   - Check the per-user instance lock (`core.lock`):
     - If `core.lock` is free, spawn the packaged core launcher (`escoria-core.exe` / equivalent) as an **independent detached OS process** (`ProcessBuilder`, not a child tied to the dashboard window), wait for `core.json` to be written atomically, and connect via `hello`.
     - If `core.lock` is already held by another starting core, wait briefly for `core.json` to appear and retry `hello`; if attachment still fails, report the attachment problem and offer **Retry Attach** rather than launching a second core instance.
4. **Dashboard close vs. Core shutdown:**
   - **Closing the dashboard window** (`Stage.setOnCloseRequest` / `Application.stop()`) cancels only client-side FX tasks, closes the TCP socket, and exits the dashboard JVM. Resident core executions, pending `interactionId` handles, and retained data remain completely untouched.
   - **Explicit Core Shutdown** (from Shell strip or **Configuration → Settings**): sends `core.shutdown({ "confirmInterruptActive": false })`. If the core rejects with `ACTIVE_WORK_PRESENT` (reporting active execution and pending interaction counts), the dashboard prompts the owner for explicit confirmation that active runs and pending questions will be lost (and marked `INTERRUPTED` in logs on next startup), then sends `core.shutdown({ "confirmInterruptActive": true })` upon confirmation.

### 2.3 Welcome View

The **Welcome View** keeps everyday operation accessible without developer-IDE clutter and strictly separates two distinct concepts:

- **Welcome Pinned Callables** (`pinnedOperationIds` in local `dashboard-ui.json`): Owner-chosen quick-launch shortcuts to any built-in Operation or loaded Routine. For `NoInput` callables (e.g., `computer.apps.discover`, `computer.processes.list`, `computer.clipboard.read`), each card offers a one-click **Run** button with inline progress/result preview and **Inspect in Activity** link; for parameterized callables, clicking **Open & Run** opens **Functionality** pre-targeted to that `operationId`.
- **Family Implementation Preferences** (core-owned `preferences.json` via `preferences.get`/`preferences.set`): Controls which implementation `OperationLookup.preferred(Family.class)` resolves across the 10 concrete family interfaces. Welcome surfaces a warning badge only when an actively used family has `AMBIGUOUS_NO_PREFERENCE` or `PREFERRED_UNAVAILABLE`, linking to **Configuration → Settings & Family Preferences**.

Alongside **Pinned Callables**, Welcome renders:

1. **Attention & Activity Snapshot:** Top-priority `PendingInteractionQueue` items (if `M > 0`), active/recent `ExecutionActivityList` slice (latest runs across live, detached, and other-client calls), and unapplied/errored Routine alerts from `routine.list` (e.g., *"2 Routines have unapplied edits or compile errors"*).
2. **Availability Summary:** Live counts derived directly from `operation.list(includeUnavailable: true)` and `routine.list` (available built-ins, unavailable optional built-ins with reasons, and loaded vs. uncompiled Routines), with direct links to **Functionality**, **Activity**, **Playground**, and **Configuration**.

---

## 3. Frontend Engineering & Modular Component Architecture (JavaFX 25)

### 3.1 Three-Layer Architectural Separation

To keep presentation components replaceable for Stage 2 visual refinement and allow future companion surfaces to reuse the IPC/session client without pulling Stage 1 UI code:

1. **Layer 1 — Zero-JavaFX Core Client & Session Layer (`escoria.client`):**
   - **Hard rule:** Zero `javafx.*` imports.
   - Manages loopback TCP sockets, UTF-8 NDJSON framing (`4,194,304`-byte max line frame), dedicated virtual/platform socket reader thread (`BufferedReader.readLine()`), single serialized writer thread draining a bounded `BlockingQueue<String>`, `ConcurrentHashMap<String, CompletableFuture<IpcResponse>>` request correlation, reconnect hydration, and immutable Java snapshot/DTO types (`CoreSessionInfo`, `OperationDescriptor`, `FamilyDescriptor`, `TypeDescriptor`, `RoutineSummary`, `RoutineDetail`, `RoutineDiagnostic`, `ExecutionSummary`, `CallObservation`, `ObservedValue`, `PendingInteraction`).
   - Uses either the minimal zero-dependency RFC-8259 JSON parser/serializer proven in `#19 core-ipc` or the application's selected JPMS-compatible JSON library behind the `escoria.client` boundary.
2. **Layer 2 — Coalescing FX Thread State Adapter:**
   - Bridges off-FX-thread client callbacks and advisory events onto the JavaFX Application Thread without starving paint/input pulses.
   - Uses a `ConcurrentLinkedQueue` + `AtomicBoolean scheduled` dirty-drain window (`60–75 ms`, verified in `CP-2` achieving `150.00x` coalescing and `5.88 ms` total FX apply time across a 600-update burst) so multiple `execution.changed`, `interaction.requested`, or `operation.list.changed` events collapse into a single `Platform.runLater` batch updating JavaFX `ObservableList`s and `Property` bindings.
   - Enforces **at most one in-flight `execution.inspect`** request per `executionId` (coalescing repeated refreshes triggered by `execution.changed`).
3. **Layer 3 — Self-Contained, Navigation-Agnostic `Region` Components:**
   - Programmatic Java `Region` composites (`BorderPane`/`VBox`/`GridPane` subclasses or controllers exposing `Region getRoot()`) with constructor dependency injection of typed view-models and action callbacks (`Consumer<...>`, `Function<..., CompletableFuture<...>>`).
   - **Forbidden:** Static global singletons, direct back-references to the top-level window/shell, `javafx.fxml` reflection overhead for dynamic forms, and `ControlsFX` (`--add-opens` skin fragility).

### 3.2 Dashboard-Local UI State (`dashboard-ui.json`)

The dashboard owns a minimal per-user UI preferences file at `%LOCALAPPDATA%\escorIA\dashboard-ui.json` (or OS user app-data equivalent), cleanly separated from core-owned configuration (`preferences.json`, per-implementation settings JSON files, `computer-applications.json`, `stopwords/`, `routines/`):

```json
{
  "schemaVersion": 1,
  "pinnedOperationIds": ["files.discover", "computer.apps.discover"],
  "windowBounds": { "x": 120.0, "y": 80.0, "width": 1280.0, "height": 820.0, "maximized": false }
}
```

- `pinnedOperationIds` (`List<String>`): Ordered list of **Welcome Pinned Callables**. If a pinned `routineId` is later uncompiled, replaced, or absent from `operation.list`, the card surfaces an explicit `"Unavailable"` state with an unpin button rather than silently vanishing.
- `windowBounds` (optional): Restored only when intersecting an active `Screen.getScreens()` visual bounds; falls back to centered `1280×820` on single-screen/disconnected-monitor changes.

### 3.3 Reusable Presentation Component Contracts

| Component | JavaFX Base & Key Controls | Contract & Engineering Invariants |
|---|---|---|
| **`ValueEditor<T>`** | Composite `Region` (`GridPane`/`VBox` inside one outer `ScrollPane`) | Recursively constructed from `TypeDescriptor.kind` (`NO_INPUT`, `RECORD`, `LIST`, `MAP`, `OPTIONAL`, `ENUM`, `STRING`, `PATH`, `URI`, `BIG_DECIMAL_STRING`, `INSTANT`, `DURATION`, `BOOLEAN`, `INT`, `LONG`, `DOUBLE`, `FLOAT_ARRAY`, `BYTES_BASE64`, `RASTER`, `OPAQUE`).<br>• **`BIG_DECIMAL_STRING`:** `TextField` + `TextFormatter<BigDecimal>` separating raw typing buffer from committed typed `valueProperty()` (intermediate `"12."` stays editable with `valid == false` without corrupting committed model value, verified in `CP-3`).<br>• **`OPTIONAL` (incl. `Optional<T>`, `OptionalInt`, `OptionalLong`):** `CheckBox` presence toggle bound to child `ValueEditor<?>` disable state, distinguishing absent `null` from present `""` or `0`.<br>• **`PATH`:** Editable `TextField` + `Browse...` (`FileChooser` / `DirectoryChooser` per `pathRole` `OPEN_FILE` \| `SAVE_FILE` \| `DIRECTORY`) + syntax/absoluteness check.<br>• **`ENUM`:** `ComboBox<String>` strictly populated from `enumConstants`.<br>• **`LIST` / `MAP`:** Expandable `VBox` item rows inside the single outer `ScrollPane` (no nested `ScrollPane`s) with Add/Remove/Reorder, bulk paste lines for `List<String>`/`List<BigDecimal>`, and inline duplicate-key rejection on `Map`.<br>• **`BYTES_BASE64`:** `"Load from local file..."` button + RFC-4648 Base64 `TextArea`.<br>• **`RASTER` / `OPAQUE`:** Renders read-only explanatory `Label` (`UNSUPPORTED` direct JSON input) when `directInputMode == "UNSUPPORTED"`. |
| **`OperationInvocationPane`** | `VBox` / `BorderPane` hosting header, selector, `ValueEditor<T>`, Raw JSON tab, outcome preview | • **Header:** `displayName`, `operationId`, `kind` (`Built-in` \| `Routine`), `domain`, `familySimpleName`, and `warnings[]` badges (`hasSideEffects`, E5 512-token cap, Qwen caveats, regex backtracking, `owner.ask` interactive pause).<br>• **Target Selector:** When opened via a family, offers **Use Family Preference** (live `resolutionStatus` preview) vs **Override with Explicit Implementation**; disables unavailable options with `availability.reason`.<br>• **Input Modes:** Synchronized **Structured Form** (`ValueEditor<T>`) ↔ **Raw JSON** (`TextArea`), plus **"Load JSON from file..."** and **"Bind from recent `EXACT` output..."** (filtered to matching `javaType`, disabled whenever `partial == true`).<br>• **Run & Outcome:** Invokes `operation.invoke`, maps `error.fieldPath` back to exact `ValueEditor` row on validation failure, tracks live status via `execution.changed`, and renders compact `TypedValueView` outcome + **"Copy / Save Observed JSON"** (enabled only when `partial == false`, while noting full large-output persistence uses explicit Routine file writes), **"Open in Activity"**, **"Compare in Playground"**, and **"Pin to Welcome"**. |
| **`ExecutionActivityList`** | `TableView<ExecutionSummary>` (`setFixedCellSize(28.0)`, `CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN`) | Columns: Status (`RUNNING`, `WAITING_OWNER`, `COMPLETED`, `FAILED`, `INTERRUPTED`), Display Name / `rootOperationId` (`rootImplementationId`), Origin (`This Window` vs `Detached / Other client` derived from local `Set<ExecutionKey>`), Started, Duration (`elapsedNanos`), Calls / Effects (`observedCallCount` / `effectCount`). Filters: `sessionScope` (`CURRENT` \| `ALL`), status checkboxes, substring filter, `<unbound-thread>` toggle. |
| **`ExecutionCallInspector`** | Composite `SplitPane` (`CallObservationTreeView` + `CallDetailInspectorPane`) | • **`CallObservationTreeView`:** `TreeTableView<CallObservation>` (`setFixedCellSize(28.0)`, `CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN`, verified at 1,230 nodes in `CP-2`). Single-line clamped cell previews (`setText(null)`/`setGraphic(null)` when `empty == true`). Reconstructs hierarchy via `parentCallId`; renders `<unbound-thread>` items as independent top-level nodes tagged `[Unbound Thread: <threadName>]` with zero fabricated parent edges; renders missing-parent gaps (during paged load) under an explicit synthetic missing-parent node.<br>• **`CallDetailInspectorPane`:** Four strictly separated visual facets: *(1) Entry Input & Exit Outcome* (`TypedValueView` with bounded initial text preview e.g. `4,096` UTF-16 chars + `"Expand preview"` / `"Copy"` for `EXACT` values, `Absent / Empty` badge vs `THROWN` exception card), *(2) Reported Effects* (`reportEffect` strings scoped strictly to `callId`, plus non-attributed `"Descendant calls reported K effects"` jump link), *(3) Explicit Routine Logs* (JUL `timestamp`, `level`, `loggerName`, `message`), and *(4) Call Identity & Timing* (`sessionId`, `executionId`, `callId`, `parentCallId`, `threadName`, `operationId` vs `implementationId`, `resolutionKind`, `startedAt`, `endedAt`, formatted duration + exact `elapsedNanos` tooltip) + inline **`PendingInteractionCard`** when waiting. |
| **`TypedValueView` & `OutcomeRenderer`s** | Public `Region` delegating to strategy registry keyed by `TypeDescriptor.javaType` | Always provides **Structured/Visual** tab + **Raw JSON** tab + non-dismissible **`PARTIAL` warning banner** whenever `ObservedValue.partial == true` (`TRUNCATED_TEXT`, `TRUNCATED_BYTES`, `PARTIAL_IMAGE_PREVIEW`, `BOUNDED_COLLECTION`, `TEXTUAL_SUMMARY`). Pluggable renderers:<br>• **`ImageOverlayPane`:** Decodes PNG Base64 bytes natively via `javafx.scene.image.Image(ByteArrayInputStream)` (zero `java.awt`/`javax.swing`/`javafx.swing` source imports in dashboard code); wraps `ImageView(preserveRatio=true)` + transparent `Canvas`/`Group` inside `StackPane`; computes viewport transform strictly from `imageView.getBoundsInParent()` to stay pixel-exact (`< 1e-6 px`, verified in `CP-3`) across `snapToPixel` rounding and window resizes; renders `OcrWord` boxes + nullable `confidence` (`"N/A"` if null).<br>• **`DiffComparisonView`:** Two display modes: *(1)* for `TextEdits`, renders the actual `LineEdit` 0-based half-open ranges returned by `text.line-edits.myers` directly against `entryInput.before`/`after` (never re-computing a second diff); *(2)* for ad-hoc Playground JSON/text comparisons and Routine source diffs, uses a self-contained ~80-line pure-Java Myers/LCS line-diff utility inside the dashboard module (zero `java-diff-utils` automatic-module `jlink` friction, zero IPC round-trips) rendering virtualized `ListView<DiffRow>` or `TextFlow`.<br>• **`MetricChartView`:** `BarChart` with `chart.setAnimated(false)` and reused `XYChart.Series`/`Data` instances for `RetrievedResult`, `RankedResult`, and Playground latency charts.<br>• **Domain-typed renderers:** UTF-16 surrogate-safe `TextSpan` highlighter and `TextRange` highlighter (rendering zero-length `[i, i)` matches as an explicit caret marker) for `EvidenceResult`, `SummaryResult`, `Judgment`; `AllocationResult` destination utilization bars (`NODE_LIMIT`/`TIME_LIMIT` labeled `"Search stopped at budget — NOT proven infeasible"`); `Transcript` proportional time-axis strip + `SpeechWord` table; `ProgramResult` dual `stdout`/`stderr` panes + completion/truncation/decoding chips; plus **generic recursive fallback renderer** for any custom Routine record, list, map, or scalar. |
| **`PendingInteractionCard` & `PendingInteractionQueue`** | `VBox` / `ListView` of non-blocking cards | Displays `interactionId`, `executionId`, `rootOperationId`, `callId`, `requestedAt`, `prompt`, `"Inspect originating call"` link, single-line/expandable `TextField`/`TextArea` accepting any `String` including `""` (never blocking empty string for `owner.ask`/`owner.choose`), and **Submit**. Only the submitting card disables its button; invalid reply preserves draft text and renders `error.message`; `ALREADY_RESOLVED`/`UNKNOWN_INTERACTION` offers `"Copy draft & dismiss"`. |
| **`RoutineBodyEditor`** | Interface wrapping `CodeArea` (primary) or `TextArea` (fallback) + `GeneratedWrapperPreview` + `DiagnosticListPane` | • **Primary (`CodeArea` via `jfx.incubator.richtext:25.0.5`):** `setLineNumbersEnabled(true)`, `setHighlightCurrentParagraph(true)`, Java `SyntaxDecorator` (`RichParagraph.Builder.addHighlight(start, length)` / `addWavyUnderline(start, length)`—verified `(start, length)` signature in `CP-1`), `rightDecorator` error gutter, `codeArea.select(TextPos.ofLeading(line - 1, col - 1))`.<br>• **Fallback (`TextArea`):** Drop-in adapter behind the exact `RoutineBodyEditor` interface (`setBody`, `getBody`, `setDiagnostics`, `jumpToDiagnostic`, `caretPositionProperty`) if future OpenJFX upgrades alter incubating `jfx.incubator.richtext` APIs.<br>• **`GeneratedWrapperPreview`:** Collapsible read-only viewer displaying core-returned `generatedSourcePreview.source` with generated vs. body line mapping.<br>• **`DiagnosticListPane`:** Sorted (`BODY` first, then `GENERATED_WRAPPER` / `LOAD_VALIDATION`) clickable diagnostic rows; marks markers as stale when `unsavedEditorChanges == true`. |

### 3.4 CSS-First Visual Boundary & JPMS / `jlink` / `jpackage` Packaging

- **CSS-first styling:** All components assign semantic style classes (`getStyleClass().add(...)`) and `PseudoClass` states (`active`, `stale`, `error`, `pending`, `partial`, `unbound`) while keeping colors, typography, spacing, and borders in external `.css` stylesheets. Hardcoded `node.setStyle(...)` is prohibited except for inherently data-driven span highlight colors.
- **JPMS & `jlink` / `jpackage` module requirements:**
  - The dashboard module's own Java source code and `module-info` have **zero** direct imports or `requires` on `java.desktop`, `javafx.swing`, automatic modules (`io.github.java-diff-utils`, `org.fxmisc.richtext`), or `--add-opens` hacks (`ControlsFX`), decoding PNG observation bytes natively through `javafx.scene.image.Image`.
  - In OpenJFX 25, `javafx.graphics` itself declares `requires java.desktop`, `java.xml`, and `jdk.unsupported` (transitively pulling `java.datatransfer` and `java.prefs`). Consequently, `java.desktop` **is linked transitively inside the dashboard's `jlink` runtime image** alongside `java.base,javafx.controls,jfx.incubator.richtext,jfx.incubator.input` (`56.27 MB` verified in `CP-1`, `+0.27 MB` delta over the `56.00 MB` `javafx.controls` baseline), while `javafx.swing` is not required.
  - As verified in `CP-1`, `maven-dependency-plugin` resolves both empty platform-neutral OpenJFX POM-wrapper JARs (`javafx-*-25.0.5.jar`) and populated OS classifier JARs (`*-win.jar`); the `jlink` build step filters `--module-path` to platform classifier JARs (`*-win.jar` on Windows).
  - The **resident core** `jlink`/`jpackage` runtime image retains `java.compiler` and `jdk.compiler` (`69.77 MB` combined runnable proof baseline in `CP-1`, no external JDK required on owner machines) alongside `java.desktop` (for core-side AWT `Robot`, `Desktop`, `Clipboard`, `ImageIO`) and optional native backend libraries.

---

## 4. Workspace Workflows & Concrete IPC/Data Contracts

All methods below use the UTF-8 NDJSON `request` (`{kind, id, method, params}`), `response` (`{kind, id, ok, result | error}`), and advisory `event` (`{kind, name, data}`) envelopes owned by [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md).

### 4.1 Operation Discovery, Family Resolution & Invocation

1. **Discovery (`operation.list`):**
   - **Request:** `{"includeUnavailable": true}` (dashboard requests unavailable optional built-ins so owners see *why* E5/Qwen/Tesseract/Vosk/policies are inactive; default `false` returns only invocable callables; uncompiled/failed Routines never appear in `operation.list`).
   - **Response (`result`):**
     - `operations[]`: `{ operationId, kind ("BUILTIN"|"ROUTINE"), displayName, description, domain ("files-documents"|"computer-interaction"|"semantic-selection"|"text-transformation"|"learning-structural"|"recognition"|"routines"), familyInterface (FQCN|null), familySimpleName (string|null), isPreferredForFamily (boolean), availability: { status ("AVAILABLE"|"DISABLED"|"UNCONFIGURED"|"MISSING_ARTIFACT"|"INVALID_CONFIG"|"UNSUPPORTED_OS"), invocable (boolean), reason (string|null), supportedLanguages (string[]|null) }, hasSideEffects (boolean), warnings (string[]), inputType (TypeDescriptor), outputType (TypeDescriptor), directInputMode ("SAME_AS_INPUT"|"EXPLICIT_DIRECT"|"NO_INPUT"|"UNSUPPORTED"), directInputType (TypeDescriptor|null), directInputDefaults (JSON|null) }`.
     - `families[]`: `{ familyInterface, simpleName, description, inputType, outputType, preferredOperationId (string|null), resolutionStatus ("RESOLVED_PREFERENCE"|"SOLE_AVAILABLE"|"AMBIGUOUS_NO_PREFERENCE"|"PREFERRED_UNAVAILABLE"|"NO_AVAILABLE_IMPLEMENTATIONS"), resolvedTargetId (string|null), implementations: [{ operationId, kind, available, unavailableReason }] }`.
     - `TypeDescriptor`: `{ kind ("NO_INPUT"|"RECORD"|"LIST"|"MAP"|"OPTIONAL"|"ENUM"|"STRING"|"PATH"|"URI"|"BIG_DECIMAL_STRING"|"INSTANT"|"DURATION"|"BOOLEAN"|"INT"|"LONG"|"DOUBLE"|"FLOAT_ARRAY"|"BYTES_BASE64"|"RASTER"|"OPAQUE"), javaType, nullable, nonBlank, min, max, multiline, pathRole, components ([{name, type, nullable}]), elementType, keyType, valueType, enumConstants }`. Preserves `java.lang.reflect.ParameterizedType` (e.g., `PreparedCandidate<DenseText>`).
2. **Invocation (`operation.invoke`):**
   - **Explicit target:** `{"operationId": "<id>", "arguments": {"input": <JSON>}}`.
   - **Family preference target:** `{"familyInterface": "<FQCN>", "usePreferred": true, "arguments": {"input": <JSON>}}` (mutually exclusive with `operationId`; supplying both or neither returns `INVALID_REQUEST`). Resolving `preferred(Family.class)` in the core at invocation start eliminates TOCTOU races if preferences or Routines changed.
   - **Response (`result`):** `{"executionId": "<id>", "resolvedOperationId": "<concrete-id>"}` returned immediately before call completion.
   - **Pre-invocation errors (`ok: false`):** `{ code ("INVALID_REQUEST"|"VALIDATION_ERROR"|"UNKNOWN_OPERATION"|"UNAVAILABLE_OPERATION"|"AMBIGUOUS_FAMILY_PREFERENCE"|"PREFERRED_UNAVAILABLE"|"UNSUPPORTED_DIRECT_INPUT"), message, fieldPath (string|null, e.g., "arguments.input.maxPixels") }`. Form keeps all user inputs intact and focuses the offending `ValueEditor` field.
   - **Live catalog invalidation:** Advisory event `operation.list.changed` (`{sessionId, reason, affectedOperationIds}`) triggers a debounced `operation.list(includeUnavailable: true)` refresh.

### 4.2 Activity, Nested Observation Inspection & Retained Result Reuse

1. **Execution Listing (`execution.list`):**
   - **Params:** `{"sessionScope": "CURRENT"|"ALL", "statuses": ["RUNNING",...]|null, "rootOperationId": string|null, "includeUnbound": true, "limit": 100, "cursor": string|null}`.
   - **Result:** `{"currentSessionId": string, "executions": [ExecutionSummary...], "nextCursor": string|null, "hasMore": boolean}`.
   - **`ExecutionSummary`:** `{sessionId, executionId, rootOperationId, rootImplementationId (nullable), displayName, unboundThreadBucket (boolean), status ("RUNNING"|"WAITING_OWNER"|"COMPLETED"|"FAILED"|"INTERRUPTED"), startedAt, endedAt (nullable), elapsedNanos (Long|null), observedCallCount, effectCount, pendingInteractionIds (string[]), failureSummary (nullable)}`.
   - **Semantics:** `executionId` is globally unique across core restarts (`<sessionId>-<seq>` or UUID). Prior-session log entries lacking a root exit record are classified strictly as `INTERRUPTED` (never resumed or answerable). Calls on owner-spawned `new Thread(...)` without propagated context appear under the `<unbound-thread>` bucket (`unboundThreadBucket: true`).
2. **Nested Observation Inspection (`execution.inspect`):**
   - **Params:** `{"executionId": string, "sessionId": string|null, "offset": 0, "limit": 200, "callId": string|null}`.
   - **Result:** `{"execution": ExecutionSummary, "observations": [CallObservation...], "totalCalls": int, "offset": int, "hasMore": boolean}`.
   - **`CallObservation`:** `{sessionId, executionId, callId, parentCallId (nullable), operationId, familyInterface (nullable), implementationId (nullable), resolutionKind ("DIRECT"|"FAMILY_REQUIRE"|"FAMILY_PREFERRED"|"STANDALONE_REQUIRE"|"UNREGISTERED"), threadName, unboundThread (boolean), entryInput (ObservedValue), exitOutcome: {state ("IN_PROGRESS"|"RETURNED"|"THROWN"), output (ObservedValue|null), exceptionClass (nullable), message (nullable), causeSummary (nullable)}, startedAt, endedAt (nullable), elapsedNanos (Long|null), effects: [{timestamp, description}], logs: [{timestamp, level, loggerName, message}]}`.
3. **Canonical `ObservedValue` & Fixed Stage 1 Observation Bounds:**
   - **Schema:** `{ javaType, valueKind ("JSON_NATIVE"|"TEXT"|"BYTES"|"RASTER"|"COLLECTION"|"OPAQUE"), representation ("EXACT"|"TRUNCATED_TEXT"|"TRUNCATED_BYTES"|"PARTIAL_IMAGE_PREVIEW"|"BOUNDED_COLLECTION"|"TEXTUAL_SUMMARY"), partial (boolean, invariant: partial == (representation != "EXACT")), value, metadata: { omittedReason, imageType, actualWidth, actualHeight, previewWidth, previewHeight, actualLength, shownLength, actualCount, shownCount } }`.
   - **Stage 1 IPC bounds (live in-process Java objects remain unclipped):**
     - Max NDJSON IPC line frame: `4,194,304` bytes (`4 MiB`).
     - Max inline `String`: `32,768` UTF-16 chars (`TRUNCATED_TEXT`).
     - Max inline `byte[]`: `65,536` bytes (`TRUNCATED_BYTES`).
     - Max inline object collection (`List`/`Map`): `200` elements (`BOUNDED_COLLECTION`); primitive numeric arrays (`float[]`): `4,096` elements (`BOUNDED_COLLECTION`, so 384-dimensional `DenseText` vectors remain `EXACT`).
     - Max inline PNG for `BufferedImage` / `PageImage.image`: `524,288` bytes (`512 KiB`) lossless; if exceeded, downscale max edge to `<= 1024 px` PNG within `512 KiB` (`PARTIAL_IMAGE_PREVIEW`, `partial: true`), or `TEXTUAL_SUMMARY` (`value: null`) if still over budget.
   - **Re-run & Reuse Safety Rule:** Whenever `entryInput.partial == true`, `"Re-run / Tweak in Playground"` is disabled with an explicit explanation; whenever `exitOutcome.output.partial == true`, `"Bind from recent EXACT output..."` in `ValueEditor<T>` and client-side JSON saving are disabled, explaining that persisting full large outputs across executions requires an explicit Routine file write (e.g., `files.write-text`, `files.write-bytes`, or `ImageIO.write`).
4. **Advisory Event:** `execution.changed` (`{sessionId, executionId, status, observedCallCount, effectCount, updatedAt}`) invalidates the coalesced FX state adapter, which updates `ExecutionActivityList` and refreshes `execution.inspect` only for actively open or Playground-pinned runs.

### 4.3 Non-Blocking Owner Interactions (`owner.ask` / `owner.choose`)

1. **Core Correlation Contract:** Only `owner.ask` (`OwnerQuestion -> String`) holds the core `requestOwner(prompt, String.class)` bridge. `owner.choose` (`OwnerChoiceRequest -> OwnerChoice`) is a built-in `Routine` calling `owner.ask` via `operations().require(...)` with numbered `1..n` / `0` alternatives. Consequently, every pending IPC interaction carries `answerType = "java.lang.String"` and points to the `owner.ask` `callId` (whose `parentCallId` links to `owner.choose` and outer Routines).
2. **Hydration & Advisory Events:**
   - Reconnect calls `interaction.pending({})` → `{ interactions: [{ interactionId, executionId, callId, rootOperationId, prompt, answerType, requestedAt }] }`.
   - While attached, `interaction.requested` adds the card to `PendingInteractionQueue` and raises a non-stealing toast/banner (`Questions (M)` increments).
   - `interaction.resolved` (`{sessionId, interactionId, executionId, resolution: "ANSWERED"|"INTERRUPTED"}`) removes the resolved card (covering multi-client replies).
3. **Submission (`interaction.reply`):**
   - **Params:** `{"interactionId": string, "answer": "<string>"}`. Empty string `""` is explicitly valid and never blocked by the UI (`owner.choose` treats `""` and `"0"` as `OptionalInt.empty()`).
   - **Error handling:** Validation errors (`INVALID_ANSWER`) re-enable the card with draft preserved; stale errors (`ALREADY_RESOLVED` / `UNKNOWN_INTERACTION`) display a non-destructive `"Copy draft & dismiss"` banner and refresh `interaction.pending` + `execution.list`.

### 4.4 Experimentation & Side-by-Side Comparison in Playground

The Playground has **no** separate execution engine or datastore; every slot executes an ordinary `operation.invoke` and renders via shared `TypedValueView` + `ExecutionCallInspector` components:

1. **Three Experimentation Axes:**
   - **Axis 1 (Compare Implementations):** Select a family (e.g., `ChooseText`, `SummarizeText`, `ClassifyExamples`) or semantically related group (`compare.*`, `judge.*`, `estimate.*`, `match.*`), enter shared `ValueEditor<T>` input once (or per-slot overrides where contracts differ, such as `PatternExtractionRequest` vs `EvidenceRequest`), and invoke 2+ implementations into `Slot A..N`.
   - **Axis 2 (Compare Arguments):** Clone `Slot A` input into `Slot B`, modify arguments (`dpi`, `maxNodes`, `OcrLayout`, `focus`), and invoke side-by-side.
   - **Axis 3 (Compare Routine Revisions):** Pin an earlier execution `e1` of `routineId` (if `entryInput.partial == false`), edit and reload the revised Routine (`routine.reload` or core restart), and re-run `e1`'s exact input into `Slot B`.
2. **Comparison Views & Strict Contract Safeguards:**
   - **Summary strip:** `executionId`, `operationId` / `implementationId`, `status` (failures render side-by-side without crashing comparison), `elapsedNanos` delta vs `Slot A`, `observedCallCount`, `effectCount`.
   - **Type-Matched Outcome Comparison & Safeguards:**
     - `RankedResult` / `RetrievedResult` / `Score`: Rank-alignment bump table (`Rank Δ`, top-k overlap). **Safeguard:** Compute numeric `Score Δ` **only** when `score.measure` strings are identical; never label `Score.value` as probability.
     - `TextSpan` / `EvidenceResult` / `SummaryResult` / `TextRange`: Dual-lane highlight on shared `sourceId` text (`Slot A only`, `Slot B only`, `Overlap`) using surrogate-safe UTF-16 `[start, end)` indices (rendering zero-length `TextRange` matches `[i, i)` as caret markers). **Safeguard:** Label `text.summarize.qwen` `"Abstractive output — no verbatim source excerpts"` when `excerpts` is empty.
     - `TextEdits`: Renders the actual `LineEdit` 0-based half-open ranges (`startInclusive..endExclusive`) directly against `entryInput.before`/`after` (never re-computing a second diff).
     - `OcrResult`: Synchronized `ImageOverlayPane` boxes + line diff of `OcrResult.text`. **Safeguard:** Render `"N/A"` for null `confidence`; treat `OcrWord.text` as an engine token, not a substring offset into `OcrResult.text`.
     - `Transcript`: Stacked proportional time-axis `SpeechWord` strips + transcript comparison.
     - `AllocationResult`: Stacked destination utilization bars (`usedDemand / capacity`). **Safeguard:** `NODE_LIMIT` and `TIME_LIMIT` must explicitly display `"Search stopped at budget — NOT proven infeasible"`.
     - `Estimate` / `MeanState`: Exact verbatim decimal strings + exact `BigDecimal.subtract()` delta (`Slot B - Slot A`). **Safeguard:** Never convert `BigDecimal` to IEEE-754 `double`.
     - `ProgramResult`: Side-by-side `stdout`/`stderr` line diffs + completion/truncation/decoding badges. **Safeguard:** Note `"Stream ordering between stdout and stderr is not guaranteed"`.
     - **Any other type / custom Routine record:** Synchronized Raw JSON side-by-side line diff (`DiffComparisonView`) + field-aligned structured tree + synchronized `ExecutionCallInspector` drill-down (including comparing nested calls inside two Routines).
   - **Carry Forward:** One-click **Set as Family Preference** (`preferences.set`) or **Pin to Welcome** (`dashboard-ui.json`).

### 4.5 Configuration, Preferences, Operational Files & On-Demand System Info

The **Configuration & Information** view exposes escorIA's distinct configuration, operational-file, and runtime categories according to their nature (`APPLICATION-TECHNICAL.md`, `DRIFT.md`):

| Category | Core IPC Methods | Dashboard Surface & Behavior |
|---|---|---|
| **(a) Core Session & Lifecycle** | `hello`, `core.shutdown`, `routine.reload` | Displays `sessionId`, `protocolVersion`, `appDataDir`, read-only Stage 1 IPC observation bounds (`4,194,304` B frame / `524,288` B PNG preview cap), and buttons **Reload Saved Routines** (`routine.reload`) and **Stop Core** (`core.shutdown`). |
| **(b) Family Preferences** | `preferences.get`, `preferences.set` | Lists all 10 concrete families, live `resolutionStatus`, eligible built-ins + loaded Routines, and selector (`preferredOperationId` or `null` to clear). `preferences.set` rejects raw generics (`getTypeParameters().length > 0`) and incompatible IDs (`VALIDATION_ERROR`), writes `preferences.json` atomically, and applies to subsequent `preferred()` lookups. |
| **(c) Per-Implementation Settings** | `config.get`, `config.save` | Renders typed `ValueEditor` forms for the **11 per-implementation settings sections** defined in `operations/*.md`: `"choose.ranked.lexical"`, `"choose.ranked.e5"`, `"classify.examples.nearest"`, `"classify.examples.nb"`, `"arithmetic.bigdecimal"`, `"match.weighted"`, `"allocate.feasible.search"`, `"encoder.e5"`, `"generator.qwen"`, `"recognition.ocr.tesseract"`, and `"recognition.speech.vosk"`. Validates fields and saves atomically; saved settings take effect at core startup or reload per the owning Operation design. |
| **(d) Operation Availability & On-Demand System Info** | `operation.list(includeUnavailable: true)`, on-demand `operation.invoke` (`computer.system.observe`, `computer.processes.list`) | Displays the unified 6-state `availability` (`AVAILABLE` \| `DISABLED` \| `UNCONFIGURED` \| `MISSING_ARTIFACT` \| `INVALID_CONFIG` \| `UNSUPPORTED_OS`) and availability reasons from `operation.list`, plus on-demand OS volume/screen/memory/process inspection buttons (never background polling). |
| **(e) Owner-Editable Operational Files & Retained Data** | `appdata.apps.get`/`save`, `appdata.stopwords.list`/`get`/`save`, `routine.*`, `files.*` | • **Configured Apps (`computer-applications.json`):** Table editor (ID, name, executable picker, literal args, optional working dir) surfacing `incompleteEntries` without discarding valid entries; re-read per discovery/launch.<br>• **Extractive Stopwords (`stopwords/<tag>.txt`):** BCP 47 language list + UTF-8 token editor (empty save deletes file).<br>• **Routines (`routines/<id>/`):** Routine Authoring workspace (§4.6).<br>• **Retained Execution Artifacts (`NbModel`, `MeanState`, `SparseText`/`DenseText`, `LabeledText`, images, JUL logs):** Browsed via `files.discover` / `files.properties` / `files.read-text` and reused via `Path`. |
| **(f) Invocation-Time Inputs** | `operation.invoke` | Ephemeral per-call `arguments.input` only; never saved as global app config. |

### 4.6 Java Routine Authoring

1. **Type Catalog & Declaration (`callable.types`):**
   - `callable.types({})` returns `{ "types": [TypeDescriptor...], "families": [...] }` exposing the closed set of public reifiable callable-API types (`NoInput`, `String`, `Path`, `URI`, `byte[]`, `BufferedImage`, and all public Operation records/enums) and the 10 concrete family contracts.
   - Selecting a `familyInterface` automatically locks `inputType` and `outputType` to that family's contract and displays its semantic invariant note. Raw generic interfaces (`getTypeParameters().length > 0`) and raw/parameterized standalone tokens (`List.class`, `Optional.class`) are excluded and rejected. Selecting an in-process-only `inputType` (e.g., `BufferedImage` or `OcrInput`) surfaces a clear notice that direct JSON invocation is `UNSUPPORTED` while Routine-to-Routine invocation via `operations().require(...)` remains valid.
2. **Lifecycle IPC (`routine.list`, `routine.get`, `routine.save`, `routine.reload`):**
   - `routine.list({})` returns all saved Routines (including uncompiled drafts) with `routineId`, `displayName`, `description`, `inputType`, `outputType`, `familyInterface`, `callableDefinition` (nullable `{operationId, inputType, outputType, familyInterface}`), `matchesSavedSource` (`boolean`), `errorCount`, and `updatedAt`.
   - `routine.get({routineId})` returns declaration metadata, verbatim `executeBody`, `callableDefinition` (nullable), `matchesSavedSource` (`boolean`), `generatedSourcePreview` (`source`, `packageName`, `className`, `bodyStartLine`, `bodyEndLine`, `bodyIndentWidth`, `bodyStartCharOffset`), and `diagnostics[]`.
   - `routine.save({routineId (null on create), displayName, description, inputType, outputType, familyInterface, executeBody, compileCheck})`: Atomically writes `routines/<id>/definition.json` and `execute.body` (assigning a stable `routineId` when `routineId == null`). Signature violations return `INVALID_SIGNATURE`; Java body compile errors when `compileCheck: true` return `ok: true` with `diagnostics[]` so broken drafts are never lost. Saving does not change the live callable definition.
   - `routine.reload({})`: Compiles saved Routines in a dedicated generated package separate from `Operation`'s own package (`bodyIndentWidth = 0`, standard Java and callable API imports), loads valid definitions through a fresh child `URLClassLoader` (`parent = appClassLoader`), updates live callable registrations, and emits `operation.list.changed`. Invalid definitions are not made callable and return diagnostics; retaining a prior working definition after an invalid edit is optional per [CALLABLES-TECHNICAL.md](CALLABLES-TECHNICAL.md), and the dashboard displays both states clearly (`callableDefinition == null` vs. `callableDefinition != null && !matchesSavedSource`). Core restart also loads valid saved definitions cleanly.
3. **10-Field `RoutineDiagnostic` Remapping:**
   - Fields: `severity` (`"ERROR"|"WARNING"|"MANDATORY_WARNING"|"NOTE"|"OTHER"`), `scope` (`"BODY"|"GENERATED_WRAPPER"|"LOAD_VALIDATION"`), `code`, `message`, `bodyLine`, `bodyColumn`, `bodyStartOffset`, `bodyEndOffset`, `generatedLine`, `generatedColumn`.
   - When `bodyStartLine <= generatedLine <= bodyEndLine`, `scope = "BODY"` and `RoutineBodyEditor.jumpToDiagnostic` moves caret to `(bodyLine, bodyColumn)` and highlights `[bodyStartOffset, bodyEndOffset)`. Diagnostics outside `[bodyStartLine, bodyEndLine]` (e.g., unclosed `{` hitting `bodyEndLine + 1` or invalid signature header) are classified `GENERATED_WRAPPER` with `bodyLine = null`, preserving exact `generatedLine` and opening `GeneratedWrapperPreview` on click rather than clamping to body line 1 or last body line.

---

## 5. End-to-End Traceability

### 5.1 `STAGE-1.md` Dashboard Capabilities (All 8 Mapped)

| # | `STAGE-1.md` Capability | Dashboard Views & Reusable Components | Concrete Core IPC / Data Path |
|---|---|---|---|
| **1** | Welcome view (preferred functionality & useful info), discover all functionality, consult activity/results/problems, respond to pending interactions | `WelcomeView` (**Welcome Pinned Callables**, compact `ExecutionActivityList`, `PendingInteractionQueue` snapshot, Availability Summary), `FunctionalityView`, `ActivityView`, Shell Strip + Non-Modal Drawer | `dashboard-ui.json`, `operation.list(includeUnavailable: true)`, `routine.list`, `execution.list`, `interaction.pending`, `interaction.reply` |
| **2** | Manage application settings, implementation configurations, preferences, and access/edit retained info by nature & purpose | `ConfigurationView` (4 sub-areas: Settings & Family Prefs, Availability & System Info, Routines, Retained Data & Operational Files) | `hello`, `core.shutdown`, `preferences.get`/`set`, `config.get`/`save`, `operation.list`, `appdata.apps.*`, `appdata.stopwords.*`, `files.discover`/`properties`/`read-text` |
| **3** | Discover & call real built-in Operations (OS functionality + computational contributions) | `FunctionalityView` + `OperationInvocationPane` (`ValueEditor<T>` + Raw JSON + family preference vs. explicit implementation selector) + `TypedValueView` | `operation.list(includeUnavailable: true)`, `operation.invoke`, `execution.inspect` |
| **4** | Write Java `execute` bodies in simple editor with accessible Operation info; save, reopen, edit; run directly & from another Routine; run edited definition after reload/restart | `ConfigurationView → Routines` (`RoutineBodyEditor`, `GeneratedWrapperPreview`, `DiagnosticListPane`, Callable Reference split pane, embedded `OperationInvocationPane` & `ExecutionCallInspector`) | `callable.types`, `operation.list`, `routine.list`/`get`/`save`/`reload`, `operation.invoke` |
| **5** | Inspect all actual Operation inputs/outputs, nested Routine calls, measurements, and Operation-reported effects | `ActivityView` + `ExecutionCallInspector` (`CallObservationTreeView` + 4-facet `CallDetailInspectorPane` + `TypedValueView` with non-dismissible `PARTIAL` banners) | `execution.list`, `execution.inspect` (paginated, `ObservedValue`, `effects`, `logs`, `elapsedNanos`, `<unbound-thread>`) |
| **6** | Start execution that continues with dashboard closed; use a result retained by one execution in a later execution | Window close terminates dashboard JVM only; reconnect hydrates `execution.list` + `interaction.pending`; retained reuse via explicit Routine `Path` writes (`files.write-*` / `ImageIO.write`) + `ValueEditor` Load JSON / `EXACT` recent-output binder | `hello`, `execution.list`, `execution.inspect`, `files.write-*`/`read-*`, `operation.invoke` |
| **7** | Receive and answer an interaction when work needs one; answer reaches originating call while unrelated work continues | Shell `Questions (M)` + non-stealing toast + `PendingInteractionQueue` + inline `PendingInteractionCard` in `CallDetailInspectorPane` | `interaction.requested`, `interaction.pending`, `interaction.reply` (`""`-safe `String`), `interaction.resolved`, `execution.changed` |
| **8** | Playground to experiment, compare executions, and inspect results in straightforward visual/structured representations reusing ordinary capabilities | `PlaygroundView` (multi-slot workspace reusing `OperationInvocationPane`, `ExecutionCallInspector`, `TypedValueView`, `ImageOverlayPane`, `DiffComparisonView`, `MetricChartView`, UTF-16 `TextSpan`, `AllocationResult` bars, `Transcript` strip) | Ordinary `operation.invoke` + `execution.list` + `execution.inspect` (zero separate experiment runtime) |

### 5.2 Complete 62 Built-In Operations Traceability Matrix

All **62 built-in Operations** (`17` across `10` concrete families + `45` standalone; **`49` always-ready baseline** JDK/PDFBox/POI/`java-diff-utils`/JGraphT + **`1` policy-gated JDK baseline** `choose.ranked.lexical` + **`12` optional model/native-backed** across 5 E5, 5 Qwen, and 2 Recognition, where `choose.ranked.e5` is also policy-gated) trace end-to-end as follows:

#### Files & Documents (11 Operations)

| Operation ID | Family / Standalone | Direct Input (`directInputMode` & `ValueEditor<T>`) | Output Type & `TypedValueView` Renderer | Config / Resource / Warning Hooks |
|---|---|---|---|---|
| `files.discover` | Standalone | `SAME_AS_INPUT`: `DiscoverFilesInput(Path root, int maxDepth>=1, int maxEntries>=1)` (`DIRECTORY` chooser) | `DiscoverFilesResult` (`limitReached` warning banner + sortable `FileInfo` table + `FileProblem` table) | Skips symlinks & Windows junctions (`GetFileAttributesW`) |
| `files.properties` | Standalone | `SAME_AS_INPUT`: scalar `Path` (`OPEN_FILE`/`DIRECTORY` chooser) | `FileInfo` (key-value card, `EntryKind` badge, nullable `sizeBytes`, ISO-8601 times) | Quick actions: copy `Path` |
| `files.read-text` | Standalone | `SAME_AS_INPUT`: `ReadTextInput(Path, charset="UTF-8", int maxBytes>0)` | `String` (monospace viewer, UTF-16 count, `TRUNCATED_TEXT` banner if >32,768 chars) | Charset quick-picks |
| `files.read-bytes` | Standalone | `SAME_AS_INPUT`: `ReadBytesInput(Path, int maxBytes>0)` | `byte[]` (byte count, Base64/hex preview, `TRUNCATED_BYTES` banner if >65,536 B) | — |
| `files.write-text` | Standalone | `SAME_AS_INPUT`: `WriteTextInput(Path, multiline String, charset="UTF-8", Collision)` | `Path` (path chip + copy) + separate `reportEffect` in inspector | `hasSideEffects: true` warning |
| `files.write-bytes` | Standalone | `SAME_AS_INPUT`: `WriteBytesInput(Path, byte[] file-load/Base64, Collision)` | `Path` (path chip + copy) + separate `reportEffect` | `hasSideEffects: true` warning |
| `files.copy` | Standalone | `SAME_AS_INPUT`: `TransferFileInput(source Path, destination Path, Collision)` | `Path` (destination chip) + separate `reportEffect` | `hasSideEffects: true` warning |
| `files.move` | Standalone | `SAME_AS_INPUT`: `TransferFileInput(source Path, destination Path, Collision)` | `Path` (destination chip) + separate `reportEffect` | `hasSideEffects: true` warning |
| `documents.text` | Standalone | `SAME_AS_INPUT`: `DocumentTextInput(Path, DocumentFormat, String charset /* nullable */, int maxChars>0)` (cross-field rule: `"UTF-8"` for `PLAIN_TEXT`, `null` locked for `PDF`/`DOCX`) | `DocumentTextResult` (`DocumentPart` page/part navigator + blank-page OCR candidate badge + text pane) | PDFBox 3.x / POI 5.5.1 |
| `documents.render-pdf-page` | Standalone | `SAME_AS_INPUT`: `RenderPdfPageInput(Path, int pageNumber>=1, int dpi, long maxPixels)` (example `dpi=200`, `maxPixels=10_000_000`) | `PageImage` (`SourceRef` + `dpi` + `ImageOverlayPane` zoom/pan + `PARTIAL_IMAGE_PREVIEW` if >512 KiB PNG) | Explicit Routine write for full PNG |
| `text.line-edits.myers` | `IdentifyLineEdits` | `SAME_AS_INPUT`: `TextVersions(List<String> before, List<String> after)` (bulk-paste lines) | `TextEdits` (renders returned `LineEdit` 0-based ranges directly against `entryInput.before`/`after` + `LineEdit` table) | Family preference `IdentifyLineEdits` |

#### Computer & Owner Interaction (13 Operations)

| Operation ID | Family / Standalone | Direct Input (`directInputMode` & `ValueEditor<T>`) | Output Type & `TypedValueView` Renderer | Config / Resource / Warning Hooks |
|---|---|---|---|---|
| `computer.apps.discover` | Standalone | `NO_INPUT`: `NoInput()` (`{}`) | `ApplicationCatalog` (`incompleteSources` warning + searchable table showing `ref.kind`, `ref.identity` for duplicate names + `"Use in Launch"`) | Reads `computer-applications.json` (`appdata.apps.*`, works cross-platform); `windows-shell` Windows-only |
| `computer.apps.launch` | Standalone | `SAME_AS_INPUT`: `ApplicationRef(String kind, String identity)` | `LaunchReceipt(ref, OptionalLong startedPid)` + `reportEffect` | `hasSideEffects: true`; `configured-executable` / `windows-shell` |
| `computer.file.open` | Standalone | `SAME_AS_INPUT`: scalar `Path` (`OPEN_FILE`/`DIRECTORY`) | `DispatchReceipt(target)` + `reportEffect` | `hasSideEffects: true`; AWT `Desktop.open` |
| `computer.uri.open` | Standalone | `SAME_AS_INPUT`: scalar `URI` (scheme validation) | `DispatchReceipt(target)` + `reportEffect` | `hasSideEffects: true`; AWT `Desktop.browse` |
| `computer.program.run` | Standalone | `SAME_AS_INPUT`: `ProgramRequest(Path, List<String>, Optional<Path>, Optional<String>, charset="UTF-8", timeoutMillis=60000, maxBytesPerStream=1048576)` | `ProgramResult` (`pid`, `EXITED`/`TIMED_OUT`, `OptionalInt exitCode`, `processAliveAtReturn`, dual `stdout`/`stderr` panes with `truncated`/`complete`/`decodingReplacement` chips) | `hasSideEffects: true`; `Optional<T>` toggles distinguish `null` vs `""` |
| `computer.clipboard.read` | Standalone | `NO_INPUT`: `NoInput()` (`{}`) | `ClipboardText(Optional<String> text)` (distinct `"Absent"` when `null` vs `"Present (empty string)"` when `""`) | Interactive owner session |
| `computer.clipboard.write` | Standalone | `SAME_AS_INPUT`: scalar `String` (allows `""`) | `ClipboardWriteReceipt(utf16Length)` + `reportEffect` | `hasSideEffects: true` |
| `computer.image.read` | Standalone | `SAME_AS_INPUT`: `ImageRequest(Path, long maxPixels=20000000)` | `BufferedImage` (`ImageOverlayPane` from IPC PNG Base64 + `PARTIAL_IMAGE_PREVIEW` if >512 KiB) | Explicit Routine `ImageIO.write` for full PNG |
| `computer.screen.capture` | Standalone | `SAME_AS_INPUT`: `ScreenRegion(screenIndex, x, y, width, height, long maxPixels=20000000)` | `BufferedImage` (`ImageOverlayPane` + `PARTIAL_IMAGE_PREVIEW` if >512 KiB) | Uses `computer.system.observe` geometry; explicit Routine `ImageIO.write` for full PNG |
| `computer.processes.list` | Standalone | `NO_INPUT`: `NoInput()` (`{}`) | `ProcessSnapshot` (`observedAt` + sortable table of `pid`, `Optional<String> command`, `Optional<Instant> startTime`, `Optional<Duration> totalCpuTime`; `BOUNDED_COLLECTION` if >200) | On-demand in **Config → Availability & System Info** |
| `computer.system.observe` | Standalone | `SAME_AS_INPUT`: `SystemRequest(List<Path> volumes=[], boolean includeScreens=false)` | `SystemObservation` (OS/CPU/memory `OptionalLong` counters + `volumes` table + `screens` table + `Optional<String> screenProblem` banner) | On-demand in **Config → Availability & System Info** |
| `owner.ask` | Standalone | `SAME_AS_INPUT`: `OwnerQuestion(nonblank prompt)` | `String` (raw answer, `""` valid) | Triggers `PendingInteractionCard` (`interaction.pending`/`reply`); warning: pauses calling run while other work continues |
| `owner.choose` | Standalone (`Routine`) | `SAME_AS_INPUT`: `OwnerChoiceRequest(nonblank prompt, nonempty List<String> alternatives)` | `OwnerChoice(OptionalInt selectedIndex)` (cross-refs `alternatives[i]` or `"No selection"`) | Built-in `Routine` calling `owner.ask` (`parentCallId` tree in `CallObservationTreeView`) |

#### Semantic Selection (18 Operations)

| Operation ID | Family / Standalone | Direct Input (`directInputMode` & `ValueEditor<T>`) | Output Type & `TypedValueView` Renderer | Config / Resource / Warning Hooks |
|---|---|---|---|---|
| `compare.exact` | Standalone | `SAME_AS_INPUT`: `TextPair(left, right)` | `Score(measure, value)` (`unicode-exact-v1`, numeric + measure label; never probability) | — |
| `compare.edit` | Standalone | `SAME_AS_INPUT`: `TextPair(left, right)` | `Score(measure, value)` (`normalized-codepoint-edit-v1`) | — |
| `compare.tokens` | Standalone | `SAME_AS_INPUT`: `TextPair(left, right)` | `Score(measure, value)` (`lexical-set-jaccard-v1`) | — |
| `compare.e5` | Standalone | `SAME_AS_INPUT`: `TextPair(left, right)` | `Score(measure, value)` (`e5-qq-cosine:<profile>`) | Optional `encoder.e5`; warning: rejects >512 tokens |
| `represent.lexical` | Standalone | `SAME_AS_INPUT`: `TextInput(text)` | `SparseText` (`profile`, `textSha256`, normalized token chips; `BOUNDED_COLLECTION` if >200 terms) | — |
| `represent.e5` | Standalone | `SAME_AS_INPUT`: `EncodeTextRequest(text, E5Role)` | `DenseText` (`profile`, `textSha256`, `role`, 384-dim `float[]` observed `EXACT` within `4,096`-float bound) | Optional `encoder.e5`; rejects >512 tokens |
| `retrieve.lexical` | `RetrieveText` | `SAME_AS_INPUT`: `RetrievalRequest(query, List<TextCandidate> collection, int limit>=0)` | `RetrievedResult(List<ScoredId>)` (`MetricChartView` bar chart + ranked table + candidate cross-ref; Playground bump table) | Family preference `RetrieveText` |
| `retrieve.e5` | `RetrieveText` | `SAME_AS_INPUT`: `RetrievalRequest(query, List<TextCandidate> collection, int limit>=0)` | `RetrievedResult(List<ScoredId>)` (`MetricChartView` + ranked table) | Family preference `RetrieveText`; optional `encoder.e5` |
| `retrieve.prepared.lexical` | Standalone | `SAME_AS_INPUT`: `SparseRetrievalRequest` (`ParameterizedType` `PreparedCandidate<SparseText>`) | `RetrievedResult(List<ScoredId>)` | Load JSON / `EXACT` `SparseText` binder |
| `retrieve.prepared.e5` | Standalone | `SAME_AS_INPUT`: `DenseRetrievalRequest` (`ParameterizedType` `PreparedCandidate<DenseText>`) | `RetrievedResult(List<ScoredId>)` | **No E5 runtime required** (`AVAILABLE` even when `encoder.e5` disabled); Load JSON / `EXACT` binder |
| `rank.lexical` | `RankText` | `SAME_AS_INPUT`: `SelectionRequest(query, List<TextCandidate>)` | `RankedResult(List<ScoredId>)` (`MetricChartView` + ordered table) | Family preference `RankText` |
| `rank.e5` | `RankText` | `SAME_AS_INPUT`: `SelectionRequest(query, List<TextCandidate>)` | `RankedResult(List<ScoredId>)` (`MetricChartView` + ordered table) | Family preference `RankText`; optional `encoder.e5` |
| `choose.alias` | `ChooseText` | `SAME_AS_INPUT`: `SelectionRequest(query, List<TextCandidate>)` | `ChoiceResult(Optional<String> selectedId)` (resolved ID badge vs `Absent / Empty` + candidate text cross-ref) | Family preference `ChooseText` |
| `choose.ranked.lexical` | `ChooseText` | `SAME_AS_INPUT`: `SelectionRequest(query, List<TextCandidate>)` | `ChoiceResult(Optional<String> selectedId)` | Family preference `ChooseText`; requires `choose.ranked.lexical` policy (`expectedMeasure`, `minimum`, `lead`), else `UNCONFIGURED` |
| `choose.ranked.e5` | `ChooseText` | `SAME_AS_INPUT`: `SelectionRequest(query, List<TextCandidate>)` | `ChoiceResult(Optional<String> selectedId)` | Family preference `ChooseText`; requires `encoder.e5` + `choose.ranked.e5` policy (`expectedMeasure`/profile, `minimum`, `lead`) |
| `choose.criterion.qwen` | Standalone | `SAME_AS_INPUT`: `CriterionChoiceRequest(criterion, List<TextCandidate>)` | `ChoiceResult(Optional<String> selectedId)` | Optional `generator.qwen`; warning: order-sensitive/non-deterministic heuristic + context budget |
| `judge.text-condition` | Standalone | `SAME_AS_INPUT`: `JudgeRequest(evidence, TextCriterion(TextCriterionMode, expression, ignoreCase))` | `Judgment(satisfied, Optional<TextRange>)` (inline UTF-16 highlight `[startInclusive, endExclusive)` on `evidence`, incl. zero-length `[i, i)` caret marker) | Warning: pathological regex runtime caveat |
| `judge.support.qwen` | Standalone | `SAME_AS_INPUT`: `EvidenceClaim(evidence, claim)` | `EvidenceVerdict` (`SUPPORTED` \| `CONTRADICTED` \| `UNDETERMINED` badge) | Optional `generator.qwen`; warning: model assessment only, not truth |

#### Text Transformation (7 Operations)

| Operation ID | Family / Standalone | Direct Input (`directInputMode` & `ValueEditor<T>`) | Output Type & `TypedValueView` Renderer | Config / Resource / Warning Hooks |
|---|---|---|---|---|
| `text.extract.regex` | Standalone | `SAME_AS_INPUT`: `PatternExtractionRequest(List<TextPart>, regex, int captureGroup>=0, int maxMatches>0)` | `EvidenceResult(List<TextSpan>)` (table + UTF-16 surrogate-safe inline highlight on `sources`; dual-lane overlay in Playground) | Warning: pathological regex caveat |
| `text.extract.literal` | `ExtractEvidence` | `SAME_AS_INPUT`: `EvidenceRequest(List<TextPart>, criterion, int maxMatches>0)` | `EvidenceResult(List<TextSpan>)` (table + UTF-16 inline highlight) | Family preference `ExtractEvidence` |
| `text.extract.qwen` | `ExtractEvidence` | `SAME_AS_INPUT`: `EvidenceRequest(List<TextPart>, criterion, int maxMatches>0)` | `EvidenceResult(List<TextSpan>)` (table + UTF-16 inline highlight) | Family preference `ExtractEvidence`; optional `generator.qwen` (context cap, exact quote verified) |
| `text.summarize.extractive` | `SummarizeText` | `SAME_AS_INPUT`: `SummaryRequest(List<TextPart>, focus, languageTag, int maxChars>0)` | `SummaryResult(text, List<TextSpan> excerpts)` (`text` pane + `maxChars` meter + inline excerpt highlights) | Family preference `SummarizeText`; reads `appdata.stopwords.*` |
| `text.summarize.qwen` | `SummarizeText` | `SAME_AS_INPUT`: `SummaryRequest(List<TextPart>, focus, languageTag, int maxChars>0)` | `SummaryResult(text, List<TextSpan> excerpts)` (explicitly labels `"Abstractive output — no verbatim source excerpts"` when `excerpts` empty) | Family preference `SummarizeText`; optional `generator.qwen` |
| `text.reformulate.lines` | Standalone | `SAME_AS_INPUT`: `LineFormatRequest(text, LineForm)` | `ReformulationResult(text)` (monospace/formatted text pane) | — |
| `text.reformulate.qwen` | `ReformulateText` | `SAME_AS_INPUT`: `ReformulationRequest(text, purpose, languageTag, int maxChars>0)` | `ReformulationResult(text)` | Family preference `ReformulateText`; optional `generator.qwen` |

#### Learning & Structural Computation (11 Operations)

| Operation ID | Family / Standalone | Direct Input (`directInputMode` & `ValueEditor<T>`) | Output Type & `TypedValueView` Renderer | Config / Resource / Warning Hooks |
|---|---|---|---|---|
| `classify.examples.nearest` | `ClassifyExamples` | `SAME_AS_INPUT`: `ClassifyExamplesRequest(text, List<LabeledText>)` | `Classification(Optional<String> label)` (label pill vs `Absent / Abstained`) | Family preference `ClassifyExamples` (`AMBIGUOUS_NO_PREFERENCE` until set); `classify.examples.nearest` (`minimum`, `margin`) |
| `classify.examples.nb` | `ClassifyExamples` | `SAME_AS_INPUT`: `ClassifyExamplesRequest(text, List<LabeledText>)` | `Classification(Optional<String> label)` | Family preference `ClassifyExamples`; `classify.examples.nb` (`minLogLead`) |
| `classify.nb.fit` | Standalone | `SAME_AS_INPUT`: `FitNbRequest(List<LabeledText>)` | `NbModel(profile, List<NbLabel>)` (accordion/term-count table + client-side Save JSON when `EXACT`, or explicit Routine `files.write-text`) | — |
| `classify.nb.fitted` | Standalone | `SAME_AS_INPUT`: `ClassifyNbRequest(text, NbModel)` (supports Load JSON / recent `EXACT` `NbModel` binder) | `Classification(Optional<String> label)` | Config `classify.examples.nb` (`minLogLead`) |
| `estimate.mean` | Standalone | `SAME_AS_INPUT`: `Observations(List<BigDecimal>)` (`TextFormatter<BigDecimal>` plain decimal strings) | `Estimate(Optional<BigDecimal> value, long count)` (exact verbatim decimal string, never `double`; Playground computes `BigDecimal.subtract`) | Config `arithmetic.bigdecimal` (`maxPrecision=1024`, `maxAbsoluteScale=1024`) |
| `estimate.median` | Standalone | `SAME_AS_INPUT`: `Observations(List<BigDecimal>)` (`TextFormatter<BigDecimal>`) | `Estimate(Optional<BigDecimal> value, long count)` (exact verbatim decimal string) | Config `arithmetic.bigdecimal` |
| `estimate.mean.update` | Standalone | `SAME_AS_INPUT`: `UpdateMeanRequest(MeanState previous, List<BigDecimal> added)` | `MeanState(count, sum)` (Save/Reuse `EXACT` JSON or explicit Routine file write) | Config `arithmetic.bigdecimal` |
| `estimate.mean.prepared` | Standalone | `SAME_AS_INPUT`: `MeanState(count, BigDecimal sum)` | `Estimate(Optional<BigDecimal> value, long count)` (exact verbatim decimal string) | Config `arithmetic.bigdecimal` |
| `match.keys` | Standalone | `SAME_AS_INPUT`: `MatchKeysRequest(List<KeyedItem> left, List<KeyedItem> right)` | `Correspondences(pairs, unmatchedLeft, unmatchedRight)` (3-section table) | — |
| `match.weighted` | Standalone | `SAME_AS_INPUT`: `WeightedMatchRequest(leftIds, rightIds, List<PairEvidence>)` | `WeightedMatch(Correspondences matches, long totalWeight)` (`totalWeight` header + 3-section table) | Config `match.weighted` (`maxVertices=512`, `maxEdges=16384`) |
| `allocate.feasible.search` | Standalone | `SAME_AS_INPUT`: `AllocationRequest(items, destinations, maxNodes=100000, maxMillis=1000)` | `AllocationResult(AllocationStatus, placements, visitedNodes)` (status banner + destination utilization bars; `NODE_LIMIT`/`TIME_LIMIT` labeled `"Search stopped at budget — NOT proven infeasible"`) | Config `allocate.feasible.search` (`maxItems`, `maxDestinations`, `maxEligibilityEdges`, `maxNodesCeiling`, `maxMillisCeiling`) |

#### Recognition (2 Operations)

| Operation ID | Family / Standalone | Direct Input (`directInputMode` & `ValueEditor<T>`) | Output Type & `TypedValueView` Renderer | Config / Resource / Warning Hooks |
|---|---|---|---|---|
| `recognition.ocr.tesseract` | `RecognizeImageText` | `EXPLICIT_DIRECT`: `{imagePath: Path, languageTags: List<String>, layout: OcrLayout, maxPixels: long}` (direct example `maxPixels=10_000_000`; in-process uses `OcrInput(BufferedImage, ...)`) | `OcrResult(text, imageWidth, imageHeight, List<OcrWord>)` (`ImageOverlayPane` pixel boxes + `"N/A"` for null `confidence` + text/words table) | Family preference `RecognizeImageText`; optional `recognition.ocr.tesseract` (`traineddataDirectory`, `languageMappings`, `maxAllowedPixels=20000000`, `maxConcurrentCalls=1`) |
| `recognition.speech.vosk` | `TranscribeSpeech` | `SAME_AS_INPUT`: `TranscribeInput(Path recording, languageTag, int maxDurationSeconds)` | `Transcript(text, List<SpeechWord>)` (proportional time-axis strip + transcript + word table with nullable `confidence`) | Family preference `TranscribeSpeech`; optional `recognition.speech.vosk` (`languageModelMappings`, `maxRecordingDurationSeconds`) |

### 5.3 Representative Routine & Playground End-to-End Journeys

#### Journey 1 — Author → Compile Error → Reopen → Fix → Reload

1. **Enter Authoring:** Owner opens **Configuration & Information → Routines** and clicks **New Routine**. Dashboard calls `callable.types({})` and `operation.list({includeUnavailable: true})`.
2. **Declare & Write:** Owner enters `displayName = "Triage PDFs"`, `description`, selects `inputType = Path.class`, `outputType = ChoiceResult.class`, `familyInterface = null`, inserts `documents.text` and `choose.alias` snippets from the Callable Reference split pane, and writes an intentional typo (`doc.nonExistent()`) in `RoutineBodyEditor`.
3. **Save with Compile Check:** Owner clicks **Save**. Dashboard sends `routine.save({routineId: null, displayName: "Triage PDFs", ..., compileCheck: true})`. Core assigns a stable `routineId` (e.g., `"routine.triage-pdfs"`), writes `routines/<id>/definition.json` and `execute.body`, compiles with `bodyIndentWidth = 0`, and returns `ok: true`, `callableDefinition: null`, `matchesSavedSource: false`, and remapped `RoutineDiagnostic[]` (`scope: "BODY"`, exact `bodyLine`, `bodyColumn`, `bodyStartOffset`, `bodyEndOffset`).
4. **Close & Reopen:** Owner closes the dashboard JVM and relaunches it. Dashboard attaches via `hello`, queries `routine.list` and `routine.get({routineId})`, and restores the exact verbatim `execute.body` and `DiagnosticListPane` rows (the Routine remains absent from `operation.list`).
5. **Jump, Fix & Reload:** Owner clicks the diagnostic row; `RoutineBodyEditor.jumpToDiagnostic` positions the caret and highlights the exact span. Owner fixes the typo and clicks **Save & Reload Routines**. Dashboard sends `routine.save` then `routine.reload({})`. Core compiles with `jdk.compiler`, loads via fresh child `URLClassLoader(parent = appClassLoader)`, registers the callable under `routineId`, emits `operation.list.changed`, and returns `loaded: true`, `matchesSavedSource: true`.

#### Journey 2 — Invoke → Nested Routine → `owner.ask` / `owner.choose` → Detached Reconnect

1. **Composition:** `routine.triage-pdfs` invokes `operations().require("routine.select-folder", DiscoverFilesInput.class, ChoiceResult.class)` which calls `files.discover`, `owner.choose` (which calls `owner.ask`), and `files.move` (emitting `reportEffect(...)`).
2. **Invoke & Detach:** Owner invokes `routine.triage-pdfs` via `operation.invoke` (`{"operationId": "routine.triage-pdfs", "arguments": {"input": "C:\\Inbox"}}`), receives `{"executionId": "<sid>-12", "resolvedOperationId": "routine.triage-pdfs"}`, and closes the dashboard JVM.
3. **Wait in Core:** Core virtual thread executes `files.discover`, enters `owner.choose` → `owner.ask` → `requestOwner`, registers `interactionId`, and sets execution status to `WAITING_OWNER` while unrelated `operation.invoke` calls continue unimpeded.
4. **Reconnect & Inspect:** Owner reopens the dashboard. `hello` attaches to the same `sessionId` and hydrates `execution.list` + `interaction.pending`. Shell `Questions (1)` and Welcome's Attention Snapshot surface the prompt. Clicking **"Inspect originating call"** opens `ExecutionCallInspector` focused on the waiting `owner.ask` `callId` inside `owner.choose` inside `routine.select-folder`, showing `files.discover` already `RETURNED`.
5. **Reply & Resume:** Owner submits `"1"` (or `""` for no selection) via `interaction.reply`. Core validates `String`, completes `CompletableFuture`, `owner.choose` returns `OwnerChoice(OptionalInt.of(0))`, `routine.select-folder` executes `files.move` (`reportEffect`), and `execution.changed` refreshes `ExecutionCallInspector` showing `COMPLETED`, `elapsedNanos`, and reported effects.

#### Journey 3 — Retained Reuse → Playground Side-by-Side Comparison

1. **Execution 1 (Fit & Retain):** Owner invokes a Routine that calls `classify.nb.fit` on `FitNbRequest(examples)` and explicitly writes the fitted `NbModel` JSON to `C:\Work\invoices-nb.json` via `files.write-text` (or invokes `classify.nb.fit` directly when `EXACT` and saves the observed JSON).
2. **Execution 2 (Retained Reuse):** Owner opens `classify.nb.fitted`, uses `ValueEditor<ClassifyNbRequest>`'s **"Load JSON from file..."** on `C:\Work\invoices-nb.json` (or binds an `EXACT` `NbModel` directly from Execution 1's `execution.inspect` output), enters test text, and executes without requiring optional E5/Qwen models.
3. **Playground Comparison & Carry-Forward:** Owner opens **Playground**, pins Execution A (`choose.alias`) and invokes Execution B (`choose.ranked.lexical`) on the identical `SelectionRequest` via ordinary `operation.invoke`. Playground displays side-by-side `ChoiceResult` badges, `elapsedNanos` delta, nested `rank.lexical` drill-down inside `CallObservationTreeView` (showing why `choose.ranked.lexical` resolved or abstained), and allows promoting the winning implementation via **Set as Family Preference** (`preferences.set`) or **Pin to Welcome** (`dashboard-ui.json`).

---

## 6. Feasibility Evidence & Remaining Implementation Verification

### 6.1 Verified Technical Proof Baseline

All material architectural and JavaFX 25 engineering uncertainties for this design have been tested in isolated proofs on Windows 10 x64 (`Temurin-25.0.5.1+2-LTS`):

| Proof Area | Verified Evidence & Measured Results | Reference |
|---|---|---|
| **Independent core, IPC & `owner.ask`** | Verified `FileLock` duplicate-core rejection (`exit=2`), `core.json` owner-only ACLs (`AclFileAttributeView` on Windows, `0600` on Linux), out-of-order request/response correlation, 164 concurrent IPC calls finishing while `owner.ask` waited detached (`0%` core CPU delta during wait), `core.shutdown`, and `INCOMPATIBLE_PROTOCOL` rejection. | [#19 core-ipc](../../.agents/worker/technical-feasibility/core-ipc/REPORT.md), [#19 resources](../../.agents/worker/technical-feasibility/resources/REPORT.md) |
| **Packaged Routine compiler & loader** | Verified `jpackage --type app-image` including `jdk.compiler` compiles `execute` bodies with no external JDK (`680 ms` window), retains prior working callable on invalid edit, and reloads updated behavior via fresh child `URLClassLoader`. | [#19 packaged-routine](../../.agents/worker/technical-feasibility/packaged-routine/RESULT.md), [#19 callable-java](../../.agents/worker/technical-feasibility/callable-java/REPORT.md) |
| **62-Op contracts & native backends** | Verified 122 public declarations compiling against callable API, Windows junction skipping (`GetFileAttributesW`), Shell AppsFolder enumeration/launch, JGraphT 1.5.3 oracle parity (`514` checks in `114 ms`), Tess4J 5.16.0 OCR (`en`/`es`/`ca`), Vosk 0.3.45 speech (`en`/`es`/`ca`), E5 ONNX parity (`5.6e-17` max diff vs Python), and CPU `llama.cpp` Qwen3-0.6B execution. | [#38 windows-proof](../../.agents/worker/operation-design/windows-proof/REPORT.md) |
| **CP-1: `CodeArea` + Diagnostic Remapping + `jlink`** | Verified `jfx.incubator.richtext:25.0.5` `CodeArea` (`setLineNumbersEnabled`, `SyntaxDecorator` `(start, length)` API, `TextPos.ofLeading(31, 26)`), exact `BODY` (`bodyStartLine=18`, `bodyEndLine=52`, `bodyStartCharOffset=408`) vs `GENERATED_WRAPPER` (unclosed `{` / bad header) classification, and `*-win.jar` `jlink` linking (`56.27 MB` frontend including transitive `java.desktop` from `javafx.graphics`, `+0.27 MB` delta over `javafx.controls`; `69.77 MB` with `jdk.compiler`, `JAVA_HOME` unset exit `0`). | [M4 CP-1](../../.agents/worker/dashboard-design/proofs/REPORT.md) |
| **CP-2: Virtualized `TreeTableView` + Coalesced FX** | Verified `1,030 → 1,230` tree nodes (`setFixedCellSize(28.0)`, `26` `<unbound-thread>` top-level items, `56,398`-char payloads bounded to `4,096` chars in detail pane) and `600` concurrent off-FX updates coalesced over `60 ms` into `4` `Platform.runLater` batches (`150.00x` coalescing ratio, `5.88 ms` total FX apply time, zero exceptions). | [M4 CP-2](../../.agents/worker/dashboard-design/proofs/REPORT.md) |
| **CP-3: Recursive `ValueEditor` + `ImageOverlayPane`** | Verified `Optional<String>` (`empty` vs `""`), `BigDecimal` `TextFormatter` intermediate `"12."` state, dynamic `List`, duplicate-key `Map` invalidation, `Path` + `FileChooser`, and `800×600` `WritableImage` + `Canvas` box alignment (`0.00 px` / `< 1e-6` error across `400×300`, `960×600`, and `500×700` `snapToPixel` layout via `imageView.getBoundsInParent()`, zero `java.desktop` or `javafx.swing` source imports). | [M4 CP-3](../../.agents/worker/dashboard-design/proofs/REPORT.md) |

### 6.2 Honest Limitations & Remaining Implementation Verification Gates

The proofs above establish architectural and JavaFX 25 feasibility, **not** completed production implementation. Stage 1 implementation must still execute and pass the following verification gates on a packaged Windows build (see [READINESS.md](READINESS.md)):

1. **Full end-to-end packaged Windows installer (`jpackage` MSI/EXE) tests:** Verify clean-host installation, core/dashboard launcher pairing, incompatible-core attachment error reporting without auto-termination or duplicate launch, detached execution across real dashboard restarts, and Routine compilation/loading in the full Stage 1 core module graph.
2. **Physical mixed-DPI multi-monitor & system clipboard round-trip checks:** CP-3 ran on one single-DPI Windows 10 host; `#38` noted physical mixed-DPI dragging and interactive clipboard mutation remain implementation verification items.
3. **Full repertoire IPC round-trips & resource contention under concurrent workloads:** CP-2 simulated updates in-process rather than over loopback TCP/NDJSON, and `#19`/`#38` measured idle/isolated backends separately. Measure combined core + dashboard + active optional backend (E5/Qwen/OCR/Vosk) working set, private bytes, and UI responsiveness under real concurrent runs on modest Windows hardware.
4. **Incubator module upgrade watch:** `jfx.incubator.richtext` emits incubator startup warnings in OpenJFX 25; keep `CodeArea` isolated behind `RoutineBodyEditor` so `TextArea` or updated incubator APIs can be swapped cleanly without touching Routine authoring logic.
