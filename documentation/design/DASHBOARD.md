# Stage 1 dashboard functional design

**Status: integrated frontend design for engineer acceptance** ([Plan #51](https://github.com/DidacLL/escorIA/pull/51)). This document specifies escorIA's Stage 1 JavaFX dashboard: its presentation components, user workflows, and how it consumes the application's accepted interfaces. Visual refinement and the companion belong to Stage 2.

## 1. Architectural boundary and principles

escorIA defines its functionality, configuration, callable contracts and core IPC in [ARCHITECTURE.md](../ARCHITECTURE.md), [CALLABLES.md](CALLABLES.md), [APPLICATION.md](APPLICATION.md), [CALLABLES-TECHNICAL.md](CALLABLES-TECHNICAL.md), [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md) and the accepted [Operation designs](operations/README.md). **The dashboard is a frontend client of those interfaces; it is never authoritative over application behaviour.**

- **One-way dependency.** The core owns Operations, Routines, execution, pending interactions, configuration validation/storage, Routine compilation/loading and observation logs. The dashboard communicates with the core exclusively over the IPC protocol in [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md) and shares only the pure Java callable API types (public request/result `record`s, `enum`s and `OperationCall` family interfaces — no core runtime or engine classes). It never executes Operations, compiles Java, or reads/writes core-owned configuration or Routine files directly.
- **One invocation and inspection path.** Everyday use and the Playground reuse the same callable browser, input editor, invocation controller, result viewers and execution inspector. The Playground adds a session-local comparison tray, not a second execution or benchmark subsystem.
- **Report, do not infer.** Render returned values, recorded failures, reported effects and measured durations as supplied by the core and Operation contracts. Do not invent progress percentages, quality scores, winners, inferred side effects or silent implementation fallbacks.
- **Detachment-safe.** Closing the window closes only the frontend connection and process. Nothing in the core is cancelled, and no ambiguous request or reply is automatically resent.
- **Economical, modular JavaFX.** Standard JavaFX 25 controls only; no WebView, external charting library or code-editor dependency. Operation-specific input hints and result visualizations live in replaceable frontend presentation adapters with clean generic fallbacks.

## 2. Frontend design choices

These settle presentation and frontend-organization choices from the three design contributions (#52, #53, #55) without altering core semantics:

| Area | Frontend choice | Rationale |
|---|---|---|
| Shell & destinations | Single JavaFX window with four task destinations—**Home, Activity, Configuration, Playground**—plus a persistent core connection indicator and nonmodal **Questions** indicator. | Covers immediate everyday actions, cross-session history, settings/Routine authoring and side-by-side experimentation in one coherent shell. |
| Frontend form & viewer derivation | Derive generic input forms and value views from the shared Java callable API types (`RecordComponent`, `Optional`, `Enum`, `Path`, `String`, numeric types, `byte[]`, `List`, `Map`), layered with replaceable frontend adapters (`PresentationCatalog`) keyed by Operation ID or Java type, plus a **Form \| Raw JSON** toggle whenever `directInputSupported` is true. | Keeps UI labels, units, choosers, contract-known nullability and specialized renderers inside the frontend instead of polluting core descriptors with a GUI widget schema. |
| Callable API reference in Routine editor | Populate `ApiReferencePane` locally from the shared Java callable API module (including family interfaces with zero active implementations, records and enums), the `CALLABLES-TECHNICAL.md` wrapper contract and `operation.list`. | Accurate Java authoring help with zero extra core RPC or reflection service. |
| Home pins vs core preferences | Home pinned actions are an ordered list of Operation IDs in a dashboard-local file (`dashboard.json`). Family implementation preferences (`preference.get`/`set`) and per-implementation settings (`config.get`/`save`) remain core-owned. | Keeps UI shortcuts separate from `operations().preferred(...)` resolution and Operation behaviour. |
| Consuming Routine & config activation | Present the core's authoritative status (`callable`, `matchesSaved`, compiler diagnostics; `active` vs `requiresRestart` on configurations). Trigger `routine.reload` when the core supports in-process reload, or run an owner-confirmed `core.shutdown` + launcher restart when core restart is required. | Respects `CALLABLES-TECHNICAL.md` and `APPLICATION-TECHNICAL.md` ownership over activation lifecycle while warning before ending live work on a restart. |
| JavaFX text & table fidelity | Retain the authoritative `String` in draft/viewer models; intercept `CR`/control-character pastes into JSON-style Escaped mode and map UTF-16 `TextSpan`/`Judgment` offsets onto lossless display or escaped views (proofs P1, P2, P5). Wrap sortable editable tables in `SortedList` (proof P4). | Prevents JavaFX `TextInputControl` normalization and `TableView.sort()` mutation from corrupting Operation inputs, copy/reuse or UTF-16 highlights. |

## 3. Application shell

```text
+-----------------------------------------------------------------------------------+
| escorIA   Home  Activity  Configuration  Playground     Core: Connected v  Questions (1) |
+-----------------------------------------------------------------------------------+
| working area: master list/browser on one side, detail pane on the other (SplitPane) |
+-----------------------------------------------------------------------------------+
```

- **Core status** (always visible): Connecting, Starting core, Waiting for existing core, Connected, Disconnected, Core stopped. Its menu offers Retry/Reconnect, and **Stop core** when connected.
- **Questions (n)** (always visible): opens the shared nonmodal `QuestionPane` (section 7.4).
- **Working area:** each destination keeps its own view state (selection, filters, editable drafts) while the owner visits other destinations. Selecting a callable, execution, question, configuration section or Routine passes only its stable identity to the destination's detail pane.
- Background completions and new questions update indicators and lists in place; they never navigate the owner away from current work.
- **Closing the window** detaches only. If Configuration or the Routine editor holds unsaved local drafts, prompt Save, Discard or Cancel before closing. While executions are active, Home notes: *"Work continues if you close this window."*

## 4. Modular frontend structure

Each frontend component has a single presentation responsibility and communicates through stable identities and disposable client-side projections of core state:

| Component | Frontend responsibility | Consumes |
|---|---|---|
| `CoreClient` | Descriptor read, handshake, newline-JSON request/response correlation, advisory events, reconnect off the JavaFX thread | Core TCP endpoint ([APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md)) |
| `SessionModel` | Connection state, current `sessionId`, connection generation counter | `CoreClient` |
| `CatalogProjection` | Available callable descriptors from `operation.list` and family preferences from `preference.get`; refreshed on attach, view entry, after Routine/config changes and on manual Refresh | `CoreClient` |
| `ExecutionProjection` | Paged current and recorded summaries (`execution.list`) and cached/active inspections (`execution.inspect`) keyed by `(sessionId, executionId)` | `CoreClient` |
| `QuestionProjection` | Live pending owner questions from `interaction.pending` | `CoreClient` |
| `PinsStore` | Ordered list of pinned Operation IDs in local `dashboard.json` | User app-data file |
| `PresentationCatalog` | Modular, replaceable frontend registry mapping Operation IDs and shared callable API Java types to friendly titles/descriptions (fallback when descriptor omits them), input field hints, and specialized result renderers, with generic record/collection/scalar/JSON fallbacks | Shared Java callable API types |
| `CallableBrowser` | Search, filters (text, input/output kind, built-in vs Routine), family grouping and selection | `CatalogProjection`, `PresentationCatalog`, `PinsStore` |
| `InvocationPane` | Compatible implementation selector, **Form \| Raw JSON** switch, `InputEditor`, Run action, request-error banner and inline `ResultView` | `CatalogProjection`, `PresentationCatalog`, `CoreClient` |
| `InputEditor` + field controls | Editable draft of `arguments.input`, exact-string preservation, local shape/range checks and explicit prefill | Shared Java callable API types, `PresentationCatalog` |
| `ResultView` + `ValueViewers` | Concise outcome summary (formatted in the frontend from returned data) and typed/raw value viewers with fidelity labels | Recorded values, `PresentationCatalog` |
| `ExecutionInspector` | Call tree with bounded page continuation, on-demand single-call detail fetch, selected-call input/output/failure/effects/logs | `ExecutionProjection`, `ValueViewers` |
| `HomeView`, `ActivityView` | Welcome shortcuts, work summaries and paged activity history reusing common row and question widgets | Projections, `PinsStore` |
| `QuestionPane` | Nonmodal prompt display and `interaction.reply` submission | `QuestionProjection`, `CoreClient` |
| `PlaygroundView`, `ComparisonView` | Browser, invocation, inspector, session-local run tray and side-by-side alignment of inputs, results and wall timings | Projections, `InvocationPane`, `ExecutionInspector`, `ValueViewers` |
| `ConfigurationView` + section forms | Family preference selector (`preference.*`), typed forms per Operation/component `configId` (`config.*`), and retained-file opener | `CoreClient`, `CatalogProjection`, `InvocationPane` |
| `RoutineEditor` + `ApiReferencePane` | Saved Routine list, declaration controls, `TextArea` body editor, diagnostic offset navigation, reload/restart trigger, and local Java callable API browser | `CoreClient`, `CatalogProjection`, shared Java callable API types |
| `LifecycleController` | Attach, independent core launch when lock is free, deliberate `core.shutdown`, and confirmed restart flow | `CoreClient`, core launcher |

**Threading and freshness.** All socket I/O, JSON parsing, large table/diff preparation and image decoding run off the JavaFX Application Thread; UI updates run via `Platform.runLater`. Responses carry the connection generation and target selection so stale replies after navigation or reconnect are ignored. `execution.changed` and `interaction.requested` mark projections dirty and coalesce in-flight refreshes; reconnecting always re-queries authoritative snapshots rather than replaying events. Lists and tables use JavaFX virtualized controls (`ListView`, `TableView`, `TreeView`) and bounded page requests.

## 5. Consuming core interfaces and Java type mapping

### 5.1 Core exchanges used by the dashboard

The dashboard uses only the IPC methods and events defined in [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md):

| Owner interaction | Core exchange | Frontend handling |
|---|---|---|
| Attach or reconnect | `hello`, then `operation.list`, `preference.get`, `execution.list`, `interaction.pending` | Establish `sessionId`, replace live projections, render each section independently with its own Retry on error |
| Browse and invoke a callable | `operation.list` (local search/filter); `operation.invoke {operationId, arguments:{input}}` | Target the chosen registered `operationId`; track returned `(sessionId, executionId)` separately from completion |
| Observe live changes | `execution.changed`, `interaction.requested` events | Coalesce refreshes of affected execution summaries, open inspector, and pending questions |
| Browse history and inspect calls | `execution.list` (paged `current` / `recorded`); `execution.inspect` by `(sessionId, executionId)` with `cursor`/`limit` and per-call `callId` | Load summary pages on demand; walk large call trees via `nextCursor`; fetch full retained single-call observation via `callId` when a batch page omits bulky values |
| Answer an owner question | `interaction.pending`, `interaction.reply {interactionId, answer}` | Correlate strictly by `(sessionId, interactionId)`; refresh pending questions and originating execution on acknowledgement |
| Configure preferences and settings | `preference.get`, `preference.set`; `config.get`, `config.save` by implementation `configId` | Render typed forms matching each owning Operation contract; surface core validation errors; offer confirmed restart when `requiresRestart` is true |
| Author and activate Routines | `routine.list`, `routine.get`, `routine.save`, and `routine.reload` (or confirmed `core.shutdown` + restart) | Keep source persistence distinct from active callable status; refresh `operation.list` and `routine.list` after activation |
| Deliberate core stop | `core.shutdown` | Confirm active work termination with current counts before sending; fall back to OS stop guidance if handshake is impossible |

### 5.2 Frontend input-editor mapping from Java types

`operation.list` supplies each callable's `id`, `kind`, optional `name`/`description`, declared Java `inputType` and `outputType`, optional concrete `family` interface, and `directInputSupported`. Because both built-in Operations and standalone Routines use the core's standard direct JSON conversions ([APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md); [Operation designs](operations/README.md)), `InputEditor` constructs forms locally in the frontend without requiring UI schemas from the core:

1. **Structural mapping from shared Java types:**
   - `NoInput` → Run button only (sends `{}`).
   - `String` → exact-string text control (`TextField` or multiline `TextArea`; section 7.1).
   - `java.nio.file.Path` → text field with native `FileChooser` / `DirectoryChooser` (submits absolute local path string).
   - `java.net.URI`, `java.nio.charset.Charset`, `java.time.Instant`, `java.time.Duration` → validated text/selector control (submits standard string representation).
   - `boolean`/`Boolean` → `CheckBox`; `int`/`Integer` and `long`/`Long` → integer field; `double`/`Double` → finite number field; `java.math.BigDecimal` → exact decimal-string field.
   - `byte[]` → RFC 4648 Base64 input or explicit local file picker bounded by input limits.
   - `Enum` → `ComboBox` of exact enum constant names.
   - `Optional<T>`, `OptionalInt`, `OptionalLong`, `OptionalDouble` → inner control paired with an explicit **None (`null`)** toggle (so `ProgramRequest.workingDirectory` and `stdin` distinguish `null` from `""`).
   - `List<T>` and `Map<String, V>` (inspected via `RecordComponent.getGenericType()`) → ordered editable row table (`SortedList`-safe) with Add/Remove/Move.
   - Public Java `record` → labelled form over its `RecordComponent`s in declaration order.
2. **Frontend Operation adapters (`PresentationCatalog`):** supply Operation-specific affordances and contract-known nullability not expressed by Java's non-annotated reference types—for example, `documents.text` `charset` (`nullable`: sends `"charset": null` when format is `PDF` or `DOCX`, required charset string for `PLAIN_TEXT`), `SourceRef.pageNumber` (`nullable` integer), directory chooser for `files.discover`, and field units/ranges (`dpi`, `maxPixels`, `timeoutMillis`). Omittable JSON keys (where a contract defines one), explicit `null`, `0`, `""` and `[]` are never coerced into one another.
3. **Standalone Routines and Raw JSON:** a standalone Routine whose `inputType` is `Path` (e.g. calling `files.properties`), `String`, `NoInput`, `BigDecimal`, or any public callable-API `record`/`enum` gets the exact same generated form automatically when `directInputSupported` is true. Every `directInputSupported: true` callable also provides a **Form | Raw JSON** switch in `InvocationPane` (used directly if a Routine uses a convertible type not loaded on the frontend classpath). When `directInputSupported` is false (e.g. an in-process `BufferedImage` Routine), `InvocationPane` disables Run and states that the callable accepts in-process Java values from other Routines only.

## 6. Home

```text
What would you like to do?
[ Find functionality by name or purpose ...                          ]

Pinned actions                                           [Edit]
  Open a file         Read clipboard text      [Find more functionality]

Needs an answer
  My document Routine - Which directory should I use?          [Answer]

Ongoing work                                    Work continues if you close this window
  My document Routine   Waiting for owner                      [Inspect]
  Obtain document text  Running since 14:05                    [Inspect]

Recent outcomes                                              [All activity]
  Open a file           Dispatch reported: C:/Notes/a.pdf      [Result]
  Obtain document text  Call failed: file not accessible       [Inspect]
```

- **Search** filters `CatalogProjection` locally and case-insensitively across displayed name, description, stable ID, family name and simple input/output type names. Empty search browses all available callables. Loading, no-match and query-failure states are explicit. Search is literal filtering, never natural-language command execution.
- **Pinned actions** store an ordered list of stable Operation IDs (built-ins or installed Routines) in per-user `dashboard.json` (`{"version":1,"pinned":[...]}`), written atomically and re-read on startup and before editing. First launch shows an empty pin section with a link to `CallableBrowser` rather than pre-populated defaults. If a pinned ID is absent from `operation.list`, keep the pin visible as *Unavailable* with **Remove** and, if present in `routine.list`, **Open in Configuration**; never substitute a similarly named callable.
- **Needs an answer, Ongoing work and Recent outcomes** reuse Activity's row and question components (showing active calls, pending questions and the five newest recorded outcomes, with **All activity** to open `ActivityView`). Home performs no background polling of system Operations or live CPU/GPU telemetry; the owner runs `computer.system.observe` explicitly when wanted.

## 7. Invocation, results, inspection and questions

### 7.1 Callable browser and invocation pane

`CallableBrowser` groups compatible implementations under their concrete family contract while keeping standalone Operations and Routines directly selectable (so `rank.lexical` and `rank.e5` group under `RankText`, while `choose.criterion.qwen`, `compare.exact` and `compare.tokens` remain distinct per their contracts). Selecting an entry opens `InvocationPane`:

```text
[Name]   [Implementation: preferred v]  [Form | Raw JSON]   Details (ID, Java types, family)
[ input controls from Java type / adapter, or exact JSON ]  [Run <effect label>]
[ concise result / status ]                                 [Inspect execution]
```

- **Implementation choice:** if one compatible implementation is registered, select it; if a saved preference in `preference.get` is available, preselect it; if multiple exist without an applicable preference, require an explicit choice before enabling Run. A per-run selection never alters saved preferences. Unregistered optional implementations (unconfigured E5, Qwen, OCR/speech) are not offered as runnable; their configuration link explains what is missing.
- **Form and Raw JSON modes:** switching Form → Raw JSON serializes the current draft losslessly; switching Raw JSON → Form populates form controls when valid for the target type (engaging Escaped mode on strings where needed) or keeps Raw JSON with a parse/shape message.
- **Exact string controls:** draft models hold the authoritative Java `String` separately from JavaFX text skin state. Subclassing `paste()` on string inputs (proof P5) intercepts `CR` or control characters (`< 0x20` except `LF`/`TAB`, or `DEL`) before JavaFX strips them and switches that field into **Escaped mode** (`\\`, `\r`, `\uXXXX`, plus `\n`/`\t` in single-line fields) with a visible badge (*Preserves CRLF / control characters*) and an explicit *Normalize to LF* action. Prefill and **Use input** copy the authoritative string directly.
- **Drafts and effect labels:** drafts persist per callable across compatible implementation switches, events and navigation; switching to an incompatible contract prompts before discarding edits. Effectful built-ins label the Run button with the action (`Move file`, `Write text`, `Run program`) without adding modal approval gates.

### 7.2 Running

1. Capture the chosen `operationId` and current `arguments.input` draft; disable duplicate submission of that form until `operation.invoke` responds while keeping other callables usable. Preserve the draft.
2. Rejection before execution starts (invalid input conversion, unknown ID) stays beside the form with the core's error message; no Activity row is created.
3. On acceptance, bind `ResultView` to `(sessionId, executionId)` and observe progress through `ExecutionProjection` (showing elapsed time only as supplied, never a synthetic percentage).
4. If the connection drops before `operation.invoke` replies, mark submission **outcome unknown**, reconnect, refresh `execution.list`, and let the owner inspect before deciding whether to run again; never auto-retry. Warn when repeating calls over live external state (files, clipboard, screen) that external contents may have changed.

### 7.3 Results and execution inspection

`ResultView` formats concise outcome summaries in the frontend from the returned value and links to `ExecutionInspector`, which opens the same `(sessionId, executionId)` from Home, Activity, Questions or Playground.

- **Summary & call tree:** displays callable ID/name, `(sessionId, executionId)`, timestamps/elapsed duration, live vs previous-session badge, and pending-question link. Groups calls by `parentCallId`, preserving call order and distinct repeated calls without summing overlapping inclusive durations. When `execution.inspect` reports a continuation `nextCursor`, the tree footer shows *Load more calls* so executions with hundreds of nested calls remain completely navigable; a parent in an unloaded page is marked *parent not yet loaded* rather than missing.
- **Selected call & on-demand detail:** shows entry input, exit output or thrown failure, `reportEffect` entries, deliberate logs and recorded implementation metadata. If a multi-call page omitted a call's bulky `input` or `output` to stay within IPC message bounds, selecting that call queries `execution.inspect {sessionId, executionId, callId}` to load its full retained observation.
- **Fidelity labels:** distinguish (a) unloaded call pages (`nextCursor`), (b) per-call detail loaded on selection (`callId`), (c) recording-time bounded values (`partial`, e.g. downscaled raster preview or truncated log prefix with true `size`/dimensions, which cannot be expanded), (d) `textual` summaries of non-JSON Java objects, and (e) contract-level stream truncation flags (such as `CapturedText.truncated` on `computer.program.run`). Absent optional results, `false` judgments, empty recognition text and `NODE_LIMIT`/`TIME_LIMIT` are successful call returns, not failures; a child failure caught by a Routine does not mark the root call failed.
- **Exact text, copy and UTF-16 highlights:** read-only text viewers retain the authoritative recorded `String`: **Copy exact text** copies that string directly to the OS clipboard, and **Raw escaped / JSON** shows exact escapes and lossless decimals/longs. Formatted `TextArea` display omits the `\r` of `CRLF` pairs while recording an exact-to-display offset map and renders lone `\r` or control characters (`< 0x20` except `LF`/`TAB`, plus `DEL`) as 1-char Unicode Control Pictures (`U+2400`+code, `U+2421` for `DEL`) with a notice (*Contains CRLF / control characters*, proof P5). UTF-16 `TextSpan` and `Judgment` ranges are validated against the authoritative source snapshot by `sourceId` and mapped through the active view's offset table before `selectRange`.
- **Input reuse:** **Use input** and **Run again** are enabled only when the recorded value is complete and convertible to the target callable's direct input (e.g. a complete `Path` string or `NbModel` JSON, whereas nested `BufferedImage` OCR observations require an explicit image file path for direct OCR invocation).

**Frontend result renderers (`PresentationCatalog`):**

| Result contract | Frontend presentation |
|---|---|
| `files.discover`, `files.properties` | `FileInfo` table (path, kind, nullable size, timestamps), `problems` and `limitReached` banner; row action to prefill a `Path` input |
| File read/write/copy/move | Exact text viewer or byte count + bounded hex view; returned destination `Path` and reported effects (binary never auto-decoded as text) |
| `documents.text`, `documents.render-pdf-page` | Per-part list (`path`, nullable `pageNumber`, text including empty pages); `ImageView` in `ScrollPane` with source, `dpi`, dimensions and full/partial badge |
| `text.line-edits.myers` | Side-by-side line table with half-open line-index ranges (`INSERT`, `DELETE`, `REPLACE`) when full inputs are present |
| `computer.apps.*`, `file.open`, `uri.open` | Catalogue table keeping duplicate display names distinct via `ApplicationRef(kind, identity)` and `incompleteSources` banner; `LaunchReceipt` / `DispatchReceipt` labelled as dispatch, not target-app completion |
| `computer.program.run` | `ProgramCompletion`, `pid`, optional `exitCode`, `processAliveAtReturn`; separate `stdout`/`stderr` panes showing `truncated` and `decodingReplacement` flags (non-zero exit and `TIMED_OUT` shown as returned `ProgramResult`) |
| Clipboard, image, screen, system/processes | Optional clipboard text or `utf16Length`; zoomable raster (keeping logical screen coordinates distinct from raster pixels); timestamped process table, memory/volume units and screen scales |
| `owner.ask`, `owner.choose` | Prompt and returned `String`, or zero-based `selectedIndex` mapped to supplied alternatives (preserving duplicates) |
| Compare, rank, retrieve, referent choice | Exact score and measure/profile; ordered hit table (`id`, original candidate text when available, score); resolved candidate ID or *No selection* |
| Lexical / E5 representations | Profile, `textSha256`, term-weight table or indexed vector values and role (`QUERY`/`PASSAGE`) |
| Criterion choice, judgment, extract, summarize, reformulate | Selected ID or empty; `Judgment.satisfied` + UTF-16 range (`EvidenceVerdict` labelled assessment, not truth); `TextSpan` table highlighting exact recorded `TextPart`; summary text and excerpts separately; side-by-side reformulation |
| Classification, statistics, matching, allocation | Optional label (no invented probability) and `NbModel` counts; exact `BigDecimal` values/counts; matched pairs with weights, unmatched IDs and `totalWeight`; `AllocationStatus` (`FEASIBLE`, `INFEASIBLE`, `NODE_LIMIT`, `TIME_LIMIT`), placements and overflow-safe per-destination demand/capacity totals |
| `recognition.ocr.tesseract`, `speech.vosk` | Full text + word table (nullable confidence); pixel-box overlay on the **observed** entry raster (or scaled partial preview labelled partial; table only if no raster); speech word start/end seconds without media-playback dependency |

### 7.4 Pending owner questions

The top-bar `Questions (n)` indicator, Home's *Needs an answer* list, and live Activity rows open the same nonmodal `QuestionPane`. Multiple pending questions are independently selectable without a blocking FIFO queue, and arriving questions never steal focus.

```text
Question from My document Routine > owner.ask
Which directory should I use?
[ C:/Notes                                      ]
[Send answer]                              [Inspect requesting call]
```

- Renders the exact multiline `prompt` from `interaction.pending` (preserving `owner.choose`'s numbered prompt verbatim without parsing it into a synthetic widget) and submits `interaction.reply {interactionId, answer}` (`""` valid for `String`).
- Disables duplicate Send for that interaction while in flight; refreshes `QuestionProjection` and `ExecutionProjection` on acknowledgement. Invalid replies keep the entered text with the core error; already-resolved (`stale`) interactions refresh and inform the owner. Uncertain replies across a disconnect are refreshed on reattach, never resent.

## 8. Activity

`ActivityView` displays top-level executions in two sections—**Current work** and **Recorded work** (newest first)—leaving nested calls to `ExecutionInspector`.

- **Filtering and paging:** local filter over loaded rows plus paged `execution.list` requests (`Load older` via `cursor`), avoiding full-log loads. Each row shows start time, callable name/ID, duration (when completed), frontend-formatted state/outcome summary, `[Answer]` when `Waiting for owner`, `[Result]` / `[Inspect]`, and `[Add to comparison]`.
- **Honest state labels:** `Starting` / `Running` (live), `Waiting for owner (n)` (live with >=1 pending question; sibling branches may still run), `Returned` (with concise frontend-rendered outcome, even if a caught child failed), `Call failed` (root threw), `No recorded end (previous session)` (unfinished log entry from a dead session—never shown as running or failed), and `Last observed at HH:MM (disconnected)` when connection is lost.

## 9. Playground

```text
+------------------+--------------------------------+---------------------+
| CallableBrowser  | InvocationPane                 | Selected runs tray  |
| Rank text        | Implementation: rank.lexical   | A  rank.lexical ... |
| Extract evidence | Form | Raw JSON                | B  rank.e5      ... |
|                  | [Run]                          | [Compare]           |
+------------------+--------------------------------+---------------------+
| ExecutionInspector (selected run) or ComparisonView (selected runs)     |
+-------------------------------------------------------------------------+
```

- Uses ordinary executions (`operation.invoke` and `ExecutionProjection`). Runs are added to the session-local tray from `InvocationPane` or `ActivityView`; there is no persistent experiment or benchmark entity, and no automatic multi-model runner.
- `ComparisonView` shows per-run headers (`operationId`, `(sessionId, executionId)`, timestamps, wall elapsed duration, recorded implementation/profile metadata or *not recorded*), collapses provably equal complete inputs while highlighting differing/partial input fields side by side, aligns matching output contracts by field or candidate ID (comparing numeric scores side by side only when measure and profile match, never averaging incompatible measures), and displays elapsed wall times in a table (plus optional `BarChart` for completed runs) without declaring a winner or accuracy score.

## 10. Configuration

`ConfigurationView` provides a searchable left-hand navigation list and right-hand detail pane across four owner-facing areas, consuming the core's configuration and Routine interfaces:

1. **Implementation preferences** (`preference.get` / `preference.set`): lists each concrete family interface from the shared callable API, its compatible registered callables (built-ins and loaded Routines), and an explicit *No preference* option. Stale preferences pointing to a currently unavailable ID remain visible with their unavailable state rather than being silently overwritten. Grouping follows actual family interfaces (`compare.exact` and `compare.tokens` are standalone measures, not a family; `choose.criterion.qwen` is distinct from `ChooseText`).
2. **Operation and component settings** (`config.get` / `config.save` by implementation `configId`): presents concrete typed forms for the settings owned by the accepted Operation designs, edited as drafts with **Save** and **Revert**, mapping core validation errors onto fields/rows without losing edits:
   - `computer.apps` ([computer-interaction.md](operations/computer-interaction.md)): table + row detail form for `{id, name, executable, arguments, workingDirectory}` (unique non-empty `id` and independent non-empty display `name`, absolute regular executable, separate literal argument strings, optional absolute directory; malformed external entries shown with errors rather than silently dropped; active immediately on next discover/launch).
   - `choose.ranked.lexical` and `choose.ranked.e5` ([semantic-selection.md](operations/semantic-selection.md)): separate uncalibrated policies (`null` when unconfigured, or expected measure/profile, finite `minimum` in `(0,1]` for lexical / `[-1,1]` for E5, and positive finite `lead` no larger than the measure's score span: `<= 1` lexical, `<= 2` E5; requires restart).
   - `encoder.e5` ([semantic-selection.md](operations/semantic-selection.md)) and `generator.local` ([text-transformation.md](operations/text-transformation.md)): enable flag, local model/executable paths, thread/context/token/deadline bounds, and core-reported artifact status (requires restart; lazy load/start on use).
   - `recognition.ocr.tesseract` and `recognition.speech.vosk` ([recognition.md](operations/recognition.md)): traineddata/model directories, language mappings, pixel/concurrency and duration ceilings (requires restart).
   - `classify.examples.nearest`, `classify.nb`, `numerical.decimal`, `match.weighted`, `allocate.feasible.search` ([learning-structural.md](operations/learning-structural.md)): algorithm thresholds and precision/graph/allocation resource ceilings (requires restart).
3. **Routines** (section 11).
4. **Retained information**: owner-managed files stay in the format and path chosen by their Routine or Operation—no global retained-item registry. Provides a path picker/input (also reachable from observed `Path` results) with **Open in default app** (prefills `computer.file.open` in `InvocationPane`), **Preview text** (prefills `files.read-text` with explicit charset and `maxBytes`), and **Copy path**. Optional plain-text Operation files in application data (such as per-language stopword lists for `text.summarize.extractive`, where an absent file means no stopwords) use this same ordinary file path workflow.

**External edits and restart banner.** Before saving a draft, the UI can re-read `config.get` (or `routine.get`) and, if the persisted value changed since the draft was opened, offer **Reload** or explicit **Overwrite**. When any saved configuration reports `requiresRestart: true`, Configuration displays a nonmodal banner with **Restart core…**, which queries live executions and pending questions, warns with current counts that active calls and pending questions will end without resuming, and on confirmation executes `core.shutdown` → wait for lock/descriptor release → start core launcher → reattach and refresh.

## 11. Routine authoring

The **Routines** area pairs a saved-Routine list (`routine.list`, showing both loaded callables and unloaded/invalid saved definitions) with the declaration and method-body editor:

```text
Routines                  | Display name [ Choose by alias ]   ID: routine-42 (assigned on first save)
 Choose by alias  active  | Contract: Family [ ChooseText v ]  or  Standalone In [..] Out [..]
 Triage notes     invalid | -----------------------------------------------------------------
 + New Routine            | protected ChoiceResult execute(SelectionRequest input) throws Exception {
                          |   return operations().require("choose.alias", ChooseText.class).call(input);
                          | }
                          | [Save] [Revert] [Apply] [Run active definition]        Ln 1, Col 3
                          | Status: Active definition matches saved source
                          | Compiler diagnostics ... | Callable API reference [Search ...]
```

- **Declaration:** optional owner-facing display name, read-only `routineId` (assigned by `routine.save` on first save), and either a concrete family interface (fixing input/output types) or standalone reifiable Java input/output class names (`Path`, `String`, `NoInput`, `BigDecimal`, public callable-API records/enums, etc.), with a note that changing signatures can break callers.
- **Method-body editor (`TextArea`) & text fidelity:** monospaced `TextArea` (wrap off, undo/redo, `Ctrl+S`, caret line/column) surrounded by the read-only generated `execute` signature and closing brace from [CALLABLES-TECHNICAL.md](CALLABLES-TECHNICAL.md). Newly typed text uses `LF`. Because `TextArea` normalizes `CRLF`/`CR` and strips control characters other than `LF`/`TAB` (proof P1), opening a saved body compares `getText()` against the exact string from `routine.get`: if only line endings differ, show a notice that saving writes `LF` (without modifying disk until Save); if control characters would be stripped, open **read-only** with an explicit *Remove unsupported control characters* action or external-editor path.
- **Local Callable API reference (`ApiReferencePane`):** searchable list of all packaged concrete family interfaces (even with zero active implementations), public callable-API `record` components and `enum` constants, wrapper methods (`operations()`, `reportEffect(...)`), and currently registered Operations from `operation.list`, providing one-click copyable `operations().require(...)` and `operations().preferred(...)` snippets.
- **Diagnostics, Save, Apply and Run:**
  - **Save** calls `routine.save` and displays the returned `routineId` and active-definition status (`callable` and `matchesSaved`, plus diagnostics if the core compiled on save) without claiming unapplied source is callable.
  - **Apply** triggers the core's supported activation path (`routine.reload` when supported, or the confirmed `core.shutdown` + restart sequence) and refreshes `routine.get`, `routine.list` and `operation.list`.
  - **Diagnostics** use the core's body-relative UTF-16 character offsets (`selectRange` / `positionCaret`), deriving line and column in the frontend so tabs do not skew columns (proof P2). Wrapper, declaration and load diagnostics appear in the list with their origin and no fabricated body highlight. Offset highlighting is active only while the editor buffer equals the compiled saved body.
  - **Run active definition** opens `InvocationPane` for `routineId` (labelling clearly if the currently active definition predates unsaved or unapplied edits).

## 12. Startup, attachment, detachment and stop

The dashboard follows the launcher, descriptor, `FileLock` and `hello` sequence in [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md) off the JavaFX thread:

| Condition | Dashboard presentation and action |
|---|---|
| Responsive compatible endpoint | Attach, show `Connected`, load `operation.list`, `preference.get`, `execution.list` and `interaction.pending` |
| No responsive endpoint, instance lock free | Show `Starting core`, launch the independent core process, wait for endpoint announcement and attach |
| Instance lock held, endpoint not yet ready | Show `Waiting for existing core`; on timeout/failure show actual error, **Retry**, and OS stop/restart guidance |
| Incompatible protocol or rejected handshake | Show error, **Retry**, and owner-controlled stop/restart guidance; never kill or start a duplicate core |
| Connection lost while open | Mark projections *last observed*, disable core-mutating controls while keeping local drafts, offer **Reconnect** |
| Window closed | Close socket and exit dashboard process only; running calls and pending questions continue in core |
| **Stop core** menu action | Show current active-call and pending-question counts, confirm they will terminate without automatic resumption, send `core.shutdown` (re-checking endpoint/lock if acknowledgement drops), then show `Core stopped` with **Start core** |

## 13. Failure presentation

- **Pre-execution request rejection:** inline beside the invoking control with core message; draft preserved; no execution row.
- **Thrown call failure:** concise type/message on Activity row and `ResultView`; full details, nested tree and prior `reportEffect` entries in `ExecutionInspector`.
- **Adverse normal return** (non-zero program exit, `TIMED_OUT`, `INFEASIBLE`/`NODE_LIMIT`/`TIME_LIMIT`, empty choice/text, `incompleteSources`): rendered as a normal returned result with its contract flags, never mislabelled as an IPC or Java exception.
- **Invalid settings or Routine source:** core validation messages or compiler diagnostics preserved alongside the editable draft.
- **Query or connection failure:** local error banner with **Retry** / **Reconnect**, never a fabricated empty list.

## 14. Verification

### 14.1 Executed mechanism proofs

[`DashboardProofs.java`](../../.agents/orchestrator/dashboard-design/proofs/DashboardProofs.java) ([`evidence.txt`](../../.agents/orchestrator/dashboard-design/proofs/evidence.txt)) ran on Windows 10 with Temurin OpenJDK 25.0.5.1 and Gluon JavaFX 25.0.5.1 SDK (SHA-256 `155946983c98…`), passing all **28 checks** alongside the [Plan #19 proofs](../../.agents/worker/technical-feasibility/) (`core.shutdown`, `FileLock`/ACL descriptor, out-of-order IPC, detached `owner.ask`, packaged `jdk.compiler` + child `URLClassLoader`):

| Check group | Verified mechanism | Frontend consequence |
|---|---|---|
| A (`A1`–`A2`) | `TextArea` preserves `LF`, tabs, non-BMP pairs and `U+2028`/`U+0085`, normalizes `CRLF` → `LF`, and drops lone `CR`, `NUL`, `BEL`, `FF`; `selectRange`/`getLength` use UTF-16 code units | Routine editor fidelity rules (§11) and UTF-16 diagnostic selection |
| B (`B1`–`B8`) | `Diagnostic` offsets map to exact tokens in `LF`, `CRLF`+tab+emoji and lone-`CR` bodies; `javac` columns expand tabs (`33` vs char `12`); unbalanced braces land outside the body; closing `execute` early compiles under owner-trust model | Frontend derives line/column from body-relative UTF-16 offsets; non-body diagnostics omit body highlights (§11) |
| C (`C1`–`C5`) | Fresh child `URLClassLoader` reload (~70–90 ms single-method Routine) lets in-flight calls finish on the old instance while new lookups resolve the new class and failed edits leave the registry untouched | Supports `routine.reload` consumption without disrupting active calls (§11) |
| D (`D1`–`D2`) | Default `TableView.sort()` mutates backing list order; `SortedList` preserves submitted order while sorting display | Ordered collection editors wrap backing lists in `SortedList` (§5.2) |
| E (`E1`–`E7`) | Overridden `paste()` intercepts `Ctrl+V` before `CR`/control stripping; Unicode Control Pictures (`U+2400`+code, `U+2421`) and removed-`CR` offset maps preserve exact `selectRange` spans; JSON-escaped mode round-trips `CRLF`, lone `CR`, `NUL`/`BEL`/`FF` and backslashes losslessly | Exact string inputs, viewers, copy, reuse and UTF-16 evidence highlights (§§7.1, 7.3) |

### 14.2 Required implementation checks on packaged Windows build

In addition to [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md) and [READINESS.md](READINESS.md):

- **All input shapes & nullability:** invoke every built-in Operation and a standalone `Path`-input Routine from both mapped Form and Raw JSON modes—paths with spaces, `documents.text` on PDF with `charset: null`, `computer.program.run` with empty argument and `stdin`/`workingDirectory` `null` vs `""`, empty collections/strings, `BigDecimal`/long bounds, duplicate candidate labels, and `CRLF`/lone-`CR`/control-character strings (`files.write-text`, `text.extract.*`). Confirm `directInputSupported: false` Routines report their in-process-only limit clearly.
- **Representative end-to-end journeys:** file discovery → read → copy; lexical vs E5 ranking and chooser Routine in Playground; regex vs generated evidence extraction and extractive vs Qwen summary; PDF page render + nested OCR box overlay on observed raster; decimal/matching/allocation outcomes; detached Routine calling `owner.choose` → `owner.ask` answered after dashboard close and reopen.
- **Bounded inspection at scale:** run a Routine making >500 nested calls (`files.properties` on 600 paths) and calls with sizeable retained outputs; verify `nextCursor` call-tree paging and per-call `callId` lookup keep every retained call and value reachable, clearly separated from recording-time `partial` previews. Verify exact copy, input reuse and UTF-16 span highlighting across `CRLF`, lone `CR`, control characters and supplementary code points.
- **Configuration & Routine authoring:** save valid and invalid settings across `preference.*` and each Operation `configId` (including independent `id` and `name` on `computer.apps` and `lead` > score-span rejection on ranked choosers), verify external-edit detection and active-work warning before restart; create, save, reopen, reload/activate and invoke standalone and family Routines, checking tab/Unicode diagnostic highlights and `ApiReferencePane` coverage of zero-implementation families.
- **Windows JavaFX desktop:** native file/directory choosers, keyboard navigation, virtualized table responsiveness, `SortedList` order preservation, zoom coordinate mapping, disconnect/reconnect state transitions, and repeated Routine reload memory behavior.

## 15. Stage 1 capability coverage

| Stage 1 capability | Dashboard path |
|---|---|
| Discover and invoke real built-in system and computational Operations | Home search/pins, `CallableBrowser`, `InvocationPane` (§§5.2, 6, 7.1–7.2) |
| Compatible implementation selection and preferences | Per-run selector in `InvocationPane`; persistent family preferences in Configuration (§§7.1, 10) |
| Editable application/Operation configuration and retained files | `ConfigurationView` (`preference.*`, `config.*`) and Retained information path actions (§10) |
| Author, save, reopen, edit, activate and run Java Routines (directly and nested) | `RoutineEditor`, `ApiReferencePane`, `routine.list`/`get`/`save`/`reload` (or restart), `InvocationPane` (§11) |
| Inspect direct and nested inputs, outputs, timings, failures and reported effects | `ResultView`, `ExecutionInspector` with paged call tree and `callId` lookup, `ValueViewers` (§7.3) |
| Compare executions and measurements | `PlaygroundView` tray and `ComparisonView` (§9) |
| Detached execution, reconnect, core stop/restart, and correlated owner replies | Detach-on-close shell, `ActivityView`, nonmodal `QuestionPane`, `LifecycleController` (§§7.4, 8, 12) |

## 16. Scope boundaries

- **Owned by the dashboard:** JavaFX window/navigation, `PresentationCatalog` adapters, Java-type-to-form derivation, lossless string controls and offset mapping, local `dashboard.json` pins, session-local Playground comparison tray, and `ApiReferencePane` over the shared callable API module.
- **Owned by core and Operation contracts (consumed, not redefined):** callable execution and `OperationLookup`, direct JSON converters, `config.*`/`preference.*` validation and storage, Routine compilation/loading/activation semantics, `RuntimeBindings.observe` logging and retention caps, and TCP/JSON framing and security.
- **Out of scope:** Stage 2 visual polish, companion surface, natural-language command bar, background/context triggers, call cancellation, workflow graph editors, automated benchmark suites, generic configuration schema engines, and artifact stores.
