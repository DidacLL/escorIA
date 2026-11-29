# Stage 1 dashboard functional design

The owner experience accepted in [Plan #51](https://github.com/DidacLL/escorIA/pull/51) uses the core and repertoire contracts integrated in [Plan #57](https://github.com/DidacLL/escorIA/pull/57). Basis: [NORTHSTAR.md](../../NORTHSTAR.md), [STAGE-1.md](../../STAGE-1.md), [PRODUCT.md](../PRODUCT.md), [PRODUCT-MAP.md](../PRODUCT-MAP.md), [ARCHITECTURE.md](../ARCHITECTURE.md), [CALLABLES.md](CALLABLES.md), [APPLICATION.md](APPLICATION.md), [CALLABLES-TECHNICAL.md](CALLABLES-TECHNICAL.md), [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md), [TECHNOLOGY.md](TECHNOLOGY.md), [READINESS.md](READINESS.md), and the [initial Operation designs](operations/README.md). Visual refinement and the separate Stage 2 companion belong to Stage 2.

---

## 1. Application role and design principles

In Stage 1, the JavaFX dashboard is the complete owner interface to escorIA on the desktop. An owner of any technical background uses the same application to run useful actions, see what escorIA is doing or has done, manage retained information and configuration, write raw-text Java Routine bodies when assembling new behaviour, and evaluate techniques or compositions in the Playground.

1. **One callable model (`Operation`, including `Routine`).** Built-in Operations and installed Routines are both Operations ([CALLABLES.md](CALLABLES.md)). Either can provide a complete everyday action, implement a shared family contract, or be called inside another Routine. Discovery and navigation follow owner tasks—using, tracking, configuring and experimenting—rather than the categories of the initial repertoire. Conversational interaction, if added, is another Operation or Routine.
2. **Everyday use first, detail on demand.** Ordinary invocation and the Playground share the same callable browser, input controls, outcome viewers and execution inspector. From Home, an action presents its human name, short purpose, only the inputs its contract requires, and its plain, accurate outcome with a quiet **Details** link. Implementation overrides, Raw JSON inputs, nested call trees, timings and side-by-side comparisons live in **Details** and the **Playground**.
3. **Interactions follow actual contracts.** Each Operation defines what input it accepts and what its result means: an OS dispatch, file change, returned text/table/image/number, resolved choice, or an explicit owner question (`owner.ask`). Combining multiple steps or transforming one Operation's output into another's input belongs in a **Routine**; reusing prior work across runs happens through ordinary retained files (or copying an already compatible value in Playground).
4. **Strict core boundary and proportional JavaFX.** The resident core owns execution, pending interactions, settings validation, Routine compilation/loading and observation logs ([APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md)). The dashboard communicates solely over local TCP/JSON IPC and uses standard JavaFX 25 controls (`SplitPane`, `ListView`, `TableView`, `TreeTableView`, `TextField`, `TextArea`, `ComboBox`, `CheckBox`, `FileChooser`, `DirectoryChooser`, `ImageView`, `BarChart`).

---

## 2. Window organization and navigation

A single resizable JavaFX window provides a persistent top bar—four task destinations plus core connection and pending-question status—above a `SplitPane` working area:

```text
+------------------------------------------------------------------------------------+
| escorIA     Home   Activity   Configuration   Playground    Questions (1)  Core v  |
+------------------------------------------------------------------------------------+
| Working area: destination list/overview paired with invocation, editor or details  |
+------------------------------------------------------------------------------------+
```

| Destination | Owner task | Working area |
|---|---|---|
| **Home** | Run preferred actions, reach any callable by name or file/text context, see relevant application status, answer pending questions, and check ongoing or recent work | Preferred actions, search/context bar, status summary, **Needs an answer**, **Ongoing work**, and **Recent outcomes**; opens the shared invocation/outcome pane beside the overview. |
| **Activity** | Track work running in the core (from any frontend) and inspect past executions across sessions | **Current work** and paged **Recorded work** (`execution.list`), inline question reply, and the shared result/call inspector (`execution.inspect`). |
| **Configuration** | Inspect and edit retained information paths, configured apps, family preferences, Operation/engine settings, and saved Java Routines | Searchable section list (**Information**, **Configured applications**, **Preferred implementations**, **Operation settings**, **Routines**) paired with concrete forms or a plain `TextArea` Routine editor. |
| **Playground** | Invoke functionality with explicit implementation or input variations, inspect nested calls and timings, and compare runs | Callable browser, invocation pane (with implementation selector and Form / Raw JSON toggle), **Selected runs** tray, and `ExecutionInspector` / `ComparisonView`. |

Switching destinations preserves current selection, search text and unsaved drafts. Arriving `execution.changed` and `interaction.requested` updates refresh summary rows and header counts without stealing focus or opening modal popups.

---

## 3. Everyday use: Home, Activity, owner questions and core lifecycle

### 3.1 Welcome screen (Home)

Home is the initial view after attaching. On a fresh installation, **Preferred actions** starts empty with a single **Browse functionality** action rather than pre-populated defaults or a setup wizard:

```text
escorIA     Home   Activity   Configuration   Playground      Questions (1)  Core v
------------------------------------------------------------------------------------
What would you like to do?
[ Find by name or purpose, or enter path / URI / text...     ] [Pick file] [Browse]

Preferred actions                                                            [Edit]
  [ Open a file ]   [ Summarize text ]   [ Backup project notes ]
  [ Read clipboard text ]                                        [+ Add preferred]

Needs an answer
  Open app by name — Open which application?
    1. VSCodium [C:/Tools/VSCodium/VSCodium.exe]
    2. My editor [my-editor]
  Answer (1..2, or 0 for none): [ 2                    ] [Send]          [Inspect]

Ongoing work                                 Work continues if you close this window
  Open app by name           Waiting for answer                          [Inspect]
  Prepare project passages   Running since 14:02                         [Inspect]

Recent outcomes                                                     [All activity]
  Backup project notes       Copied 12 files to D:/Backups/Notes         [Details]
  Open a file                Open requested for C:/Notes/a.pdf           [Details]
  Copy file                  Failed: report.pdf already exists           [Details]

Status: Core connected • 49 built-ins available (optional E5 & Qwen not configured) [Configure]
```

- **Preferred actions:** an owner-ordered list of callable targets—either a concrete `operationId` (built-in Operation or installed Routine) or a concrete `family` contract (such as `SummarizeText` or `ChooseText`)—stored atomically in `%LOCALAPPDATA%\escorIA\dashboard.json`. If a pinned Routine is unloaded, an optional engine is unavailable, or a pinned family has no available implementation, the shortcut stays visible as *Unavailable* with **Remove** and **Open in Configuration** rather than substituting an unrelated action.
- **Reaching functionality by name or context:**
  - *Search and context bar:* typing filters callables case-insensitively by display name, plain description, accepted input kind and ID (grouping family implementations under their family entry alongside standalone Operations) while simultaneously offering an explicit *Use as path / URI / text input…* option whenever the typed or pasted string fits direct context, alongside a native **Pick file / folder** button. Empty search browses all callables.
  - *Prefilling context:* offer a path, URI or text shortcut only where the editor for the advertised direct key knows the applicable field. Let the owner review that field and any other required arguments before Run. Every callable remains discoverable by name, including those that accept input only from Java.
- **Relevant application information:** a calm status line summarizes core connection state, count of currently callable definitions, and whether optional local engines (E5, local generator, OCR, speech) are active or unconfigured, linking directly to **Configuration**—without background system polling or live CPU/RAM gauges (`computer.system.observe` runs explicitly when invoked).
- **Ordinary invocation and truthful outcomes:**
  - The action pane shows the readable title, purpose, applicable fields and a specific action verb such as **Copy file**. A pinned ID stays explicit. A family shortcut shows the core’s preview and sends the family itself. Choosing **Use once** adds the selected `implementationId` to that request. Home and Playground share this behaviour. §7.2 gives the request, result and recovery when availability or the direct contract changes.
  - Outcomes state only what the contract establishes: OS handoffs report dispatch (*"Open requested for `C:/Notes/a.pdf`"*, never claiming the external app loaded the document); `computer.program.run` returning exit code `2` or `TIMED_OUT` renders as a returned `ProgramResult` with its output and flags rather than an escorIA crash; empty choices, summaries or transcripts render as ordinary empty/unresolved outcomes; thrown call failures state the plain error with full exception and nested-call context under **Details**. Request validation errors before execution keep the user's input in place without creating an execution row.

### 3.2 Answering owner questions (`interaction.pending` / `interaction.reply`)

Established functionality runs autonomously. When a running Operation or Routine calls `owner.ask` (directly or through `owner.choose`, which formats `1..n` and `0` into `owner.ask`'s prompt):
- The persistent **Questions (N)** indicator updates, and the question appears inline under **Needs an answer** on Home, on the waiting row in **Activity**, and inside that execution's inspector. Multiple concurrent questions are selectable and answerable in any order while unrelated executions continue.
- Each card shows the requesting Routine/Operation name, the exact multiline `prompt` verbatim (preserving duplicate labels and numbering), a `TextField` (`""` is valid), **Send**, and **Inspect**.
- **Send** submits `interaction.reply {sessionId,interactionId,answer}` for this card. Disable duplicate Send in flight. On `{accepted:true,interactionId}`, refresh pending questions and the originating run. `INVALID_ANSWER` leaves the draft beside the error. `STALE_INTERACTION` refreshes the card after another client answered or the session ended. After a lost acknowledgement, reconnect and offer Send again only if that question still appears in the authoritative pending list.

### 3.3 Activity, three kinds of state, and core lifecycle

**Activity** lists top-level invocations in **Current work** and paged **Recorded work** (`execution.list`, newest first, filterable by callable name/ID or root failure, with **Load older**), offering **Inspect** and **Add to comparison** on every row so live, detached or historical runs can be examined or sent to Playground's tray. Nested Operation calls appear inside the selected run's inspector rather than cluttering top-level activity. The UI keeps three kinds of state distinct:

| State kind | Lifespan & meaning | Owner actions |
|---|---|---|
| **Live execution & pending question** | In-memory in the current core `sessionId`; continues while dashboard is closed; ends without automatic resumption if the core stops | Observe progress, answer pending `owner.ask`, inspect completed nested calls so far. |
| **Recorded inspection log** | File-backed observations (`execution.inspect` by `(sessionId, executionId)`) surviving detach and core restart | Reopen root/nested inputs, outputs, timings, `reportEffect` entries and failures. Entries from an ended core session with no exit record show **No recorded end (previous session)**. |
| **Retained information** | Ordinary files explicitly read/written by Operations and Routines | Inspect or edit the actual file via **Configuration -> Information** or file Operations; independent of past inspection logs. |

**Startup, detach and Stop core** follow [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md) off the JavaFX thread:
- Read `%LOCALAPPDATA%\escorIA\core.json` and attempt `hello`. Attach if compatible; if no core responds and `core.lock` is free, launch the packaged core process independently and attach; if `core.lock` is held or handshake fails (e.g. version mismatch), show the exact attachment error with **Retry** and owner-controlled stop/restart guidance—never killing PIDs or starting a second core.
- On disconnect, mark live rows *Last observed at HH:MM*, disable core-dependent actions while preserving local form/editor drafts, and offer **Reconnect** (re-querying current snapshots rather than replaying events). Closing the window detaches cleanly (prompting only if Configuration or a Routine has unsaved local edits).
- **Stop core…** shows current active-execution and pending-question counts. Confirming ends that session’s work and questions. Saved files and recorded observations remain accessible. The lifecycle controller follows the stop/acknowledgement/lock sequence in §7.2.

---

## 4. Configuration: retained information, preferences, settings and Routines

**Configuration** groups everything the owner governs into concrete pages with draft editing (**Save** / **Revert**), preservation of edits on validation errors, external-modification checks before overwrite (**Reload** vs **Overwrite**), and a clear **Restart core…** prompt when saved startup-loaded changes await activation.

### 4.1 Information (retained files)

Reusable information—aliases, corrections, `LabeledText` example sets, prepared representations, fitted models and notes—stays in ordinary files chosen by the Operations and Routines that read or write them ([PRODUCT.md](../PRODUCT.md), [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md)):
- Lists owner-bookmarked file/folder paths alongside paths referenced in settings or recent `files.write-*` / `reportEffect` observations, with a native path chooser to open any local path.
- Plain-text, `.json`, `.jsonl` and `.csv` files can be previewed read-only (`files.read-text` with explicit charset and `maxBytes`, checking `files.properties` size and offering to adjust `maxBytes` within IPC bounds or open externally when a file exceeds the limit), opened in the owner's default OS editor (`computer.file.open`), or path-copied; these actions execute and record as ordinary observed Operation calls.
- Structured computational artifacts (`NbModel`, `MeanState`, `SparseText`/`DenseText` JSONL rows) can be inspected in readable tables (profile, labels/counts, sum/count, hash/dimensions) and regenerated by opening the Operation or Routine that produces them (`classify.nb.fit`, `estimate.mean.update`, `represent.*`).

### 4.2 Configured applications, preferred implementations and Operation settings

| Page | Editable controls & validation | When effective |
|---|---|---|
| **Configured applications** | Table + detail form for `computer-applications.json` ([computer-interaction.md](operations/computer-interaction.md)): unique `id`, `name`, existing regular `executable` path, ordered literal `arguments` list, optional existing `workingDirectory`. Malformed external rows show errors without hiding valid entries. | **Immediate** on next `computer.apps.discover` / `launch`. |
| **Preferred implementations** | Per concrete family (`RankText`, `RetrieveText`, `ChooseText`, `ExtractEvidence`, `SummarizeText`, `ReformulateText`, `ClassifyExamples`, `RecognizeImageText`, `TranscribeSpeech`, `IdentifyLineEdits`), choose an available compatible registration (built-in or Routine) or *No preference*. Unavailable saved choices remain visible with their reason. | **Immediate** for subsequent Java and IPC family resolutions. Already running calls and explicit ID choices keep their bindings. |
| **Ranked choosers & classifiers** | Separate policies for `choose.ranked.lexical` (`minimum` in `(0,1]`, positive `lead <= 1`) and `choose.ranked.e5` (`minimum` in `[-1,1]`, positive `lead <= 2`, bound to profile)—keeping *Unconfigured* distinct from saved values; `classify.examples.nearest` minimum/margin in `[0,1]`; `classify.examples.nb` minimum log lead `>= 0`. | Core startup / **Restart core**. |
| **Optional engines & recognition** | **E5 encoder** (enable, model directory, intra-op threads, verified hash/profile read-only); **Local generator** (one shared `llama-server`/Qwen page linked from all five `*.qwen` Operations: enable, binary/GGUF paths, port, context, threads, token cap, startup/queue/request deadlines); **OCR & speech** (Tesseract `traineddata` dir, language map, pixel/concurrency caps; Vosk language-to-model-dir map, duration cap); optional extractive-summary stopword files. Offline local files only. | Core startup / **Restart core** (models load lazily on use). |
| **Quantitative & structural ceilings** | Decimal max precision/scale (`1024` initial); weighted-match vertex/edge ceilings (`512` / `16,384`); allocation item/destination/edge ceilings (`256` / `128` / `32,768`) and max budgets (`1,000,000` nodes / `10,000` ms). | Core startup / **Restart core**. |

### 4.3 Routine authoring: raw-text Java method-body editing

Routine authoring is a configuration page for creating and editing Routines in raw Java text ([STAGE-1.md](../../STAGE-1.md), [CALLABLES-TECHNICAL.md](CALLABLES-TECHNICAL.md))—a straightforward method-body editor with callable reference information, not an IDE:

- **Saved Routines list (`routine.list`):** displays all saved definitions—including uncompiled or broken drafts absent from `operation.list`—with readable name, `routineId`, signature/family, and two distinct status indicators: **loaded state** (*Active — matches saved*, *Active — older version loaded*, *Not loaded*) and **saved-source state** (*Unchecked*, *Compiles*, *Compile error*), with a separate local *Unsaved edits* marker. Show any `activationProblem` even when the saved source compiles.
- **Declaration & raw-text body (`routine.get` / `routine.save`):**
  - *Declaration fields:* `Display name`, read-only `routineId` (assigned by the core on first save), and either a concrete **Family** selector (fixing input/output types and showing family semantics across all 10 family interfaces, including `ReformulateText` even when optional `text.reformulate.qwen` is disabled) or **Standalone** input/output Java types selected or typed from the public callable API.
  - *Method-body editor:* collapsible read-only generated wrapper/imports header, read-only `execute` signature with the declaration’s concrete Java input and return types, a plain monospaced JavaFX **`TextArea`** (`wrapText = false`, standard undo/redo, clipboard, selection and `Ctrl+S`) containing only the editable body statements, and `}`.
  - *Callable reference side list:* searchable read-only list of registered Operations (`id`, family, Java input/output types, description) and bundled public callable API records, enums, family interfaces and `RuntimeBindings` helpers (`operations().require(...)`, `operations().preferred(...)`, `reportEffect(...)`) read statically from the shared callable API module.
- **Save, diagnostics and activation:**
  - **Save** submits `displayName,declaration,body`, plus `routineId,baseRevision` on edit. Keep the exact saved text and revision. On `REVISION_CONFLICT`, fetch the current source using `routine.get`, compare it with the draft and submit a deliberate replacement against the revision just read. A compile error is a durable save with diagnostics. Keep later local edits if a response arrives after typing. Apply a body diagnostic only to its exact revision, using its half-open UTF-16 offsets (including zero-width positions). Map CRLF offsets to displayed LF text; if the control cannot faithfully represent the range, show the exact escaped saved text and location. Tabs and surrogate pairs count in UTF-16. Wrapper/declaration diagnostics without a body range show their message. Disclose omitted diagnostics and any text normalization before saving edited source.
  - **Run active** uses the loaded registration and displays its revision. **Apply (Restart core…)** warns about current work, pending answers and broken saves, then follows §7.2. Refresh both lists after the new handshake. A valid edit takes effect when loaded; a broken or unsuccessfully installed definition stays editable. A pin to that unloaded ID shows its status in Configuration.

---

## 5. Invocation controls, result viewers, inspection and Playground

### 5.1 Direct-input editors and result viewers

The input to a Java call, the JSON used to start a direct call and the value recorded for inspection serve different purposes. A Java Routine can pass a `BufferedImage` inside `OcrInput`. A direct OCR request supplies an image path and acquisition parameters. Its entry observation contains the pixels that the core actually acquired. [Direct and observed representations](operations/README.md)
- **Choose the editor from `directInput`.** For a known key, offer its labelled form and **Raw JSON** over the same lossless input draft. For an unfamiliar key on any built-in or loaded Routine, show `description` and `example` beside an editable JSON field with **Use example**, syntax errors and the core’s field/reason on rejection. Submit `arguments.input` as the JSON value, including when it is a scalar. A null `directInput` shows *Callable from Java only*, its Java signature and the Routine editor link. A disabled registration shows its separate availability reason.
- **Keep the owner’s values intact.** Preserve exact integers and decimal strings, array order, nulls, empty strings and escaped controls. If **Form** would normalize the raw value, keep Raw JSON active. Display sorting uses a `SortedList` over editable rows; only explicit row moves change submitted order. **Not supplied** controls follow each field’s documented representation.

| Repertoire area | Input controls | Result presentation & contract fidelity |
|---|---|---|
| **Files & documents** ([files-documents.md](operations/files-documents.md)) | File/directory pickers + absolute `Path` field, `maxDepth`/`maxEntries`, `charset` (enabled for `PLAIN_TEXT` / text I/O; `null` for `PDF`/`DOCX`), `maxBytes`/`maxChars`, `Collision` (`FAIL_IF_EXISTS`/`REPLACE`), Base64 or bounded file picker for bytes, 1-based PDF `pageNumber`/`dpi`/`maxPixels`, ordered `before`/`after` line lists. | Filterable `FileInfo` table with separate `problems` and `limitReached` banner; `DocumentPart` list preserving `SourceRef(path, pageNumber)` including blank pages; zoomable `ImageView` with source/DPI/dimensions and complete/partial badge; two-column Myers diff table highlighting zero-based half-open line ranges. |
| **Computer & owner** ([computer-interaction.md](operations/computer-interaction.md)) | `NoInput` **Run**, `ApplicationRef(kind, identity)` selector with explicit **Discover / Refresh applications** button (running `computer.apps.discover` visibly on click rather than on form open, plus direct `(kind, identity)` entry/prefill), `Path`/`URI` field, `ProgramRequest` executable + literal `arguments` table (preserving spaces and `""`) + optional `workingDirectory`/`stdin` + `charset`/`timeoutMillis`/`maxBytesPerStream`, `ImageRequest`, `ScreenRegion` (logical screen units), `SystemRequest`, `OwnerQuestion` / `OwnerChoiceRequest`. | `ApplicationCatalog` keeping duplicate names distinct by `(kind, identity)` + `incompleteSources`; `LaunchReceipt`/`DispatchReceipt` reporting dispatch only; `ProgramResult` with `EXITED`/`TIMED_OUT`, `exitCode`, `processAliveAtReturn`, and `stdout`/`stderr` truncation/replacement flags; clipboard presence vs `""`; `ProcessSnapshot` & `SystemObservation` tables; inline `owner.ask` reply. |
| **Semantic selection** ([semantic-selection.md](operations/semantic-selection.md)) | `TextPair`, `TextInput`, `EncodeTextRequest` (`QUERY`/`PASSAGE`), `SelectionRequest`/`RetrievalRequest` (`query`, `TextCandidate(id, text, aliases)` table, `limit`), `CriterionChoiceRequest` (distinct from `ChooseText`), prepared retrieval JSON/records, `JudgeRequest` (`CONTAINS_LITERAL`/`CONTAINS_REGEX`/`MATCHES_REGEX`, `ignoreCase`), `EvidenceClaim`. | `Score(measure, value)` with explicit measure/profile (never probability); rank/hit tables joining `id` back to supplied candidate text; `ChoiceResult` joined to candidate or *No selection*; `SparseText` terms / 384-float `DenseText` values; `Judgment` UTF-16 match range highlighted accurately on `LF`/`CRLF` text via removed-`CR` offset mapping (Raw JSON fallback for lone `CR`/stripped controls); `EvidenceVerdict` (`SUPPORTED`/`CONTRADICTED`/`UNDETERMINED`) labelled as model assessment, not truth. |
| **Text transformation** ([text-transformation.md](operations/text-transformation.md)) | Ordered `TextPart(sourceId, text)` table; `regex` + `captureGroup` + `maxMatches` or `criterion` + `maxMatches`; `SummaryRequest` (`focus`, `languageTag`, `maxChars`); `LineFormatRequest` (`BULLETS`/`NUMBERED`/`PARAGRAPH`) or `ReformulationRequest` (`purpose`, `languageTag`, `maxChars`). | `TextSpan` table whose row selection highlights the exact UTF-16 `[start, end)` substring in the recorded `sourceId` snapshot using removed-`CR` offset mapping on `CRLF` text (and Raw JSON view when source contains lone `CR` or control chars stripped by `TextArea`); summary `text` shown separately from verbatim `excerpts`; side-by-side original vs reformulated text. |
| **Learning & structural** ([learning-structural.md](operations/learning-structural.md)) | `ClassifyExamplesRequest` (`text`, `LabeledText` table preserving duplicates), `FitNbRequest`, `ClassifyNbRequest` (`NbModel` JSON/viewer), decimal-string `Observations` / `MeanState` / `UpdateMeanRequest` (plain regex-validated `String` preserving scale), `MatchKeysRequest`, `WeightedMatchRequest` (`leftIds`, `rightIds`, `PairEvidence` `1..1,000,000`), `AllocationRequest` (`items`, `destinations`, `maxNodes`, `maxMillis`). | `Classification` label or *No label*; `NbModel` profile and per-label `documentCount`/`termCounts`; exact `BigDecimal` `Estimate`/`MeanState`; `Correspondences` paired/unmatched tables and exact `totalWeight`; `AllocationResult` distinguishing `FEASIBLE` (with placements and exact per-destination demand/capacity totals), `INFEASIBLE`, and unresolved `NODE_LIMIT`/`TIME_LIMIT`. |
| **Recognition** ([recognition.md](operations/recognition.md)) | Direct OCR: `imagePath`, ordered `languageTags`, `OcrLayout` (`AUTO`/`SINGLE_BLOCK`/`SPARSE_TEXT`), `maxPixels`. Speech: `recording` WAV path, `languageTag`, `maxDurationSeconds`. | OCR text + `OcrWord` table + pixel-box overlay over the **observed entry raster**, with the original-to-preview and preview-to-view transforms described below. Speech `Transcript` text + `SpeechWord` second intervals (`startSeconds`, `endSeconds`, nullable `confidence`). |

**OCR geometry.** Read the selected call’s recorded `OcrInput.image` and output words. Let the original raster be `W × H` and the recorded PNG be `P × Q` (the original size for a complete PNG, or `previewWidth × previewHeight` for a downscaled preview). An original box corner `(x,y)` maps to `(xP/W,yQ/H)` in the preview. Map those coordinates proportionally into the displayed image bounds, adding their actual minimum X/Y in the overlay’s coordinate space; transform both corners after zoom or resize. For a 2000 × 1000 entry shown as a 500 × 250 preview at 750 × 375 on screen, original x=400 is 100 preview pixels and 150 displayed pixels from the image’s left edge. Label partial previews. If pixels or dimensions are missing, keep the word table with original coordinates. `sourceImagePath` is provenance; the viewer does not reopen it.

### 5.2 `ExecutionInspector` and Playground `ComparisonView`

```text
+---------------------+---------------------------------+------------------------+
| Callable browser    | Invocation (Playground)         | Selected runs (3)      |
| [Search / filter  ] | Rank text                       | A  rank.lexical        |
|   RankText          | Impl: [rank.lexical          v] | B  rank.e5             |
|   ChooseText        | Mode: [Form | Raw JSON]         | C  choose-app-routine  |
|   ClassifyExamples  | Query & candidates ...    [Run] | [Compare selected]     |
+---------------------+---------------------------------+------------------------+
| ExecutionInspector (call tree & values) or ComparisonView (aligned runs)       |
+--------------------------------------------------------------------------------+
```

- **ExecutionInspector** builds a virtualized tree from recorded call and parent IDs (§7.2). Selecting a call shows its actual entry, returned value or failure, reported effects and deliberate logs, with inclusive `elapsedNanos` when available. A deferred detail offers **Load details**. Label each retrieved observation `complete`, `partial` (available portion, extent when known and reason), `textual` (description) or `unavailable` (capture failure and reason).
- **Use as input** is an explicit copy into an editable draft. Enable it only for a fetched `complete` observation whose non-null `directInputKey` equals the target’s currently advertised key. Run still requires normal submission and core validation. For example, `estimate.mean.update` can return `{"count":4,"sum":"50"}` keyed `MeanState.v1` for `estimate.mean.prepared`. A Java `BigDecimal` sum represented as `"1E+3"` keeps its negative scale in a complete observation with no key, including the enclosing state. Show it exactly and leave reuse unavailable. A complete raster also lacks a reuse key. **Run again** may reopen a still-compatible local direct draft; an old path would acquire today’s file on a new explicit run.
- **Playground `ComparisonView`:** compares any executions added to the session-local `Selected runs` tray (from Playground, **Activity**, or `ExecutionInspector`), displaying per-run headers, inputs (collapsing only complete inputs with verified equal type, representation and exact value; keep partial, deferred or incomparable inputs visible separately), outcomes, elapsed wall durations (table + optional `BarChart`) and nested `parentCallId` call trees without inventing quality scores or an automatic "winner". Supports both **standalone comparative pairs** (`compare.*`, `estimate.mean` vs `estimate.median`, `judge.text-condition` vs `judge.support.qwen`, `text.extract.regex` vs `ExtractEvidence`, `match.keys` vs `match.weighted`, `rank.*` alongside `choose.*`) and escorIA's three core evaluation patterns ([ARCHITECTURE.md](../ARCHITECTURE.md)):
  1. **Technique substitution:** compatible family implementations on the same supplied input (aligning `ScoredId` ranks by candidate `id` while keeping distinct `Score.measure` values in separate columns).
  2. **Routine composition:** side-by-side outcomes and nested `parentCallId` call trees for alternative Routines solving the same task (never summing overlapping/nested inclusive call durations).
  3. **Advance preparation vs direct execution:** pairing preparation runs (`classify.nb.fit`, `represent.*`, `estimate.mean.update`, including earlier recorded runs added from **Activity**) and reuse runs (`classify.nb.fitted`, `retrieve.prepared.*`, `estimate.mean.prepared`) against direct runs (`classify.examples.nb`, `retrieve.*`, `estimate.mean`), keeping preparation duration and interactive query wait distinct.

---

## 6. Representative journeys

1. **Open a file from Home.** A pinned *Open a file* opens a path picker. For the owner’s confirmed choice the pane sends `operation.invoke {"operationId":"computer.file.open","directInputKey":"Path.v1","arguments":{"input":"C:/Notes/a.pdf"}}`. Acceptance returns `sessionId,executionId,operationId`; Home follows that run to its recorded `DispatchReceipt.target` and shows *Open requested for C:/Notes/a.pdf*. **Details** opens that exact call. A request error leaves the draft in place; a later OS error is a failed call. A *Backup project notes* Routine can instead return *Copied 12 files* and expose its nested `files.discover`, `files.copy` and reported effects. A program returning exit code 2 shows the code and captured streams.
2. **Leave a Routine running, then answer it.** Start an installed *Open app by name* Routine with `String.v1` and `"editor"`. Its Java body reads the alias file and calls `computer.apps.discover`. With two candidates requiring owner input, it keeps the original ordered application references and calls `owner.choose`, which calls `owner.ask`. Close the window. In the live core the question remains bound to that nested call while an independent `computer.system.observe` invocation can finish. On reattach, `interaction.pending` supplies the exact prompt and `sessionId,executionId,callId,interactionId`. The card sends the answer `"2"` as in §3.2. Only this wait resumes. The built-in Routine returns zero-based index 1; the outer Routine uses that entry’s actual `ApplicationRef` for `computer.apps.launch`, reports the dispatch and can save the alias to its chosen file. A **No selection** result skips launch. **Details** shows the nested calls and effects as recorded. A core restart ends the wait.
3. **Change configuration and a Routine.** Add *My editor* in `computer-applications`. Its ID, executable and literal argument `"--new-window"` become available on next discovery. Save a lexical chooser policy (`measure:"lexical-relevance-jaccard-v1", minimum:0.5, lead:0.2`); `lead:1.5` yields `INVALID_SETTINGS`. A competing edit yields the revision conflict flow in §7.2. From Routines, create *Classify note*, a `String → Classification` Routine whose body calls `files.read-text` on the owner’s examples, parses the labelled rows and calls `operations().preferred(ClassifyExamples.class)`. Save, restart, then pin the active ID. Introduce a missing semicolon and save again. The saved revision shows the compiler error while **Run active** still invokes the older loaded revision. Restarting with the error leaves this source editable and the pin unavailable. Correct it, save and restart to activate the new revision. Editing the examples file changes the next run that reads it; a Routine using a retained fitted model needs a new fit to incorporate that change.
4. **Compare actual executions.** Submit the `RankText` family with a one-run `implementationId:"rank.lexical"` and `SelectionRequest.v1`. Use query `firefox` over a: Mozilla Firefox, b: Firefox, c: Notes, d: Firefox (empty alias lists). Lexical rank returns b, d, a, c with Jaccard scores 1, 1, 0.5, 0. When available, run the same family with `rank.e5` and inspect its actual order and measure. Add either run later from recorded Activity. The tray retains each session/execution pair, even across core restart within the open dashboard. Open its recorded calls, page in details, and align by recorded candidate ID. A `choose.ranked.lexical` run can return no selection for the tie. Keep preparation time for `classify.nb.fit` alongside the separate `classify.nb.fitted` run and a direct `classify.examples.nb` comparison. A Routine passing `documents.render-pdf-page`’s image to OCR shows the nested raster and recorded pixel boxes (§5.1). Other comparisons can reopen a `text.extract.regex` span `[5,15)` in the original `Due: 2026-12-01.` text, compare mean and median on `["1","2","100"]`, or inspect a weighted match’s `totalWeight` and an allocation’s feasibility or search limit.

---

## 7. Frontend components and core exchanges

### 7.1 Composition and dependencies

The dashboard window owns the four destinations and their local state. A destination can open an invocation by target, a Routine editor by saved ID, or an inspector by recorded address. Home and Playground embed the same invocation and outcome panes. Activity and Playground embed the same inspector. Navigation preserves the originating destination and draft when returning from Details.

| Component | Inputs, outputs and responsibility |
|---|---|
| `CoreClient` | Runs the socket reader and serialized writer off the FX thread. Correlates outstanding requests by connection and request ID. Budget outgoing UTF-8 envelopes against `hello.maxFrameBytes`, including escaping and Base64. On `PAYLOAD_TOO_LARGE`, retain the draft and show the limit. A connection generation guards queued replies, events and page loads, including reconnection to the same session. |
| Catalogue, activity and question projections | Keep paged descriptors/family previews, current and recorded summaries, and pending cards indexed by their core identities. Notifications invalidate affected queries. A `ConcurrentLinkedQueue` and `AtomicBoolean` schedule one FX drain at a time; coalesce refreshes by identity, then reschedule if work arrived during the drain. Deliver request completions individually. |
| `PinsStore` and navigation | Persist ordered target IDs/families in the dashboard-local file. Navigation owns routes, selected addresses and drafts. A pin supplies intent to the invocation pane; the store never resolves it. |
| `InvocationPane` and input editors | Compose target, per-run override, advertised contract and draft. An explicit key-to-editor map supplies controls for known wire inputs. Raw JSON implements the same draft interface. The pane submits the chosen target and displays request errors or the accepted run address. |
| Observation viewers | A separate map selects a viewer from recorded Java type and represented shape. Each viewer receives the selected call’s stored entry, exit and fidelity, including any available context. The generic viewer expands record fields, map entries and ordered arrays, and displays exact scalars, nulls, escaped text, counts and missing portions. Raw stored JSON remains accessible. |
| `ExecutionInspector` and `ComparisonView` | The inspector pages the recorded tree and passes selected details to viewers. Comparison owns the tray, alignment rules and timing columns, and reuses those viewers. Candidate joins use recorded IDs; span highlights use recorded source IDs/text. Where the entry context is insufficient, show the original ID or offsets and label the missing context. |
| Configuration pages and `RoutineEditor` | Each settings page translates its controls to the named page payload. The editor owns source drafts, revision-aware diagnostics and the callable reference. Both consume core replies. The Information page opens retained files through the ordinary Operations in §4.1. |
| `LifecycleController` | Attaches or launches, tags each connection, refreshes authoritative projections, and handles deliberate shutdown/restart. |

**Adding an editor.** To add a speech form, map `TranscribeInput.v1` to a WAV path chooser, language field and duration control producing the three documented JSON fields. Until then the advertised example works in Raw JSON. Both routes submit through the existing pane; the core checks the file and duration.

**Changing a viewer.** To add zoom to the OCR viewer, change the recorded raster/word-box view using the transform in §5.1. Activity, Playground and historical inspection pick up the change through the output-view map. Neither change touches the family resolver, scheduler, Java decoder or navigation.

### 7.2 Using the core protocol

The [application protocol](APPLICATION-TECHNICAL.md) owns wire fields, errors and lifetimes. The [callable contract](CALLABLES-TECHNICAL.md) owns Java lookup, binding and observation. The five exchanges below specify what the dashboard does with their replies.

#### Discovery and invocation

On attachment, page both collections in `operation.list`. Keep disabled built-ins and families with no eligible members visible. For a family, use the core’s `preferredId,resolvedId,reason,eligibleIds`. Display the preview’s resolved registration (or the owner’s explicit eligible override) and use its `directInput:{key,description,example}` for the draft. Surface the reason for an unavailable saved preference and offer eligible one-run choices or Configuration. On the core’s selection-required response, offer the eligible members for this run. A typed-only member remains eligible in Java. The pane keeps the owner’s input draft when selection needs attention.

A fixed pin sends `{operationId}`. A family sends `{family}` or `{family,implementationId}`, plus `directInputKey,arguments:{input}`. The core resolves again at admission. On success use the **returned** concrete ID and run address, even if the preview differed. On `INVALID_INPUT`, keep the editable input and identify the rejected field and reason.

`SELECTION_REQUIRED` displays the supplied eligible IDs. `UNKNOWN_TARGET`, `INCOMPATIBLE`, `UNAVAILABLE` and `DIRECT_UNSUPPORTED` explain why the intended action cannot run. On `DIRECT_CONTRACT_CHANGED`, refresh discovery, keep the old draft labelled with its key, and have the owner prepare and submit input for the newly advertised contract. A rejected request leaves the draft available for the owner’s next action.

#### Live state and historical records

After `hello`, read `execution.list` for `scope:"current"` and `"recorded"` and page `interaction.pending`. Refresh on `execution.changed` or `interaction.requested`. Treat IDs on the pending card as belonging to its session and call.

Address historical runs by `(sessionId,executionId)` and fetch the tree with `execution.inspect {sessionId,executionId,limit?,cursor?}`. Each row identifies its `callId` and reports its recorded outcome and timing. Retain `parentCallId` across call pages; a parent outside a loaded page can be filled when obtained. If it remains absent, label the missing parent. If `detailsDeferred`, query `execution.inspect {sessionId,executionId,callId,limit?,cursor?}` and page its input/output/failure/effect/log entries. Use the returned fidelity to describe each stored value (§5.2). Preserve recorded IDs, revision, timings and outcomes when a registration changes or disappears.

Each list, filtered query, run and call owns its opaque cursor. Continue even after a short page while `nextCursor` is non-null. Restart the affected query on `INVALID_CURSOR`, refresh a changed catalogue as a unit, and show `NOT_FOUND` for a missing address. Earlier sessions missing an exit show *No recorded end*.

#### Saved and active Routines

Page `routine.list` for saved definitions. Fetch the selected source by stable ID with `routine.get`. Save against the revision read (§4.3). Render `savedRevision,compileStatus` alongside `activeRevision,matchesSaved,activationProblem`. Preserve the draft on request failure. Inspect and invoke the loaded registration through `operation.list`, and identify the revision used in the call record. On reattach refresh the saved and loaded catalogues independently.

#### Settings and preferences

`settings.get {page}` supplies `page,revision,saved,effective,requiresRestart,problems`. Seed the draft from saved, show current effective values separately, and identify field/row errors or an unparsable external file. Submit the complete page via `settings.save {page,baseRevision,value}`. On `INVALID_SETTINGS` keep the draft and show owning-code diagnostics. On `REVISION_CONFLICT`, fetch the current page and let the owner compare it with their draft, reload, or deliberately resubmit a replacement using the newly read revision. Show returned effective values, refresh family previews after a preference change and offer restart when required. Clearing a preference removes its family key. Preserve unavailable saved preferences when editing unrelated families. The 13 [repertoire pages](operations/README.md) and the separate `family-preferences` page use this exchange. Pins and arbitrary retained files have their own storage.

#### Deliberate stop and reconnection

On confirmed stop send authenticated `core.stop {}`. The matching `{sessionId,stopping:true}` acknowledges shutdown in progress. Display *Stopping* and handle `STOPPING` on new work. Wait for the prior instance to release its lock before starting a replacement. Disconnection alone cannot confirm shutdown. Discard the old connection’s queued updates, repeat descriptor/handshake discovery and refresh current work, pending questions, callables, saved Routines and visible settings. Reconcile uncertain saves, invocations and replies with current snapshots and recorded work before another owner action. Refresh any query invalidated while its snapshot was in flight. Historical selections retain their original addresses.

---

## 8. Verification

- **Executed Java 25 + OpenJFX 25 mechanism checks ([`DashboardProofs.java`](../../.agents/orchestrator/dashboard-design/proofs/DashboardProofs.java), [`evidence.txt`](../../.agents/orchestrator/dashboard-design/proofs/evidence.txt)):** verified on Windows 10 (OpenJDK `25.0.5.1+2-LTS`, OpenJFX `25.0.5.1`) that standard `TextArea` preserves `LF`/tabs/non-BMP text, normalizes `CRLF` to `LF`, and indexes `selectRange` in UTF-16 units; `jdk.compiler` diagnostics map accurately to body-relative UTF-16 offsets (avoiding `javac` tab-expanded column numbers); `TableView.sort()` mutates backing lists unless wrapped in `SortedList`; virtualized `TreeTableView` (`26 px` cells) with `ConcurrentLinkedQueue`/`AtomicBoolean` coalesces 1,200 4-thread updates cleanly onto the FX thread; `imageView.getBoundsInParent()` aligns OCR word boxes within `< 1e-6 px` under `StackPane` `snapToPixel`; and regex-filtered `TextFormatter<String>` preserves exact `BigDecimal` strings and trailing zeros.
- **Installed Windows checks still required.** Exercise §6 on the packaged JavaFX/core launchers. Compare two clients and a Java Routine resolving the same preference, including once-only overrides, unavailable members, a changed key and Java-only input. Invoke an unfamiliar built-in and Routine from the advertised JSON example. Check focus/keyboard, native pickers, exact text and row ordering. Detach while a nested call waits, race replies, and restart with a broken saved Routine and conflicting settings edits. Inspect more than 500 calls across pages after restart, deferred complete and oversized partial details, and a keyless negative-scale value. Replace the source image on disk and resize a downscaled historical preview; verify boxes against recorded pixel positions. Compare reported effects, absence, failures and inclusive timings with the actual runs. [Stage 1 readiness](READINESS.md)
