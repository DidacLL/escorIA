# Stage 1 dashboard functional design

**Status: integrated functional and frontend design** ([Plan #51](https://github.com/DidacLL/escorIA/pull/51)). This specification defines escorIA's complete Stage 1 JavaFX GUI—an application through which the owner uses, understands and configures escorIA, authors Java Routines, and develops and evaluates functionality in the Playground. Visual refinement and the Stage 2 companion belong to later work.

## 1. Foundation, scope and architectural boundaries

This design builds directly on the accepted product and architecture specifications: [NORTHSTAR.md](../../NORTHSTAR.md), [STAGE-1.md](../../STAGE-1.md), [PRODUCT.md](../PRODUCT.md), [PRODUCT-MAP.md](../PRODUCT-MAP.md), [ARCHITECTURE.md](../ARCHITECTURE.md), [CALLABLES.md](CALLABLES.md), [APPLICATION.md](APPLICATION.md), [CALLABLES-TECHNICAL.md](CALLABLES-TECHNICAL.md), [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md) and the accepted [Operation designs](operations/README.md). It does not amend those owning documents; proposed wire-level clarifications where the accepted IPC table leaves payload details open are isolated in [section 8.2](#82-concrete-ipc-payloads-and-owning-contract-seams).

### 1.1 Governing principles

1. **One callable model (`Operation`, including `Routine`).** An **Operation** is any callable functionality exposed by escorIA, at whatever granularity suits its purpose—from an immediate OS/file action or complete user task to a focused algorithmic, statistical or model step. A **Routine** (`Routine<I, O> extends Operation<I, O>`) is an Operation written in Java that composes Operations, including other Routines. Built-in Operations and installed Routines are equally first-class: either can provide directly useful everyday actions, satisfy an Operation family contract, or be called inside another Routine.
2. **Interface to escorIA, not a showcase of initial-repertoire techniques.** Navigation and shell structure represent how the owner uses, understands, configures and experiments with escorIA—not the categories of its initial Stage 1 repertoire. Installing a new Routine or adding a built-in Operation (including a conversational Operation or Routine) makes it reachable, invocable and inspectable without changing the GUI architecture.
3. **Existing functionality determines the interaction.** Each Operation's declared contract defines the inputs it accepts and the meaning of its outcome—a direct computer effect/dispatch, returned information, a resolved choice or proposal, or a waiting owner question (`owner.ask`) when running code genuinely needs an answer. The dashboard derives input controls and outcome presentations from those contracts rather than inventing shadow Operations, background OS watchers, natural-language command bars or human-in-the-loop approval gates.
4. **Strict one-way dependency.** The resident core process owns Operations, execution tasks, pending interaction handles, core-managed settings, Routine compilation/loading and observation logs. The JavaFX dashboard communicates with the core exclusively over local loopback TCP/JSON IPC ([APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md)) and shares only the pure Java callable API module (public request/result `record`s, `enum`s and `OperationCall` family interfaces—no core runtime, compiler or native engine classes). Closing the dashboard closes only its socket and JVM; core executions and pending questions continue untouched.
5. **Honest reporting without fabrication.** Present returned values, contract flags, `reportEffect` entries, thrown failures and measured `System.nanoTime()` durations exactly as recorded. Never fabricate progress percentages, remaining-time estimates, semantic quality scores, winners, unrecorded OS side effects or silent fallbacks to another implementation.
6. **Economical, modular JavaFX 25.** Use standard OpenJFX 25 controls (`javafx.controls`, `javafx.graphics`) with zero WebView, external charting or third-party code-editor dependencies. Reusable invocation and inspection components serve Home, Activity, Configuration and the Playground alike.

---

## 2. Window organization and navigation

Use one resizable JavaFX `Stage` containing a compact persistent top bar and a master/detail `SplitPane` working area:

```text
+------------------------------------------------------------------------------------+
| escorIA    Home | Activity | Configuration | Playground          Core: Connected v |
+------------------------------------------------------------------------------------+
| Master region (list / browser / navigation)  | Detail region (action / result /    |
|                                              | inspector / editor / comparison)    |
+------------------------------------------------------------------------------------+
```

| Destination | Owner's task | Master & detail composition |
|---|---|---|
| **Home** | Run preferred functionality immediately, find any available Operation by name or applicable input, check core status, answer pending input requests, and review ongoing or recent work | Welcome overview (search/input-filter bar, **Preferred functionality**, **Application status**, **Pending input**, **Ongoing work**, **Recent outcomes & failures**) alongside the shared `InvocationPane` or `ResultView` / `ExecutionInspector`. |
| **Activity** | Find and understand live or past executions started from any frontend or earlier core session | Filterable **Current work** and paged **Recorded work** lists (`execution.list`) with inline reply on waiting calls, paired with `ResultView` and `ExecutionInspector` (`execution.inspect`). |
| **Configuration** | Inspect and edit implementation preferences, core/Operation settings, retained data files and Java Routine definitions according to their nature | Searchable section list (**Implementation preferences**, **Core & Operation settings**, **Retained information**, **Routines**) paired with concrete typed editors and the `RoutineEditor` + `ApiReferencePane` workspace. |
| **Playground** | Develop and evaluate Operations and Routines: choose implementations explicitly, supply test inputs, inspect nested call trees and measurements, and compare runs side by side | `CallableBrowser`, `InvocationPane` (with upfront implementation selector and Form/Raw JSON toggle) and **Comparison tray** above `ExecutionInspector` or `ComparisonView`. |

### 2.1 State preservation and non-intrusive updates

- **Independent view state:** switching between Home, Activity, Configuration and Playground preserves each destination's active selection, scroll position, filters and unsaved drafts.
- **No focus theft:** background execution completions and newly arrived `interaction.requested` events update row badges and Subtle navigation counts (e.g. `Home • 1 waiting`) in place without stealing keyboard focus, opening modal dialogs or navigating away from Configuration or Playground.
- **Identity-only navigation:** cross-destination links (*Inspect execution*, *Configure…*, *Edit Routine*, *Open in Playground*, *Use value in…*) pass stable identifiers (`operationId`, `routineId`, `(sessionId, executionId)`, `interactionId`) rather than duplicating state across subsystems.

---

## 3. Everyday assistance and activity: Home, discovery, replies and lifecycle

### 3.1 Home welcome screen

Home is the initial destination on startup and attachment. Illustrative state with owner-saved pins and active core work (no pre-populated default Routines or fake favourites):

```text
escorIA    Home | Activity | Configuration | Playground            Core: Connected v
------------------------------------------------------------------------------------
[ Find functionality by name, purpose or ID ...        ] [Accepts input: Any     v]

Preferred functionality                                                  [Edit pins]
  [Launch application]   [Open file or folder]   [Prepare workspace (Routine)]
                                                                   [+ Pin Operation]
Application
  Core connected (session s7) • 44 built-in Operations, 3 installed Routines

Pending input (1)
  Prepare workspace > owner.ask • Which editor should open the notes?
    1. VSCodium (windows-shell)
    2. My editor (configured-executable)
  Answer (1..2, or 0 for none): [ 2                        ] [Send reply]  [Inspect]

Ongoing work (2)                             Work continues if you close this window
  Prepare workspace        Waiting for owner input                         [Inspect]
  Discover files           Running since 14:05                             [Inspect]

Recent outcomes & failures (latest 5)                                 [All activity]
  Launch application       Dispatch reported: My editor (PID 8412)          [Result]
  Discover files           Returned 42 entries in C:/Projects    [Use...]   [Result]
  Run specified program    Returned EXITED (exit code 2)                    [Result]
  Copy file                Failed: FileAlreadyExistsException              [Inspect]
```

- **Preferred functionality (`PinsStore`):** an owner-edited, ordered list of stable `operationId`s (referencing either built-in Operations or installed Routines—both are Operations). Stored locally in `%LOCALAPPDATA%\escorIA\dashboard.json` (or platform per-user app-data equivalent) as `{"version":1,"pinned":["computer.apps.launch", ...]}` using atomic temp-file write + `Files.move(..., ATOMIC_MOVE, REPLACE_EXISTING)` with standard `REPLACE_EXISTING` fallback. Re-read on startup and when opening *Edit pins*. On a fresh installation, `pinned` is empty and Home shows a single link to browse and pin available Operations. Home pins are presentation shortcuts only; they never alter `operations().preferred(...)`. If a pinned ID is absent from `operation.list` (for example an unloaded Routine or disabled optional Operation), keep the pin visible as *Unavailable* with **Remove** and (if present in saved Routines or settings) **Open in Configuration**—never invoke a similarly named Operation.
- **Discovery by meaningful name and applicable input/context:**
  - *Text search:* literal case-insensitive match against displayed name, concise purpose description, concrete family name and stable `operationId`. Empty search browses all currently callable Operations in `operation.list`. Explicit *Loading…*, *No matching Operations* and *Query failed [Retry]* states prevent confusing a failed query with an empty registry.
  - *Applicable input filter & context handoff:* the *Accepts input* filter narrows `operation.list` by declared Java `inputType` compatibility (*Any*, *No input (`NoInput`)*, *File or directory (`Path`)*, *Text (`String`)*, *Application (`ApplicationRef`)*, or the exact Java type of a currently selected result value). Selecting **Use…** on any compatible value already displayed in `ResultView` or `ExecutionInspector` filters to callable Operations accepting that Java type (or a record containing it, such as `Path` into `ReadTextInput.path` or `DocumentPart` into `TextPart`) and opens `InvocationPane` with the field explicitly prefilled for owner review before clicking **Run**. No hidden Operation calls, OS selection hooks or clipboard polling run behind the scenes.
- **Application information:** displays current connection state, active `sessionId`, counts of callable built-ins and installed Routines from `operation.list`, and a nonmodal notice when saved startup-loaded settings await a core restart. No live CPU/RAM gauges or background polling of `computer.system.observe`.

### 3.2 Activity, outcome semantics and the three kinds of state

`ActivityView` presents **Current work** and **Recorded work** (newest first, bounded pages with **Load older**, local text filter by name/ID, and a **Root call failures** toggle). Only top-level invocations appear as rows; nested calls inside Routines belong in `ExecutionInspector`.

| Core evidence (`execution.list` + `interaction.pending`) | Row status & summary rules |
|---|---|
| Accepted by `operation.invoke`; live in current `sessionId`, root call not yet exited | **Starting** (before root entry observation) or **Running** (with start timestamp; never a fabricated percentage or ETA). |
| Live execution has >=1 pending entry in `interaction.pending` | **Waiting for owner input (n)** + inline prompt & `[Send reply]`. Other concurrent branches inside the Routine may still be running; label means >=1 call awaits an answer, not that the whole core is paused. |
| Root call exited normally with a return value | **Completed** + concise contract-accurate summary (e.g. *Dispatch reported: `C:/Notes/a.pdf`*, *Returned 42 entries*, *EXITED (code 2)*, *No selection*). If a nested call threw an exception that the Routine caught, the root row still shows **Completed** while `ExecutionInspector` preserves the failed child call. |
| Root call threw an uncaught exception/error | **Failed** + exception simple type and message, with `[Inspect]`. Included by the *Root call failures* filter. |
| Historical entry from an earlier `sessionId` with no recorded root exit | **No recorded end (previous session)**—shows recorded start time and any completed nested observations, never *Running*, resumed or a guessed exception. |
| IPC socket disconnected | **Last observed at HH:MM (disconnected)**—a silent or closed socket never establishes completion or failure. |

**Three distinct kinds of state (never conflated in the UI):**
1. **Live execution / pending question:** in-memory in the current core `sessionId`; observable and answerable now, and terminated without automatic resumption if the core exits.
2. **Retained inspection record:** immutable historical call-boundary log record (`execution.inspect`), addressed by `(sessionId, executionId)`. May contain bounded `partial` previews and does not change if external files on disk are later edited.
3. **Explicitly retained information:** ordinary files written by Operations or Routines (e.g. `files.write-text`, `classify.nb.fit` JSON, owner JSONL examples). Accessed or edited by actual `Path` in Configuration or read by subsequent independent executions—with zero fabricated data-binding arrows between separate runs in Activity.

### 3.3 Pending owner interactions (`interaction.pending` / `interaction.reply`)

- **Presentation:** inline in Home (*Pending input*), inline on the waiting row in Activity, and inside the open execution's `InvocationPane` / `ExecutionInspector`. Several concurrent questions from independent executions are independently selectable and answerable—no FIFO queue.
- **Exact contract:** `owner.ask` takes an `OwnerQuestion` prompt and expects a `String` answer (`""` is valid). `owner.choose` is an ordinary built-in Routine ([computer-interaction.md](operations/computer-interaction.md)) that formats numbered alternatives (`1..n`, `0` for no selection, preserving duplicate labels in original order) and calls `owner.ask`. The dashboard renders the multiline `prompt` verbatim in a read-only monospaced/clean block above a text field + **Send reply**—never regex-scraping the prompt into a guessed radio list or inventing frontend reprompt loops.
- **Correlation & error handling:** submits `interaction.reply` with the exact `interactionId` (verified against current `sessionId`) and `answer`. Disables duplicate submission for that `interactionId` only while awaiting acknowledgement. Acknowledgement means delivery to the waiting `CompletableFuture` succeeded, not that the enclosing Routine has finished; refresh `interaction.pending` and `execution.list`. On invalid reply, retain the prompt, typed text and core error message. On already-resolved (`stale`) error (e.g. answered from a second attached dashboard), refresh `interaction.pending` and note that the question was already answered. On disconnect during send, refresh on reattachment; never auto-resend or route an answer to a new `sessionId`. Closing a view or window never submits a reply.

### 3.4 Startup, attachment, detachment, Stop core and Restart

Following [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md) entirely off the JavaFX Application Thread:

| Condition | UI state & behaviour |
|---|---|
| Reading descriptor & attempting `hello` | Show `Connecting to core…`; run socket connect + handshake on a background task. |
| Compatible `hello` succeeds | Show `Connected (session <id>)`; issue parallel non-blocking loads for `operation.list`, preferences, `execution.list` (current + first recorded page) and `interaction.pending`. Each panel renders as its response arrives and exposes its own `[Retry]` on error rather than showing a false empty state. |
| No responsive endpoint & per-user `FileLock` free | Show `Starting core…`; launch the packaged core launcher as an independent OS process, poll/wait for the new owner-ACL descriptor, and run `hello`. |
| `FileLock` held, endpoint not yet answering | Show `Waiting for existing core…` up to bounded attachment timeout; on failure show the actual error, `[Retry]` and OS stop/restart guidance—never launch a second core. |
| Live incompatible core (`hello` version/auth rejection) | Show `Incompatible core` with exact core/protocol message, `[Retry]` and instructions to stop the existing core and launch matching software—never force-kill a PID or spawn a competing instance. |
| Socket lost while open | Switch status to `Disconnected (last observed HH:MM)`; disable `operation.invoke`, `interaction.reply`, saves and reload/stop while preserving all local input/settings/Routine drafts; offer `[Reconnect]`. Reconnecting replaces live projections from fresh snapshot queries without replaying missed events. |
| Dashboard window closed | Prompt Save / Discard / Cancel **only** if Configuration or `RoutineEditor` has unsaved local edits; otherwise close socket and exit immediately while core work continues. |
| Deliberate **Stop core** (connection menu) | Query fresh `execution.list(current)` and `interaction.pending`; present confirmation stating current active-call and pending-question counts and that they will end without automatic resumption while saved files and inspection logs survive. On confirm, send `core.shutdown` (checking lock/endpoint release if acknowledgement drops on socket close; offering OS termination guidance if handshake is impossible), then show `Core stopped` with `[Start core]`. |

---

## 4. Invoking, inspecting and experimenting: shared components and Playground

### 4.1 `InvocationPane` and implementation selection

```text
ChooseText • Choose matching candidate     Implementation: [choose.alias (preferred) v]
Resolve one candidate or empty.            Input mode:     [Form | Raw JSON]  [Details] [Configure]
  Query:      [ firefox                                                                ]
  Candidates: [ + Add ] [ Remove ] [ Move Up ] [ Move Down ]   (4 rows, order preserved)
    id | text                  | aliases
    a  | Mozilla Firefox       | browser
    b  | Firefox               |
    c  | Notes                 |
    d  | Firefox               |
  [Run]                                    Outcome: No selection (Optional.empty) [Inspect]
```

- **Selecting callables vs implementations:**
  - Standalone Operations (including standalone Routines, `compare.exact`, `compare.tokens`, `choose.criterion.qwen`, `estimate.mean`, `estimate.median`) have no implementation dropdown; their exact `operationId` and Java input/output types appear in *Details*.
  - Family contracts (`ChooseText`, `RankText`, `RetrieveText`, `ExtractEvidence`, `SummarizeText`, `ReformulateText`, `ClassifyExamples`, `RecognizeImageText`, `TranscribeSpeech`, line-diff) list all currently registered compatible implementations (built-ins and loaded family Routines; concrete subinterfaces only, never raw erased generics). If one implementation is registered, select it; if a saved family preference is registered, preselect it (badged `(preferred)`); if multiple are registered with no preference, require the owner to pick one before enabling **Run**—never score or rank implementations silently. A per-run selection in `InvocationPane` submits that concrete `operationId` and never modifies saved preferences. Unregistered optional implementations (disabled/unconfigured E5, Qwen, Tesseract, Vosk) are omitted from runnable choices, with `[Configure]` linking to their settings page.
- **Submission & uncertainty:** clicking **Run** captures the selected `operationId` and current `arguments.input` JSON value, disables duplicate Run on that pane until `operation.invoke` replies (leaving other Operations usable), and preserves the draft. Request rejection (`INVALID_INPUT`, `UNKNOWN_OPERATION`, unsupported direct input) displays beside the form with no fabricated Activity row. If the socket drops before `operation.invoke` returns an `executionId`, display *Submission outcome unknown — check Activity after reconnecting* and never resubmit automatically. Effectful file/OS Operations label the button explicitly (`Write text file`, `Copy file`, `Move file`, `Run program`) without adding modal confirmation gates, and note when repeating a call that live files, clipboard or screen contents may have changed since an earlier run.

### 4.2 Two-layer contract-driven input editors and value viewers

`InputEditor` builds a JSON-compatible `arguments.input` value (never a live core `Operation` instance), and `ValueViewers` render recorded JSON/textual boundary representations alongside their declared Java type:

#### Layer 1 — General Java-contract mapper (automatic support for any Operation or standalone Routine)

Using the shared Java callable API classes on the dashboard module/classpath:
- `NoInput` → no input fields; **Run** sends `{}`.
- `String` → single-line `TextField` or multiline `TextArea` backed by an exact `String` model (section 4.3).
- `java.nio.file.Path` → editable absolute path field + native `FileChooser` / `DirectoryChooser` (cancelled dialogs leave the draft untouched; submits path string for core validation).
- `java.net.URI`, `java.nio.charset.Charset`, `java.time.Instant`, `java.time.Duration` → text/combo input submitting standard string representations (`Charset.availableCharsets()` combo with `UTF-8` convenience option for charsets; ISO-8601 for `Instant`/`Duration`).
- `boolean`/`Boolean` → `CheckBox`; `int`/`Integer` and `long`/`Long` → integer field checked against type/known bounds without silent clamping; `double`/`Double` → finite floating-point field (rejecting `NaN`/`Infinity`).
- `java.math.BigDecimal` (and decimal-string `Observations`) → plain `String` `TextField` with a regex character filter (`[+-]?\d*(\.\d*)?([eE][+-]?\d*)?`) and `new BigDecimal(...)` validation on Run—**not** `TextFormatter<BigDecimal>.setText`, which normalizes `"12."` → `"12"` and alters trailing scale (verified in proof G3).
- `byte[]` → RFC 4648 standard Base64 text area or explicit *Encode small local file…* helper (bounded by input size limits, never copying files implicitly); output renders exact byte count + bounded hex/ASCII-safe offset table, never reinterpreting arbitrary bytes as UTF-8 text.
- `Enum<E>` → `ComboBox` of exact `Enum.name()` constants.
- `Optional<T>`, `OptionalInt`, `OptionalLong`, `OptionalDouble` → inner control gated by an explicit **Supply value** `CheckBox` (unchecked = **Absent (`null`)**, checked = inner value; thus `ProgramRequest.stdin` cleanly distinguishes `null` [no stdin] from `""` [empty string piped]).
- `List<T>` and `Map<String, V>` (resolved via `RecordComponent.getGenericType()`) → virtualized editable `TableView` with **Add**, **Edit row** (in a clean detail subform rather than raw JSON cells), **Remove**, **Move Up**, **Move Down** and **Paste JSON array**, backed by an `ObservableList` wrapped in a `SortedList` when column sorting is enabled so display sorting never mutates submitted element order (verified in proof D).
- Public Java `record` → labelled `GridPane` form over `Class.getRecordComponents()` in declaration order; output renders as a labelled key/value card or nested `TreeTableView` paired with a **Raw JSON** tab.
- **Form | Raw JSON toggle:** present on every callable with `directInputSupported: true`. Switching Form → Raw JSON formats the current draft losslessly; Raw JSON → Form populates controls when structurally valid (engaging Escaped string mode where needed) or stays in Raw JSON with a syntax/shape diagnostic. Standalone Routines with non-convertible Java inputs (`directInputSupported: false`, e.g. `BufferedImage`) disable direct Run with an explicit note that they are callable in Java from other Routines.

#### Layer 2 — Pluggable repertoire enhancers (`PresentationCatalog`)

Replaceable frontend adapters keyed by `operationId` or shared Java contract type add domain-specific usability and visual representations across all six accepted Operation designs without changing core contracts:

| Contract group | Input editor refinements | Result presentation, coordinate rules & reuse |
|---|---|---|
| **Files & directories**<br>`files.discover`, `files.properties`, `files.read-text`, `files.read-bytes`, `files.write-text`, `files.write-bytes`, `files.copy`, `files.move` | Directory chooser on `files.discover` (`maxDepth`, `maxEntries` positive ints); open/save choosers on read/write/copy/move; `Collision` (`FAIL_IF_EXISTS`, `REPLACE`); separate `source` and `destination` fields | `FileInfo` table (path, kind, nullable `sizeBytes`, timestamps) with local name/kind filter, distinct `problems` list and `limitReached` banner (empty directory visually distinct from failed root); single `FileInfo` card; exact text or byte count + hex view; returned `Path` and `reportEffect` entries. Row **Use…** prefills any `Path` input. |
| **Documents & line edits**<br>`documents.text`, `documents.render-pdf-page`, `text.line-edits.myers` | `documents.text` selects `DocumentFormat` (`PLAIN_TEXT`, `PDF`, `DOCX`): **`Charset` control is visible and required only for `PLAIN_TEXT`**, and hidden while automatically serializing `"charset": null` for `PDF`/`DOCX` ([files-documents.md](operations/files-documents.md)); 1-based `pageNumber`, `dpi`, `maxPixels`. `text.line-edits.myers` provides side-by-side `before`/`after` line lists plus multiline paste with explicit line-splitting preview | `DocumentPart` list labelled by `(path, nullable pageNumber)` preserving empty pages (with note that extracted text is not page layout, plus **Use…** to populate `TextPart` rows); zoomable `ImageView` in `ScrollPane` showing `source`, `dpi`, pixel `width × height` and `complete`/`partial` badge; two-column line-diff table highlighting half-open line-index `[startInclusive, endExclusive)` `INSERT`, `DELETE` and `REPLACE` blocks when full `before`/`after` inputs were observed. |
| **Applications, open & external programs**<br>`computer.apps.discover`, `computer.apps.launch`, `computer.file.open`, `computer.uri.open`, `computer.program.run` | `NoInput` discovery; `computer.apps.launch` accepts an `ApplicationRef(kind, identity)` copied from a catalog row or typed explicitly; `Path` / `URI` inputs; `ProgramRequest` uses executable picker, ordered literal `arguments` table (preserving spaces and `""` empty args—no shell command string), optional `workingDirectory` and `stdin`, `charset`, `timeoutMillis`, `maxBytesPerStream` | Searchable `ApplicationEntry` table keeping duplicate `displayName`s distinct by `(kind, identity)`, `incompleteSources` warning banner, and row **Launch** prefill; `LaunchReceipt` (optional `startedPid`) and `DispatchReceipt` phrased strictly as *dispatch reported*, never target-app completion; `ProgramResult` showing `EXITED`/`TIMED_OUT`, `pid`, nullable `exitCode`, `processAliveAtReturn` and separate `stdout`/`stderr` panes with `truncated` and `decodingReplacement` flags. |
| **Clipboard, images, screen & system**<br>`computer.clipboard.read`, `computer.clipboard.write`, `computer.image.read`, `computer.screen.capture`, `computer.processes.list`, `computer.system.observe` | `NoInput` or exact string; image `Path` + `maxPixels`; zero-based `screenIndex`, screen-local logical `x`/`y`/`width`/`height` and `maxPixels` (can copy screen bounds from a prior `computer.system.observe` result); optional volume `Path` rows + `includeScreens` | Optional clipboard text or `utf16Length`; zoomable raster with pixel dimensions (explicitly noting logical screen coordinates != raster pixels under DPI scaling); timestamped process table (`pid`, command, optional start/CPU time), memory/volume byte & GiB values, and display bounds/scales (missing OS fields shown explicitly; no synthetic health score). |
| **Owner questions**<br>`owner.ask`, `owner.choose` | Multiline `prompt`; non-blank `prompt` + non-empty ordered `alternatives` table preserving duplicate strings | Exact returned `String`, or optional zero-based `selectedIndex` joined to the supplied alternative at that index (or *No selection*). |
| **Compare, rank, retrieve, choose & represent**<br>`compare.*`, `rank.*`, `retrieve.*`, `choose.alias`, `choose.ranked.*`, `represent.*`, `retrieve.prepared.*`, `choose.criterion.qwen`, `judge.*` | Text pair; `query` + ordered `Candidate(id, text, aliases)` table (+ `limit`); text + E5 `QUERY`/`PASSAGE` role or compatible prepared representations; `CriterionChoiceRequest` (`criterion` + `DescribedCandidate` table, kept distinct from `ChooseText`); `LITERAL`/`REGEX` condition + `ignoreCase` + `text`; `EvidenceClaim` (`claim` + `TextPart` table) | Exact numeric score + measure/profile ID; hit table in returned order joining `Candidate.id` back to supplied candidate text (when complete input was observed) and score; resolved `selectedId` or *No selection*; `textSha256` + sparse term table or indexed float32 vector table (+ optional index-value bar/line plot, never a fake 2D semantic map); `Judgment.satisfied` + exact UTF-16 match highlight; `EvidenceVerdict` (`SUPPORTED`, `CONTRADICTED`, `UNDETERMINED`) badged *assessment, not verified truth*. |
| **Extract, summarize & reformulate**<br>`text.extract.regex`, `text.extract.literal`, `text.extract.qwen`, `text.summarize.*`, `text.reformulate.*` | Ordered `TextPart(sourceId, text)` table (unique `sourceId`s), `regex` + `captureGroup` (`0..groupCount`) + `maxMatches` or `criterion`, `focus` + BCP 47 `languageTag` + `maxChars`, `LineForm` (`BULLETS`, `NUMBERED`, `PARAGRAPH`) or `purpose` | `TextSpan` table (`sourceId`, `[start, end)`, `text`) where selecting a row highlights the exact UTF-16 range in the recorded `TextPart` snapshot; summary `text` displayed separately from supporting `excerpts` (noting empty excerpts != proof of no relevant material); side-by-side original vs reformulated text. |
| **Classify, estimate, match & allocate**<br>`classify.*`, `estimate.*`, `match.keys`, `match.weighted`, `allocate.feasible.search` | `text` + `LabeledText(label, text)` table or structured/JSON `NbModel`; decimal-string list or `MeanState(count, sum)` + added decimals; left/right `(id, key)` tables or `leftIds`, `rightIds` & `(leftId, rightId, weight)` edges (`1..1,000,000`); `Item(id, demand, eligibleDestinations)` & `Destination(id, capacity)` tables + `maxNodes`, `maxMillis` | Optional `label` (no invented probability) or `NbModel` profile, `documentCount` and `termCounts` tables (reusable in `classify.nb.fitted`); exact `BigDecimal` value & `count`; paired rows (joining original edge weight when observed), unmatched lists & exact `totalWeight`; `AllocationStatus` (`FEASIBLE`, `INFEASIBLE`, `NODE_LIMIT`, `TIME_LIMIT` visually distinct), placements, `visitedNodes`, and overflow-safe `BigInteger`/`BigDecimal` per-destination assigned-demand vs capacity bars when witness and inputs are complete. |
| **Image OCR & speech transcription**<br>`recognition.ocr.tesseract`, `recognition.speech.vosk` | Absolute `imagePath`, ordered `languageTags`, `OcrLayout` (`AUTO`, `SINGLE_BLOCK`, `SPARSE_TEXT`), `maxPixels`; recording `Path`, `languageTag`, `maxDurationSeconds` | Recognized text + word table (`text`, pixel `[x, y, width, height]` or `[startSeconds, endSeconds]`, nullable `[0,1]` engine confidence). OCR draws word boxes in an overlay `Pane`/`Canvas` aligned to `imageView.getBoundsInParent()` (proof G1–G2) over the **observed call-entry raster** (scaling by `boundsWidth / trueImageWidth` and `boundsHeight / trueImageHeight` even on a downscaled `partial` preview with a *Partial preview* badge, or showing table-only if no raster was recorded—never reopening `imagePath` from disk as historical truth). Speech focuses word time intervals in the table without media-playback dependencies. |

### 4.3 Exact string fidelity, representation fidelity and reuse rules

- **Exact `String` preservation across JavaFX controls (proofs A & E):** JavaFX `TextInputControl` converts `CRLF` → `LF` and drops lone `CR`, `NUL`, `BEL`, `FF` on `setText`, `replaceText` and default `paste`. Therefore:
  1. Every string draft and viewer retains the authoritative `String` in its model; **Copy exact text**, **Raw JSON** and **Use…** always read/write that authoritative `String` directly.
  2. String input controls override `paste()` (verified on `Ctrl+V` in proof E1–E2): if pasted or prefilled text contains `\r` or stripped control characters (`< 0x20` except `\n`/`\t`, or `0x7F`), the field automatically switches to lossless **Escaped mode** (`\\`, `\r`, `\uXXXX`, plus `\n`/`\t` in single-line fields; verified round-trip in E5) with a badge (*Preserves CRLF / control characters*) and an explicit *Normalize to LF* button.
  3. Read-only text viewers omit `\r` of `CRLF` pairs while building an exact-to-display index table and substitute 1-char Unicode Control Pictures (`U+2400`+code, `U+2421` for `DEL`) for lone `CR` and control characters, offering a **Raw escaped** toggle. UTF-16 `TextSpan` and `Judgment` ranges validate bounds against the authoritative recorded `String` and map `[start, end)` through the active view's offset table before `selectRange` (verified in E3–E7).
- **Boundary representation fidelity:** every inspected value displays a persistent badge when not `complete`:
  - `complete`: exact JSON-compatible value; eligible for lossless Raw JSON copy and **Use…** / **Run again** when its direct representation matches the target input contract.
  - `partial`: bounded at recording time by the core (prefix, subset or downscaled PNG preview) with true `size` (char length, element count or source pixel dimensions) and omission reason; **never** eligible for **Run again** or presented as the complete value.
  - `textual` / `unavailable`: explicit summary string or unserializable marker with Java type; never parsed into a guessed object.
  - Contract-level flags (such as `CapturedText.truncated` on `computer.program.run`) are shown as part of the returned contract value, distinct from observation-level `partial`.
- **Input reuse & Run again:** **Run again** reuses the live frontend draft when still open, or reconstructs a draft **only** from a `complete` recorded entry value whose shape is a valid direct input for a currently registered Operation (for example, direct `recognition.ocr.tesseract` takes an `imagePath` JSON record, whereas a nested Java call to OCR inside a Routine records an in-memory `BufferedImage`—so the nested call's `BufferedImage` preview cannot be re-submitted as a direct OCR file path without an explicit file).

### 4.4 `ExecutionInspector` (`(sessionId, executionId)`)

- **Summary header:** Operation/Routine name and ID, `(sessionId, executionId)`, live vs historical session badge, start/end timestamps, root elapsed duration (`System.nanoTime()`), terminal/live status, total recorded call count, and inline pending-question prompt if waiting.
- **Virtualized call tree (`TreeTableView`):** nests call records by `parentCallId` in observed start order with fixed row height (`26 px`) for virtualized responsiveness (proof F). Preserves distinct repeated calls to the same Operation and concurrent branches; inclusive parent and child durations are never summed into fake exclusive costs. Calls whose parent lies in a not-yet-loaded page or on an unbound user-spawned thread appear under an explicit *Unloaded / unbound parent* group rather than fabricating parent links. When `nextCursor` is present, a footer button (*Loaded K of N calls — Load more*) fetches the next page.
- **On-demand single-call detail:** if a multi-call page marks a call's bulky `input` or `output` as `deferred` to stay within IPC message-size bounds, selecting that node immediately requests `execution.inspect` with `callId` and renders its full retained observation.

### 4.5 Playground and `ComparisonView`

The Playground combines `CallableBrowser`, `InvocationPane`, a session-local **Comparison tray** (`(sessionId, executionId)` references, plus optional selected nested `callId`) and a lower split switching between `ExecutionInspector` and `ComparisonView`. No persistent "experiment" database or automated multi-model runner is introduced.

`ComparisonView` directly supports escorIA's three architectural evaluation questions ([ARCHITECTURE.md](../ARCHITECTURE.md), `InformeDissenyEscorIA.tex` §7):
1. **What does the technique contribute?** Keep the family contract and input draft fixed, run two or more compatible implementations (e.g. `rank.lexical` vs `rank.e5`, `choose.alias` vs `choose.ranked.lexical`, `text.summarize.extractive` vs `text.summarize.qwen`), and align returned candidates/spans/outputs and wall durations side by side.
2. **What does the composition contribute?** Compare a direct Operation run against a Routine (or two Routines with different narrowing, alias or validation steps) on the same task, inspecting their nested call trees, intermediate boundary values and end-to-end timings side by side.
3. **What does preparing work in advance contribute?** Place both an advance preparation run (e.g. `classify.nb.fit`, `represent.e5`, or an indexing Routine) and its subsequent prepared consumption run (`classify.nb.fitted`, `retrieve.prepared.e5`, or a reader Routine) next to an all-at-once run (`classify.examples.nb`, `retrieve.e5`), presenting **preparation duration** and **interaction wait duration** as separate, explicit rows/bars rather than collapsing them.

**Comparison alignment rules:**
- *Inputs:* collapse into a single *Shared input* block **only** when both runs have `complete` input observations that are structurally equal without whitespace or array-order normalization; otherwise highlight differing or `partial`/unknown fields side by side and note external path/snapshot caveats.
- *Outputs:* align matching contracts by stable domain identity (`Candidate.id`, `Item.id`, `LineEdit`, record components). Compare numeric scores in one delta column **only** when score measure and profile match identically; place different measures (e.g. `lexical-set-jaccard-v1` vs `e5-cosine:...`) in separate measure-titled columns without averaging or rescaling. Unrelated output types render side by side without synthetic equivalence.
- *Timings:* display observed wall-clock durations (`ms` / `s`) in a table and optional `BarChart` for completed calls (in-progress or unrecorded durations are never plotted as `0`), with no "winner" badge or inferred accuracy score.

---

## 5. Configuration, retained information and Routine authoring

### 5.1 Implementation preferences and core/Operation settings

Configuration provides a searchable left-hand section list and right-hand form pane, also reachable directly via `[Configure]` on any Operation:

| Configuration page | Owned values, controls & validation | Effective behaviour |
|---|---|---|
| **Implementation preferences** | One row per concrete family interface from the shared callable API, listing compatible registered built-ins and loaded Routines plus **No preference**. Unavailable saved target IDs stay visible with their unavailable reason rather than being silently overwritten. | Governs `operations().preferred(Family.class)` on subsequent lookups; explicit `require(...)` calls and active runs are unaffected. |
| **Configured applications**<br>(`computer.apps`) | Table + detail editor for `computer-applications.json` ([computer-interaction.md](operations/computer-interaction.md)): unique non-empty `id`, independent non-empty owner-facing `name` (e.g. `My editor`), absolute existing regular `executable` picker, ordered literal `arguments` list, optional existing absolute `workingDirectory`. Malformed external rows display their error without deleting valid rows. | Re-read immediately on `computer.apps.discover` and `computer.apps.launch`—no core restart. |
| **Ranked referent choosers**<br>(`choose.ranked.lexical`, `choose.ranked.e5`) | Separate policies ([semantic-selection.md](operations/semantic-selection.md)): *Unconfigured (`null`)* toggle, or expected measure/profile label, finite `minimum` (`(0,1]` lexical, `[-1,1]` E5) and positive finite `lead` bounded by score span (`<= 1` lexical, `<= 2` E5). Never prefilled with fake calibrated cutoffs. | Loaded at core startup/restart; unconfigured policy keeps that ranked chooser unavailable while `choose.alias` remains usable. |
| **Multilingual E5 encoder**<br>(`encoder.e5`) | Enable checkbox, ONNX model directory picker, positive intra-op thread count (initial `2`); read-only verified artifact/tokenizer hash, profile ID and resource status ([semantic-selection.md](operations/semantic-selection.md)). | Startup/restart (loads lazily on first encode; scoring compatible prepared `DenseText` vectors does not load the encoder). |
| **Local text generator**<br>(`generator.local`) | One shared page linked from all five optional `*.qwen` Operations ([text-transformation.md](operations/text-transformation.md), [semantic-selection.md](operations/semantic-selection.md)): enable checkbox, `llama-server` executable & GGUF model pickers, loopback port, context size, CPU threads, completion token cap, startup/queue/request deadlines, and artifact status (no editable session secret). | Startup/restart (terminates prior owned server; starts lazily on first call; no auto-download or remote fallback). |
| **OCR & speech recognition**<br>(`recognition.ocr.tesseract`, `recognition.speech.vosk`) | OCR `traineddata` directory, ordered `(languageTag -> file)` table, pixel ceiling (`20,000,000` initial) and max concurrent calls (`1` initial); Vosk `(languageTag -> modelDirectory)` table and duration ceiling (`3600` s initial) ([recognition.md](operations/recognition.md)). | Startup/restart (effective per-call cap is `min(caller, configured)`). |
| **Classification thresholds**<br>(`classify.examples.nearest`, `classify.nb`) | Nearest-example finite `minimum` and `margin` in `[0,1]` (initial `0`); NB finite non-negative `minimumLogLead` (initial `0`)—labelled as decision thresholds, never calibrated probabilities ([learning-structural.md](operations/learning-structural.md)). | Startup/restart. |
| **Numerical & structural ceilings**<br>(`numerical.decimal`, `match.weighted`, `allocate.feasible.search`) | Positive decimal max precision & abs scale (`1024`/`1024`); weighted-match max vertices & edges (`512`/`16,384`); allocation max items, destinations, eligibility edges & max budgets (`256`/`128`/`32,768`, `1,000,000` nodes, `10,000` ms) ([learning-structural.md](operations/learning-structural.md)). | Startup/restart; calls exceeding ceilings fail cleanly rather than truncating inputs. |

**Drafts, external edits and core restart:** each page loads saved and active status from the core, edits a local draft (**Save** / **Revert**), maps core validation errors to fields/rows without losing edits, prompts before leaving a dirty page, and checks whether the saved file changed externally since load (**Reload** or explicit **Overwrite**, never silent merge). When any saved page reports `requiresRestart: true`, Configuration shows a nonmodal banner (**Saved changes require a core restart — [Restart core…]**) that runs the active-work-warned `core.shutdown` → lock release → launcher start → `hello` → refresh sequence.

### 5.2 Retained information

Data retained by Operations and Routines (owner-maintained alias/association files, JSONL `LabeledText` corpora, fitted `NbModel` files, prepared vector files, written indexes/notes, or optional per-language stopword lists for `text.summarize.extractive`) remains in the ordinary files and formats chosen by its producers and consumers—no universal entity store is invented:
- The **Retained information** section provides a `Path` selector (plus quick links from recent observed `Path` outputs) offering **Preview text** (opens `InvocationPane` for `files.read-text` with explicit charset and `maxBytes`), **Open in OS default application** (opens `computer.file.open` so text/JSON/JSONL/CSV files open in the owner's editor), and **Copy path**.
- Fitted or binary representations (`NbModel`, dense vectors) are inspected in `ValueViewers` and updated by explicitly running their producing Operation or Routine (e.g. `classify.nb.fit`).

### 5.3 Routine authoring (`RoutineEditor` + `ApiReferencePane`)

```text
Saved Routines               | Display name: [ Launch app by query ]    ID: routine-4 (read-only)
  Launch app by query  active| Contract: (o) Family [ ChooseText                           v ]
> Path summary         edited|           ( ) Standalone  In: [java.nio.file.Path] Out: [FileInfo]
  + New Routine              | ------------------------------------------------------------------
                             | // Read-only generated wrapper preview (expandable):
                             | protected ChoiceResult execute(SelectionRequest input) throws Exception {
                             |   return operations()
                             |       .require("choose.alias", ChooseText.class)
                             |       .call(input);
                             | }
                             | [Save] [Revert] [Apply] [Run active definition]       Ln 2, Col 10
                             | Status: Saved source differs from active callable definition
                             | Compiler diagnostics (0) | Callable API & Operations [Search: choose]
                             |                          |  ChooseText: SelectionRequest -> ChoiceResult
                             |                          |  choose.alias  [Copy require()] [Copy preferred()]
```

- **Saved Routines list:** displays all saved Routine declarations (including uncompiled or invalid drafts omitted from `operation.list`), showing display name (with `routineId` subtitle), contract summary and four-way state: *Active & current*, *Active (older than saved edits)*, *Saved (not loaded)*, or *Compilation/load failed*.
- **Declaration controls:** editable owner-facing `displayName` (metadata, not callable identity), read-only `routineId` (allocated by `routine.save` when `routineId` is omitted on first save), and radio toggle between **Implements family** (`ComboBox` of concrete `OperationCall` family subinterfaces from the shared callable API, automatically fixing `I` and `O` and displaying family semantics) and **Standalone** (searchable combo/text fields for reifiable Java `inputType` and `outputType`, showing fully qualified names and warning that changing a signature can break callers).
- **Method-body editor (`TextArea`) & text-fidelity rules (proof A):** monospaced `TextArea` (`wrapText = false`, undo/redo, clipboard, `Ctrl+S` shortcut, live 1-based caret line/column) framed by the read-only `protected <O> execute(<I> input) throws Exception {` header and `}` footer (with an optional expandable preview of the complete generated `Routine_<id>` wrapper class and imports). Newly typed text uses `LF`, and `routine.save` persists the submitted body verbatim. When loading an existing body from `routine.get`:
  1. Compare `textArea.getText()` with the verbatim `body` string returned by `routine.get`.
  2. If identical, open editable normally.
  3. If they differ **only** by `CRLF` / lone-`CR` normalization to `LF`, open editable with a visible notice (*Line endings will be saved as LF*) without modifying disk until **Save**.
  4. If other characters were dropped by `TextArea` (`NUL`, `BEL`, `FF`, etc.), open **read-only** with a banner stating the count of unsupported control characters and offering an explicit *Strip unsupported control characters to edit* button or *Open file path in external editor*.
- **Local `ApiReferencePane`:** built locally in the dashboard JVM from the packaged shared Java callable API module (listing every concrete family interface even when zero implementations are currently registered, every public request/result `record` with its component names and generic types, `enum` constants, `RuntimeBindings` / `OperationLookup` methods and generated wrapper imports) merged with live `operation.list` descriptors—providing one-click copyable `operations().require("id", Family.class)`, `operations().preferred(Family.class)` and `operations().require("id", In.class, Out.class)` expressions without any extra core RPC or compiler server.
- **Diagnostics, Save, Apply & Run (proofs B & C):**
  - **Save** invokes `routine.save` and updates the status banner from the returned `routineId` and active-definition status without claiming unapplied source is callable.
  - **Apply** invokes the core's supported activation mechanism: `routine.reload` for in-process child-`URLClassLoader` activation (proof C: ~70–90 ms single-method compile+load, leaving running calls on the old instance and preserving the prior active definition if the new edit fails to compile) or the active-work-warned core restart path if the core requires restart, then refreshes `routine.get`, `routine.list` and `operation.list`.
  - **Diagnostics:** compiler diagnostics whose position falls within the inserted body carry body-relative UTF-16 `[start, end)` and `position` offsets; clicking a diagnostic calls `textArea.selectRange(start, end)` (or `positionCaret(position)` when `start == end`, e.g. missing semicolon) while deriving displayed line and character column in the frontend from those UTF-16 offsets rather than `Diagnostic.getColumnNumber()`, which expands tabs to 8 spaces (proof B5). Wrapper, declaration and class-loading errors (such as an unclosed `{` landing after the body, proof B7–B8) display their origin badge (`wrapper` / `declaration` / `load`) without a fabricated body highlight. Offset navigation is enabled only while `textArea.getText()` equals the compiled saved body; once edited, diagnostics are badged *From last compile attempt*.
  - **Run active definition** opens `InvocationPane` for `routineId` (displaying a clear notice if the active definition predates unsaved or failed edits; unsaved editor text is never executed directly).

---

## 6. Representative end-to-end journeys against actual contracts

1. **Everyday computer assistance & file chaining:** Attach on startup → pin `computer.apps.launch` and `files.discover` to Home (`dashboard.json`). Run `computer.apps.discover` (`{}`), select an entry in `ApplicationCatalog` (preserving `(kind, identity)` across duplicate names) and **Launch** → `ResultView` reports `LaunchReceipt` dispatch (`startedPid` when `configured-executable`). Run `files.discover` (`{"root":"C:/Notes","maxDepth":2,"maxEntries":1000}`), select a `FileInfo` row → **Use… → `files.read-text`** (`charset: "UTF-8"`, `maxBytes: 1048576`) → inspect exact text → **Use… → `files.copy`** (`destination: "C:/Notes/backup.txt"`, `collision: "FAIL_IF_EXISTS"`), observing `reportEffect` on success or inline `FileAlreadyExistsException` failure without claiming a copy occurred. Running `computer.program.run` returning `EXITED` with `exitCode: 2` displays as a completed `ProgramResult` with `stdout`/`stderr` and `truncated` flags, distinct from a thrown call failure.
2. **Detached execution & correlated owner reply:** Invoke an installed Routine that calls `computer.apps.discover`, narrows candidates, calls `owner.choose` on ambiguity (which delegates to `owner.ask` with numbered options `1..n` and `0`), and calls `computer.apps.launch`. Close the dashboard window while `owner.ask` is waiting; core execution continues. Reopen the dashboard: `hello` + `execution.list` + `interaction.pending` surface the live execution and verbatim numbered prompt on Home and Activity. Start an independent `computer.system.observe` call and watch it complete while the Routine waits. Submit `"2"` (`interaction.reply`), observe acknowledgement, and open `ExecutionInspector` to verify the nested `owner.choose` → `owner.ask` return value and `computer.apps.launch` `LaunchReceipt`.
3. **Configuration, `Path` & family Routine authoring, and retained JSONL data:** In Configuration, add `{"id":"my-editor","name":"My editor","executable":"C:/Tools/App Dir/editor.exe","arguments":["--new-window"],"workingDirectory":"C:/Tools/App Dir"}` under **Configured applications** and verify immediate discovery without restart. Save `choose.ranked.lexical` (`minimum: 0.5`, `lead: 0.2`; confirm `lead: 1.5` is rejected as `> 1.0`), set `ChooseText` preference, and apply via warned core restart. In **Routines**, create a `ChooseText` Routine (`return operations().require("choose.alias", ChooseText.class).call(input);`) and a standalone `Path -> FileInfo` Routine (`files.properties`); omit `;`, save and apply to verify UTF-16 token highlight and non-activation, fix, apply, and invoke the `Path` Routine directly from Home's mapped `Path` picker. Open a retained `examples.jsonl` from **Retained information** via `computer.file.open`, edit a label externally, and verify `classify.examples.nearest` reflects the edit on its next call while a saved `NbModel` file changes only when `classify.nb.fit` is rerun.
4. **Playground — technique, composition & prepared-work evaluation:**
   - *Technique & composition:* enter `SelectionRequest` `query: "firefox"` with `a: "Mozilla Firefox"`, `b: "Firefox"`, `c: "Notes"`, `d: "Firefox"`. Run `rank.lexical` (Run A: `b, d, a, c` with Jaccard `1, 1, 0.5, 0`) and, when configured, `rank.e5` (Run B) on the preserved draft; `ComparisonView` collapses the shared input and places Jaccard and E5 cosine in separate measure-labelled columns alongside wall times. Run `choose.ranked.lexical` or a custom `ChooseText` Routine on the same draft: exact duplicate ties `b`/`d` return `Optional.empty()` (*No selection*), and `ExecutionInspector` shows actual nested calls without inventing unexecuted branches.
   - *Prepared vs immediate work:* run `classify.examples.nb` on a labeled corpus (Run A) versus `classify.nb.fit` (Run B1, preparation) + `classify.nb.fitted` (Run B2, consumption), comparing classification output while keeping preparation duration and consumption wait time distinct.
   - *Exact CRLF spans, quantitative/structural & nested OCR:* paste `Due: 2026-12-01.\r\nCost: EUR 50.` into `TextPart("note-1", ...)` (Escaped mode preserving `\r\n`), run `text.extract.regex` (`Due: ([0-9-]+)`, group `1`) and verify span `[5, 15)` highlights `2026-12-01` via the `CRLF` offset map; compare `text.summarize.extractive` vs `text.summarize.qwen` (`focus: "Cost"`, `en`, `maxChars: 80`). Run `estimate.mean` vs `estimate.median` on `["1","2","100"]`, `match.weighted` (`A,B` × `X,Y`, `totalWeight: 16`) and `allocate.feasible.search` (`FEASIBLE` vs `INFEASIBLE` vs `NODE_LIMIT`). Run a Routine chaining `documents.render-pdf-page` → `recognition.ocr.tesseract` (`PageImage.image()`) and verify zoomed word-box overlay alignment via `imageView.getBoundsInParent()` on the observed nested raster.

---

## 7. Modular frontend architecture and JavaFX threading

| Frontend module | Single responsibility | Dependencies |
|---|---|---|
| `CoreClient` & `SessionModel` | Descriptor read, loopback socket + `hello` handshake, request-ID correlation, advisory event coalescing, connection-generation tracking off the FX thread | Core TCP endpoint |
| `CatalogProjection` | Available Operation descriptors (`operation.list`) and family preferences; refreshed on attach, view entry, after config/Routine changes and on manual Refresh | `CoreClient` |
| `ExecutionProjection` | Paged `current`/`recorded` summaries (`execution.list`) and cached/open inspections (`execution.inspect`) keyed by `(sessionId, executionId)` | `CoreClient` |
| `QuestionProjection` | Live pending interactions (`interaction.pending`) and reply submission (`interaction.reply`) | `CoreClient` |
| `PinsStore` | Atomic read/write of local `dashboard.json` preferred `operationId` list | User app-data file |
| `JavaTypeFormMapper` & `PresentationCatalog` | Layer 1 Java-contract form/viewer builder + Layer 2 optional per-Operation/per-type enhancers | Shared Java callable API types |
| `CallableBrowser` & `InvocationPane` | Name/purpose/input-type discovery, family implementation selector, Form/Raw JSON toggle, `InputEditor`, Run controller and inline `ResultView` | Projections, `PresentationCatalog`, `PinsStore` |
| `ExecutionInspector` & `ComparisonView` | Virtualized `parentCallId` `TreeTableView`, per-call detail loader, fidelity badges and multi-run Playground comparison | `ExecutionProjection`, `PresentationCatalog` |
| `HomeView` & `ActivityView` | Welcome overview, paged cross-session execution history and inline owner-reply controls | Projections, `PinsStore` |
| `ConfigurationView`, `RoutineEditor`, `ApiReferencePane` | Preference & settings forms, retained-file actions, `TextArea` Routine editor, UTF-16 diagnostic selector and local Java callable API reference | `CoreClient`, `CatalogProjection`, shared Java callable API types |
| `LifecycleController` | Attach/launch state machine, active-work-warned `core.shutdown` and settings/Routine restart sequence | `CoreClient`, core launcher |

**Threading & responsiveness invariants:**
- Zero socket reads/writes, JSON parsing/serialization, `BigDecimal`/graph diffing or `Image` decoding on the JavaFX Application Thread.
- Every async response checks `(connectionGeneration, targetSelectionId)` before mutating UI properties; obsolete responses from prior sessions or deselected items are dropped.
- Advisory `execution.changed` and `interaction.requested` events enqueue dirty keys into a `ConcurrentLinkedQueue` drained via an `AtomicBoolean` gate onto `Platform.runLater` (coalescing bursts into minimal FX pulses, verified in proof F); if an event arrives while a query is in flight, one follow-up refresh is scheduled after completion.

---

## 8. Core exchanges and concrete IPC wire contracts

### 8.1 Accepted baseline exchanges ([APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md))

All messages use UTF-8 newline-delimited JSON envelopes (`request`, `response` with `ok:true|false`, `event`):
- `hello`: `{"protocolVersion":1,"secret":"<descriptor-secret>"}` → `{"sessionId":"s7","protocolVersion":1}`.
- `operation.invoke`: `{"operationId":"files.properties","arguments":{"input":"C:/Notes/index.txt"}}` → `{"executionId":"e12"}`.
- `interaction.pending`: `{}` → `{"interactions":[{"interactionId":"i3","sessionId":"s7","executionId":"e12","callId":"c4","operationId":"owner.ask","prompt":"...","answerType":"java.lang.String"}]}`.
- `interaction.reply`: `{"interactionId":"i3","answer":"2"}` → `{"accepted":true}` (or `ok:false` with `INVALID_REPLY` / `STALE_INTERACTION`).
- `execution.changed` / `interaction.requested` events: advisory refresh triggers carrying `{sessionId, executionId}` or `{sessionId, interactionId}`.

### 8.2 Concrete IPC payloads and owning-contract seams

Where [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md) names an exchange or capability without fixing exact field names, the dashboard targets the minimal JSON payloads below (proposed here for Stage 1 SDD / implementation reconciliation without modifying the owning files in this PR):

1. **Callable discovery (`operation.list`):** `{}` → `{"operations":[{"id":"rank.lexical","kind":"builtin"|"routine","name":"Rank text (lexical)","description":"...","inputType":"escoria.semantic.SelectionRequest","outputType":"escoria.semantic.RankResult","family":"escoria.semantic.RankText"|null,"directInputSupported":true}]}`. Standard explicit JSON converters (`NoInput`, `String`, primitives/wrappers, `BigDecimal`, `Path`, `URI`, `Charset`, `Instant`, `Duration`, `byte[]`, enums, `Optional`/primitive optionals, `List`, `Map` and public `record`s) apply uniformly to built-ins and standalone Routines.
2. **Execution listing & bounded inspection (`execution.list`, `execution.inspect`):**
   - `execution.list`: `{"scope":"current"|"recorded","limit":50,"cursor":null}` → `{"sessionId":"s7","items":[{"sessionId":"s7","executionId":"e12","operationId":"files.discover","startedAt":"...","endedAt":"...","elapsedNanos":4100000,"live":false,"state":"starting"|"running"|"waiting"|"completed"|"failed"|"noRecordedEnd","failure":null|{"type":"...","message":"..."}}],"nextCursor":null|"opaque"}`.
   - `execution.inspect`: `{"sessionId":"s7","executionId":"e12","cursor":null,"limit":200,"callId":null}` → `{"summary":{...},"totalRecordedCalls":612,"calls":[{"callId":"c1","parentCallId":null,"operationId":"...","startedAt":"...","endedAt":"...","elapsedNanos":4100000,"input":{"javaType":"...","fidelity":"complete"|"partial"|"textual"|"unavailable","deferred":false,"json":...,"text":null,"size":null,"omitted":null},"output":{...},"failure":null,"effects":[...],"logs":[...],"metadata":{}}],"nextCursor":"..."|null}`. Passing `"callId":"c42"` returns that single call's full retained record (`deferred:false`).
3. **Routine listing, source, diagnostics & reload (`routine.list`, `routine.get`, `routine.save`, `routine.reload`):**
   - `routine.list`: `{}` → `{"routines":[{"routineId":"routine-4","displayName":"Launch app by query","family":"escoria.semantic.ChooseText"|null,"inputType":"...","outputType":"...","callable":true,"matchesSaved":false,"hasDiagnostics":true}]}`.
   - `routine.get`: `{"routineId":"routine-4"}` → `{"routineId":"routine-4","displayName":"...","family":null|"...", "inputType":"...","outputType":"...","body":"...","callable":true,"matchesSaved":false,"diagnostics":[{"severity":"ERROR","origin":"body"|"wrapper"|"declaration"|"load","message":"...","start":9,"end":24,"position":9}]}` (`start`/`end`/`position` are UTF-16 offsets into `body` when `origin == "body"`, else `null`).
   - `routine.save`: `{"routineId":"routine-4"|null,"displayName":"...","family":null|"...","inputType":"...","outputType":"...","body":"..."}` → `{"routineId":"routine-4","callable":true,"matchesSaved":false,"diagnostics":[...]}`.
   - `routine.reload` (when in-process child-classloader reload is supported): `{"routineId":"routine-4"}` → `{"callable":true,"matchesSaved":true,"diagnostics":[]}`.
4. **Preferences & component settings (`preference.get`, `preference.set`, `config.get`, `config.save`):**
   - `preference.get`: `{}` → `{"preferences":{"escoria.semantic.ChooseText":"choose.alias"}}`; `preference.set`: `{"family":"escoria.semantic.ChooseText","operationId":"choose.ranked.lexical"|null}` → `{"updated":true}`.
   - `config.get`: `{"configId":"computer.apps"}` → `{"configId":"computer.apps","values":{...},"active":true,"requiresRestart":false,"problems":[]}`; `config.save`: `{"configId":"computer.apps","values":{...}}` → `{"saved":true,"active":true,"requiresRestart":false,"problems":[]}` (or validation `problems:[{field,message}]` with `saved:false`).
5. **Graceful core shutdown (`core.shutdown`):** `{}` → `{"shuttingDown":true,"sessionId":"s7"}` before endpoint closure, descriptor removal and `FileLock` release (matching the verified [PR #19 IPC proof](../../.agents/worker/technical-feasibility/core-ipc/REPORT.md)).

---

## 9. Verification

### 9.1 Executed Java 25 + OpenJFX 25 mechanism proofs

[`DashboardProofs.java`](../../.agents/orchestrator/dashboard-design/proofs/DashboardProofs.java) ([`evidence.txt`](../../.agents/orchestrator/dashboard-design/proofs/evidence.txt)) executed on Windows 10 (`10.0.19045` x64) with Temurin OpenJDK `25.0.5.1+2-LTS` and Gluon OpenJFX `25.0.5.1` SDK (`155946983c98…`), compiling cleanly (`javac --release 25 -Xlint:all`, 0 warnings) and passing **34 of 34 checks**:

| Proof group | Observed result | Design decision verified |
|---|---|---|
| **A (`A1`–`A2`)** | `TextArea` preserves `LF`, tabs, non-BMP pairs and `U+2028`/`U+0085` across `setText`/`replaceText`/`paste`, normalizes `CRLF` → `LF`, drops lone `CR`/`NUL`/`BEL`/`FF`, and indexes `selectRange`/`getLength` in UTF-16 code units | Routine editor open/save fidelity rules (§5.3) |
| **B (`B1`–`B8`)** | `Diagnostic` start/end offsets select exact offending tokens across `LF`, `CRLF`+tab+emoji and lone-`CR` bodies; `javac` columns expand tabs (`33` vs char `12`); unbalanced `{`/`}` land outside the body; early `execute` closure compiles under owner-trust model | Body-relative UTF-16 diagnostic offsets, frontend line/column derivation, and `wrapper` origin badge (§5.3) |
| **C (`C1`–`C5`)** | Fresh child `URLClassLoader` reload (`89 ms` cold, `66 ms` warm) lets a blocked in-flight call finish on `v1` while new lookups resolve `v2` and an invalid edit leaves `v2` active | Safe `routine.reload` consumption without disrupting running work (§5.3) |
| **D (`D1`–`D2`)** | Plain `TableView.sort()` mutates backing `ObservableList` order (`cab` → `abc`); `SortedList` wrapper keeps backing order `cab` while displaying `abc` | Ordered list editors wrap items in `SortedList` (§4.2) |
| **E (`E1`–`E7`)** | Overridden `paste()` intercepts `Ctrl+V` before `CR`/`NUL` loss; Unicode Control Pictures (`U+2400`+code, `U+2421`) and removed-`CR` offset tables keep `selectRange` exact; JSON-escaped mode round-trips `CRLF`, lone `CR`, `NUL`/`BEL`/`FF` and `\` losslessly | Authoritative `String` drafts/viewers and exact UTF-16 `TextSpan`/`Judgment` highlights (§4.3) |
| **F (`F1`–`F3`)** | Virtualized `TreeTableView` (`26 px` fixed cells) + `ConcurrentLinkedQueue`/`AtomicBoolean` drain coalesced `1,200` concurrent 4-thread updates into `2` FX batches (`~57–71 ms` total FX time) across `1,220` nodes while isolating `24` missing-parent calls cleanly | Off-FX event coalescing and unloaded/unbound-parent grouping in `ExecutionInspector` (§4.4, §7) |
| **G (`G1`–`G3`)** | `StackPane` `snapToPixel` shifts analytical centering by `0.50 px` on `500×700`, whereas `imageView.getBoundsInParent()` aligns OCR boxes within `< 1e-6 px` across letterboxing and `partial` previews; `TextFormatter<BigDecimal>.setText` normalizes `"12."` → `"12"`, whereas regex-filtered `TextFormatter<String>` preserves `"0.0050"`, `"12."` and 26-digit scale | `getBoundsInParent()` OCR overlay transform and plain-`String` regex decimal editor (§4.2) |

### 9.2 Required packaged Windows implementation checks

Verify on the packaged Windows Stage 1 build alongside [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md) and [READINESS.md](READINESS.md):
- Exercise Home preferred functionality (including unavailable pins), name/purpose and input-type discovery, **Use…** value chaining, and all end-to-end journeys in section 6 against real Operations and contract fixtures.
- Invoke every built-in contract shape and a standalone `Path`-input Routine from both Form and Raw JSON modes (`documents.text` `PDF` sending `charset: null`, `computer.program.run` empty args and `null` vs `""` `stdin`, 26-digit decimals, duplicate candidate labels, `CRLF`/lone-`CR`/control-character strings, and `directInputSupported: false` Routines).
- Inspect a >500-call Routine and sizeable retained values across `nextCursor` paging and `callId` detail fetches; verify exact string copy, reuse and UTF-16 span highlights on `CRLF` and supplementary-character sources; verify zoomed OCR box overlay on full and `partial` observed rasters.
- Verify settings validation/save (`computer.apps` `id` + `name` round trip, chooser `lead` > score-span rejection, external-edit conflict prompt, active-work warning before restart), Routine save/diagnostic/reload/restart flows, detached `owner.ask` correlation across close/reopen, native Windows file/directory choosers, keyboard navigation and repeated Routine reload classloader memory behavior.

## 10. Stage 1 capability coverage

| Stage 1 requirement | Dashboard path |
|---|---|
| Welcome screen with preferred functionality, app status, activity, outcomes, failures & pending interactions | `HomeView` (`PinsStore`, connection/count summary, inline `Pending input`, `Ongoing work`, `Recent outcomes`) (§3.1) |
| Reach functionality by meaningful name and applicable inputs/context | `CallableBrowser` & Home search/input-type filter, `PresentationCatalog` names, contextual **Use…** handoff (§3.1, §4.2) |
| Compatible implementation selection & saved preferences | Per-run selector in `InvocationPane`; persistent family preferences in `ConfigurationView` (§4.1, §5.1) |
| Editable configuration & retained information according to nature | Typed `config.*` forms, `preference.*` selector, and OS-editor / `files.read-text` retained-file actions (§5.1–§5.2) |
| Java `Routine` authoring, accessible API info, diagnostics, activation & direct/nested calls | `RoutineEditor` (`TextArea`), local `ApiReferencePane`, UTF-16 diagnostic selector, `routine.list`/`get`/`save`/`reload` (or restart), `InvocationPane` (§5.3) |
| Direct and nested execution inspection, measurements & reported effects | `ResultView`, `ExecutionInspector` (`parentCallId` `TreeTableView`, `nextCursor`, `callId`), `ValueViewers` (§4.2–§4.4) |
| Playground comparisons across technique, composition & prepared work | `PlaygroundView` tray and `ComparisonView` (§4.5, §6) |
| Detached execution, reconnect, correlated owner replies & deliberate stop/restart | Detach-on-close shell, `ActivityView`, inline `interaction.reply`, `LifecycleController` (§3.2–§3.4) |
