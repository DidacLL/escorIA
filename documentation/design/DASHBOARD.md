# Stage 1 dashboard functional design

**Status: integrated functional and frontend design** ([Plan #51](https://github.com/DidacLL/escorIA/pull/51)). Basis: [NORTHSTAR.md](../../NORTHSTAR.md), [STAGE-1.md](../../STAGE-1.md), [PRODUCT.md](../PRODUCT.md), [PRODUCT-MAP.md](../PRODUCT-MAP.md), [ARCHITECTURE.md](../ARCHITECTURE.md), [CALLABLES.md](CALLABLES.md), [APPLICATION.md](APPLICATION.md), [CALLABLES-TECHNICAL.md](CALLABLES-TECHNICAL.md), [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md), [TECHNOLOGY.md](TECHNOLOGY.md), [READINESS.md](READINESS.md), and the [initial Operation designs](operations/README.md). Visual refinement and the separate Stage 2 companion belong to Stage 2.

---

## 1. Application role and design principles

In Stage 1, the JavaFX dashboard is the complete owner interface to escorIA on the desktop. An owner of any technical background uses the same application to run useful actions, see what escorIA is doing or has done, manage retained information and configuration, write raw-text Java Routine bodies when assembling new behaviour, and evaluate techniques or compositions in the Playground.

1. **One callable model (`Operation`, including `Routine`).** Built-in Operations and installed Routines are both Operations ([CALLABLES.md](CALLABLES.md)). Either can provide a complete everyday action, implement a shared family contract, or be called inside another Routine. Discovery and navigation follow owner tasks—using, tracking, configuring and experimenting—rather than the categories of the initial repertoire. Conversational interaction, if added, is another Operation or Routine.
2. **Everyday use first, detail on demand.** Ordinary invocation and the Playground share the same callable browser, input controls, outcome viewers and execution inspector. From Home, an action presents its human name, short purpose, only the inputs its contract requires, and its plain, accurate outcome with a quiet **Details** link. Implementation overrides, Raw JSON inputs, nested call trees, timings and side-by-side comparisons live in **Details** and the **Playground**.
3. **Interactions follow actual contracts.** Each Operation defines what input it accepts and what its result means: an OS dispatch, file change, returned text/table/image/number, resolved choice, or an explicit owner question (`owner.ask`). Combining multiple steps or transforming one Operation's output into another's input belongs in a **Routine**; reusing prior work across runs happens through ordinary retained files (or explicitly copying an input or result for use where appropriate in Playground).
4. **Strict core boundary and proportional JavaFX.** The resident core owns execution, pending interactions, settings validation, Routine compilation/loading and observation logs ([APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md)). The dashboard uses local TCP/JSON IPC for core requests and results, ordinary local file access for referenced inspection images, and standard JavaFX 25 controls (`SplitPane`, `ListView`, `TableView`, `TreeTableView`, `TextField`, `TextArea`, `ComboBox`, `CheckBox`, `FileChooser`, `DirectoryChooser`, `ImageView`, `BarChart`).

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

Status: Core connected • 24 callables available (optional implementations need settings) [Configure]
```

- **Preferred actions:** an owner-ordered list of callable targets—either a concrete `operationId` (built-in Operation or installed Routine) or a concrete `family` contract (such as `SummarizeText` or `ChooseText`)—stored atomically in `%LOCALAPPDATA%\escorIA\dashboard.json`. If a pinned Routine is unloaded, an optional engine is unavailable, or a pinned family has no available implementation, the shortcut stays visible as *Unavailable* with **Remove** and **Open in Configuration** rather than substituting an unrelated action.
- **Reaching functionality by name or context:**
  - *Search and context bar:* typing filters callables case-insensitively by display name, plain description, accepted input kind and ID (grouping family implementations under their family entry alongside standalone Operations) while simultaneously offering an explicit *Use as path / URI / text input…* option whenever the typed or pasted string fits direct context, alongside a native **Pick file / folder** button. Empty search browses all callables.
  - *Prefilling context:* choosing *Use as…* or picking/dropping a local path filters to callables whose direct input accepts that material (`Path`, file-accepting request records, `URI`, or `String`/`TextInput`) and opens the chosen action with that field prefilled ready for **Run**.
- **Relevant application information:** a calm status line summarizes core connection state, count of currently callable definitions, and whether optional implementations (such as E5, OCR and speech) are active or unconfigured, linking directly to **Configuration**—without background system polling or live CPU/RAM gauges (`computer.system.observe` runs explicitly when invoked).
- **Ordinary invocation and truthful outcomes:**
  - Selecting an action opens the shared invocation pane showing its readable title, one-line purpose, applicable input fields, and an explicit action verb (**Run**, **Copy file**, **Move file**, **Write file**, **Run program**). When the selected target is a `family` contract, `InvocationPane` presents the core's available implementations and saved preference. Invoke the family via `operation.invoke`, letting the core resolve it; if selection is needed, offer the compatible choices. *Options* can send an explicit per-run implementation without altering saved preferences. Report an unavailable saved choice rather than substituting another implementation.
  - Outcomes state only what the contract establishes: OS handoffs report dispatch (*"Open requested for `C:/Notes/a.pdf`"*, never claiming the external app loaded the document); `computer.program.run` returning exit code `2` or `TIMED_OUT` renders as a returned `ProgramResult` with its output and flags rather than an escorIA crash; empty choices, summaries or transcripts render as ordinary empty/unresolved outcomes; thrown call failures state the plain error with full exception and nested-call context under **Details**. Request validation errors before execution keep the user's input in place without creating an execution row.

### 3.2 Answering owner questions (`interaction.pending` / `interaction.reply`)

Established functionality runs autonomously. When a running Operation or Routine calls `owner.ask` (directly or through `owner.choose`, which formats `1..n` and `0` into `owner.ask`'s prompt):
- The persistent **Questions (N)** indicator updates, and the question appears inline under **Needs an answer** on Home, on the waiting row in **Activity**, and inside that execution's inspector. Multiple concurrent questions are selectable and answerable in any order while unrelated executions continue.
- Each card shows the requesting Routine/Operation name, the exact multiline `prompt` verbatim (preserving duplicate labels and numbering), a `TextArea` (`""` is valid), **Send**, and **Inspect**.
- **Send** submits `interaction.reply {interactionId, answer}` for the displayed interaction ID, disabling duplicate Send on that question while in flight and refreshing pending/execution state on acknowledgement. Invalid replies keep the typed answer alongside the core error; already-answered or unknown interaction replies refresh cleanly; lost connections require reattachment and refresh rather than automatic resend.

### 3.3 Activity, inspection and core lifecycle

**Activity** lists top-level invocations in **Current work** and **Recorded work** (`execution.list`, newest first, filterable by callable name/ID or root failure), offering **Inspect** and **Add to comparison** on every row so live, detached or historical runs can be examined or sent to Playground's tray. Nested Operation calls appear inside the selected run's inspector rather than cluttering top-level activity. The UI keeps three kinds of state distinct:

| State kind | Lifespan & meaning | Owner actions |
|---|---|---|
| **Live execution & pending question** | In-memory in the running core; continues while dashboard is closed; ends without automatic resumption if the core stops | Observe progress, answer pending `owner.ask`, inspect completed nested calls so far. |
| **Recorded inspection log** | Ordinary call logs (`execution.inspect` by execution ID) surviving detach and core restart | Reopen root/nested inputs, outputs, timings, `reportEffect` entries and failures. An unfinished record from an ended process shows **No recorded end**, not running work. |
| **Retained information** | Ordinary files explicitly read/written by Operations and Routines | Inspect or edit the actual file via **Configuration -> Information** or file Operations; independent of past inspection logs. |

**Startup, detach and Stop core** follow [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md) off the JavaFX thread:
- Read `%LOCALAPPDATA%\escorIA\core.json` and attempt attachment. If no core responds, launch the packaged core launcher and retry attachment while it starts. The core owns its file lock and endpoint. Show actual startup or attachment errors with **Retry** and owner-controlled stop/restart guidance.
- On disconnect, mark live rows *Last observed at HH:MM*, disable core-dependent actions while preserving local form/editor drafts, and offer **Reconnect** (re-querying current snapshots rather than replaying events). Closing the window detaches cleanly (prompting only if Configuration or a Routine has unsaved local edits).
- **Stop core…** in the `Core` menu displays current active-execution and pending-question counts; confirm interruption only when actual work would end, or loss of unsaved edits if applicable. Otherwise act on the owner's existing decision. Send `core.stop` and update status to `Core stopped [Start core]`.

---

## 4. Configuration: retained information, preferences, settings and Routines

**Configuration** groups everything the owner governs into concrete pages with draft editing (**Save** / **Revert**), preservation of edits on validation errors, and a clear **Restart core…** prompt when saved startup-loaded changes await activation.

### 4.1 Information (retained files)

Reusable information—aliases, corrections, `LabeledText` example sets, prepared representations, fitted models and notes—stays in ordinary files chosen by the Operations and Routines that read or write them ([PRODUCT.md](../PRODUCT.md), [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md)):
- Lists owner-bookmarked file/folder paths and relevant paths in settings, with a native path chooser to open any local path. Paths visible in inspection can be copied to this page.
- Plain-text, `.json`, `.jsonl` and `.csv` files can be previewed read-only (`files.read-text` with explicit charset), opened in the owner's default OS editor (`computer.file.open`), or path-copied; these actions execute and record as ordinary observed Operation calls.
- Known structured computational artifacts (`NbModel`, `MeanState`, `SparseText`/`DenseText` JSONL rows), when their actual meaning is established by the selected contract or owner, can be inspected in readable tables (labels/counts, sum/count, terms, role and vector dimensions) and regenerated by opening the Operation or Routine that produces them (`classify.nb.fit`, `estimate.mean.update`, `represent.*`). Otherwise present the ordinary file contents; field names alone do not identify a computational artifact.

### 4.2 Configured applications, preferred implementations and Operation settings

| Page | Editable controls & validation | When effective |
|---|---|---|
| **Configured applications** | Table + detail form for `computer-applications.json` ([computer-interaction.md](operations/computer-interaction.md)): unique `id`, `name`, existing regular `executable` path, ordered literal `arguments` list, optional existing `workingDirectory`. Malformed external rows show errors without hiding valid entries. | **Immediate** on next `computer.apps.discover` / `launch`. |
| **Preferred implementations** | Per concrete family (`RankText`, `RetrieveText`, `ChooseText`, `ChooseByCriterion`, `JudgeEvidence`, `ExtractEvidence`, `SummarizeText`, `ReformulateText`, `ClassifyExamples`, `RecognizeImageText`, `TranscribeSpeech`, `IdentifyLineEdits`), choose an available compatible registration (built-in or Routine) or *No preference*. Unavailable saved choices remain visible with their reason. | **Immediate** on next resolution for `preferred(Family.class)` and Home defaults; `require(id, ...)` is unaffected. |
| **Ranked choosers & classifiers** | Separate policies for `choose.ranked.lexical` (`minimum` in `(0,1]`, positive `lead <= 1`) and `choose.ranked.e5` (`minimum` in `[-1,1]`, positive `lead <= 2`, for the corresponding rank measure)—keeping *Unconfigured* distinct from saved values; `classify.examples.nearest` minimum/margin in `[0,1]`; `classify.nb` minimum log lead `>= 0`. | Core startup / **Restart core**. |
| **Optional engines & recognition** | **E5 encoding, causal label scoring, entailment, QA** (enable, compatible local graph/tokenizer/config paths, threads, supported provider, actual capacity and owning method's score/input-format settings); **local generation and constrained decoding** (executable, configurable compatible model per Operation, context, threads, supported backend/offload, decoding and input-format settings); **OCR & speech** (Tesseract traineddata dir, language map and engine mode; Vosk native library path and model directory/sample rate per language); focused summary minimum. Present only settings defined by owning implementations through existing settings calls. | Follow the core's effective settings and restart status. |
| **Retained criteria and vocabulary** | Choice-rule, judgment-rule, extraction-dictionary and optional summary stopword file paths. Open/edit the ordinary files through the existing Information view or normal owner tools. | Path changes and file edits apply on the next invocation; no core restart. |

### 4.3 Routine authoring: raw-text Java method-body editing

Routine authoring is a configuration page for creating and editing Routines in raw Java text ([STAGE-1.md](../../STAGE-1.md), [CALLABLES-TECHNICAL.md](CALLABLES-TECHNICAL.md))—a straightforward method-body editor with callable reference information, not an IDE:

- **Saved Routines list (`routine.list`):** displays all saved definitions—including uncompiled or broken drafts absent from `operation.list`—with readable name, `routineId`, signature/family, installed status and any diagnostics from the last core startup, plus local *Unsaved edits*, alongside **New Routine**.
- **Declaration & raw-text body (`routine.get` / `routine.save`):**
  - *Declaration fields:* `Display name`, read-only `routineId` (assigned by the core on first save), and either a concrete **Family** selector (fixing input/output types and showing family semantics across the supplied public family interfaces, including families with no currently available implementation) or **Standalone** input/output Java types selected or typed from the public callable API.
  - *Method-body editor:* collapsible read-only generated wrapper/imports header, read-only signature `protected <O> execute(<I> input) throws Exception {`, a plain monospaced JavaFX **`TextArea`** (`wrapText = false`, standard undo/redo, clipboard, selection and `Ctrl+S`) containing only the editable body statements, and `}`.
  - *Callable reference side list:* searchable read-only list of registered Operations (`id`, family, Java input/output types, description) and bundled public callable API records, enums, family interfaces and `RuntimeBindings` helpers (`operations().require(...)`, `operations().preferred(...)`, `reportEffect(...)`) read statically from the shared callable API module.
- **Save, diagnostics and activation:**
  - **Save** persists the declaration and exact submitted body text (if an externally edited body contains characters the `TextArea` would normalize, disclose before overwriting). Saving does not compile or change the installed instance. The owner can reopen and edit saved source whether or not it is installed.
  - **Apply (Restart core…)** uses the shared active-work-warned restart flow. The core compiles and loads saved Routines at startup; refresh `operation.list` and `routine.list` after attachment. Show actual compiler diagnostics from startup; invalid definitions remain editable and uninstalled. Show the compiler message and any available body-relative location from that startup. **Run** opens the installed callable in the shared invocation pane.

---

## 5. Invocation controls, result viewers, inspection and Playground

### 5.1 Direct-input editors and result viewers

[APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md) separates in-process Java call types (`OcrInput(BufferedImage, ...)`) from direct-invocation JSON (`arguments.input`, such as `{"imagePath":...}` for `recognition.ocr.tesseract`, `"C:/Notes/a.pdf"` for `Path`, or `{}` for `NoInput`). Use ordinary JavaFX editors and viewers suited to these contracts, reusing controls for common inputs and results. The core constructs the actual Java argument:
- Provide labelled forms for everyday actions and reuse ordinary controls for common input types (`NoInput`, `Path`, `URI`, `String`, booleans, numbers and other actual callable inputs). Built-in Operations and installed Routines use the same editors for the same contracts.
- An ordinary JSON `TextArea` suffices for structured inputs that do not need a focused editor. Where both forms and JSON are useful, **Playground** and *Details* offer **Form | Raw JSON** so exact inputs—including `\r\n` or control-character escapes—can be inspected or pasted directly. When switching `Raw JSON -> Form` or pasting a previously copied input, if a string contains `\r` or control characters that standard JavaFX `TextField`/`TextArea` controls would strip or normalize, keep **Raw JSON** active (or ask before normalizing into Form) so exact strings are never silently altered. Editable `TableView` inputs wrap any display sorting in a `SortedList` so candidate/argument/item order is never mutated, and provide explicit *Not supplied* checkboxes for nullable/optional fields (`null` vs `""`).

| Repertoire area | Input controls | Result presentation |
|---|---|---|
| **Files & documents** ([files-documents.md](operations/files-documents.md)) | File/directory pickers + absolute `Path` field (including standalone `files.read-bytes`), search root, `maxDepth`/`maxEntries`, `charset` (enabled for `PLAIN_TEXT` / text I/O; `null` for `PDF`/`DOCX`), `Collision` (`FAIL_IF_EXISTS`/`REPLACE`), Base64 or file picker for bytes, 1-based PDF `pageNumber`/`dpi`, ordered `before`/`after` line lists. | Filterable `FileInfo` table with separate `problems` and `limitReached` banner; `DocumentPart` list preserving `SourceRef(path, pageNumber)` including blank pages; zoomable `ImageView` of the returned raster with source/DPI/dimensions; two-column Myers diff table highlighting zero-based half-open line ranges. |
| **Computer & owner** ([computer-interaction.md](operations/computer-interaction.md)) | `NoInput` **Run**, `ApplicationRef(kind, identity)` selector with explicit **Discover / Refresh applications** button (running `computer.apps.discover` visibly on click rather than on form open, plus direct `(kind, identity)` entry/prefill), `Path`/`URI` field, `ProgramRequest` executable + literal `arguments` table (preserving spaces and `""`) + optional `workingDirectory`/`stdin` + `charset`/`timeoutMillis`, `computer.image.read` (`Path`), `ScreenRegion` (logical screen units), `SystemRequest`, `OwnerQuestion` / `OwnerChoiceRequest`. | `ApplicationCatalog` keeping duplicate names distinct by `(kind, identity)` + `incompleteSources`; `LaunchReceipt`/`DispatchReceipt` reporting dispatch only; `ProgramResult` with `EXITED`/`TIMED_OUT`, `exitCode`, `processAliveAtReturn`, and `stdout`/`stderr` text with `complete` (EOF observed) and `decodingReplacement` flags; clipboard presence vs `""`; `ProcessSnapshot` & `SystemObservation` tables; inline `owner.ask` reply. |
| **Semantic selection** ([semantic-selection.md](operations/semantic-selection.md)) | `TextPair`, `TextInput`, `EncodeTextRequest` (`QUERY`/`PASSAGE`), `SelectionRequest`/`RetrievalRequest` (`query`, `TextCandidate(id, text, aliases)` table, `limit`), `CriterionChoiceRequest` (`ChooseByCriterion`; criterion and candidate table), `WeightedSelectionRequest` (candidate IDs, numerical attributes, signed weights), prepared retrieval JSON/records, `JudgeRequest` (`CONTAINS_LITERAL`/`CONTAINS_REGEX`/`MATCHES_REGEX`, `ignoreCase`), `NumericJudgmentRequest` (observations and inclusive optional bounds), `EvidenceClaim`. | `Score(measure, value)` with explicit measure (never probability); rank/hit tables joining `id` back to the actual supplied candidate (text or numerical attributes according to the request); `ChoiceResult` joined to the original supplied candidate (including numerical candidates) or *No selection*; `SparseText(terms)` / `DenseText(role, values)` with role and actual vector dimension and values; `Judgment` UTF-16 match range highlighted accurately on `LF`/`CRLF` text via removed-`CR` offset mapping (Raw JSON fallback for lone `CR`/stripped controls); `EvidenceVerdict` (`SUPPORTED`/`CONTRADICTED`/`UNDETERMINED`) labelled according to the actual request (numerical bounds assessment or textual evidence assessment), not truth. |
| **Text transformation** ([text-transformation.md](operations/text-transformation.md)) | Ordered `TextPart(sourceId, text)` table; `PatternExtractionRequest` (regex, captureGroup), `LiteralExtractionRequest` (expression), `DictionaryExtractionRequest` (key), `FieldExtractionRequest` (field), or `EvidenceRequest` (requested information criterion), each with maxMatches; `SummaryRequest` (`focus`, `languageTag`, `maxChars`); `LineFormatRequest` (`BULLETS`/`NUMBERED`/`PARAGRAPH`), `DictionaryRewriteRequest` (text, replacement map), `TemplateRequest` (template, values map), or `ReformulationRequest` (`purpose`, `languageTag`, `maxChars`). | `TextSpan` table whose row selection highlights the exact UTF-16 `[start, end)` substring in the recorded `sourceId` snapshot using removed-`CR` offset mapping on `CRLF` text (and Raw JSON view when source contains lone `CR` or control chars stripped by `TextArea`); summary `text` shown separately from verbatim `excerpts`; side-by-side original or template vs transformed text. |
| **Learning & structural** ([learning-structural.md](operations/learning-structural.md)) | `ClassifyExamplesRequest` (`text`, `LabeledText` table preserving duplicates), `FitNbRequest`, `ClassifyNbRequest` (`NbModel` JSON/viewer), decimal-string `Observations` / `MeanState` / `UpdateMeanRequest` (plain regex-validated `String` preserving scale), `MatchKeysRequest`, `WeightedMatchRequest` (`leftIds`, `rightIds`, `PairEvidence` positive Java `int` weights), `AllocationRequest` (`items`, `destinations`, caller-supplied `maxNodes`, `maxMillis`). | `Classification` label or *No label*; `NbModel(labels)` and per-label `documentCount`/`termCounts`; exact `BigDecimal` `Estimate`/`MeanState`; `Correspondences` paired/unmatched tables and exact `totalWeight`; `AllocationResult` distinguishing `FEASIBLE` (with placements and exact per-destination demand/capacity totals), `INFEASIBLE`, and unresolved `NODE_LIMIT`/`TIME_LIMIT`. |
| **Recognition** ([recognition.md](operations/recognition.md)) | Direct OCR: `imagePath`, ordered `languageTags`, `OcrLayout` (`AUTO`/`SINGLE_BLOCK`/`SPARSE_TEXT`). Speech: `recording` path, `languageTag`. | OCR text + `OcrWord` table + pixel-box overlay aligned via `imageView.getBoundsInParent()` over the **actual entry raster** (never re-reading `imagePath` from disk as historical truth). Speech `Transcript` text + `SpeechWord` second intervals (`startSeconds`, `endSeconds`, nullable `confidence`). |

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

- **`ExecutionInspector`:** virtualized `TreeTableView` of the actual nested calls for the selected execution ID, relating call IDs through `parentCallId`. Selecting a root or nested call displays its actual entry argument, exit output or thrown exception, `reportEffect` entries, deliberate Routine logs and inclusive `System.nanoTime()` elapsed duration. Use readable contract-specific views (text, tables, raster, bytes and other actual values) when the observed value's contract is known, and ordinary log detail otherwise. Arbitrary Routine results are not identified as domain results by field names; if the historical contract is unknown, show the recorded ordinary value. Do not treat an observation as a direct-input contract. **Copy** makes displayed information available for ordinary editing or reuse. **Run again** opens the invocation pane for the same callable, with the direct input still in the form when available or explicitly supplied input; native observed arguments need not be directly invocable. **Add to comparison** sends a run to the Playground tray.
- **Playground `ComparisonView`:** compares any executions added to the session-local `Selected runs` tray (from Playground, **Activity**, or `ExecutionInspector`), displaying per-run headers, inputs (collapsing equal inputs where comparison is useful), outcomes, elapsed wall durations (table + optional `BarChart`) and nested `parentCallId` call trees without inventing quality scores or an automatic "winner". Supports both **standalone comparative pairs** (`compare.*`, `estimate.mean` vs `estimate.median`, `judge.text-condition` alongside an evidence judgment, `text.extract.regex` alongside `ExtractEvidence` when arranged to extract the same requested information (not treating their selectors as equivalent), `match.keys` vs `match.weighted`, `rank.*` alongside `choose.*`) and escorIA's three core evaluation patterns ([ARCHITECTURE.md](../ARCHITECTURE.md)):
  1. **Technique substitution:** compatible family implementations on identical input (aligning `ScoredId` ranks by candidate `id` within the same supplied candidate collection while keeping distinct `Score.measure` values in separate columns; unrelated collections are shown separately).
  2. **Routine composition:** side-by-side outcomes and nested `parentCallId` call trees for alternative Routines solving the same task (never summing overlapping/nested inclusive call durations).
  3. **Advance preparation vs direct execution:** pairing preparation runs (`classify.nb.fit`, `represent.*`, `estimate.mean.update`, including earlier recorded runs added from **Activity**) and reuse runs (`classify.nb.fitted`, `retrieve.prepared.*`, `estimate.mean.prepared`) against direct runs (`classify.examples.nb`, `retrieve.*`, `estimate.mean`), keeping preparation duration and interactive query wait distinct.

---

## 6. Representative journeys

1. **Everyday assistance on Home:** Launch escorIA → Home attaches and displays the owner's pinned shortcuts (*Open a file*, family shortcut *Summarize text* following the saved `SummarizeText` preference, and an installed Routine *Backup project notes*, `Path -> String`). Selecting *Backup project notes*, choosing `C:/Notes` and clicking **Run** reports *"Copied 12 files to `D:/Backups/Notes`"* with nested `files.discover` / `files.copy` calls and `reportEffect` records accessible under **Details**. Running *Open a file* (`computer.file.open`) on `C:/Notes/a.pdf` reports *"Open requested for `C:/Notes/a.pdf`"*, while `computer.program.run` exiting with code `2` shows *"Program exited with code 2"* and its captured streams rather than a failed escorIA execution.
2. **Detached execution and inline owner reply:** Start an *Open app by name* Routine (`String -> String`) with `"editor"` and close the window. Finding two matches and no saved alias, the Routine calls `owner.choose` (`owner.ask`) and waits while an independent `computer.system.observe` run finishes. Reopening escorIA shows the numbered prompt under **Needs an answer**; sending `"2"` completes the waiting call, dispatches `My editor`, and lets the Routine write the chosen alias to its JSON file so future runs resolve autonomously.
3. **Configuration, raw-text Routine editing and retained files:** Add `My editor` (`id: "my-editor"`, executable + `["--new-window"]`) in **Configured applications** (immediately discoverable without restart); set `choose.ranked.lexical` (`minimum: 0.5`, `lead: 0.2`; invalid `lead: 1.5` rejected in place) and `ChooseText` preference. In **Routines**, create `classify-note` (`String -> Classification`) in the plain `TextArea` so its body reads `C:/Notes/examples.jsonl` via `files.read-text`, parses `List<LabeledText>`, and calls `operations().preferred(ClassifyExamples.class)`. Saving with a missing `;` preserves the editable body; clicking **Apply (Restart core…)** shows the `jdk.compiler` error and its body-relative location without loading broken code. Fixing, saving, restarting, and pinning *Classify note* makes it usable from Home. Opening `C:/Notes/examples.jsonl` from **Information** (`computer.file.open`) and editing a label changes the next *Classify note* run because that Routine re-reads the file, whereas a Routine passing a saved `nb-model.json` to `classify.nb.fitted` changes only after re-running its `classify.nb.fit` preparation step.
4. **Playground experimentation and inspection:** In **Playground**, run `rank.lexical` and (when configured) `rank.e5` plus `choose.ranked.lexical` on `"firefox"` over `a: "Mozilla Firefox"`, `b: "Firefox"`, `c: "Notes"`, `d: "Firefox"`—comparing the deterministic lexical order (`b, d, a, c`) with the actual E5 order, separate Jaccard vs E5 score columns, wall times, and *No selection* on tied `b`/`d`. Compare `classify.examples.nb` against `classify.nb.fit` + `classify.nb.fitted` (keeping fit time and classify time separate); verify `text.extract.regex` (`[5, 15)` -> `"2026-12-01"`, including `"Due: 2026-12-01.\r\nCost: EUR 50."` via Raw JSON), `estimate.mean` vs `estimate.median` on `["1","2","100"]`, `match.weighted` (`totalWeight: 16`), `allocate.feasible.search` (`FEASIBLE` vs `INFEASIBLE` vs `NODE_LIMIT`), and a Routine composing `documents.render-pdf-page` → `recognition.ocr.tesseract` with word boxes aligned over the observed nested raster.

---

## 7. Frontend components and integration

### 7.1 Modular JavaFX components

| Component | Responsibility |
|---|---|
| `CoreClient` & projections | Off-FX TCP/JSON requests and notifications; refresh callables, execution-ID-indexed runs and pending questions, applying UI updates on the JavaFX thread |
| `PinsStore` | Atomic read/write of `%LOCALAPPDATA%\escorIA\dashboard.json` preferred `operationId` and `family` targets |
| Input editors and result viewers | Reusable JavaFX controls and focused contract-specific forms and views, `CRLF` span-offset mapping, `SortedList`-safe table editors, and Form / Raw JSON toggle where applicable |
| `HomeView`, `ActivityView`, `InvocationPane` | Welcome surface, search + context prefill, cross-session activity list, ordinary invocation/outcome view and inline `interaction.reply` |
| `ExecutionInspector` & `ComparisonView` | Virtualized `parentCallId` `TreeTableView`, actual input/result viewers, and Playground multi-run alignment |
| `ConfigurationView` & `RoutineEditor` | Retained-file preview/opener, settings/preference forms, plain `TextArea` Routine editor with read-only generated wrapper/imports, installed status, startup compiler diagnostics, and searchable callable API reference list |
| `LifecycleController` | Descriptor-based attach-or-launch flow, disconnect handling, and active-work-warned `core.stop` / restart |

### 7.2 Application integration

Use the exchanges already specified in [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md). Discovery uses `operation.list`, and invocation sends a concrete ID or family target (with an explicit override when chosen). Argument construction and family selection are core-owned. `execution.list` and `execution.inspect` display current and recorded work by execution ID, including nested calls and actual observed values. Pending questions use `interaction.pending` and `interaction.reply`. `routine.list`, `routine.get` and `routine.save` expose saved definitions; installed status and diagnostics come from the last startup. `settings.get` and `settings.save` read and replace named settings groups through the owning core code. `core.stop` ends the resident process on deliberate owner request. Refresh after notifications or reattachment rather than replaying a frontend history.

Keep input editors and result/inspection viewers independently reusable. Specific acquisition and presentation (for example OCR file selection versus inspection of the supplied raster) follow the actual contract, not a common conversion catalogue.

---

## 8. Verification

- **Executed Java 25 + OpenJFX 25 mechanism checks ([`DashboardProofs.java`](https://github.com/DidacLL/escorIA/blob/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/orchestrator/dashboard-design/proofs/DashboardProofs.java), [`evidence.txt`](https://github.com/DidacLL/escorIA/blob/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/orchestrator/dashboard-design/proofs/evidence.txt)):** verified on Windows 10 (OpenJDK `25.0.5.1+2-LTS`, OpenJFX `25.0.5.1`) that standard `TextArea` preserves `LF`/tabs/non-BMP text, normalizes `CRLF` to `LF`, and indexes `selectRange` in UTF-16 units; `jdk.compiler` diagnostics map accurately to body-relative UTF-16 offsets (avoiding `javac` tab-expanded column numbers); `TableView.sort()` mutates backing lists unless wrapped in `SortedList`; virtualized `TreeTableView` (`26 px` cells) with `ConcurrentLinkedQueue`/`AtomicBoolean` coalesces 1,200 4-thread updates cleanly onto the FX thread; `imageView.getBoundsInParent()` aligns OCR word boxes within `< 1e-6 px` under `StackPane` `snapToPixel`; and regex-filtered `TextFormatter<String>` preserves exact `BigDecimal` strings and trailing zeros.
- **Packaged Windows verification (for Stage 1 implementation):** exercise all four journeys in section 6 end to end on the installed `jpackage` build alongside [READINESS.md](READINESS.md)—verifying Home progressive disclosure and preferred pins, context prefill, the built-in and installed Routine direct-input contracts, including Form and Raw JSON where supported, detached/reconnected `owner.ask` replies and duplicate/unknown reply rejection, Activity across core restarts and nested call inspection of actual values, settings validation and effective behaviour, raw-text Routine save/reopen/startup diagnostic/restart activation, native Windows file choosers, and keyboard navigation.
