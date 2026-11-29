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
| **Activity** | Track work running in the core (from any frontend) and inspect past executions across sessions | **Current work** and **Recorded work** (`execution.list`), inline question reply, and the shared result/call inspector (`execution.inspect`). |
| **Configuration** | Inspect and edit retained information paths, configured apps, family preferences, Operation/engine settings, and saved Java Routines | Searchable section list (**Information**, **Configured applications**, **Preferred implementations**, **Operation settings**, **Routines**) paired with concrete forms or a plain `TextArea` Routine editor. |
| **Playground** | Invoke functionality with explicit implementation or input variations, inspect nested calls and timings, and compare runs | Callable browser, invocation pane (with implementation selector and Form / Raw JSON toggle), **Selected runs** tray, and `ExecutionInspector` / `ComparisonView`. |

Switching destinations preserves current selection, search text and unsaved drafts. Arriving `execution.changed` and `interaction.requested` notifications refresh relevant rows and header counts without stealing focus or opening modal popups.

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
  - *Prefilling context:* offer a path, URI or text shortcut only where the applicable direct input has such a field. Let the owner review that field and any other required arguments before Run. Every callable remains discoverable by name, including those that accept input only from Java.
- **Relevant application information:** a calm status line summarizes core connection state, count of currently callable definitions, and whether optional local engines (E5, local generator, OCR, speech) are active or unconfigured, linking directly to **Configuration**—without background system polling or live CPU/RAM gauges (`computer.system.observe` runs explicitly when invoked).
- **Ordinary invocation and truthful outcomes:**
  - The action pane shows the readable title, purpose, applicable fields and a specific action verb such as **Copy file**. A pinned ID stays explicit. A family shortcut shows the core’s preview and sends the family itself. Choosing **Use once** adds the selected `implementationId` to that request. Home and Playground share this behaviour. §7.2 gives the request, result and recovery when availability changes.
  - Outcomes state only what the contract establishes: OS handoffs report dispatch (*"Open requested for `C:/Notes/a.pdf`"*, never claiming the external app loaded the document); `computer.program.run` returning exit code `2` or `TIMED_OUT` renders as a returned `ProgramResult` with its output and flags rather than an escorIA crash; empty choices, summaries or transcripts render as ordinary empty/unresolved outcomes; thrown call failures state the plain error with full exception and nested-call context under **Details**. Request validation errors before execution keep the user's input in place without creating an execution row.

### 3.2 Answering owner questions (`interaction.pending` / `interaction.reply`)

