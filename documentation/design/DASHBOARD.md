# Stage 1 dashboard functional design

**Status: integrated frontend design for engineer acceptance** ([Plan #51](https://github.com/DidacLL/escorIA/pull/51)). This document specifies escorIA's complete Stage 1 JavaFX GUI: how an owner of any technical background finds and uses functionality by purpose or material, understands ongoing and past work, answers pending questions, edits configuration and Java Routines, and compares executions in the Playground. Visual polish and the Stage 2 companion belong to later work.

## 1. Role, boundaries and UX principles

escorIA's functionality, configuration, callable contracts and core IPC are defined by [NORTHSTAR.md](../../NORTHSTAR.md), [STAGE-1.md](../../STAGE-1.md), [PRODUCT.md](../PRODUCT.md), [ARCHITECTURE.md](../ARCHITECTURE.md), [CALLABLES.md](CALLABLES.md), [APPLICATION.md](APPLICATION.md), [CALLABLES-TECHNICAL.md](CALLABLES-TECHNICAL.md), [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md) and the accepted [Operation designs](operations/README.md). **The dashboard is a JavaFX frontend that consumes and presents those interfaces; it never redefines core or callable behaviour.**

- **Human-first presentation over technical contracts.** An owner should be able to open escorIA, act on a file, folder, document, image, recording or text by its everyday name or by the material at hand, and understand what happened without knowing Operation IDs or Java record names. Technical identifiers, Java signatures, nested call trees and raw JSON remain one click away when authoring Routines or experimenting.
- **One shared invocation and inspection pipeline.** Ordinary use from Home, re-inspection from Activity, test runs from Configuration and experiments in the Playground reuse the same callable browser, task-fit input editors, result viewers and execution inspector. The Playground adds a session-local comparison tray, not a separate execution engine or benchmark runner.
- **One-way architectural dependency.** The resident core owns Operations, Routines, execution, pending questions, settings validation/persistence, Routine compilation/loading and observation logs. The dashboard communicates with the core exclusively over IPC and shares only the pure Java callable API types (public request/result `record`s, `enum`s and `OperationCall` family interfaces—no core runtime or native engine classes).
- **Report facts, never invent outcomes.** Present returned values, contract flags, reported effects, thrown failures and measured wall durations honestly. Do not invent progress percentages, quality scores, winners, inferred OS side effects or silent fallbacks to another implementation.
- **Safe detachment.** Closing the window detaches only the dashboard process; running executions and pending questions continue in the core. Disconnected or ambiguous requests and replies are never resent automatically.
- **Economical, modular JavaFX.** Standard JavaFX 25 controls only—no WebView, external charting library or third-party code editor. Task-specific forms and visualizers live in replaceable frontend presentation adapters with clean generic fallbacks for newly authored Routines.

## 2. Application organization and navigation

Use one JavaFX window with a compact top bar (persistent navigation, core connection menu and nonmodal **Questions** indicator) and a `SplitPane` working area:

| Destination | Owner's goal | Working area |
|---|---|---|
| **Home** | Do something useful right away, start from material at hand, answer a question or check recent work | Search and material quick-starts, owner-curated **Pinned actions**, **Needs an answer**, **Ongoing work** and **Recent outcomes**, opening `InvocationPane`, `QuestionPane` or `ExecutionInspector` in the detail pane. |
| **Activity** | Find and understand live or past work from any frontend or earlier core session | Current executions and paged historical records with filters, opening `ResultView` / `ExecutionInspector` or sending a run to the Playground tray. |
| **Configuration** | Adjust preferred techniques, configured apps, engine/algorithm settings, Routine code or retained files | Task-organized configuration pages, Routine authoring workspace (`RoutineEditor` + `ApiReferencePane`) and retained-file access. |
| **Playground** | Try inputs and compatible implementations side by side and inspect how results and timings differ | Shared `CallableBrowser`, `InvocationPane` and `ExecutionInspector` paired with a **Selected runs** comparison tray and `ComparisonView`. |

Each destination preserves its own selection, filters and unsaved drafts while the owner visits another destination. Background completions and newly arrived questions update badges and rows without stealing focus or navigating away. Cross-destination links (such as *Configure…* on an Operation, *Edit Routine* on a Routine, *Inspect* on a question, or *Add to comparison* on an Activity row) pass only stable identifiers (`operationId`, `routineId`, `(sessionId, executionId)`, `interactionId`).

## 3. Finding functionality by name, purpose or material

An owner reaches functionality through two complementary paths—**by intent** (plain-language name or purpose) and **by applicable material or context** ("what can I do with what I have?")—backed by a frontend-owned `PresentationCatalog`:

### 3.1 Human-facing names vs technical identifiers

`PresentationCatalog` maps every shipped Stage 1 Operation ID and concrete family interface to an everyday title, a one-sentence purpose, plain-language search keywords, its accepted/produced **material kinds**, and its task-fit input/output adapters. Registered Routines display their saved owner-chosen display name (falling back to their stable `routineId`) alongside a *Routine* badge and derive their material kind automatically from their declared family or Java input/output types (`Path`, `String`, `DocumentTextInput`, `SelectionRequest`, etc.). Exact Operation IDs and Java types are always visible in a collapsible *Details* strip and remain searchable for technical users.

### 3.2 Starting from applicable material or context ("Use with…")

Both Home and `CallableBrowser` let the owner start from material instead of naming an Operation first, and every compatible result value in `ResultView` / `ExecutionInspector` offers a contextual **Use with…** menu:

| Material / context selected by owner | How the owner supplies or picks it | Compatible functionality surfaced & prefilled |
|---|---|---|
| **A folder** | Pick folder on Home/Browser, or select a directory row in *Find files* | *Find files* (`files.discover`), *Check file or folder properties* (`files.properties`), *Open in system file manager* (`computer.file.open`), *Observe system & disk space* (`computer.system.observe` volume path), plus any Routine accepting `Path` |
| **A document or text file** (`.pdf`, `.docx`, `.txt`, `.md`, `.json`, `.csv`, …) | Pick file, or click **Use with…** on any returned/discovered `Path` | *Extract document text* (`documents.text`, preselecting `PDF`, `DOCX` or `PLAIN_TEXT` when recognized while keeping format editable—never claiming usability from extension alone), *Render PDF page as image* (`documents.render-pdf-page`), *Read text file* (`files.read-text`), *Read raw bytes* (`files.read-bytes`), *Copy* / *Move file* (`files.copy`, `files.move`), *File properties* (`files.properties`), *Open in default application* (`computer.file.open`), plus any Routine accepting `Path` |
| **An image file** (`.png`, `.jpg`, …) | Pick image file, or select a `Path` | *Extract text from image (OCR)* (`recognition.ocr.tesseract`), *Decode image* (`computer.image.read`), *File properties*, *Open in default application*, plus any `Path` Routine |
| **An audio recording** (`.wav`, …) | Pick audio file, or select a `Path` | *Transcribe speech recording* (`recognition.speech.vosk`), *File properties*, *Open in default application*, plus any `Path` Routine |
| **Text or passages** | Paste/type text, click *Use current clipboard* (runs `computer.clipboard.read` explicitly when clicked), or click **Use with…** on returned text / `DocumentPart` / OCR / speech transcript | *Summarize text* (`SummarizeText`), *Extract matching spans (regex)* (`text.extract.regex`), *Extract supporting evidence* (`ExtractEvidence`), *Format or rewrite text* (`text.reformulate.lines`, `ReformulateText`), *Compare two texts* (`compare.*`), *Compare line edits* (`text.line-edits.myers`), *Judge text condition or claim* (`judge.*`), *Classify text* (`ClassifyExamples`, `classify.nb.fitted`), *Build text representation* (`represent.*`), *Write text to file* (`files.write-text`), *Copy to clipboard* (`computer.clipboard.write`), plus any `String` Routine |
| **Candidates or items to rank, choose, match or allocate** | Structured paste/table, discovered `ApplicationEntry` rows, or `FileInfo` rows | *Choose best match* (`ChooseText`, `choose.criterion.qwen`), *Rank candidates* (`RankText`), *Retrieve top passages* (`RetrieveText`), *Ask owner to choose* (`owner.choose`), *Match pairs by key or weight* (`match.keys`, `match.weighted`), *Find feasible capacity allocation* (`allocate.feasible.search`) |
| **Numbers / observations** | Paste newline/comma-separated decimals or select a `MeanState` result | *Calculate exact mean* (`estimate.mean`), *Calculate exact median* (`estimate.median`), *Update running mean* (`estimate.mean.update`), *Mean from running state* (`estimate.mean.prepared`) |
| **System / no input required** | *System & apps* quick-start | *Discover installed & configured apps* (`computer.apps.discover`), *Read clipboard text* (`computer.clipboard.read`), *Capture screen region* (`computer.screen.capture`), *List running processes* (`computer.processes.list`), *Observe system, screens & disks* (`computer.system.observe`), *Open web link (URI)* (`computer.uri.open`), *Run external program* (`computer.program.run`), plus any `NoInput` Routine |

Choosing a target action from **Use with…** opens `InvocationPane` with the value explicitly placed in the target field (for example, turning a selected `DocumentPart` into a `TextPart(sourceId, text)` row, or placing a discovered `FileInfo.path` into `files.read-text`), leaving any remaining parameters (such as `charset` or `focus`) visible for the owner to review before clicking **Run**. Nothing executes implicitly on selection.

## 4. Home, Activity, pending questions and lifecycle

### 4.1 Home welcome view

```text
escorIA                                             Core: Connected v   Questions (1)
Home | Activity | Configuration | Playground

What would you like to do?
[ Search by action name, purpose or keyword ...                     ] [Browse all]
Start with:  [File or folder...]  [Text or clipboard...]  [Image / audio...]  [System & apps]

Pinned actions                                                           [Edit pins]
  Open a file or folder     Extract document text     My triage Routine   [+ Pin action]

Needs an answer (1)
  My triage Routine • Which target folder should receive the summary?     [Answer]

Ongoing work (2)                             Work continues if you close this window
  My triage Routine         Waiting for owner                             [Inspect]
  Extract document text     Running since 14:05                           [Inspect]

Recent outcomes                                                       [All activity]
  Open a file or folder     Dispatch reported: C:/Notes/a.pdf             [Result]
  Read clipboard text       Returned 184 chars                            [Use with...] [Result]
  Extract document text     Call failed: file not accessible              [Inspect]
```

- **Pinned actions** are an ordered list of stable Operation IDs (built-ins or Routines) persisted atomically in per-user `dashboard.json` (`{"version":1,"pinned":[...]}`), re-read at startup and before editing. First use shows an empty section with a prompt to browse and pin—no invented default favourites or onboarding wizard. Home pins are presentation shortcuts, distinct from core family preferences. If a pinned Routine or optional built-in is currently absent from `operation.list`, the pin remains visible as *Unavailable* with **Remove** and **Open in Configuration** rather than silently invoking another callable.
- **No background polling.** Home displays connection state, pending questions, live executions and the five newest recorded outcomes from `ExecutionProjection`; it never polls `computer.system.observe` or `computer.processes.list` behind the owner's back.

### 4.2 Activity and the three kinds of information

`ActivityView` lists top-level executions across all frontends and sessions in two sections—**Current work** and **Recorded work** (newest first, paged on demand via *Load older*, with text search and a *Root call failures* filter). Nested calls belong inside `ExecutionInspector`, not as top-level clutter.

| Core evidence | Activity state & summary |
|---|---|
| Accepted by `operation.invoke`; live in current session | **Starting** / **Running** (with start time; never a guessed percentage or ETA) |
| Live execution has >=1 pending question in `interaction.pending` | **Waiting for owner (n)** with `[Answer]` (other branches in the Routine may still proceed) |
| Root call returned a value | **Returned** + concise frontend-rendered outcome (even if a nested call failed and was handled by the Routine) |
| Root call threw an exception/error | **Call failed** + exception type/message and `[Inspect]` |
| Recorded entry from an earlier `sessionId` with no recorded exit | **No recorded end (previous session)**—never shown as running or guessed failed |
| Socket disconnected | **Last observed at HH:MM (disconnected)**—missing events never imply completion |

The UI keeps three concepts strictly distinct for the owner:
1. **Live execution / pending question:** active only in the current core `sessionId`; can be observed or answered now, and ends without automatic resumption if the core stops.
2. **Retained inspection record:** immutable historical boundary observation (`execution.inspect`), which may carry bounded `partial` previews and does not change if external files are later edited.
3. **Explicitly retained information:** ordinary files written by an Operation or Routine (e.g. an index or JSONL examples), opened or edited by actual path in Configuration or read by later executions via `files.read-text`—with no fabricated cross-execution linkage in Activity.

### 4.3 Nonmodal owner questions (`QuestionPane`)

Clicking `Questions (n)`, a Home prompt row or `[Answer]` in Activity opens the nonmodal `QuestionPane` without interrupting drafts elsewhere:

```text
Question from My triage Routine > owner.ask
Select an application (enter 1..2, or 0 for none):
  1. SumatraPDF (windows-shell)
  2. My editor (configured-executable)
Answer: [ 2                                       ]
[Send answer]                               [Inspect requesting call]
```

- Multiple pending questions from concurrent executions are independently selectable—no FIFO queue blocking unrelated work.
- Displays the requesting callable, originating execution link, and exact multiline `prompt` from `interaction.pending`. Because `owner.choose` is a built-in Routine that formats numbered options (including `0` for none and preserved duplicate labels) and delegates to `owner.ask` (`String` answer), `QuestionPane` displays the prompt verbatim without scraping it into a guessed dropdown and accepts any `String` (including `""`).
- Submits `interaction.reply {interactionId, answer}` correlated strictly to `(sessionId, interactionId)`, disabling duplicate Send for that question only while in flight. Invalid replies retain the typed text and show the core message; stale/already-answered questions refresh `QuestionProjection` and notify the owner; uncertain sends across a disconnect refresh on reattach and never auto-resend. Dismissing the pane or closing the window never submits an answer.

### 4.4 Startup, attachment, detachment and core stop/restart

Attachment follows [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md) off the JavaFX thread:
- **Connecting / Starting core / Waiting for existing core:** attaches to a responsive compatible descriptor; launches the independent core process only when no endpoint responds and the per-user `FileLock` is free; waits briefly if the lock is held; on version mismatch or handshake rejection, shows the error, **Retry** and owner-controlled stop/restart guidance without killing processes or starting a second core.
- **Connected:** loads `operation.list`, preferences, `execution.list` and `interaction.pending` independently so one failed query shows a local **Retry** rather than a fake empty state.
- **Disconnected:** marks live views *last observed*, disables core-mutating actions while preserving local form/code drafts, and offers **Reconnect** (which re-queries snapshots rather than replaying missed events).
- **Window close vs Stop core:** closing the window detaches only (prompting first only if local Configuration or Routine drafts have unsaved edits). The connection menu's explicit **Stop core** action displays live active-call and pending-question counts, warns that stopping ends them without resumption while preserving saved files and logs, and on confirmation triggers clean core shutdown (falling back to OS termination guidance when handshake is impossible).

## 5. Task-fit invocation, value viewers and execution inspection

### 5.1 Invocation pane and implementation choice

```text
Extract supporting evidence                    Implementation: [Lexical literal (preferred) v]
Find source passages matching a criterion.     Mode: [Form | Raw JSON]     [Details v] [Configure...]
  Sources (2 rows): [ + Add text part ] [ Paste text ] [ From previous result... ]
    1. note-1   "Due: 2026-12-01. Cost: EUR 50."
  Criterion:    [ Due                                                          ]
  Max matches:  [ 4        ]
[Run]                                          Last outcome: 1 span found   [Inspect execution]
```

- **Compatible implementation selector:** shown whenever a concrete family has registered implementations (including loaded family Routines). Preselects the single available implementation or the owner's saved preference; if multiple eligible implementations exist with no preference, asks the owner to pick one before enabling **Run**—never ranking or substituting silently. One-off selection here never mutates saved preferences. Unregistered optional implementations (e.g. unconfigured `rank.e5` or `*.qwen`) are not listed as runnable; `[Configure…]` opens their settings page to show what is disabled or missing.
- **Form and Raw JSON modes:** every directly invocable callable (`directInputSupported: true`) offers both a task-fit **Form** and lossless **Raw JSON** (`directInputSupported: false` Routines, such as an in-process `BufferedImage` helper, disable Run and state clearly that they are callable in Java from other Routines). Switching Form ↔ Raw JSON preserves exact values; effectful Operations name the action on the button (`Write text file`, `Move file`, `Run program`) without modal approval gates.
- **Draft safety and Run lifecycle:** drafts stay per-callable across compatible implementation switches, incoming events and navigation. On **Run**, duplicate submission of that form is disabled until `operation.invoke` returns `executionId`; pre-execution rejections (`INVALID_INPUT`, etc.) appear beside the form without creating an Activity row; dropped connections before `executionId` mark submission **outcome unknown** and refresh `execution.list` on reattach without auto-resending.

### 5.2 Exact text and table fidelity in JavaFX

Proven JavaFX control quirks (section 10.1) are handled uniformly across all forms and viewers:
- **Exact strings (`paste()` interception & Escaped mode):** draft and viewer models store the authoritative Java `String`, never trusting `TextInputControl.getText()` blindly. Overriding `paste()` on string inputs detects `CR` or control characters (`< 0x20` except `LF`/`TAB`, or `DEL`) before JavaFX strips them and switches that field to **Escaped mode** (`\\`, `\r`, `\uXXXX`, plus `\n`/`\t` in single-line inputs) with a badge (*Preserves CRLF / control characters*) and an explicit *Normalize to LF* button; owners can also toggle Escaped mode manually. **Copy exact text** and **Use input** read/write the authoritative `String` directly.
- **UTF-16 span highlights on exact snapshots:** read-only text viewers omit the `\r` of `CRLF` pairs while keeping an exact-to-display offset map and render lone `\r` or control characters (`< 0x20` except `LF`/`TAB`, plus `DEL`) as 1-char Unicode Control Pictures (`U+2400`+code, `U+2421` for `DEL`) with a notice and a **Raw escaped** toggle. `TextSpan` and `Judgment` half-open UTF-16 `[start, end)` ranges are validated against the authoritative recorded `TextPart` by `sourceId` and mapped through the active view's offset table before `selectRange`.
- **Preserved collection order:** editable row tables (`Candidate`, `TextPart`, program `arguments`, matching `edges`, allocation `items`) provide explicit Add/Remove/Move Up/Move Down controls and wrap any sortable view in a `SortedList` so display sorting never reorders the submitted JSON list.

### 5.3 Concrete input controls, result presentations and handoffs across Stage 1

Shipped Operations use purpose-built arrangements of reusable controls in `PresentationCatalog`; newly authored standalone Routines using standard convertible Java types (`Path`, `String`, `NoInput`, `BigDecimal`, `URI`, `Charset`, `Instant`, `Duration`, `byte[]`, enums, `Optional`/primitive optionals with explicit **None (`null`)** toggles, `List`, `Map` and public `record`s) automatically get clean generated forms from the shared callable API types:

| Capability & registered IDs | Everyday name & task-fit input controls | Result presentation & "Use with…" handoffs |
|---|---|---|
| **Find & inspect files**<br>`files.discover`, `files.properties` | *Find files in folder* / *File properties*: folder or file picker + editable absolute path; positive `maxDepth` and `maxEntries` spinners | Filterable `FileInfo` table (path, kind, nullable size, timestamps) with visible `problems` and `limitReached` banner (empty folder clearly distinct from inaccessible root); detail card for single `FileInfo`. Row **Use with…** prefills any file/document/image/audio action. |
| **Read, write, copy & move files**<br>`files.read-text`, `files.read-bytes`, `files.write-text`, `files.write-bytes`, `files.copy`, `files.move` | *Read/Write text or bytes*, *Copy/Move file*: open/save file pickers, exact-string editor, `Charset` combo (`UTF-8` initial convenience), `maxBytes`, `Collision` (`FAIL_IF_EXISTS` / `REPLACE`), RFC 4648 Base64 or bounded file encoder for bytes; separate source & destination paths | Exact text viewer (with **Use with…** to text Operations) or byte count + bounded hex view (never auto-decoded as text); destination `Path` and explicit `reportEffect` summary. |
| **Documents & PDF pages**<br>`documents.text`, `documents.render-pdf-page` | *Extract document text* / *Render PDF page*: file picker, `DocumentFormat` (`PLAIN_TEXT`, `PDF`, `DOCX`—**`Charset` field shown only for `PLAIN_TEXT`**, automatically sending `"charset": null` for `PDF`/`DOCX`), `maxChars`; 1-based `pageNumber`, `dpi` and `maxPixels` | Ordered `DocumentPart` list labelled by path and page (empty pages preserved) with **Use with…** to populate `TextPart` tables; zoomable `ImageView` in `ScrollPane` showing source, `dpi`, pixel dimensions and full/partial badge. |
| **Line diff**<br>`text.line-edits.myers` | *Compare line edits*: side-by-side *Before* and *After* ordered line editors, plus multiline paste with explicit line-splitting preview matching contract rules | Side-by-side before/after table highlighting half-open line-index `INSERT`, `DELETE` and `REPLACE` ranges when full inputs were observed, alongside raw `LineEdit` ranges. |
| **Apps, files & links**<br>`computer.apps.discover`, `computer.apps.launch`, `computer.file.open`, `computer.uri.open` | *Discover applications* (`NoInput`); *Launch application* (pick directly from a discovered `ApplicationEntry` row or enter `kind` + exact `identity`); *Open file or folder* (path picker); *Open web/URI link* (`URI` field) | Searchable app catalogue keeping duplicate display names distinct via `(kind, identity)` with `incompleteSources` warning and **Launch** row action; `LaunchReceipt` (optional `startedPid`) and `DispatchReceipt` explicitly phrased as *dispatch reported*, never claiming target-app success. |
| **Run external program**<br>`computer.program.run` | *Run external program*: executable picker, ordered literal `arguments` table (preserving spaces and `""` empty arguments—no invented shell string), optional `workingDirectory` (`None` vs path), optional `stdin` (`None` sending `null` vs `""` sending empty stdin), `charset`, `timeoutMillis`, `maxBytesPerStream` | `ProgramCompletion` (`EXITED` / `TIMED_OUT`), `pid`, optional `exitCode`, `processAliveAtReturn`, and separate `stdout`/`stderr` exact-text panes with `truncated` and `decodingReplacement` badges (non-zero exit and timeout shown as returned `ProgramResult`, not call failure). |
| **Clipboard, images, screen & system**<br>`computer.clipboard.read`, `computer.clipboard.write`, `computer.image.read`, `computer.screen.capture`, `computer.processes.list`, `computer.system.observe` | *Read/Write clipboard* (`NoInput` or exact string); *Decode image* (path + `maxPixels`); *Capture screen region* (screen selector + *Load screen bounds* helper running `computer.system.observe`, logical `x`/`y`/`width`/`height` and `maxPixels`); *List processes* (`NoInput`); *Observe system* (optional volume path rows + `includeScreens`) | Optional clipboard text (with **Use with…**) or `utf16Length`; zoomable raster with pixel dimensions (noting logical screen units != raster pixels); timestamped process table (`pid`, command, start/CPU time); memory/volume sizes with units and display scale factors (no synthetic health score). |
| **Ask or offer choice to owner**<br>`owner.ask`, `owner.choose` | *Ask owner a question* (multiline `prompt`); *Ask owner to choose* (`prompt` + ordered `alternatives` list preserving duplicates) | Returned `String`, or optional zero-based `selectedIndex` mapped back to the supplied alternative at that position (or *No selection*). Live waits surface in `QuestionPane`. |
| **Compare, rank, retrieve & choose by referent**<br>`compare.exact`, `compare.edit`, `compare.tokens`, `compare.e5`; `rank.lexical`, `rank.e5`; `retrieve.lexical`, `retrieve.e5`; `choose.alias`, `choose.ranked.lexical`, `choose.ranked.e5` | *Compare two texts* (pair of exact text areas); *Rank / Retrieve / Choose candidate* (`query` field, ordered `Candidate(id, text, aliases)` table with duplicate display texts allowed, `limit` for retrieval) | Exact numeric score + measure/profile label; ranked hit table in returned order joining `id` back to original candidate text and score; resolved `selectedId` joined to candidate or *No selection*. |
| **Prepared text representations**<br>`represent.lexical`, `represent.e5`, `retrieve.prepared.lexical`, `retrieve.prepared.e5` | *Represent text* (text + E5 `QUERY`/`PASSAGE` role); *Retrieve from prepared representations* (compatible query & candidate representations via structured/JSON input + `limit`) | Profile, `textSha256`, sorted terms table or indexed float vector values + role (optional index-value bar/line plot, never a fake 2D semantic projection); prepared retrieval hits preserving profile/measure. |
| **Criterion choice & judgments**<br>`choose.criterion.qwen`, `judge.text-condition`, `judge.support.qwen` | *Choose by criterion* (`criterion` + `DescribedCandidate(id, description)` table—kept distinct from `ChooseText`); *Judge text condition* (`LITERAL`/`REGEX`, `expression`, `ignoreCase`, `text`); *Judge claim against evidence* (`claim` + `TextPart` table) | Selected `id` or *No selection*; `Judgment.satisfied` boolean with exact highlighted UTF-16 match range when present; `EvidenceVerdict` (`SUPPORTED`, `CONTRADICTED`, `UNDETERMINED`) clearly badged as a model assessment, not verified truth. |
| **Extract, summarize & reformulate**<br>`text.extract.regex`, `text.extract.literal`, `text.extract.qwen`, `text.summarize.extractive`, `text.summarize.qwen`, `text.reformulate.lines`, `text.reformulate.qwen` | *Extract regex / evidence*, *Summarize text*, *Format lines / Rewrite text*: ordered `TextPart(sourceId, text)` table (prefillable from `documents.text` or clipboard), `regex` + `captureGroup` + `maxMatches`, or `criterion`, or `focus` + BCP 47 `languageTag` + `maxChars`, or `LineForm` (`BULLETS`, `NUMBERED`, `PARAGRAPH`) / `purpose` | Span table (`sourceId`, `[start, end)`, `text`) where clicking a span highlights the exact UTF-16 range in the recorded `TextPart` snapshot; summary text shown separately from supporting `excerpts` (noting absence of excerpts is not proof of absent facts); side-by-side original vs reformulated text. |
| **Classification**<br>`classify.examples.nearest`, `classify.examples.nb`, `classify.nb.fit`, `classify.nb.fitted` | *Classify from labeled examples* (`text` + `LabeledText(label, text)` table, importable from a retained JSONL file); *Fit Naive Bayes model* (`LabeledText` table); *Classify with fitted NB model* (`text` + `NbModel` structured/JSON input, prefillable from a complete `classify.nb.fit` output) | Resolved `label` or *Unresolved / empty* (no fabricated probability); inspectable `NbModel` profile, per-label `documentCount` and sortable `termCounts` with **Use with → Classify with fitted NB model**. |
| **Exact statistics, matching & allocation**<br>`estimate.mean`, `estimate.median`, `estimate.mean.update`, `estimate.mean.prepared`; `match.keys`, `match.weighted`; `allocate.feasible.search` | *Estimate mean / median* (decimal-string list or paste); *Update / read running mean* (`count` + `sum` state + added decimals); *Match by exact key* (left/right `(id, key)` tables); *Maximum-weight matching* (left IDs, right IDs, eligible `(leftId, rightId, weight)` rows); *Feasible capacity allocation* (`Item(id, demand, eligibleDestinations)` and `Destination(id, capacity)` tables + `maxNodes`, `maxMillis`) | Exact `BigDecimal` value and `count` (or empty); paired rows (with original weights on weighted match), unmatched ID lists and exact `totalWeight`; explicit `AllocationStatus` (`FEASIBLE`, `INFEASIBLE`, `NODE_LIMIT` and `TIME_LIMIT` visually distinct), placements table, `visitedNodes`, and overflow-safe per-destination assigned-demand vs capacity bars/totals when inputs and witness are complete. |
| **Image OCR & speech transcription**<br>`recognition.ocr.tesseract`, `recognition.speech.vosk` | *Extract text from image (OCR)*: image path picker, ordered `languageTags` (e.g. `ca`, `es`, `en`), `OcrLayout` (`AUTO`, `SINGLE_BLOCK`, `SPARSE_TEXT`), `maxPixels`; *Transcribe speech recording*: audio path picker, `languageTag`, `maxDurationSeconds` | Recognized text (with **Use with…** to text Operations) plus word table (`text`, pixel `x`/`y`/`width`/`height` or `startSeconds`–`endSeconds`, nullable `confidence`). For OCR, clicking a word zooms/focuses its pixel box overlaid on the **observed** call-entry raster (scaling coordinates on a `partial` preview with a *Partial preview* badge, or showing table-only if no raster was recorded—never silently reading `imagePath` from disk as if it were the historical image). |

### 5.4 Execution inspector (`ExecutionInspector`)

Every `[Inspect]` link opens the same `ExecutionInspector` keyed by `(sessionId, executionId)`:
- **Call tree:** nests observed calls by `parentCallId` in execution order, showing Operation/Routine name, implementation ID, inclusive duration and outcome badge. Supports bounded continuation (*Load more calls*) when a Routine makes hundreds of nested calls, and fetches full single-call detail on selection if a batch summary omitted bulky call payloads to respect IPC message bounds.
- **Selected call detail:** tabs for *Input*, *Output / Failure*, *Effects & Logs* (`reportEffect` descriptions—including partial effects reported before a failure—and deliberate Routine logs) and *Raw JSON*, with persistent representation-fidelity badges (`complete`, recording-bounded `partial` with true size/dimensions, `textual`, and contract stream flags).

## 6. Playground: side-by-side experimentation

```text
+--------------------+----------------------------------+-----------------------+
| CallableBrowser    | InvocationPane                   | Selected runs (2)     |
| [Material: All v]  | Rank text                        | A  rank.lexical  3 ms |
| > Rank text        | Impl: [rank.e5               v]  | B  rank.e5      41 ms |
|   Choose text      | Query: "firefox"                 | [+ From Activity...]  |
|   Extract evidence | Candidates: 4 rows (kept draft)  | [Compare A vs B]      |
|   Summarize text   | [Run]                            | [Clear tray]          |
+--------------------+----------------------------------+-----------------------+
| ComparisonView: shared input (1 query, 4 candidates)                          |
| Cand ID | Candidate text  | A: rank.lexical (jaccard) | B: rank.e5 (cosine)   |
| b       | Firefox         | #1   1.000                | #1   0.941            |
| d       | Firefox         | #2   1.000                | #2   0.941            |
| a       | Mozilla Firefox | #3   0.500                | #3   0.887            |
| c       | Notes           | #4   0.000                | #4   0.712            |
+-------------------------------------------------------------------------------+
```

- **Explicit, ordinary executions:** the owner runs a callable, pins its execution to **Selected runs** (or picks historical runs from Activity), switches the compatible implementation or tweaks an input field while keeping the rest of the draft intact, and runs again. No hidden batch benchmark or auto-execution of destructive Operations.
- **Honest alignment (`ComparisonView`):**
  - *Headers:* callable & implementation IDs, `(sessionId, executionId)`, timestamps, wall-clock duration (table + optional `BarChart` for completed calls; running/unknown never plotted as `0`), and any recorded profile/settings metadata (*not recorded* when absent).
  - *Inputs:* provably identical `complete` inputs collapse into one shared summary; differing or `partial` fields appear side by side without normalizing whitespace or array order.
  - *Outcomes:* matching output contracts align by domain identity (`Candidate.id`, `Item.id`, `TextSpan`, record fields). Numeric scores are compared directly only when score measure and profile match; different measures (such as lexical Jaccard vs E5 cosine) stand in separate labelled columns and are never averaged or normalized onto a fake common scale. Text outputs offer a visual line/span diff. The owner judges suitability against their task—no "winner" badge is generated.

## 7. Configuration, retained files and Routine authoring

Configuration organizes owner-editable settings into understandable task sections—reachable both from the top bar and from `[Configure…]` / `[Edit Routine]` links on Operations—while keeping validation and file persistence inside the core:

### 7.1 Task-organized configuration sections

| Section | What the owner sees and edits | How changes take effect |
|---|---|---|
| **Preferred implementations** | One row per concrete family contract (e.g. *Choose text by referent*, *Rank text*, *Retrieve text*, *Extract supporting evidence*, *Summarize text*, *Rewrite text*, *Classify from examples*), listing compatible registered built-ins and active Routines plus *No preference*. Unavailable saved preferences stay visible with their reason rather than being silently replaced. | Effective for subsequent `preferred(...)` resolutions without altering explicit `require(...)` calls or running executions. |
| **Configured applications** | Table + row editor for `computer-applications.json`: unique `id`, independent owner-facing `name` (e.g. `My editor`), file picker for `executable`, ordered literal `arguments` list, optional `workingDirectory`. Malformed externally edited entries display their validation error without deleting valid rows. | Immediate on next `computer.apps.discover` / `computer.apps.launch`—no core restart. |
| **Selection, classification & computation limits** | *Ranked referent choosers*: separate policies for `choose.ranked.lexical` and `choose.ranked.e5` (unconfigured `null` vs explicit finite `minimum` in `(0,1]` / `[-1,1]` and positive `lead` bounded by score span: `<= 1` lexical, `<= 2` E5; never prefilled with fake calibrated defaults). *Classification*: nearest-example `minimum`/`margin` in `[0,1]` and NB `minimumLogLead >= 0`. *Numerical & structural ceilings*: decimal precision/scale (`1024`), weighted-match vertex/edge ceilings (`512`/`16384`), allocation item/destination/edge and max budget ceilings (`256`/`128`/`32768`, `1,000,000` nodes / `10,000` ms). | Applied on core startup/restart; over-ceiling calls fail cleanly rather than truncating inputs. |
| **Optional models & recognition engines** | Shared *Local text generator* page (linked from all five `*.qwen` Operations: enable, `llama-server` executable, GGUF model path, port, context size, CPU threads, completion token cap, deadlines); *Multilingual E5 encoder* page (enable, ONNX directory, intra-op threads, verified artifact/profile status); *OCR & speech recognition* page (Tesseract `traineddata` directory, language-to-file table, pixel/concurrency ceilings; Vosk language-to-model-directory table, duration ceiling). | Applied on core startup/restart (lazy native load / child-server start on first call; scoring existing compatible E5 vectors does not require loading the encoder). |
| **Retained information & owner files** | Path picker / recent observed paths with **Open in default application** (prefills `computer.file.open`), **Preview text** (prefills `files.read-text` with explicit charset and `maxBytes`) and **Copy path**. Used for Routine-written indexes, JSONL `LabeledText` example files and optional per-language extractive-summary stopword files—without inventing an application-managed data store. | Read when an Operation or Routine explicitly opens the file; fitted models (`NbModel`) update only when explicitly refitted. |

Every settings form edits a local draft with **Save** and **Revert**, maps core validation errors to the offending field/row while preserving edits, checks for intervening external edits before overwriting (offering **Reload** or **Overwrite**), and surfaces a nonmodal **Restart core to apply saved settings…** banner (with active-work confirmation) whenever startup-loaded settings have pending changes.

### 7.2 Routine authoring workspace (`RoutineEditor` + `ApiReferencePane`)

```text
Saved Routines            | Display name: [ Triage folder notes ]   ID: routine-7 (read-only)
  Choose by alias  active | Contract: (o) Standalone  In: [java.nio.file.Path] Out: [java.lang.String]
> Triage notes     edited |           ( ) Implements family: [ --                 v]
  + New Routine           | -------------------------------------------------------------------------
                          | protected java.lang.String execute(java.nio.file.Path input) throws Exception {
                          |   var info = operations().require("files.properties",
                          |       java.nio.file.Path.class, FileInfo.class).call(input);
                          |   return info.kind() + ": " + info.path();
                          | }
                          | [Save] [Revert] [Apply] [Run active definition]              Ln 2, Col 14
                          | Status: Saved source differs from active definition
                          | Diagnostics (0)  | Callable API & Operations [Search: properties       ]
                          |                  |  files.properties  Path -> FileInfo  [Copy require()]
```

- **Saved Routines list:** shows all saved declarations (including uncompiled or invalid drafts absent from `operation.list`) with readable name, ID, contract summary and clear status (*Active & current*, *Saved changes not yet applied*, *Not loaded*, *Compilation errors*).
- **Declaration & `TextArea` body editor:** edits only the statements inside `execute(...)` ([CALLABLES-TECHNICAL.md](CALLABLES-TECHNICAL.md)) in a monospaced `TextArea` (`LF` newlines for typed text, wrap disabled, undo/redo, `Ctrl+S`, line/column indicator). When opening an existing body, compares `TextArea.getText()` with the verbatim saved body from `routine.get`: if only `CRLF`/`CR` endings differ, displays an `LF`-on-save notice without modifying disk until Save; if stripped control characters exist, opens **read-only** with an explicit *Strip control characters* action or external-editor option (proof A).
- **Local `ApiReferencePane`:** searchable sidebar built locally from the shared Java callable API module (listing every concrete family interface even when zero implementations are currently active, public request/result `record` fields, `enum` constants and `RuntimeBindings` helpers) plus live `operation.list` entries, offering one-click copyable `operations().require(...)` and `operations().preferred(...)` Java expressions.
- **Diagnostics, activation and direct invocation:** **Save** (`routine.save`) persists declaration and body without claiming activation; **Apply** runs the core's supported activation path (in-process child-classloader reload or confirmed core restart) and refreshes `routine.get` and `operation.list`. Compiler diagnostics inside the body navigate via body-relative UTF-16 offsets (`selectRange`, deriving line/column in the UI so tabs never skew columns—proof B), while wrapper/declaration/load errors appear with their origin and no fake body highlight. Once active, a standalone Routine taking `Path`, `String`, `NoInput`, `BigDecimal` or any callable-API `record`/`enum` is immediately invocable from Home, `CallableBrowser` and Playground using the same generated/task-fit controls as built-ins.

## 8. Representative end-to-end owner journeys

These journeys trace concrete controls, data, IPC exchanges, outcomes, reported effects and failure handling against the accepted contracts:

1. **Everyday file discovery and context handoff (non-technical path):** On Home, click *File or folder…* → pick `C:/Notes` → select *Find files in folder* (`files.discover`, `maxDepth: 2`, `maxEntries: 1000`) → **Run**. `ResultView` shows the `FileInfo` table (plus any `problems` or `limitReached` banner). Select `C:/Notes/todo.txt` → **Use with → Read text file** (`files.read-text`, `charset: "UTF-8"`, `maxBytes: 1048576`) → **Run** → inspect exact text. Click **Use with → Copy file** (`files.copy`, destination `C:/Notes/todo.bak`, `collision: "FAIL_IF_EXISTS"`) → **Copy file**. Success displays the destination path and `reportEffect`; if `todo.bak` already exists, the call failure appears inline and in Activity without claiming a copy occurred.
2. **Scanned PDF page to nested OCR Routine and pixel-box inspection:** In Playground or Home, run `documents.render-pdf-page` (`path: "C:/Notes/scan.pdf"`, `pageNumber: 2`, `dpi: 200`, `maxPixels: 10000000`) and view the rendered raster. Next, invoke an active Routine that calls `documents.render-pdf-page` and passes `page.image()` (`BufferedImage`) directly to `recognition.ocr.tesseract` (`languageTags: ["ca"]`, `layout: "AUTO"`, `maxPixels: 10000000`). Open `ExecutionInspector`: expand the root Routine call to see both nested calls, select the nested OCR call, zoom its observed entry raster, and click word rows to highlight their pixel rectangles (scaled honestly if the logged raster is a `partial` preview).
3. **Competing rankers and chooser Routine in Playground:** Select *Rank candidates* (`RankText`), enter `query: "firefox"` and candidates `a: "Mozilla Firefox"`, `b: "Firefox"`, `c: "Notes"`, `d: "Firefox"`. Run `rank.lexical` (pin as Run A: returns `b, d, a, c` with Jaccard `1, 1, 0.5, 0`). Switch implementation to `rank.e5` (when configured; draft preserved) and run (pin as Run B). `ComparisonView` collapses the identical 4-candidate input, aligns `b, d, a, c` by candidate ID, displays Jaccard and E5 cosine in separate measure-labelled columns, and compares wall times. Running `choose.ranked.lexical` or a `ChooseText` Routine on the same draft returns *No selection* because exact duplicates `b` and `d` tie—inspecting the call tree shows whether alias logic short-circuited without fabricating unexecuted nested calls.
4. **Exact CRLF text evidence and summary comparison:** Paste a Windows `CRLF` note `Due: 2026-12-01.\r\nCost: EUR 50.` into a `TextPart("note-1", ...)`; `paste()` preserves `\r\n` via Escaped mode rather than silently shifting indices. Run `text.extract.regex` (`Due: ([0-9-]+)`, `captureGroup: 1`, `maxMatches: 4`) → clicking returned span `[5, 15)` highlights `2026-12-01` accurately via the viewer's `CRLF` offset map. Switch to Playground to compare `text.extract.literal` vs `text.extract.qwen` (`criterion: "Due"`) and `text.summarize.extractive` vs `text.summarize.qwen` (`focus: "Cost"`, `languageTag: "en"`, `maxChars: 80`), inspecting grounded excerpts separately from generated summary text.
5. **Quantitative estimation, weighted matching and bounded allocation:** Run `estimate.mean` and `estimate.median` on `["1", "2", "100"]` and compare exact decimal outputs side by side. Run `match.weighted` on `A, B` × `X, Y` (`A-X: 9, A-Y: 8, B-X: 8`) to inspect optimal pairs `A-Y, B-X` (`totalWeight: 16`) vs unmatched lists. Run `allocate.feasible.search` (`item a demand 2 -> x`, `x capacity 2`, `maxNodes: 10`, `maxMillis: 1000`) to inspect `FEASIBLE` placements and per-destination demand/capacity totals, then rerun with tighter capacity or node cap to observe `INFEASIBLE` vs `NODE_LIMIT` as distinct normal results.
6. **Detached execution and correlated owner reply:** Start an active Routine that calls `computer.apps.discover`, asks the owner via `owner.choose`, and calls `computer.apps.launch`. Close the dashboard window while `owner.ask` is waiting; the core continues. Reopen the dashboard: `hello` + `execution.list` + `interaction.pending` surface `Questions (1)` and `Waiting for owner`. Start an unrelated `files.properties` call and watch it finish while the question stays pending. Open `QuestionPane`, send `"2"`, observe acknowledgement, and inspect the completed Routine's nested `owner.choose` → `owner.ask` answer and `LaunchReceipt` dispatch effect.
7. **Configuration, `Path`-input Routine authoring and retained JSONL data:** In Configuration, set `choose.ranked.lexical` (`minimum: 0.5`, `lead: 0.2`; verify `lead: 1.5` is rejected as exceeding `[0,1]` span), set *Choose text* preference, and apply via confirmed restart. In **Routines**, create a standalone Routine `Path -> FileInfo` (or `Path -> String` calling `files.properties`), omit a semicolon, save and apply to verify the mapped UTF-16 diagnostic selects the exact token without exposing an invalid callable; fix, apply, and run it directly from Home by picking a file. Finally, open a retained `examples.jsonl` file from **Retained information** via *Open in default application*, edit a label externally, rerun `classify.examples.nearest` (which re-reads the file) vs `classify.nb.fitted` (which stays unchanged until `classify.nb.fit` is explicitly rerun).

## 9. Modular frontend architecture and core seams

### 9.1 Replaceable frontend components

| Module | Single responsibility | Dependencies |
|---|---|---|
| `CoreClient` & `SessionModel` | Descriptor attach, `hello`, async request/response correlation, advisory event coalescing, reconnect off FX thread | Core TCP endpoint |
| `CatalogProjection`, `ExecutionProjection`, `QuestionProjection` | Disposable client-side snapshots of available callables, `(sessionId, executionId)` summaries/inspections and pending questions | `CoreClient` |
| `PinsStore` | Atomic read/write of local `dashboard.json` pinned Operation IDs | User app-data file |
| `PresentationCatalog` | Pluggable per-Operation/per-type titles, material kinds, task-fit input forms and specialized result viewers, plus generic Java-record/type fallback | Shared Java callable API types |
| `CallableBrowser` & `InvocationPane` | Name + material-first discovery, family implementation selector, Form/Raw JSON toggle, `InputEditor` and `ResultView` | Projections, `PresentationCatalog` |
| `ExecutionInspector` & `ComparisonView` | Paged nested call tree, per-call detail viewer, representation fidelity badges and multi-run Playground alignment | `ExecutionProjection`, `PresentationCatalog` |
| `HomeView`, `ActivityView`, `QuestionPane` | Welcome surface, paged cross-session activity list and nonmodal owner-reply pane | Projections, `PinsStore` |
| `ConfigurationView` & `RoutineEditor` | Preference/settings forms, retained-file actions, `TextArea` Routine editor, UTF-16 diagnostic navigator and local `ApiReferencePane` | `CoreClient`, `CatalogProjection`, shared Java callable API types |
| `LifecycleController` | Attach/launch sequence, deliberate core shutdown confirmation and settings/Routine restart flow | `CoreClient`, core launcher |

All socket I/O, JSON parsing, diffing and image decoding run off the JavaFX Application Thread (`Platform.runLater` updates virtualized `ListView`/`TableView`/`TreeView` controls, discarding responses from superseded connection generations or selections).

### 9.2 Core exchanges consumed and narrow SDD seams

The dashboard operates over the accepted exchanges in [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md) (`hello`, `operation.list`, `operation.invoke`, `routine.get`, `routine.save`, `execution.list`, `execution.inspect`, `interaction.pending`, `interaction.reply`, `execution.changed`, `interaction.requested`). Without amending the owning documents here, Stage 1 SDD / implementation should confirm five narrow wire details already implied by those capabilities:
1. **Saved Routine listing:** a lightweight listing of saved Routine IDs/declarations (including uncompiled/invalid Routines omitted from `operation.list`) so `routine.get` can reopen them across restarts, plus mapped body-relative UTF-16 diagnostic offsets from the wrapper compiler.
2. **Direct-conversion parity for standalone Routines:** applying the core's existing explicit JSON converters (`NoInput`, `Path`, `URI`, `Charset`, `BigDecimal`, `Instant`, `Duration`, `byte[]`, enums, optionals, collections and public `record`s) uniformly to standalone Routines as well as built-ins, advertising whether direct JSON invocation is supported.
3. **Session-qualified, bounded inspection:** `(sessionId, executionId)` addressing on `execution.list` / `execution.inspect`, with call-list pagination and per-`callId` detail fetch so 500+ call Routines and sizeable retained values stay reachable within bounded IPC messages.
4. **Core-validated settings & preferences over IPC:** narrow read/save exchanges for family preferences and per-implementation settings files so the dashboard preserves its IPC-only boundary without touching core files directly.
5. **Graceful stop request:** an authenticated clean-stop request (such as `core.shutdown`, already exercised in [PR #19](../../.agents/worker/technical-feasibility/core-ipc/REPORT.md)) for deliberate Stop/Restart actions, with OS termination kept as fallback.

## 10. Verification

### 10.1 Executed mechanism proofs

[`DashboardProofs.java`](../../.agents/orchestrator/dashboard-design/proofs/DashboardProofs.java) ([`evidence.txt`](../../.agents/orchestrator/dashboard-design/proofs/evidence.txt)) ran on Windows 10 (Temurin OpenJDK 25.0.5.1, Gluon JavaFX 25.0.5.1 SDK SHA-256 `155946983c98…`), passing **28 of 28 checks**:
- **A (`A1`–`A2`):** `TextArea` preserves `LF`, tabs, non-BMP characters and `U+2028`/`U+0085`, converts `CRLF` → `LF`, drops lone `CR`, `NUL`, `BEL`, `FF`, and indexes `selectRange`/`getLength` in UTF-16 units → Routine editor open/save rules (§7.2).
- **B (`B1`–`B8`):** `Diagnostic` offsets locate exact tokens across `LF`, `CRLF`+tab+emoji and lone-`CR` bodies; `javac` columns expand tabs (`33` vs char `12`); unbalanced braces fall outside the body → body-relative UTF-16 offset navigation (§7.2).
- **C (`C1`–`C5`):** fresh child `URLClassLoader` reload (~70–90 ms single-method Routine) lets running calls finish on the prior instance while new lookups resolve the new class and failed edits leave the active definition intact (§7.2).
- **D (`D1`–`D2`):** default `TableView.sort()` mutates backing list order; `SortedList` preserves submitted order while sorting display (§5.2).
- **E (`E1`–`E7`):** overridden `paste()` intercepts `Ctrl+V` before `CR`/control stripping; Unicode Control Pictures (`U+2400`+code, `U+2421`) and removed-`CR` offset maps preserve exact `selectRange` spans; JSON-escaped mode round-trips `CRLF`, lone `CR`, `NUL`/`BEL`/`FF` and backslashes losslessly (§5.2).

### 10.2 Required Windows implementation checks

Execute on the packaged Windows Stage 1 build alongside [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md) and [READINESS.md](READINESS.md):
- Exercise material-first discovery (**Use with…** from files, folders, clipboard and observed results), Home pins (including unavailable pins) and all seven journeys in section 8 against real Operations and contract fixtures.
- Invoke every built-in shape and a standalone `Path`-input Routine from both Form and Raw JSON modes (`documents.text` `PDF` sending `charset: null`, `computer.program.run` empty args and `null` vs `""` `stdin`, `BigDecimal`/long bounds, duplicate candidate labels, `CRLF`/lone-`CR`/control-character strings).
- Inspect a >500-call Routine and sizeable retained values across call paging and per-call detail fetches; verify exact string copy, reuse and UTF-16 span highlights on `CRLF` and supplementary-character sources; verify zoomed OCR box overlay on full and `partial` observed rasters.
- Verify settings validation/save (configured app `id` + `name` round trip, chooser `lead` > score-span rejection, active-work warning before restart), Routine save/diagnostic/activation flows, detached `owner.ask` correlation across close/reopen, native Windows file choosers, keyboard navigation and virtualized table responsiveness.
