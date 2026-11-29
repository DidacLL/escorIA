# Stage 1 dashboard functional design

**Status: integrated frontend design for engineer acceptance** ([Plan #51](https://github.com/DidacLL/escorIA/pull/51)). This document specifies escorIA's complete Stage 1 JavaFX interface: an application through which the owner uses, understands and configures escorIA, authors Java Routines, and develops and evaluates functionality in the Playground. Visual refinement and the Stage 2 companion belong to later work.

## 1. Foundation and design principles

The accepted product and architecture ([NORTHSTAR.md](../../NORTHSTAR.md), [PRODUCT.md](../PRODUCT.md), [ARCHITECTURE.md](../ARCHITECTURE.md), [STAGE-1.md](../../STAGE-1.md), [CALLABLES.md](CALLABLES.md), [APPLICATION.md](APPLICATION.md), [CALLABLES-TECHNICAL.md](CALLABLES-TECHNICAL.md), [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md)) establish the foundation this GUI makes usable:

- **One callable model (`Operation`, including `Routine`).** An **Operation** is any callable functionality escorIA exposes, at whatever granularity fits its purpose—from an immediate computer action or complete task to a focused computational step. A **Routine** is an Operation written in Java that composes Operations (including other Routines). Built-in Operations and installed Routines are equally usable directly by the owner and from Routine code.
- **Not organized around initial-repertoire techniques.** The dashboard is the complete interface to escorIA itself, independent of which Operations or computational techniques are currently installed. Adding an Operation or installing a new Routine makes it discoverable, invocable and inspectable without redesigning navigation or adding bespoke pages. Conversation, if present, is simply another Operation or Routine.
- **Functionality determines interaction.** Each Operation's declared contract defines what inputs it needs and what outcome it produces—a direct effect on the computer, returned information, a choice or proposal, or an owner question (`owner.ask`) when running work genuinely needs input. The dashboard derives controls and outcome views from those contracts rather than inventing shadow Operations, hidden background probes or artificial interaction workflows.
- **One-way architectural dependency.** The resident core owns available Operations, execution lifetime, pending interaction handles, core-managed settings, Routine compilation/loading and observation logs. The dashboard communicates with the core exclusively over local TCP/JSON IPC and shares only the pure Java callable API types (public request/result `record`s, `enum`s and `OperationCall` family interfaces—no core runtime or native engine classes). Closing the dashboard detaches its process while core work continues; ambiguous or disconnected requests are never automatically resent.
- **Economical, modular JavaFX.** Standard JavaFX 25 controls (`SplitPane`, `ListView`, `TableView`, `TreeView`, `TextField`, `TextArea`, `ComboBox`, `CheckBox`, native `FileChooser`/`DirectoryChooser`, `ImageView`, `BarChart`) suffice without WebView, external charting libraries or third-party code editors. Reusable invocation and inspection components serve ordinary use, configuration testing and the Playground alike.

## 2. Application structure and navigation

Use one JavaFX window with a persistent top bar (navigation destinations and resident-core connection status/menu) and a master/detail `SplitPane` working area:

| Destination | Owner's purpose | Working area |
|---|---|---|
| **Home** | Use preferred functionality, reach any available Operation by name or applicable input, see application state, active work, pending questions and recent outcomes/failures | Search/browse bar, owner-curated **Preferred functionality**, **Application status**, **Ongoing work & pending interactions**, and **Recent outcomes & failures**; selecting an Operation or outcome opens the shared invocation or result/inspection pane in the detail region. |
| **Activity** | Understand ongoing and recorded executions across frontends and core sessions | Live executions and paged historical records (`execution.list`), inline reply to waiting questions, and the shared result/execution inspector (`execution.inspect`). |
| **Configuration** | View and edit application settings, implementation preferences, retained information and Java Routine definitions according to their nature | Searchable configuration navigation paired with concrete settings editors, **Implementation preferences**, **Retained information** access, and the **Routines** authoring workspace. |
| **Playground** | Invoke Operations, inspect nested calls, intermediate values and execution measurements, and compare executions to develop and evaluate functionality | Shared discovery, invocation (with explicit implementation selector) and call-tree inspection paired with a session-local **Comparison tray** and side-by-side `ComparisonView`. |

Each destination preserves its current selection, filters and unsaved drafts when the owner switches views. Background completions and arriving owner questions update state indicators and lists in place without stealing focus or navigating the owner away from Configuration or Playground. Cross-view actions (*Inspect execution*, *Configure…*, *Edit Routine*, *Open in Playground*) pass only stable identifiers (`operationId`, `routineId`, `(sessionId, executionId)`, `interactionId`).

## 3. Using and understanding escorIA: Home, discovery and Activity

### 3.1 Welcome screen (Home)

```text
escorIA   Home | Activity | Configuration | Playground             Core: Connected v
------------------------------------------------------------------------------------
[ Find functionality by name or purpose ...            ] [Compatible with input... v]

Preferred functionality                                                       [Edit]
  [Launch application]   [Open file or folder]   [Prepare project notes (Routine)]
                                                                   [+ Add preferred]
Application
  Connected to core (session s7) • 44 built-in Operations, 3 installed Routines

Pending input (1)
  Prepare project notes • Which target folder should be used?
  [ C:/Notes/Summary                              ] [Send reply]           [Inspect]

Ongoing work (2)                             Work continues if you close this window
  Prepare project notes    Waiting for owner input                         [Inspect]
  Discover files           Running since 14:05                             [Inspect]

Recent outcomes & failures                                            [All activity]
  Launch application       Dispatch reported: My editor (PID 8412)          [Result]
  Discover files           Returned 42 entries in C:/Projects   [Use...]    [Result]
  Copy file                Failed: destination already exists              [Inspect]
```

- **Preferred functionality:** an ordered list of stable `operationId` references (built-in Operations or installed Routines) stored atomically in a small frontend-local file (`dashboard.json` in the user's application-data directory), re-read at startup and before editing. First launch displays an empty preferred section with a clear link to browse and pin functionality rather than inventing default favourites. Home pins are presentation shortcuts, independent of implementation preferences. If a pinned Routine or optional Operation is absent from `operation.list`, its pin stays visible as *Unavailable* with **Remove** and (for a saved Routine) **Edit in Configuration**—never executing a similarly named substitute.
- **Finding functionality by name or applicable context:**
  - *By name or purpose:* literal case-insensitive filtering over `operation.list` descriptors (display name, concise description, family name and stable ID; frontend metadata supplies readable names/descriptions for built-ins when descriptors carry technical IDs, and Routines use their saved display name with ID fallback). Search is a filter, not a natural-language command interpreter.
  - *By applicable input or existing context:* the owner can filter available Operations to those whose declared Java input type accepts a selected kind of input (no input, a file/directory `Path`, `String` text, an `ApplicationRef`, or a specific record type), or invoke **Use…** on any compatible value already present in a result or Activity record to list callable Operations accepting that type and prefill the target input explicitly before **Run**. No background clipboard watcher, selection hook or hidden Operation call is run simply to render Home or search.
- **Application information:** shows authoritative attachment status, active `sessionId`, counts of callable built-ins and installed Routines, and whether saved startup-loaded settings await a core restart—without polling system Operations for CPU/memory charts (the owner runs `computer.system.observe` or `computer.processes.list` explicitly when wanted).

### 3.2 Ordinary invocation and receiving outcomes

Selecting an Operation on Home (or through **Use…**) opens the shared `InvocationPane` in the detail area:
- For a `NoInput` Operation, a concise purpose statement and **Run** suffice. For Operations requiring inputs, only the fields required by that Operation's contract are presented; technical IDs, Java types and explicit per-run implementation overrides stay available under *Details* (or upfront in Playground).
- **Outcomes fit the Operation's contract:**
  - *Direct OS/file dispatch or effect* (`computer.file.open`, `computer.apps.launch`, `files.copy`, `files.write-text`): concisely reports what the Operation actually observed and reported via its return receipt and `reportEffect` (for example, *Dispatch reported for `C:/Notes/a.pdf`* or *Started PID 8412*—never claiming downstream target-application success).
  - *Returned information* (text, `FileInfo` / `ApplicationEntry` / process tables, numeric estimates, classifications, spans, images): rendered directly in `ResultView` with appropriate structured controls, copy/prefill actions and an `[Inspect]` link.
  - *Adverse contract outcomes vs call failures:* normal return values representing non-zero program exits (`ProgramResult` with `exitCode != 0` or `TIMED_OUT`), unresolved searches (`NODE_LIMIT` / `TIME_LIMIT` or `INFEASIBLE`), empty choices (`Optional.empty()`) or partial discovery (`incompleteSources`) are displayed as **returned results** with their contract flags—never mislabelled as thrown Java/IPC failures. Pre-execution request rejections (invalid input conversion, unknown ID) stay inline beside the input controls without creating a fake Activity row.

### 3.3 Activity across sessions and three distinct kinds of state

`ActivityView` displays top-level executions from `execution.list` in **Current work** and **Recorded work** (newest first, paged via *Load older*, with name/ID search and a *Root call failures* filter). Nested calls inside a Routine belong to `ExecutionInspector`, not separate top-level rows.

| Core evidence | Presentation |
|---|---|
| Accepted by `operation.invoke`, active in current `sessionId` | **Starting** / **Running** (start time; never a guessed percentage or remaining time) |
| Live execution has >=1 pending entry in `interaction.pending` | **Waiting for owner input (n)** + inline prompt & reply (other branches in the Routine may still run) |
| Root call returned | **Completed** + concise contract-appropriate outcome (caught nested failures remain visible in `ExecutionInspector`) |
| Root call threw an exception/error | **Failed** + recorded exception type/message and `[Inspect]` |
| Entry from an earlier `sessionId` with no recorded completion | **No recorded end (previous session)**—never shown as running, resumed or a guessed exception |
| Socket disconnected | **Last observed at HH:MM (disconnected)**—silence never implies completion |

The UI keeps three concepts distinct: (1) **live executions and pending questions** (bound to the live core process; ended without resumption if the core stops), (2) **retained inspection records** (immutable boundary snapshots in core logs, which may hold bounded `partial` previews and do not update if external files later change), and (3) **explicitly retained information** (ordinary files written by Operations/Routines and read independently by later runs).

### 3.4 Answering pending interactions (`interaction.pending` / `interaction.reply`)

Normal execution is autonomous; a prompt appears only when running code invokes `owner.ask` (directly or through `owner.choose`, which formats numbered alternatives `1..n` and `0` for none into `owner.ask`'s `String` prompt):
- Pending interactions surface inline under *Pending input* on Home, on the corresponding live row in Activity, and inside the open execution view, plus a subtle count badge in navigation when working in Configuration or Playground—requiring no modal dialog or separate chat screen. Multiple concurrent questions are independently selectable without a FIFO queue.
- Each prompt shows the requesting Operation/Routine, a link to its execution, the exact multiline `prompt` text verbatim (preserving numbering and duplicate labels without parsing them into a synthetic dropdown), a text input (`""` is valid) and **Send reply**.
- Submission sends `interaction.reply {interactionId, answer}` correlated to `(sessionId, interactionId)`, disabling duplicate Send for that interaction while in flight and refreshing `interaction.pending` and execution state on acknowledgement. Invalid replies preserve the typed text with the core error; already-answered (`stale`) questions refresh and notify the owner; uncertain deliveries across a disconnect refresh on reattach and are never automatically resent.

### 3.5 Core startup, attachment, detachment and shutdown

Attachment follows [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md) off the JavaFX thread: attach to a responsive compatible descriptor; launch the independent core process only when no endpoint responds and the per-user `FileLock` is free; wait briefly if the lock is held; on version mismatch or handshake rejection, show the actual error, **Retry** and owner-controlled stop/restart guidance without killing processes or launching a duplicate core. Closing the window detaches only (warning first only for unsaved local Configuration/Routine edits). An explicit **Stop core** action in the connection menu displays current active-call and pending-question counts, confirms they will end without automatic resumption while saved files and logs remain, and requests clean core shutdown (falling back to OS termination guidance if handshake is impossible).

## 4. Configuration: settings, preferences, retained information and Routines

Configuration makes everything the owner governs in escorIA accessible and editable **according to its nature**, reachable from the top bar and from `[Configure…]` / `[Edit Routine]` links on Operations:

### 4.1 Implementation preferences and settings

- **Implementation preferences:** lists each concrete Operation family interface (`ChooseText`, `RankText`, `RetrieveText`, `ExtractEvidence`, `SummarizeText`, `ReformulateText`, `ClassifyExamples`, `RecognizeImageText`, `TranscribeSpeech`, line-diff), showing its functional contract and all currently compatible registered Operations (both built-ins and family-conforming Routines) alongside an explicit **No preference** choice. Selecting a preference governs `operations().preferred(Family.class)`; explicit `require(id, ...)` calls and per-run overrides in Playground are unaffected. A saved preference whose target is currently unavailable stays visible with its unavailable status rather than being silently overwritten or substituted. Standalone Operations sharing similar Java types (`compare.exact` vs `compare.tokens`, or `choose.criterion.qwen` vs `ChooseText`) are not conflated into fake families.
- **Core and Operation settings:** concrete forms backed by the core's validation and atomic file persistence in per-user application data (edited as local drafts with **Save** and **Revert**, preserving drafts on validation errors and offering **Reload** or **Overwrite** if externally modified):
  - *Configured launchable applications* (`computer-applications.json` from [computer-interaction.md](operations/computer-interaction.md)): table + row detail editor for unique non-empty `id`, independent non-empty display `name`, absolute regular `executable` picker, ordered literal `arguments` list, and optional `workingDirectory`. Malformed external rows show validation errors without discarding valid entries. Re-read immediately on `computer.apps.discover` / `computer.apps.launch` without restart.
  - *Algorithm policies & resource ceilings* ([semantic-selection.md](operations/semantic-selection.md), [learning-structural.md](operations/learning-structural.md)): separate uncalibrated thresholds for `choose.ranked.lexical` and `choose.ranked.e5` (`null` when unconfigured, or expected measure/profile, finite `minimum` in `(0,1]` / `[-1,1]` and positive `lead` no larger than score span: `<= 1` lexical, `<= 2` E5); classification thresholds (`classify.examples.nearest` `minimum`/`margin` in `[0,1]`, `classify.nb` `minimumLogLead >= 0`); decimal precision/scale (`1024`), weighted-matching vertex/edge ceilings (`512`/`16384`), and allocation item/destination/edge and max budget ceilings (`256`/`128`/`32768`, `1,000,000` nodes / `10,000` ms). Loaded at core startup/restart; over-ceiling calls fail cleanly rather than truncating inputs.
  - *Optional local models & recognition engines* ([semantic-selection.md](operations/semantic-selection.md), [text-transformation.md](operations/text-transformation.md), [recognition.md](operations/recognition.md)): one shared *Local generator* page linked from all optional `llama.cpp`/Qwen Operations (enable, server executable, GGUF model path, port, context size, CPU threads, completion token cap, deadlines); *E5 encoder* page (enable, ONNX directory, intra-op threads, verified artifact/profile status); *OCR & speech* page (Tesseract `traineddata` directory, language map, pixel/concurrency ceilings; Vosk language-to-model-directory map, duration ceiling). Loaded at startup/restart (engines load lazily on use; scoring existing compatible E5 vectors does not require the encoder).
- **Applying startup-loaded settings:** saving marks affected startup-loaded settings as *Saved — takes effect after core restart* and shows a nonmodal **Restart core…** banner that checks active executions and pending questions, warns with current counts before stopping, and executes clean shutdown → launcher start → reattachment and state refresh.

### 4.2 Retained information

Information retained across executions—owner-curated associations/aliases, JSONL `LabeledText` examples, prepared representations or fitted `NbModel` files, Routine-written notes/indexes, or optional per-language extractive-summary stopword files—stays in the ordinary files and formats chosen by the Operations and Routines that produce and consume it ([APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md)). No global retained-entity database is invented:
- **Retained information** in Configuration lets the owner pick a file/directory path (or follow a known `Path` from an Operation output or setting) to **Preview text** (via `files.read-text` with explicit charset and `maxBytes`), **Open in OS default editor** (via `computer.file.open` for plain text, JSON, JSONL or CSV), or **Copy path**.
- Structured/statistical artifacts (`NbModel`, dense vectors) are inspected through the shared value viewers and regenerated explicitly by running their producing Operation or Routine (for example `classify.nb.fit`), keeping live file contents clearly distinct from historical inspection snapshots.

### 4.3 Routine authoring (`RoutineEditor` + `ApiReferencePane`)

```text
Saved Routines               | Display name: [ Launch app by query ]   ID: routine-4 (read-only)
  Launch app by query  active| Contract: ( ) Family [ ChooseText v ]
> Check path summary   edited|           (o) Standalone  In: [java.nio.file.Path] Out: [FileInfo]
  + New Routine              | ------------------------------------------------------------------
                             | protected FileInfo execute(java.nio.file.Path input) throws Exception {
                             |   return operations().require("files.properties",
                             |       java.nio.file.Path.class, FileInfo.class).call(input);
                             | }
                             | [Save] [Revert] [Apply] [Run active definition]       Ln 2, Col 10
                             | Status: Saved source differs from active definition
                             | Diagnostics (0) | Callable API & Operations [Search: apps        ]
                             |                 |  computer.apps.discover  NoInput -> ... [Copy]
```

- **Saved Routines list:** displays all saved Routine definitions (including uncompiled or invalid drafts absent from `operation.list`) with display name, read-only `routineId` (assigned by `routine.save` on first save), declared contract and explicit status (*Active & matches saved*, *Saved edits unapplied*, *Not loaded*, *Compilation failed*).
- **Declaration & Java `TextArea` editor:** sets optional display name and either a concrete family interface (fixing input/output types) or standalone reifiable Java input/output class names (`Path`, `String`, `NoInput`, `BigDecimal`, public callable-API records/enums), warning that signature changes can affect callers. Edits statements inside `execute(...)` ([CALLABLES-TECHNICAL.md](CALLABLES-TECHNICAL.md)) in a monospaced JavaFX `TextArea` (`LF` newlines for typed text, wrap off, undo/redo, `Ctrl+S`, caret line/column). On open, compares `TextArea.getText()` against the verbatim saved body from `routine.get`: if only `CRLF`/`CR` endings differ, shows an `LF`-on-save notice without modifying disk until Save; if control characters would be stripped, opens **read-only** with an explicit *Remove control characters* action or external-editor path (proof A).
- **Accessible callable documentation (`ApiReferencePane`):** searchable reference beside the editor built locally from the shared Java callable API module (listing every concrete family interface even when zero implementations are active, public `record` components, `enum` constants and `RuntimeBindings` helpers) plus live `operation.list` registrations, providing copyable `operations().require(...)` and `operations().preferred(...)` snippets.
- **Save, Apply, diagnostics & Run:** **Save** (`routine.save`) persists source and updates active-definition status without claiming unapplied code is callable. **Apply** triggers the core's supported activation path (in-process child-classloader reload or confirmed core restart) and refreshes `routine.get` and `operation.list`. Body compiler diagnostics select exact offending tokens via body-relative UTF-16 offsets (`selectRange`, deriving line/column in the UI so tabs never skew columns—proof B), while wrapper/declaration/load diagnostics show their origin without fake body highlights. Once active, the Routine is an ordinary Operation—invocable from Home, `CallableBrowser`, Playground and other Routines.

## 5. Invoking, inspecting and experimenting: shared components and Playground

### 5.1 Contract-driven input editors and value viewers

To stay extensible across any future Operation or Routine while giving clear usability for the initial repertoire, `InvocationPane` and `ValueViewers` combine a **general Java-contract layer** with **optional pluggable contract adapters** (`PresentationCatalog`):

1. **General contract-driven layer (works automatically for any Operation or standalone Routine using supported types):**
   - Inspects the declared Java `inputType` / `outputType` on the shared callable API module: `NoInput` (Run button only, `{}`), `String` (exact-string field/area), `Path` (text field + native file/directory chooser submitting absolute local path string), `URI` / `Charset` / `Instant` / `Duration` (validated string input), `boolean`, `int`/`long`, `double`, `BigDecimal` (exact decimal string), `byte[]` (RFC 4648 Base64 or bounded file read, rendered as byte count + bounded hex view without auto-decoding as text), `Enum` (`ComboBox`), `Optional`/`OptionalInt`/`OptionalLong`/`OptionalDouble` (explicit **Absent (`null`)** toggle distinct from `""` or `0`), `List<T>` and `Map<String,V>` (ordered editable `TableView` with Add/Remove/Move Up/Move Down wrapped in `SortedList` so display sorting never mutates submitted order—proof D), and public `record`s (labelled form in component order, or structured tree/table viewer).
   - **Form | Raw JSON switch:** available on every Operation reporting direct JSON invocation support (so complex inputs, `NbModel` records or custom test fixtures can always be pasted/inspected losslessly). Operations taking non-JSON in-process Java objects (e.g. a Routine accepting `BufferedImage`) disable direct Run and state they are callable in Java from other Routines.
   - **Exact string & UTF-16 offset preservation (proof E):** draft and viewer models retain the authoritative Java `String`. Overriding `paste()` on string inputs intercepts `CR` or control characters (`< 0x20` except `LF`/`TAB`, or `DEL`) before JavaFX strips them and switches that field into lossless JSON-style **Escaped mode** (`\\`, `\r`, `\uXXXX`) with an explicit *Normalize to LF* option; **Copy exact text** and **Use…** transfer the authoritative `String` directly. Read-only text viewers map `CRLF` (omitting `\r` with a removed-`CR` offset table) and render lone `CR`/control characters as 1-char Unicode Control Pictures (`U+2400`+code, `U+2421`) with a **Raw escaped** toggle so UTF-16 ranges select exact characters across `CRLF`, lone `CR`, control characters and supplementary code points.

2. **Pluggable contract enhancers for initial-repertoire types (replaceable without changing core or shell):**
   - *Files & documents:* `FileInfo` table with filter, `problems`/`limitReached` banner and path prefill; `documents.text` shows `Charset` only when `DocumentFormat` is `PLAIN_TEXT` (sending `null` automatically for `PDF`/`DOCX`) and lists `DocumentPart`s preserving empty pages; `documents.render-pdf-page` and image/screen Operations provide a zoomable `ImageView` with `dpi`, pixel dimensions and full/partial badge (keeping logical screen coordinates distinct from raster pixels); `text.line-edits.myers` adds multiline paste-and-split preview and a side-by-side `INSERT`/`DELETE`/`REPLACE` line-range table.
   - *Computer & system:* `ApplicationCatalog` table preserving duplicate display names via `ApplicationRef(kind, identity)` with `incompleteSources` notice and picker for `computer.apps.launch`; `ProgramRequest` literal argument list (preserving spaces and `""` without a shell string) and separate `stdout`/`stderr` panes displaying `truncated` and `decodingReplacement` flags; process and system/volume/screen tables with explicit units.
   - *Selection, text & evidence:* `Candidate` / `DescribedCandidate` / `TextPart` editors; ordered ranking/retrieval hit tables joining returned `id` back to original candidate text and displaying exact score + measure/profile; `TextSpan` and `Judgment` UTF-16 `[start, end)` highlighting on the recorded `TextPart` snapshot by `sourceId`; summary text separated from supporting `excerpts` (`EvidenceVerdict` labelled model assessment, not verified truth); sparse term tables and indexed float vector views.
   - *Classification, quantitative, matching, allocation & recognition:* `LabeledText` table and `NbModel` label/term-count inspector; exact `BigDecimal` outputs; `match.keys` / `match.weighted` paired tables with weights, unmatched lists and `totalWeight`; `allocate.feasible.search` status (`FEASIBLE`, `INFEASIBLE`, `NODE_LIMIT`, `TIME_LIMIT`), placements, `visitedNodes` and overflow-safe per-destination demand/capacity bars; `recognition.ocr.tesseract` word table + pixel-box overlay transformed via `imageView.getBoundsInParent()` over the **observed** entry raster (scaling with a *Partial preview* badge when downscaled, or table-only when absent—never reading `imagePath` from disk as if it were the historical raster); `recognition.speech.vosk` transcript + word second intervals.

### 5.2 Execution inspection (`ExecutionInspector`)

Every execution opens in the same `ExecutionInspector` keyed by `(sessionId, executionId)`:
- **Call tree:** groups observed calls by `parentCallId` in execution order (preserving repeated calls, branches and inclusive `System.nanoTime()` durations without summing overlapping parent/child times). Supports bounded page continuation (*Load more calls*) for Routines making hundreds of nested calls, and loads full single-call detail on selection when a batch summary omitted bulky call values to respect IPC payload limits.
- **Call boundary detail:** displays entry arguments, exit return value or thrown exception, explicit `reportEffect` entries (including partial effects before a failure), deliberate Routine logs and representation fidelity badges (`complete`, recording-bounded `partial` with true size/dimensions, `textual`, and contract stream flags).

### 5.3 Playground: evaluating technique, composition and preparation

```text
+---------------------+---------------------------------+------------------------+
| CallableBrowser     | InvocationPane                  | Comparison tray (2)    |
| [Search / filter  ] | ChooseText                      | A  choose.ranked.lex   |
| > ChooseText        | Impl: [choose.ranked.e5      v] | B  choose.ranked.e5    |
|   RankText          | Query + 4 candidates (kept)     | [+ Add from Activity]  |
|   Launch by query   | [Run]                           | [Compare selected]     |
+---------------------+---------------------------------+------------------------+
| ComparisonView: shared input, per-run call trees, aligned outputs & wall times |
+--------------------------------------------------------------------------------+
```

The Playground uses ordinary core executions (`operation.invoke` + `ExecutionProjection`) and a session-local **Comparison tray**—no separate workflow engine or automated benchmark suite—to support escorIA's three core experimental evaluations ([ARCHITECTURE.md](../ARCHITECTURE.md)):
1. **Technique comparison:** hold the family contract and input draft fixed, switch among compatible registered implementations (e.g. `rank.lexical` vs `rank.e5`, `choose.alias` vs `choose.ranked.lexical`, `text.summarize.extractive` vs `text.summarize.qwen`), and compare aligned outputs, separate measure-labelled scores (never averaging incompatible scales) and wall-clock durations.
2. **Composition comparison:** compare a direct Operation call against a Routine (or two Routines with different candidate-narrowing or validation logic) on the same goal, inspecting each run's nested call tree, intermediate values and total wall time side by side.
3. **Prepared vs on-demand work:** place both a preparation run (e.g. `classify.nb.fit`, `represent.e5`, or a background indexing Routine) and the subsequent fast consumption run (`classify.nb.fitted`, `retrieve.prepared.e5`, or a Routine reading the retained file) alongside an all-at-once run (`classify.examples.nb`, `retrieve.e5`), keeping **preparation duration** and **interaction wait time** visible as distinct measurements rather than collapsing them.

## 6. Representative end-to-end journeys

1. **Everyday use & preferred actions:** Attach on launch → run `computer.apps.discover`, launch an `ApplicationRef` via `computer.apps.launch` and observe *Dispatch reported* in Home; pin an everyday Operation and an installed Routine to **Preferred functionality** (`dashboard.json`). Run `files.discover` on `C:/Projects`, select a returned `FileInfo` row → **Use… → `files.read-text`** (`UTF-8`) → **Use… → `files.copy`** (`FAIL_IF_EXISTS`), verifying `reportEffect` on success and inline failure reporting when destination exists.
2. **Detached execution & correlated owner reply:** Start a Routine that discovers apps, narrows candidates, calls `owner.choose` on a tie, and launches the chosen app. Close the dashboard while `owner.ask` waits; reopen later to find the live execution and inline numbered prompt from `interaction.pending`. Run an unrelated `computer.system.observe` call to completion while the prompt waits, submit `"2"` via `interaction.reply`, and inspect the completed Routine's nested `owner.choose` → `owner.ask` answer and `LaunchReceipt`.
3. **Configuration, Routine authoring & retained data:** Add an entry (`id` + independent `name` + executable + literal args) to **Configured applications** and verify immediate discovery without restart. Configure `choose.ranked.lexical` (`minimum: 0.5`, `lead: 0.2`; confirm `lead: 1.5` > span is rejected), set *ChooseText* preference, and apply via warned core restart. In **Routines**, author a `ChooseText` Routine and a standalone `Path -> FileInfo` Routine using `ApiReferencePane`; omit a semicolon to verify body-relative UTF-16 diagnostic selection without exposing an invalid callable, fix, apply, and invoke directly from Home. Edit a retained `examples.jsonl` via OS editor from **Retained information** and contrast `classify.examples.nearest` (re-reads file) against `classify.nb.fitted` (unchanged until `classify.nb.fit` reruns).
4. **Playground — technique, composition & prepared-work comparisons:** Compare `rank.lexical` vs `rank.e5` and `choose.ranked.lexical` on query `"firefox"` over candidates with duplicate display labels (`b: "Firefox"`, `d: "Firefox"` yielding *No selection* on exact tie); compare on-demand `classify.examples.nb` against `classify.nb.fit` + `classify.nb.fitted` with separate preparation vs interaction timings; paste `CRLF` text into `TextPart` (Escaped mode) and verify `text.extract.regex` UTF-16 span highlight `[5, 15)`; inspect a Routine chaining `documents.render-pdf-page` → `recognition.ocr.tesseract` (`BufferedImage`) with zoomed word-box overlay on the observed nested raster; and verify `estimate.mean`/`median`, `match.weighted` (`totalWeight: 16`) and `allocate.feasible.search` (`FEASIBLE` vs `INFEASIBLE` vs `NODE_LIMIT`).

## 7. Frontend component modularity and narrow SDD seams

### 7.1 Frontend components

| Component | Responsibility | Consumes |
|---|---|---|
| `CoreClient` & `SessionModel` | Descriptor read, `hello` handshake, async request/response correlation, advisory event coalescing, reconnect off FX thread | Core TCP endpoint |
| `CatalogProjection`, `ExecutionProjection`, `QuestionProjection` | Disposable client snapshots of `operation.list`, `(sessionId, executionId)` summaries/inspections and `interaction.pending` | `CoreClient` |
| `PinsStore` | Atomic persistence of local `dashboard.json` preferred `operationId` list | User app-data file |
| `PresentationCatalog` | Optional per-Operation/per-type display names, field hints and specialized result visualizers over the general Java-type mapper | Shared Java callable API types |
| `CallableBrowser` & `InvocationPane` | Name/purpose and input-compatibility discovery, family implementation selector, Form/Raw JSON toggle, `InputEditor` and `ResultView` | Projections, `PresentationCatalog` |
| `ExecutionInspector` & `ComparisonView` | Paged `parentCallId` call tree, per-call detail viewer, fidelity badges and side-by-side Playground comparisons | `ExecutionProjection`, `PresentationCatalog` |
| `HomeView` & `ActivityView` | Welcome view, paged cross-session execution list and inline `interaction.reply` controls | Projections, `PinsStore` |
| `ConfigurationView` & `RoutineEditor` | Preference/settings forms, retained-file access, `TextArea` Routine editor, UTF-16 diagnostic navigator and local `ApiReferencePane` | `CoreClient`, `CatalogProjection`, shared Java callable API types |
| `LifecycleController` | Attach/launch sequence, active-work-warned core stop and settings/Routine restart flow | `CoreClient`, core launcher |

### 7.2 Narrow wire seams for Stage 1 SDD / implementation

The dashboard builds strictly on [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md) (`hello`, `operation.list`, `operation.invoke`, `routine.get`, `routine.save`, `execution.list`, `execution.inspect`, `interaction.pending`, `interaction.reply`, `execution.changed`, `interaction.requested`) without amending any owning specification here. Stage 1 SDD / implementation should settle five narrow wire-level details implied by those contracts:
1. **Saved Routine listing & body offsets:** listing saved Routine IDs/declarations (including uncompiled/invalid drafts absent from `operation.list`) so `routine.get` can reopen them across restarts, plus body-relative UTF-16 diagnostic offsets from the wrapper compiler (and reload trigger if in-process reload is selected).
2. **Direct-conversion parity for standalone Routines:** applying the core's explicit JSON converters (`NoInput`, `Path`, `URI`, `Charset`, `BigDecimal`, `Instant`, `Duration`, `byte[]`, enums, optionals, collections and public `record`s) uniformly to standalone Routines as well as built-ins, exposing whether direct JSON invocation is supported.
3. **Session-qualified, bounded inspection:** `(sessionId, executionId)` addressing on `execution.list` / `execution.inspect`, with call-list pagination and single-`callId` detail lookup so 500+ call Routines and sizeable retained values stay reachable within bounded IPC messages.
4. **Core-validated preferences & settings over IPC:** narrow read/save requests for family preferences and per-implementation settings files so the dashboard preserves its IPC-only process boundary.
5. **Graceful stop request:** an authenticated clean-stop request (such as `core.shutdown`, exercised in [PR #19](../../.agents/worker/technical-feasibility/core-ipc/REPORT.md)) for deliberate Stop/Restart actions, with OS termination as fallback.

## 8. Verification

### 8.1 Executed mechanism proofs

[`DashboardProofs.java`](../../.agents/orchestrator/dashboard-design/proofs/DashboardProofs.java) ([`evidence.txt`](../../.agents/orchestrator/dashboard-design/proofs/evidence.txt)) ran on Windows 10 (Temurin OpenJDK 25.0.5.1, Gluon JavaFX 25.0.5.1 SDK SHA-256 `155946983c98…`), passing **28 of 28 checks**:
- **A (`A1`–`A2`):** `TextArea` preserves `LF`, tabs, non-BMP pairs and `U+2028`/`U+0085`, normalizes `CRLF` → `LF`, drops lone `CR`, `NUL`, `BEL`, `FF`, and indexes `selectRange`/`getLength` in UTF-16 units → Routine editor open/save rules (§4.3).
- **B (`B1`–`B8`):** `Diagnostic` offsets locate exact tokens in `LF`, `CRLF`+tab+emoji and lone-`CR` bodies; `javac` columns expand tabs (`33` vs char `12`); unbalanced braces fall outside the body → body-relative UTF-16 offset navigation (§4.3).
- **C (`C1`–`C5`):** fresh child `URLClassLoader` reload (~70–90 ms single-method Routine) lets running calls finish on the prior instance while new lookups resolve the new class and failed edits leave the active definition intact (§4.3).
- **D (`D1`–`D2`):** default `TableView.sort()` mutates backing list order; `SortedList` preserves submitted order while sorting display (§5.1).
- **E (`E1`–`E7`):** overridden `paste()` intercepts `Ctrl+V` before `CR`/control stripping; Unicode Control Pictures (`U+2400`+code, `U+2421`) and removed-`CR` offset maps preserve exact `selectRange` spans; JSON-escaped mode round-trips `CRLF`, lone `CR`, `NUL`/`BEL`/`FF` and backslashes losslessly (§5.1).

### 8.2 Required Windows implementation checks

Verify on the packaged Windows Stage 1 build alongside [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md) and [READINESS.md](READINESS.md):
- Exercise Home preferred functionality (including unavailable pins), name/purpose and input-compatibility discovery, contextual **Use…** value handoff, and all four end-to-end journey groups in section 6 against real Operations and contract fixtures.
- Invoke every built-in shape and a standalone `Path`-input Routine from both Form and Raw JSON modes (`documents.text` `PDF` sending `charset: null`, `computer.program.run` empty args and `null` vs `""` `stdin`, `BigDecimal`/long bounds, duplicate candidate labels, `CRLF`/lone-`CR`/control-character strings).
- Inspect a >500-call Routine and sizeable retained values across call paging and per-call detail fetches; verify exact string copy, reuse and UTF-16 span highlights on `CRLF` and supplementary-character sources; verify zoomed OCR box overlay on full and `partial` observed rasters.
- Verify settings validation/save (configured app `id` + `name` round trip, chooser `lead` > score-span rejection, active-work warning before restart), Routine save/diagnostic/activation flows, inline detached `owner.ask` correlation across close/reopen, native Windows file choosers, keyboard navigation and virtualized table responsiveness.