Established functionality runs autonomously. When a running Operation or Routine calls `owner.ask` (directly or through `owner.choose`, which formats `1..n` and `0` into `owner.ask`'s prompt):
- The persistent **Questions (N)** indicator updates, and the question appears inline under **Needs an answer** on Home, on the waiting row in **Activity**, and inside that execution's inspector. Multiple concurrent questions are selectable and answerable in any order while unrelated executions continue.
- Each card shows the requesting Routine/Operation name, the exact multiline `prompt` verbatim (preserving duplicate labels and numbering), a `TextField` (`""` is valid), **Send**, and **Inspect**.
- **Send** submits `interaction.reply {sessionId,interactionId,answer}` for this card. Disable duplicate Send in flight. On `{accepted:true,interactionId}`, refresh pending questions and the originating run. `INVALID_ANSWER` leaves the draft beside the error. `STALE_INTERACTION` refreshes the card after another client answered or the session ended. After a lost acknowledgement, reconnect and offer Send again only if that question still appears in the authoritative pending list.

### 3.3 Activity, three kinds of state, and core lifecycle

**Activity** lists top-level invocations in **Current work** and **Recorded work** (`execution.list`, newest first, filterable by callable name/ID or root failure, loading older work on demand), offering **Inspect** and **Add to comparison** on every row so live, detached or historical runs can be examined or sent to Playground's tray. Nested Operation calls appear inside the selected run's inspector rather than cluttering top-level activity. The UI keeps three kinds of state distinct:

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

**Configuration** groups everything the owner governs into concrete pages with draft editing (**Save** / **Revert**), preservation of edits on validation errors, a reload option when externally edited information has changed, and a clear **Restart core…** prompt when saved startup-loaded changes await activation.

### 4.1 Information (retained files)

Reusable information—aliases, corrections, `LabeledText` example sets, prepared representations, fitted models and notes—stays in ordinary files chosen by the Operations and Routines that read or write them ([PRODUCT.md](../PRODUCT.md), [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md)):
- Lists owner-bookmarked file/folder paths and relevant paths available from actual settings or recorded file-operation values. A native path chooser opens other local paths.
- Plain-text, `.json`, `.jsonl` and `.csv` files can be previewed read-only (`files.read-text` with explicit charset and `maxBytes`, using a suitable preview size or opening larger files externally), opened in the owner's default OS editor (`computer.file.open`), or path-copied; these actions execute and record as ordinary observed Operation calls.
- Structured computational artifacts (`NbModel`, `MeanState`, `SparseText`/`DenseText` JSONL rows) can be inspected in readable tables (profile, labels/counts, sum/count, hash/dimensions) where the file format is known. The owner can run the relevant producing Operation or Routine with its applicable inputs.

### 4.2 Configured applications, preferred implementations and Operation settings

| Page | Editable controls & validation | When effective |
|---|---|---|
| **Configured applications** | Table + detail form for `computer-applications.json` ([computer-interaction.md](operations/computer-interaction.md)): unique `id`, `name`, existing regular `executable` path, ordered literal `arguments` list, optional existing `workingDirectory`. Malformed external rows show errors without hiding valid entries. | **Immediate** on next `computer.apps.discover` / `launch`. |
| **Preferred implementations** | Per concrete family (`RankText`, `RetrieveText`, `ChooseText`, `ExtractEvidence`, `SummarizeText`, `ReformulateText`, `ClassifyExamples`, `RecognizeImageText`, `TranscribeSpeech`, `IdentifyLineEdits`), choose an available compatible registration (built-in or Routine) or *No preference*. Unavailable saved choices remain visible with their reason. | **Immediate** for subsequent Java and IPC family resolutions. Already running calls and explicit ID choices keep their bindings. |
| **Ranked choosers & classifiers** | Separate policies for `choose.ranked.lexical` (`minimum` in `(0,1]`, positive `lead <= 1`) and `choose.ranked.e5` (`minimum` in `[-1,1]`, positive `lead <= 2`, bound to profile)—keeping *Unconfigured* distinct from saved values; `classify.examples.nearest` minimum/margin in `[0,1]`; `classify.examples.nb` minimum log lead `>= 0`. | Core startup / **Restart core**. |
| **Optional engines & recognition** | **E5 encoder** (enable, model directory, intra-op threads, verified hash/profile read-only); **Local generator** (one shared `llama-server`/Qwen page linked from all five `*.qwen` Operations: enable, binary/GGUF paths, port, context, threads, token cap, startup/queue/request deadlines); **OCR & speech** (Tesseract `traineddata` dir, language map, pixel/concurrency caps; Vosk language-to-model-dir map, duration cap); optional extractive-summary stopword files. Offline local files only. | Core startup / **Restart core** (models load lazily on use). |
| **Quantitative & structural ceilings** | Decimal max precision/scale (`1024` initial); weighted-match vertex/edge ceilings (`512` / `16,384`); allocation item/destination/edge ceilings (`256` / `128` / `32,768`) and max budgets (`1,000,000` nodes / `10,000` ms). | Core startup / **Restart core**. |

### 4.3 Routine authoring: raw-text Java method-body editing

Routine authoring is a plain Java method-body editor with callable reference information, as defined in [Product — Functionality](../PRODUCT.md#functionality). The owner writes only the raw statements; the application supplies the surrounding class and method declaration. The owner uses the same Java environment as shipped Routines.

- **Saved Routines list (routine.list):** show all saved definitions, including unloaded drafts, with name, ID, signature/family, whether a loaded definition matches saved source. On selection show its compiler/load messages and source. Indicate local unsaved edits.
- **Declaration & raw-text body (`routine.get` / `routine.save`):**
  - *Declaration fields:* display name, stable Routine ID (assigned by the core), existing family or standalone input/output Java types from the available API.
  - *Method-body editor:* collapsible read-only generated wrapper/imports header, read-only `execute` signature with the declaration’s concrete Java input and return types, a plain monospaced JavaFX **`TextArea`** (`wrapText = false`, standard undo/redo, clipboard, selection and `Ctrl+S`) containing only the editable body statements, and `}`.
  - *Callable reference side list:* searchable read-only list of registered Operations (`id`, family, Java input/output types, description) and bundled public callable API records, enums, family interfaces and `RuntimeBindings` helpers (`operations().require(...)`, `operations().preferred(...)`, `reportEffect(...)`) using the shipped callable API reference.
- **Save, diagnostics and activation:**
  - **Save** persists the declaration and body through routine.save. **Check source** invokes the core compiler on saved source if the owner wants diagnostics before restarting. Display compiler messages and body-relative locations where available for that text; if the text control changes line endings, use the corresponding offset mapping or show the exact message and location. Keep later local edits intact.
  - **Run active** invokes the loaded definition. **Apply (Restart core…)** uses the normal lifecycle action, warning about current work and unanswered questions. Refresh available and saved definitions afterwards; a broken definition remains editable and unloaded.

---

## 5. Invocation controls, result viewers, inspection and Playground

### 5.1 Direct-input editors and result viewers

The input to a Java call, the JSON used to start a direct call and the value recorded for inspection serve different purposes. A Java Routine can pass a `BufferedImage` inside `OcrInput`. A direct OCR request supplies an image path and acquisition parameters. Its entry observation contains the pixels that the core actually acquired. [Direct and observed representations](operations/README.md)
- **Direct input.** Use a suitable known form for the callable's actual direct representation, or a simple Raw JSON field with the available input description/example. New built-in contracts are developed with the application; existing forms and basic JSON controls can be reused where appropriate. Routines use the same available inputs; a Java-only argument can be supplied by another Routine. Show the difference between unsupported direct input and unavailable functionality.
- **Keep the owner’s values intact.** Preserve integers, decimal values, array order, nulls and text. Where a form cannot represent an input faithfully, use Raw JSON. Display sorting must not reorder submitted collections; only explicit row moves change order.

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

- **ExecutionInspector** builds a virtualized tree from recorded call and parent IDs (§7.2). Selecting a call shows its actual entry, returned value or failure, reported effects and deliberate logs, with inclusive elapsed time when available. Fetch the selected recorded detail as needed. Label a partial, textual or unavailable representation and the available extent/reason.
- **Use as input** is an explicit convenience for a known compatible value, such as a returned file path or retained mean state. Copy into the editable input and let the core validate on Run. A partial representation or image preview is not a substitute for the underlying Java value. The ordinary way to compose and retain results is Java Routine code. **Run again** can reopen the previous direct draft; a new file-based request reads current contents.
- **Playground `ComparisonView`:** compares any executions added to the session-local `Selected runs` tray (from Playground, **Activity**, or `ExecutionInspector`), displaying per-run headers, inputs (show identical recorded inputs together where evident; keep incomplete or different inputs visible separately), outcomes, elapsed call durations (table + optional BarChart), identifying preparation and owner-visible waiting separately where relevant and nested `parentCallId` call trees without inventing quality scores or an automatic "winner". Supports both **standalone comparative pairs** (`compare.*`, `estimate.mean` vs `estimate.median`, `judge.text-condition` vs `judge.support.qwen`, `text.extract.regex` vs `ExtractEvidence`, `match.keys` vs `match.weighted`, `rank.*` alongside `choose.*`) and escorIA's three core evaluation patterns ([ARCHITECTURE.md](../ARCHITECTURE.md)):
  1. **Technique substitution:** compatible family implementations on the same supplied input (aligning `ScoredId` ranks by candidate `id` while keeping distinct `Score.measure` values in separate columns).
  2. **Routine composition:** side-by-side outcomes and nested `parentCallId` call trees for alternative Routines solving the same task (never summing overlapping/nested inclusive call durations).
  3. **Advance preparation vs direct execution:** pairing preparation runs (`classify.nb.fit`, `represent.*`, `estimate.mean.update`, including earlier recorded runs added from **Activity**) and reuse runs (`classify.nb.fitted`, `retrieve.prepared.*`, `estimate.mean.prepared`) against direct runs (`classify.examples.nb`, `retrieve.*`, `estimate.mean`), keeping preparation duration and interactive query wait distinct.

---

## 6. Representative journeys

1. **Open a file from Home.** A pinned Open a file opens a path picker. Invoke `operation.invoke {"operationId":"computer.file.open","arguments":{"input":"C:/Notes/a.pdf"}}`. Home follows the returned session/execution and shows the actual DispatchReceipt: Open requested for C:/Notes/a.pdf. Details shows that call. A request error leaves the input in place; a later OS error is a failed call. A Backup project notes Routine can instead return Copied 12 files and expose its nested files.discover, files.copy and effects. A program returning exit code 2 shows the code and streams.
2. **Leave a Routine running, then answer it.** Start an installed *Open app by name* Routine with the string `"editor"`. Its Java body reads the alias file and calls `computer.apps.discover`. With two candidates requiring owner input, it keeps the original ordered application references and calls `owner.choose`, which calls `owner.ask`. Close the window. In the live core the question remains bound to that nested call while an independent `computer.system.observe` invocation can finish. On reattach, `interaction.pending` supplies the exact prompt and `sessionId,executionId,callId,interactionId`. The card sends the answer `"2"` as in §3.2. Only this wait resumes. The built-in Routine returns zero-based index 1; the outer Routine uses that entry’s actual `ApplicationRef` for `computer.apps.launch`, reports the dispatch and can save the alias to its chosen file. With no selection, the Routine returns null (its result type is LaunchReceipt) and skips launch. **Details** shows the nested calls and effects as recorded. A core restart ends the wait.
3. **Change configuration and a Routine.** Add My editor to configured applications; it becomes available on the next discovery. Save a lexical chooser policy; invalid thresholds are reported by the owning chooser. In Preferred implementations choose classify.examples.nb for ClassifyExamples. Create Classify note, a String → Classification Routine whose Java body reads the owner's examples, parses the labelled rows and calls operations().preferred(ClassifyExamples.class). Save, optionally check the source, restart and pin the loaded ID. A broken edit remains saved and editable; restart loads only valid definitions. Changing the examples file affects the next Routine run that reads it; a retained fitted model needs a new fit to incorporate that change.
4. **Compare actual executions.** Submit the `RankText` family with a one-run `implementationId:"rank.lexical"` and the documented SelectionRequest input. Use query `firefox` over a: Mozilla Firefox, b: Firefox, c: Notes, d: Firefox (empty alias lists). Lexical rank returns b, d, a, c with Jaccard scores 1, 1, 0.5, 0. When available, run the same family with `rank.e5` and inspect its actual order and measure. Add either run later from recorded Activity. The tray retains each session/execution pair, even across core restart within the open dashboard. Open its recorded calls, load recorded detail, and align by recorded candidate ID. A `choose.ranked.lexical` run can return no selection for the tie. Keep preparation time for `classify.nb.fit` alongside the separate `classify.nb.fitted` run and a direct `classify.examples.nb` comparison. A Routine passing `documents.render-pdf-page`’s image to OCR shows the nested raster and recorded pixel boxes (§5.1). Other comparisons can reopen a `text.extract.regex` span `[5,15)` in the original `Due: 2026-12-01.` text, compare mean and median on `["1","2","100"]`, or inspect a weighted match’s `totalWeight` and an allocation’s feasibility or search limit.

---

## 7. Frontend components and core exchanges

### 7.1 Composition and dependencies

The dashboard window owns navigation and local drafts. Home and Playground reuse invocation and outcome controls. Activity and Playground reuse the inspector. Navigate using the target, saved Routine ID or recorded execution address, rather than one destination depending on another's concrete view.

| Component | Responsibility |
|---|---|
| CoreClient | Local protocol, request/reply correlation and connection state; run I/O away from the JavaFX thread. |
| Catalogue, activity and question views/state | Display current core replies and refresh relevant information on notification or reconnect. |
| Pins and navigation | Owner-selected shortcuts, destination and local draft state. |
| Invocation pane and input editors | Present the actual direct input for the selected callable. Choose an ordinary reusable control or focused form from the shipped mappings. Submit through the common invocation pane. Raw JSON is a useful alternative. |
| Observation viewers | Render the selected recorded entry/exit and its context. Independently map common text, scalar, record, collection or image representations to controls, with specialized views for useful results. |
| Execution inspector and comparison | Select actual records and present nested calls, effects, outcomes and timings. Reuse value viewers, align comparable results and show unavailable context honestly. |
| Configuration and Routine editor | Edit the applicable values and Java body, display the core's settings and compiler/load messages. |
| Lifecycle | Attach/start, detach, deliberate stop/restart and refresh after reconnect. |

For example, adding a speech form changes only its input controls and their mapping; adding zoom to OCR inspection changes the recorded-raster viewer and its coordinate mapping. Neither changes how the core calls an Operation. Use ordinary JavaFX controls and keep expensive work off the UI thread; use virtualized lists or coalesced updates when actual display volume benefits.

### 7.2 Using the core protocol

Use the [application protocol](APPLICATION-TECHNICAL.md) and [callable contract](CALLABLES-TECHNICAL.md).

- **Invocation:** read operation.list; a family pin sends the family, with an explicit implementationId only for an owner choice. A concrete pin sends operationId. Display the core's resolved choice and availability. Choose inputs using the actual direct representation. Submit arguments.input. On SELECTION_REQUIRED show eligible members; other request errors preserve the draft and explain the problem. Follow the actual returned execution address.
- **Activity and questions:** query execution.list (current or recorded) and interaction.pending on attach and relevant updates. Address inspection by sessionId/executionId and selected callId. Use the recorded context for values and comparisons, and fetch selected details as needed. Reply to the original interaction as in §3.2. Distinguish current state from historical records with no known end.
- **Routines:** routine.list/get/save/check provide saved source, compiler diagnostics and loaded/matching status. Run the active registration and refresh after restart.
- **Settings:** settings.get/save present the concrete values, problems and when changes take effect. Use the owning validation and ordinary save/reload behavior. Refresh choices after a preference change. The information page opens the actual retained files.
- **Lifecycle:** core.stop requests deliberate shutdown. Wait for the instance lock to be released before launching a replacement. Disconnection alone is not confirmation of shutdown. On reconnect refresh current work, available functionality and pending interactions. Historical selections continue to address their original records. Avoid repeating a possibly completed action without checking its outcome.

## 8. Verification

- **Executed Java 25 + OpenJFX 25 mechanism checks ([`DashboardProofs.java`](../../.agents/orchestrator/dashboard-design/proofs/DashboardProofs.java), [`evidence.txt`](../../.agents/orchestrator/dashboard-design/proofs/evidence.txt)):** verified on Windows 10 (OpenJDK `25.0.5.1+2-LTS`, OpenJFX `25.0.5.1`) that standard `TextArea` preserves `LF`/tabs/non-BMP text, normalizes `CRLF` to `LF`, and indexes `selectRange` in UTF-16 units; `jdk.compiler` diagnostics map accurately to body-relative UTF-16 offsets (avoiding `javac` tab-expanded column numbers); `TableView.sort()` mutates backing lists unless wrapped in `SortedList`; virtualized `TreeTableView` (`26 px` cells) with `ConcurrentLinkedQueue`/`AtomicBoolean` coalesces 1,200 4-thread updates cleanly onto the FX thread; `imageView.getBoundsInParent()` aligns OCR word boxes within `< 1e-6 px` under `StackPane` `snapToPixel`; and regex-filtered `TextFormatter<String>` preserves exact `BigDecimal` strings and trailing zeros.
- **Installed Windows checks still required.** Exercise §6 on the packaged launchers: direct and nested calls, shared resolution, available and unsupported direct inputs, ordinary form/JSON editing, source check and restart, editable settings, detachment and correlated replies, historical call details and comparisons, exact text/ordered values and OCR coordinates. Test responsiveness on representative real workloads; check keyboard use, native pickers, actual reported effects and measurements. Add an Operation during normal application development and replace a viewer or editor to verify localized dependencies. [Stage 1 readiness](READINESS.md)
