# Stage 1 dashboard functional design

**Status: integrated design reconciled for engineer acceptance** ([Plan #51](https://github.com/DidacLL/escorIA/pull/51)). It realizes the Stage 1 dashboard required by [STAGE-1.md](../../STAGE-1.md) on the contracts in [CALLABLES-TECHNICAL.md](CALLABLES-TECHNICAL.md) and [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md), with the accepted [Operation designs](operations/README.md) supplying values. Visual refinement and the companion belong to Stage 2.

Shared IPC and callable refinements required by this design ([section 5](#5-core-exchanges)) are reconciled with their owning technical documents on this Plan branch; they take effect together upon engineer acceptance of the Plan.

## 1. Purpose and principles

The dashboard is one JavaFX window through which the owner uses everyday functionality, configures the application and its Routines, and experiments. It is a client of the resident core. It never executes Operations, compiles Java, reads core-owned settings or Routine files, or keeps execution truth.

- **One invocation path.** Everyday use and the Playground use the same callable browser, input editor, invocation controller, result viewer and execution inspector. A Playground is those components plus a comparison tray.
- **The core is the only authority** for callables, executions, pending questions, settings and Routine source. The dashboard holds a disposable presentation cache and drafts.
- **Report, do not infer.** Show returned values, recorded failures, reported effects and measured durations as supplied. No progress percentages, quality scores, winners, inferred side effects or silent substitution of another implementation.
- **Closing the window never cancels work.** Nothing is retried or resent automatically.
- **Straightforward JavaFX.** Standard controls only; no WebView, charting library or code-editor dependency.

## 2. Integrated decisions

These resolve choices on which the three design contributions differed, or which they left to integration.

| # | Question | Decision | Basis |
|---|---|---|---|
| D1 | Destinations | **Home, Activity, Configuration, Playground**, plus an always-visible connection status and Questions indicator. Callable invocation opens as a detail pane in whichever destination the owner is in. | All contributions agree; each destination serves a distinct owner task. |
| D2 | Callable identity | Invocation always names one **registered callable** (`operationId`). Families (Java interfaces) group compatible callables for choice and preference, but are not invoked. The optional `implementation` parameter of `operation.invoke` is unused by the dashboard. | CALLABLES-TECHNICAL: only registrations are invocable. Removes an ambiguity between the invocation and application designs. |
| D3 | Names, shapes and metadata | The core supplies each descriptor's owner-facing `name`, `description`, family, direct-input **shape**, availability and settings link (section 5.2). Frontend mappings only select specialized editors and renderers by ID or type; they never hold field names or enum spellings. | Single source of truth with the direct converter; avoids drift. Resolves the descriptor question left open by all three designs. |
| D4 | How a saved Routine edit takes effect | **`routine.apply`: in-core reload with a fresh class loader.** A failed edit leaves the previous definition active and visible as such. **Core restart is reserved for startup-loaded settings.** | The contributions proposed restart, which ends running work and pending questions. Executed proof P3 (section 14) shows reload is cheap and safe for in-flight calls; CALLABLES-TECHNICAL allows either strategy. |
| D5 | Stopping the core | **`core.shutdown`**: acknowledge, then ordinary clean exit. Same name and behaviour as the process design's proven proof. | [PR #19 core proof](../../.agents/worker/technical-feasibility/core-ipc/REPORT.md) verified acknowledgement before close, descriptor removal and lock release on Windows. |
| D6 | Historical addressing and call reachability | An execution is identified by **(`sessionId`, `executionId`)** everywhere. `execution.list` pages through current and recorded work; `execution.inspect` pages through retained call records and resolves individual calls by `callId` when values are deferred from a batch page. | Execution IDs restart per session; Stage 1 requires all retained nested calls and values to remain reachable without unbounded payloads. |
| D7 | Pinned actions | The Home list is an ordered list of Operation IDs in a dashboard-local file. It is not an Operation, an implementation preference or a saved call. | Presentation preference only; no IPC or store. |
| D8 | Implementation preference | A **settings page** (`preferences`) that the core applies to subsequent `preferred(...)` resolutions immediately. A one-off choice in an invocation pane never changes it. | Keeps one preference concept, owned by the core. |
| D9 | Text fidelity and diagnostics | JavaFX `TextInputControl` strips CR and control characters (proof P1). The Routine editor intentionally submits LF text and uses **body-relative UTF-16 offsets** for diagnostics (proof P2). Operation string inputs, viewers, reuse, copy and UTF-16 span highlights keep the **authoritative `String`** in the model, intercept lossy pastes into an escaped mode, and map offsets onto lossless display or escaped views (proof P5). | Preserves exact Operation strings and span offsets while keeping standard JavaFX controls (sections 7.1, 7.3, 11). |
| D10 | Table order | Tables that edit an ordered collection are displayed through a `SortedList` or are not sortable. | Proof P4: a default `TableView` sort reorders its backing list. |
| D11 | Concurrent edits | Settings pages and Routines carry a **revision**; saving sends the revision it was loaded from and a mismatch is reported, never merged. | Several frontends may be attached. |
| D12 | Direct input shapes, nullability and raw JSON | Descriptors distinguish **nullable** values (`null` sent) from **optional** fields (key omitted), support all standard direct-convertible reifiable types (`Path`, `URI`, `Charset`, `BigDecimal`, `Instant`, `Duration`, `byte[]`, enums, optionals and records of these) on standalone Routines as well as built-ins, and pair every mapped form with a lossless **Raw JSON** mode. | Covers nullable Operation inputs (`documents.text` `charset:null`, `ProgramRequest`) and ordinary `Path`-input Routines without arbitrary class instantiation. |

## 3. Application shell

```text
+-----------------------------------------------------------------------------------+
| escorIA   Home  Activity  Configuration  Playground     Core: Connected v  Questions (1) |
+-----------------------------------------------------------------------------------+
| working area: list/browser on one side, detail pane on the other (SplitPane)      |
+-----------------------------------------------------------------------------------+
```

- **Core status** (always visible): Connecting, Starting core, Connected, Disconnected, Core stopped. Its menu offers Retry/Reconnect, and **Stop core** when connected.
- **Questions (n)** (always visible): opens the shared question pane (section 7.4).
- **Working area:** each destination is a master/detail view. The destination keeps its own state (selection, filters, drafts) while the owner visits others. Opening a callable, execution, question, settings page or Routine from anywhere opens its detail pane in the current destination, passing only a stable identity.
- A completion never moves the owner out of the current destination.
- **Closing the window** detaches only. If there are unsaved settings or Routine drafts, ask Save, Discard or Cancel first. While work is active Home states: "Work continues if you close this window."

## 4. Frontend structure

Components own one responsibility and communicate through stable identities and the shared projections below.

| Component | Responsibility | Depends on |
|---|---|---|
| `CoreClient` | Attach, handshake, request/response correlation, events, reconnect. All I/O and JSON on non-FX threads. | Descriptor file, TCP |
| `Session` model | Connection state, `sessionId`, connection generation | `CoreClient` |
| `CatalogProjection` | Descriptors from `operation.list`; refresh on attach, on `catalog.changed`, on view entry and on demand | `CoreClient` |
| `ExecutionProjection` | Current and recorded summaries, selected inspection records, refresh/coalescing | `CoreClient` |
| `QuestionProjection` | Pending interactions from `interaction.pending` | `CoreClient` |
| `Pins` | Home pinned-action list and its file | Local file |
| `CallableBrowser` | Search, filters, family grouping, selection | `CatalogProjection`, `Pins` |
| `InvocationPane` | Implementation choice, input editor, Run, request errors, returned execution reference | `CatalogProjection`, `CoreClient` |
| `InputEditor` + field controls | Draft of the direct input representation, local validation, explicit prefill | Descriptor `inputShape` |
| `ResultView` + `ValueViewers` | Concise outcome and per-value viewers with fidelity labels | Recorded values |
| `ExecutionInspector` | Call tree, selected call input/result/failure/effects/logs | `ExecutionProjection`, `ValueViewers` |
| `ActivityView`, `HomeView` | Summary rows and filters; the same row and question components | Projections |
| `QuestionPane` | Display and answer one pending interaction | `QuestionProjection` |
| `PlaygroundView` | Browser, invocation, inspector and comparison tray | All of the above |
| `ComparisonView` | Align fields and timings of selected runs | `ExecutionProjection` |
| `SettingsController` + page forms | Drafts, save, revert, status for one page; one small concrete form per page | `CoreClient` |
| `RoutineEditor` | Declaration and body drafts, diagnostics navigation, apply | `CoreClient`, `CatalogProjection` |
| `ApiReferencePane` | Searchable callable API reference beside the editor | `api.reference`, `CatalogProjection` |
| `LifecycleController` | Launch, attach, stop and restart sequences | `CoreClient`, launcher |

**Threading.** Requests and JSON decoding run off the JavaFX thread; results are applied with `Platform.runLater`. Each response is tagged with the connection generation and, for detail views, the selection it was requested for; stale responses are discarded. Events only mark projections dirty. A refresh in flight absorbs further events and, if any arrived, runs once more. After reconnect everything current is re-queried; remembered events are never replayed. Lists are virtualized (`TableView`/`ListView`/`TreeView`) and requested in bounded pages.

## 5. Core exchanges

All requests use the newline-delimited JSON envelopes in [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md). `error` may carry an optional `details` array of `{path, message}`. Stable error codes the dashboard distinguishes: `INVALID_INPUT`, `UNKNOWN_OPERATION`, `UNKNOWN_EXECUTION`, `UNKNOWN_CALL`, `STALE_INTERACTION`, `INVALID_REPLY`, `STALE_REVISION`, `UNKNOWN_ROUTINE`, `UNKNOWN_SETTINGS_PAGE`, `INCOMPATIBLE`. Any other code is shown with its message.

### 5.1 Summary

| Method | Role in contract | Purpose |
|---|---|---|
| `hello` | baseline | Authorize connection; returns `sessionId` |
| `operation.list` | baseline, descriptor specified here | Available callables |
| `operation.invoke` | baseline | Start an execution; returns `executionId` |
| `execution.list`, `execution.inspect` | baseline, paging and call lookup specified here | Current and recorded work; retained call records |
| `interaction.pending`, `interaction.reply` | baseline | Owner questions |
| `routine.get`, `routine.save` | baseline, fields specified here | Routine source and active-definition status |
| `routine.list` | reconciled addition | Saved Routines including unloaded or invalid |
| `routine.apply` | reconciled addition | Compile and load a saved Routine |
| `settings.list`, `settings.get`, `settings.save` | reconciled addition | Typed application settings pages |
| `api.reference` | reconciled addition | Callable API types and imports for the editor |
| `core.shutdown` | reconciled addition | Clean stop requested by the owner |
| `execution.changed`, `interaction.requested` events | baseline | Advisory refresh prompts |
| `catalog.changed` event | reconciled addition | Callables or preferences changed (data `{reason}`) |

### 5.2 Callable descriptors (`operation.list`)

```json
{"operations":[{
  "id":"rank.lexical",
  "name":"Rank text (lexical)",
  "description":"Order candidates by lexical similarity to a query.",
  "kind":"builtin",
  "inputType":"escoria.semantic.SelectionRequest",
  "outputType":"escoria.semantic.RankResult",
  "inputShape":{"kind":"record","fields":[ ... ]},
  "family":{"id":"escoria.semantic.RankText","name":"Rank text"},
  "preferred":false,
  "settingsPage":null,
  "routine":null
}]}
```

- `kind` is `builtin` or `routine`. A Routine descriptor has `routine:{routineId, revision}` (the loaded revision) and is listed only while loaded. Unavailable optional implementations (a disabled encoder, missing model) are **not** listed; their reason is on their settings page.
- `family` is null for a standalone callable. A parameterized family appears only through its concrete subinterface (for example `CompareText`).
- `preferred` is true when the saved preference for that family names this callable.
- `settingsPage` is a page key from `settings.list`, when settings affect the callable.
- `name` and `description` come from the registration (built-in) or the saved Routine declaration; if absent the UI shows the ID.
- `inputShape` describes the direct input representation the registration converts, using this closed vocabulary:

| `kind` | Extra fields | Editor |
|---|---|---|
| `none` | | Run only; sends `{}` |
| `string` | `role`: `text`, `path`, `directory`, `uri`, `charset`, `instant`, `duration`; `multiline`; `maxLength` | Exact-string text field or area (with escaped mode for CR/control chars), plus file/directory chooser for `path`/`directory` |
| `integer` | `min`, `max`, `unit` | Integer field (long range) |
| `decimal` | `min`, `max`, `unit` | Decimal-string field |
| `number` | `min`, `max`, `unit` | Finite floating-point field |
| `boolean` | | CheckBox |
| `enum` | `values` | ComboBox |
| `record` | `fields:[{name, shape, nullable, optional, help}]` | Form |
| `list` | `item` | Row editor |
| `map` | `value` | String-key/value row editor |
| `base64` | `maxBytes` | Paste Base64 or choose a small file |
| `json` | `reason` | Raw JSON editor only |
| `unsupported` | `reason` | Not directly invocable; the reason is shown |

Every shape may carry `help` and `nullable` (boolean, default `false`). Nullability and omittability are distinct:
- `nullable:true` means JSON `null` is a valid value for that shape or record field (the editor provides an explicit **Null** state that disables the value control and emits `null`, covering required-nullable fields such as `documents.text` `charset:null` on PDF/DOCX, `SourceRef.pageNumber`, and `Optional`/`OptionalInt`/`OptionalLong`/`OptionalDouble` components such as `ProgramRequest.workingDirectory` and `stdin`, where `null` means absent while `""` is an empty string).
- `optional:true` on a record field means the JSON property itself may be omitted (**Not supplied** omits the key).
- Null, omitted key, zero, empty string and empty collection retain their distinct meanings and are never normalized into one another.

A standalone Routine's `inputShape` is derived mechanically from its declared Java input type using the core's standard direct converters: `NoInput` (`none`), `String`, `java.nio.file.Path` (`role:"path"`, absolute local path string), `java.net.URI` (`role:"uri"`), `java.nio.charset.Charset` (`role:"charset"`), booleans, `int`/`long` and wrappers (`integer`), `double`/`Double` (`number`), `java.math.BigDecimal` (`decimal`), `java.time.Instant` and `Duration` (`role:"instant"`/`"duration"`, ISO-8601), `byte[]` (`base64`), `Enum` types (`enum`), `Optional`/`OptionalInt`/`OptionalLong`/`OptionalDouble` (inner shape with `nullable:true`), `List<T>` and `Map<String,V>` of supported component types, and public Java `record` types composed of these. Thus an ordinary Routine taking `Path` (for example calling `files.properties`) or a domain record is directly invocable with the same controls as a built-in. Any other Java input type (such as `BufferedImage` or an arbitrary class) produces `unsupported` with its reason while remaining callable in-process by other Routines; no class is ever instantiated from a type name in JSON.

### 5.3 Execution listing and inspection

`execution.list` params: `{"scope":"current"|"recorded", "limit":50, "cursor":null, "match":null, "failedOnly":false}`. `limit` is at most 200. `match` is a case-insensitive substring of operation ID or name. `failedOnly` selects recorded root-call failures. Results are newest first with an opaque `nextCursor`:

```json
{"sessionId":"s7","items":[{
  "sessionId":"s7","executionId":"e12","operationId":"computer.file.open",
  "startedAt":"2026-11-29T00:05:11Z","endedAt":"2026-11-29T00:05:11Z","elapsedNanos":4100000,
  "live":false,
  "state":"returned",
  "pendingInteractions":0,
  "outcome":{"kind":"returned","summary":"Dispatch reported: C:/Notes/a.pdf"}
}],"nextCursor":null}
```

`state` is one of `starting`, `running`, `waiting`, `returned`, `failed`, `noRecordedEnd`. `live` is true only for executions of the current session. `outcome.kind` is `returned` or `failed`; a failure carries `{type, message}`; `summary` is an optional concise rendering supplied by the callable and is omitted when it would require loading a large value. Summaries are derived from live execution state, root-call observations and pending interactions, never from frontend state.

`execution.inspect` supports both **bounded call-tree paging** and **single-call detail retrieval** so every retained call and value remains reachable regardless of call count or batch response size:

- **Paged call listing:** `{"sessionId":"s7","executionId":"e12","cursor":null,"callLimit":200}` (`callLimit` up to 500). Returns:

```json
{"summary":{ ...as above... },
 "totalRecordedCalls":612,
 "calls":[{
   "callId":"c1","parentCallId":null,"operationId":"computer.file.open",
   "routineRevision":null,
   "startedAt":"...","endedAt":"...","elapsedNanos":4100000,
   "input":{"javaType":"java.nio.file.Path","fidelity":"complete","json":"C:/Notes/a.pdf"},
   "output":{"javaType":"escoria.computer.DispatchReceipt","fidelity":"complete","json":{ ... }},
   "failure":null,
   "effects":["Requested the registered handler for C:/Notes/a.pdf"],
   "logs":[],
   "metadata":{}
 }],
 "nextCallCursor":"..."}
```

- **Single-call detail:** `{"sessionId":"s7","executionId":"e12","callId":"c42"}`. Returns `{summary, totalRecordedCalls, calls:[<full retained record for c42>], nextCallCursor:null}`, or `UNKNOWN_CALL` if `c42` is not in that execution.
- A call that has not ended omits `endedAt`, `elapsedNanos`, `output` and `failure`. A call that returned null has `output` present with `json:null`. A thrown failure is `failure:{type, message, detail}`.
- `routineRevision` is the saved revision a Routine call executed, so that runs before and after an edit can be told apart.
- `metadata` holds implementation facts the callable chose to report (profile, model revision, settings identity). Missing metadata is shown as not recorded.
- A recorded value is `{javaType, fidelity, deferred?, json?, text?, size?, omitted?}`. `fidelity` reflects what the core **retained at recording time**: `complete` (the exact JSON-compatible representation), `partial` (a bounded prefix, thumbnail or subset recorded within the core's per-value log limit, with `size` giving the true count, length or dimensions and `omitted` the reason), `textual` (an explicit text rendering of a non-JSON value) or `unavailable`.
- In a multi-call page (`callId` omitted), every returned call entry always carries its identity, parent, timing, failure, effects, logs and metadata, and includes `input`/`output` inline while within the per-response byte budget; if a retained `input` or `output` is omitted from that batch page to stay within the response budget, it is returned with `deferred:true` (retaining `javaType`, `fidelity` and `size`) and fetched automatically via the single-call `callId` query when selected. The single-call response budget is at least one call's maximum recorded representation, so `deferred` is never true on a `callId` lookup, and `nextCallCursor` walks all remaining retained calls.
- Per-value recording caps and per-response byte budgets are core implementation constants verified on Windows; the dashboard relies only on `fidelity`, `deferred`, `size`, `totalRecordedCalls` and `nextCallCursor`.
- Resolution: a live session is read from memory plus its log; a previous session is read from retained logs only. A pair that cannot be found returns `UNKNOWN_EXECUTION`.

### 5.4 Questions

`interaction.pending` returns `{"interactions":[{"interactionId","sessionId","executionId","callId","operationId","prompt","answerType"}]}`; the first three IDs are those the accepted design specifies, the remaining fields are the presentation data it allows. `interaction.reply` takes `{interactionId, answer}`; Stage 1 `answerType` is `String`, so `answer` is a JSON string and the empty string is valid.

### 5.5 Routines

- `routine.list` → `{"routines":[{routineId, displayName, signature, savedRevision, state, diagnosticSummary}]}`; `state` is `current`, `older`, `notLoaded` or `invalid` (below).
- `routine.get {routineId}` → `{routineId, displayName, description, signature, body, savedRevision, definition:{state, loadedRevision}, diagnostics:{revision, items:[...]}|null}`.
- `signature` is `{"family":"<familyId>"}` or `{"input":"<Java type>","output":"<Java type>"}` using fully qualified names of reifiable classes.
- `routine.save {routineId?, displayName, description, signature, body, baseRevision?}` → `{routineId, savedRevision, definition:{state, loadedRevision}}`. It omits `routineId` for a new Routine. It persists exactly the submitted body and does not compile, returning the resulting active-definition status immediately (for example `older` when an earlier revision remains active, or `notLoaded` when none is loaded). A `baseRevision` that differs from the saved revision returns `STALE_REVISION`.
- `routine.apply {routineId, revision}` → `{definition:{state, loadedRevision}, diagnostics:{revision, items}}`. The core compiles that saved revision, and only on success loads it through a new child class loader and replaces the registered definition atomically, then emits `catalog.changed`. On failure the registry is untouched. Calls already running keep the instance they resolved; later lookups by ID get the new definition.
- Definition `state`: `current` (loaded and matches the saved revision), `older` (an earlier revision is still loaded; the saved one failed or has not been applied), `notLoaded` (no definition; never applied since this core started and not compiled at startup), `invalid` (the last attempt failed and nothing is loaded). At core start every saved Routine is compiled independently; one failure never blocks the others.
- A diagnostic item is `{severity, origin, message, start, end, position}` where `origin` is `body`, `declaration`, `wrapper` or `load`. `start`, `end` and `position` are UTF-16 offsets **into the saved body** and are present only for `origin:"body"`. The core computes them from the exact inserted body range, and an item whose position lies outside that range has origin `wrapper` and no offsets. `diagnostics.revision` identifies the attempted revision.

### 5.6 Settings

- `settings.list` → `{"pages":[{pageKey, title, appliesTo:[operationIds], appliesOn:"immediate"|"restart"}]}`.
- `settings.get {pageKey}` → `{pageKey, revision, values, effective, status, problems:[{path,message}], resources:[{name,state,detail}]}`. `values` are the saved values. `effective` are the values in use by the running core, or null if they are not loaded. `status` is `effective`, `pendingRestart` or `unavailable`. `resources` reports artifacts (model files, executables) as `present`, `missing` or `incompatible`.
- `settings.save {pageKey, baseRevision, values}` → `{revision, status, problems}`. The page handler owning the file validates and replaces it atomically. Invalid values return `problems` and save nothing; `STALE_REVISION` reports an intervening change.
- Pages and their values are those established by the Operation designs. The dashboard has one small concrete form per page. There is no generic schema interpreter, no path argument and no access to credentials.

### 5.7 Core stop

`core.shutdown` takes no parameters and returns `{shuttingDown:true, sessionId}` before the endpoint closes. If the response is lost, the dashboard re-checks attachment and the instance lock instead of assuming either outcome. No PID or force-kill is ever used.

### 5.8 Callable API reference (`api.reference`)

`api.reference` takes `{}` and returns the read-only authoring catalogue for the Routine editor:

```json
{"generatedImports":["java.nio.file.Path","java.util.*"],
 "families":[{
   "id":"escoria.semantic.ChooseText",
   "name":"Choose text",
   "summary":"Select one candidate matching a referent query, or empty when unresolved.",
   "inputType":"escoria.semantic.SelectionRequest",
   "outputType":"escoria.semantic.ChoiceResult"
 }],
 "types":[{
   "name":"escoria.semantic.SelectionRequest",
   "kind":"record",
   "components":[
     {"name":"query","type":"java.lang.String"},
     {"name":"candidates","type":"java.util.List<escoria.semantic.Candidate>"}
   ],
   "enumConstants":null
 }],
 "utilities":[{
   "name":"java.nio.file.Files",
   "summary":"Standard NIO file operations available on the Routine classpath."
 }]}
```

`families` includes every packaged concrete family interface even when no implementation is currently active; `types` covers the public callable API records, enums (`kind:"enum"`, `enumConstants:[...]`) and value types exposed to Routine code; `generatedImports` lists the exact imports emitted by the core's Routine wrapper generator; `utilities` lists deliberately exposed shared helpers/JDK entry points. It is built from the packaged callable API metadata rather than arbitrary classpath scanning.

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

- **Search** filters descriptors locally, case-insensitively, on name, description, ID, family name and input/output type names. Matching callables appear even when not pinned. An empty search browses all. Loading, no-match and query-failure states are explicit. Search is a filter, not an instruction parser.
- **Pins** reference stable Operation IDs (built-ins and installed Routines). First use shows an empty section with a link to the browser; nothing is pre-pinned. A pin whose callable is no longer listed stays visible as *unavailable* with Remove and, for a Routine, Open in Configuration; no similarly named replacement is run. The list lives in `dashboard.json` under the per-user application-data directory next to the descriptor, `{"version":1,"pinned":["computer.file.open", ...]}`, written by atomic replacement, re-read on start and when the editor opens, and applied to the latest contents. If saving fails the error is shown and the last saved list kept.
- Selecting a pin or search result opens the `InvocationPane` as the detail pane. Closing it is navigation, not cancellation.
- **Needs an answer, Ongoing work, Recent outcomes** use the same row and question components as Activity. Home shows the five newest recorded outcomes, a count with a path to the full list if many calls are active, and nothing that triggers polling or a system Operation.
- Home has no CPU/GPU charts. The owner may run the system-observation Operation like any other.

## 7. Invocation, results and questions

### 7.1 Callable browser and invocation pane

The `CallableBrowser` lists callables with name, description and the kinds of material accepted and produced; it filters by text, built-in or Routine, and applicable input kind. A family with several registrations shows the family once with its implementations as choices. Selecting a callable opens the `InvocationPane`:

```text
[Name]   [Implementation: preferred v]  [Form | Raw JSON]   Details (ID, Java types, family)
[ input fields generated from inputShape, or exact JSON ]   [Run <effect label>]
[ result / status ]                                         [Inspect execution]
```

- **Implementation choice** (D2). With one eligible registration it is used; with a saved preference the preferred one is selected; with several and no preference Run is disabled until the owner chooses. A choice made here is for this run only. Optional implementations that are not registered are not shown.
- **Form and Raw JSON modes** (D12). Every directly invocable callable (`inputShape.kind` other than `unsupported`) offers both the mapped **Form** and **Raw JSON** (`kind:"json"` starts in Raw JSON). Switching Form → Raw JSON serializes the current draft losslessly; switching Raw JSON → Form populates the mapped controls when the JSON conforms to `inputShape` (engaging escaped string mode when needed) or explains why it cannot and stays in Raw JSON. Running from Raw JSON submits the parsed JSON value directly as `arguments.input`.
- **Exact string controls** (D9). String fields keep an authoritative `String` in the draft model rather than trusting `TextInputControl.getText()` unconditionally. An overridden `paste()` (proof P5) detects `CR` or control characters (`< 0x20` other than `LF`/`TAB`, or `DEL`) before JavaFX strips them and switches that field to **Escaped mode** (`\\`, `\r`, `\uXXXX`, plus `\n`/`\t` in single-line fields) with a visible badge (*Preserves CRLF / control characters*) and an explicit *Normalize to LF* action if LF is wanted; the owner can also toggle Escaped mode manually. Prefill and **Use input** write the authoritative string directly (engaging Escaped mode automatically when it contains `CR` or stripped control characters).
- **Run label** names the effect where one exists (Move file, Replace file, Run program). There is no approval gate on any call.
- **Draft.** The editor holds a draft of the direct input representation, kept per callable and preserved across implementation switches within the same shape, across execution events and while navigating. Switching to a different input contract asks before discarding edited fields. Choosing a past execution never overwrites a draft; **Use input** and **Run again** are explicit.
- **Prefill** from a file chosen elsewhere, a returned path or a selected row is shown in the target field and requires an explicit Run.
- **Validation.** Local checks cover required fields, shape, null/optional states and known ranges and never clamp or round. The core is authoritative.

### 7.2 Running

1. Capture the selected callable and draft; disable duplicate submission of that request only. Keep the draft.
2. Send `operation.invoke {operationId, arguments:{input}}`. Example: `{"operationId":"files.properties","arguments":{"input":"C:/Notes/index.txt"}}`.
3. A request error (`INVALID_INPUT`, `UNKNOWN_OPERATION`, unsupported shape) stays beside the form with the core's message and field details; no execution is shown and the draft is preserved.
4. On success open the returned `(sessionId, executionId)` in the result area and refresh it; show running or waiting state as known, with elapsed time only as supplied. The execution also appears in Home and Activity.
5. A lost connection before the response means the outcome is **unknown**: reconnect, review current and recorded work, and let the owner decide. Never resend automatically.
6. Closing the pane or window does not cancel work. No cancel, pause or retry exists unless a later contract provides it.

A live input (file, clipboard, screen) may change before a repeat; the pane says so rather than promise identical material.

### 7.3 Results and inspection

`ResultView` shows the concise outcome and links to the `ExecutionInspector`, which every entry point (a result, Activity row, question, comparison tray) opens with the same identity.

- **Summary:** callable, `(sessionId, executionId)`, start/end or elapsed, state, `totalRecordedCalls` vs loaded call count, pending-question link. A previous-session record is labelled as such. An unfinished historical record is *No recorded end*, never running or failed.
- **Call tree:** calls grouped by `parentCallId`, with operation, duration and outcome; repeated and independent branches stay distinct; a parent in an unloaded page is marked *parent not yet loaded* and a genuinely absent parent is shown as missing. When `nextCallCursor` is non-null, the tree footer shows *Loaded K of N calls — Load more* so every retained nested call remains reachable without an unbounded response. Durations are inclusive and may overlap, so they are never summed.
- **Selected call:** input at entry, result at exit or thrown failure, reported effects (including partial work before a failure), deliberately emitted logs, metadata. If the selected call's `input` or `output` has `deferred:true` from the batch page, the inspector immediately fetches that call via `execution.inspect {sessionId, executionId, callId}` and renders its full retained observation. An absent optional result, false judgment, empty recognition text or budget status can be a successful call; absence is not styled as failure. A failure that a Routine caught does not make the root a failure.
- **Fidelity labels** (section 5.3) are persistent in structured and raw views, and stay distinct from unloaded call pages (`nextCallCursor`) and deferred per-call fetches (`deferred:true`): `partial` means bounded when recorded by the core and cannot be expanded further. Truncation flags that are part of a callable's contract (captured program output) are shown separately from record-level `partial`.
- **Exact text, copy and UTF-16 highlights** (D9). Read-only text viewers hold the authoritative recorded `String` in memory: **Copy exact text** places that exact string on the clipboard, and **Raw escaped / JSON** view shows exact escapes with lossless decimals and longs. In formatted text display inside a JavaFX `TextArea`, `CRLF` pairs omit the `\r` while recording an exact-to-display offset map, and lone `\r` or control characters (`< 0x20` except `LF`/`TAB`, plus `DEL`) render as 1-char Unicode Control Pictures (`U+2400`+code, `U+2421` for `DEL`) with a visible notice (*Contains CRLF / control characters*, proof P5). UTF-16 `TextSpan` and `Judgment` match ranges are validated against the authoritative recorded `String` and mapped through the active view's offset table before `selectRange`, so highlights remain exact across `CRLF`, lone `CR`, control characters and supplementary code points.
- **Reuse.** **Use input** and **Run again** are offered only for a fully observed (`fidelity:"complete"`, loading via `callId` first if `deferred:true`) value whose direct representation fits the target editor, against a currently registered callable, copying the authoritative value without display normalization. Otherwise the pane explains why and asks for explicit input. A recorded argument is not guaranteed to be a valid direct input (an OCR call records an image, but its direct input is a path).
- **Not found / removed.** A call whose callable no longer exists remains inspectable under its recorded identity.

**Renderers** are presentation of existing fields, keyed by operation ID or output type, falling back to a generic record, collection, text and raw-JSON viewer:

| Result area | Presentation |
|---|---|
| File discovery and properties | `FileInfo` table (path, kind, nullable size, timestamps); problems and `limitReached` banner; row selection prefills a path field |
| Text/bytes read, write, copy, move | Exact text, or byte count with hex view; returned path and reported effects. Binary is never reinterpreted as text by default. |
| Documents and PDF pages | Parts labelled by actual path and page (an empty page is still present); page image with source, dpi, dimensions and full/partial label |
| Line edits | Side-by-side lines with insert, delete, replace ranges as line indexes |
| Applications, launch, open | Catalogue (display name and identity, duplicates distinguishable, `incompleteSources`); receipt target and optional PID, labelled as dispatch only |
| Program run | Completion, PID, exit code, `processAliveAtReturn`; stdout and stderr panes with truncated/decoding flags. Non-zero exit and `TIMED_OUT` are returned results. |
| Clipboard, image, screen | Text or `utf16Length`; raster at its actual size with zoom; screen coordinates are logical units and not raster pixels |
| System and processes | Timestamped process table; memory and volume values with units; screen geometry and scale. No health score. |
| Owner input | The prompt and returned string, or zero-based `selectedIndex` mapped back to the supplied alternatives (duplicates preserved) |
| Ranking and retrieval | Hits in returned order with candidate ID, original text, score and its measure/profile; chosen ID joined to the original candidate, or *No selection* |
| Representations | Profile, `textSha256`, terms or indexed vector values and role; no semantic map |
| Evidence and judgment | Selected ID or absence; `Judgment.satisfied` with exact UTF-16 range; verdict labelled as an assessment, not verified truth |
| Extraction, summary, reformulation | Spans highlighted in the recorded source (by `sourceId`, half-open UTF-16); summary and excerpts separately; no excerpt is not proof of no relevant material |
| Classification | Optional label (no invented probability); model profile, label counts and term counts; a complete model can be reused as input |
| Statistics, matching, allocation | Exact decimal values, counts and state; paired rows with weights and unmatched lists; allocation status (`INFEASIBLE`, `NODE_LIMIT`, `TIME_LIMIT` distinct), placements and per-destination totals derived from exact values |
| OCR | Text and word table (nullable confidence); overlay on the **observed** raster using the same transform as the displayed image (`ImageView` in a `ScrollPane` with an overlay `Pane`); if only a partial thumbnail exists, label it and scale by its known factor; with no raster, show coordinates only |
| Speech | Transcript and word table with absolute start/end seconds; no media playback |

Coordinate systems stay explicit: line indexes, UTF-16 offsets, image pixels and seconds are never converted into one another.

### 7.4 Questions

The Questions indicator and Home list open the nonmodal `QuestionPane`; an Answer link on the live Activity row opens the same pane. Several questions are independently selectable and there is no first-in queue. A new question updates the indicator without moving focus or closing work.

```text
Question from My document Routine > owner.ask
Which directory should I use?
[ C:/Notes                                      ]
[Send answer]                              [Inspect requesting call]
```

- Show the requesting callable, the prompt exactly as supplied (multiline), and the originating execution with an Inspect link.
- Submit `interaction.reply {interactionId, answer}`; Send is explicit, and only that question's controls are disabled while sending. `owner.choose` formats numbered alternatives in its prompt and calls `owner.ask`; the pane keeps the numbering, accepts any text, and does not parse choices or reprompt.
- On acknowledgement refresh pending questions and executions; acknowledgement means delivery accepted, not completion. `INVALID_REPLY` keeps the question and the entered answer with the core message. `STALE_INTERACTION` refreshes and reports that it is no longer pending. An uncertain delivery after a disconnect refreshes on reattach and is never resent, nor sent to a new session.
- Closing the pane or the window is not an answer.

## 8. Activity

Activity lists top-level executions only; nested calls belong to the inspector.

```text
Activity                                  [Find by callable name or ID]
Current work
  Started   Functionality           State
  14:02     My document Routine     Waiting for owner     [Answer] [Inspect]
  14:05     Obtain document text    Running               [Inspect]
Recorded work                             [All outcomes v] [Refresh]
  14:01     Read clipboard text     Returned text         [Result] [Inspect]
  13:50     Obtain document text    Call failed           [Inspect]
  Yesterday My document Routine     No recorded end       [Inspect]
                                                           [Load older]
```

State summary (derived from the data in section 5.3):

| Evidence | Shown as |
|---|---|
| Accepted, not yet entered | Starting |
| Live and in progress | Running |
| One or more pending interactions on a live execution | Waiting for owner (n); other work in the Routine may still proceed |
| Root returned | Returned, with the concise outcome where supplied |
| Root threw | Call failed with the recorded type and message |
| Nested call threw, root returned | Returned; the inspector preserves the failed call, no claim about the Routine as a whole |
| Earlier session, entry without end | No recorded end (previous session) |
| Connection lost | State last observed at a time, not current |

The summary separates successful invocation transport from the returned result and from any real-world outcome (a program with exit code 2 returned a result; it did not fail at the call level). The failure filter selects root call failures; adverse Operation results remain ordinary results. Routine completions and failures never need acknowledgement.

Each row has **Add to comparison**, which places the `(sessionId, executionId)` in the Playground tray. Rows are loaded in pages with `execution.list`; refreshing replaces live rows, and there is no periodic full-log reload.

## 9. Playground

The Playground is normal use with the implementation and data visible, and a tray of selected runs. It is not a workflow designer or benchmark runner.

```text
+------------------+--------------------------------+---------------------+
| Browser          | Invocation pane                | Selected runs       |
| Rank text        | Implementation: Lexical        | A  Lexical  ...     |
| Extract evidence | Query / candidates table       | B  E5       ...     |
|                  | [Run]                          | [Compare]           |
+------------------+--------------------------------+---------------------+
| Inspector for the selected run, or the comparison                        |
+--------------------------------------------------------------------------+
```

- Add a run to the tray from the result or from Activity. The tray is session-local; no experiment or dataset entity exists. A run can be removed, opened, or have its complete compatible input copied into a new draft.
- **Comparison header** per run: callable, `(sessionId, executionId)`, start, observed wall time, state, and implementation metadata and `routineRevision` where recorded (otherwise *not recorded*). Root and nested calls are distinguished.
- **Inputs:** common inputs collapse when exact equality is established from complete values; otherwise differences are shown side by side and unknown fields are marked.
- **Results:** for one result contract, align fields or domain IDs (ranking by candidate ID with returned positions). Scores are compared numerically only when measure and profile match; different measures sit side by side and are never averaged or placed on one scale. Unrelated contracts show independent results. Text and lines may use a display diff.
- **Timings:** a table of elapsed durations in consistent units, optionally a `BarChart`. In-progress or unknown durations are never zero. Wall-clock elapsed is not CPU, memory, accuracy or a prediction.
- No winner, quality score or recommendation. An owner-held expected outcome is compared by the owner.
- A different implementation can be run only if it is registered; one that is unavailable is stated, and the other run stays inspectable.

## 10. Configuration

The Configuration destination holds four pages, reachable from the destination and from a callable's Details (its `settingsPage`) or a Routine's Edit definition.

| Page | Contents |
|---|---|
| Application settings | Typed settings pages (10.1) |
| Operation settings | The same pages, entered by callable name or ID, including pages for currently unavailable implementations; shared dependencies have one page linked from every callable it affects |
| Routines | Saved Routine list and editor (section 11) |
| Information | Open an owner-chosen retained file or directory by actual path (10.2) |

**Page behavior.** Each page loads its saved values with `settings.get`, shows whether they are effective, and edits a draft. **Save** validates and persists; **Revert** reloads. Distinguish an invalid draft (`problems` mapped to fields or rows, draft preserved), a failed save, *saved, takes effect after restart*, and a genuinely unavailable resource. A saved value is never described as a promise of successful model initialization. Switching pages or destinations keeps dirty drafts; leaving the window or losing the connection asks Save or Discard where possible. On reconnect and before saving the page is re-read; a `STALE_REVISION` offers **Reload** or an explicit **Overwrite**, never a merge. Use GridPane forms with `CheckBox`, `ComboBox`, `TextField` with `TextFormatter` for numbers, native `FileChooser` and `DirectoryChooser`, and `TableView` with explicit add, remove and reorder controls (order-sensitive tables obey D10). A table row is edited in a detail form rather than as serialized JSON in a cell.

### 10.1 Settings pages

| `pageKey` | Values (wire fields) | Takes effect |
|---|---|---|
| `applications` | `entries:[{id, name, executable, arguments:[string], workingDirectory\|null}]`; unique non-empty `id` and unique non-empty owner-facing `name` (both preserved independently); absolute existing regular executable; arguments are separate literal strings; optional existing absolute directory. Windows Shell results are discovered and not edited here. | `immediate`: re-read by `computer.apps.discover` and `computer.apps.launch` |
| `choosers` | `lexical:{minimum, lead}\|null`, `e5:{minimum, lead}\|null` (null = unconfigured); finite `minimum` and positive finite `lead` no larger than the measure's score span (`<= 1` for lexical `(0,1]`, `<= 2` for E5 `[-1,1]`); the measure/profile is displayed. No prefilled calibrated value. | `restart` |
| `encoder-e5` | `enabled`, `modelDirectory`, `intraOpThreads` (positive, initial 2). Verified model/tokenizer identity, profile and resource state are read-only. | `restart`; loads lazily on use |
| `generator` | `enabled`, `executable`, `modelFile`, `port`, `contextSize`, `cpuThreads`, `maxCompletionTokens`, `startupTimeoutMillis`, `queueTimeoutMillis`, `requestTimeoutMillis`; shared by the optional generated-text Operations. | `restart`; the child process starts on first use |
| `recognition` | `ocr:{traineddataDirectory, languages:[{tag,file}], maxPixels, maxConcurrentCalls}`, `speech:{models:[{tag,directory}], maxDurationSeconds}`; initial ceilings in the recognition design | `restart`; engines load on use |
| `classification` | `nearest:{minimum, margin}` in [0,1]; `naiveBayes:{minimumLogLead}` finite non-negative | `restart` |
| `limits` | `decimal:{maxPrecision, maxAbsScale}`, `weightedMatching:{maxVertices, maxEdges}`, `allocation:{maxItems, maxDestinations, maxEligibilityEdges, maxNodes, maxMillis}`; positive; calls above a limit are rejected, never truncated | `restart` |
| `preferences` | `families:[{familyId, preferredId\|null}]`; read results list the compatible registered callables (including Routines), their names, IDs and availability, and any stale reference with its reason | `immediate`: later `preferred(...)` lookups only; running calls are unaffected |

Values supplied on a single call are invocation inputs and never settings. Per-call language, layout, pixel and duration requests remain invocation fields. The initial values are those of the owning Operation designs; they are experimental starting points, not performance or accuracy claims.

**Preferences.** Each concrete family has one selection and an explicit *No preference*. A saved preference for an unavailable callable stays visible with its reason; it is not rewritten and nothing is substituted. Explicitly requiring a concrete ID is unaffected. Compatible groups are by family contract, not by similar Java records (`compare.exact` and `compare.tokens` are different measures; the criterion chooser is not a referent chooser). Saving a preference selects a technique, not an assertion that it chooses correctly; the Playground compares actual results.

**Applying restart-type settings.** After a save the page shows *saved, takes effect after restart* and Configuration shows a banner listing such pages with **Restart core…**. Restart first queries current executions and pending questions and warns, with counts, that this core's active calls and questions will end and will not resume, and that other attached frontends lose their connection. The owner may cancel or proceed. The sequence is `core.shutdown`, wait for the descriptor and lock to clear, launch through the accepted launcher path, attach, and re-read pages. If it fails, saved edits remain and the attachment failure is shown. Nothing restarts automatically.

### 10.2 Retained information

Information retained by a Routine stays in the format and place its author chose; it is not an application-managed entity and there is no global catalogue. The Information page opens a path the owner types or chooses, or one linked from a configuration page or observed result:

- *Open* invokes `computer.file.open` through the ordinary invocation pane with the path prefilled; the OS default editor is the editor.
- *Preview* invokes `files.read-text` with an explicit charset and `maxBytes`, rendered read-only.
- A copy-path action is always available.

A recorded observation is not the file's current content and does not update when the file changes. Edits are the owner's, with ordinary tools; optional owner-editable plain-text data files defined by an Operation (such as per-language stopword lists for `text.summarize.extractive`, where absent file means no stopwords) are likewise opened and edited by their actual application-data path rather than a dedicated settings schema. Binary data, dense representations and fitted statistics are regenerated by the producing Routine, not hand-edited. A later Routine reads retained data with `files.read-text` or its own logic; the dashboard creates no association between executions.

## 11. Routine authoring

Routines are configuration: a saved declaration and a Java `execute` body. The **Routines** page is a saved-Routine list beside the editor.

```text
Routines                 | Name [ Choose by alias ]        ID routine-42 (assigned on first save)
 Choose by alias  current| Implements [ Choose text v ]  or  standalone: In [..]  Out [..]
 Triage notes    invalid | -------------------------------------------------------------
 New Routine...          | protected Result execute(Input input) throws Exception {   (read-only)
                         |   return operations().require("choose.alias", ChooseText.class)
                         |           .call(input);
                         | }                                                          (read-only)
                         | [Save] [Revert] [Apply] [Run loaded definition]   Ln 2, Col 8
                         | Status: saved revision 4 is the loaded definition
                         | Diagnostics ........  | API reference: search ...
```

- **List:** display name, ID, signature, and state (`current`, `older`, `notLoaded`, `invalid`) from `routine.list`, including definitions absent from `operation.list`. *New* opens an unsaved draft. A loaded Routine's Edit action in Details opens its saved definition by ID.
- **Declaration:** display name and description (saved metadata, not identity), the read-only ID assigned on first save, and either a family (which fixes the input and result types and shows its semantics and compatible registrations) or a standalone signature typed as fully qualified reifiable classes (`Path`, `String`, `NoInput`, `BigDecimal`, `byte[]`, enums, public domain records, etc.; direct UI invocation is supported automatically whenever the input type is covered by the standard converters in section 5.2, and reported as `unsupported` for non-convertible types while typed Java lookup remains available). Parameterized families appear only through their concrete subinterfaces. Changing the signature or family can invalidate callers; the editor says so without global analysis.
- **Body editor:** a monospaced `TextArea` with wrapping off, undo/redo, selection and clipboard, Ctrl+S, and a caret line/column display. The generated method header and closing brace are shown read-only around the editable body. No autocomplete or IDE integration.
- **API reference:** a search box beside the editor over `api.reference` (public record fields, family contracts and semantics, available libraries) and callable descriptors. Each entry offers a copyable `operations().require("id", In.class, Out.class)` for standalone callables or `require("id", Family.class)` / `preferred(Family.class)` for a family, with the fully qualified type names and the generated imports. The compiler remains authoritative.

**Text fidelity (D9).** The saved body is preserved exactly as submitted. The `TextArea` normalizes `CRLF` and lone `CR` and drops control characters other than tab and newline (proof P1). Therefore:

1. Text typed or pasted in the editor is LF, and that is what is saved.
2. When opening a body, set it in the editor and compare `getText()` with the original. If they differ only by line-ending normalization, the Routine opens editable with a visible note that line endings will be saved as LF; nothing is rewritten until Save.
3. If other characters would be lost (for example NUL or form feed), the body opens **read-only** with the reason and offers an explicit *Remove unsupported characters* action stating how many.
4. Diagnostic navigation and highlighting are enabled only while the editor text equals the saved body exactly. Otherwise diagnostics are labelled as pertaining to the saved revision attempted, and offsets are not applied.

**Diagnostics (D9).** Body diagnostics show severity, message and, from `start`/`end`/`position`, the range selected with `selectRange` or the caret with `positionCaret`. The dashboard derives line and column from offsets because javac's column expands tabs (proof P2). Diagnostics with origin `declaration`, `wrapper` or `load` are listed with their origin and no body position; an unclosed brace in the body is reported as a wrapper error. A body that closes `execute` and adds members compiles and is not blocked: the wrapper is not a sandbox, consistent with the owner-trust model.

**Save, apply, run.**

1. **Save** sends `routine.save` (no ID on first save, then the assigned ID with `baseRevision`) and updates the displayed active-definition state from the returned `definition:{state, loadedRevision}` (so saving over a previously loaded Routine immediately shows `older` rather than claiming the new source is active). Saving persists source only and says nothing about compilation. On `STALE_REVISION`, offer Reload or Overwrite.
2. **Apply** sends `routine.apply` for the saved revision (the **Save and apply** shortcut is Save then Apply). Show diagnostics and the resulting state. On failure the previous definition, if any, remains loaded and labelled *older*; the failing source stays in the editor.
3. **Run loaded definition** opens the ordinary `InvocationPane` for the Routine ID. If the loaded definition is older than the saved source the pane labels the callable version explicitly. Unsaved text is never run as if installed.
4. After apply, `catalog.changed` refreshes the catalogue in every attached dashboard. The Routine now appears as an ordinary callable, can be pinned, and another Routine calls it with `operations().require("<routine-id>", In.class, Out.class)`.
5. After a core restart all saved Routines are compiled independently; failed ones are `invalid` and not callable, since no previous definition survives a restart.

Dirty Routine drafts are guarded when leaving the page, changing the selected Routine or closing the window.

## 12. Lifecycle

Attachment uses the accepted launcher, descriptor, lock and handshake sequence; the dashboard never starts a second core because a query is slow.

| Condition | Presentation |
|---|---|
| Connecting to an endpoint | Connecting (attachment off the FX thread) |
| No endpoint, lock free | Starting core; the independent launcher is started and the announced endpoint used |
| Lock held, endpoint not yet answering | Waiting for existing core; on failure the actual error, **Retry**, and owner-controlled stop/restart guidance |
| Compatible handshake | Connected; run `operation.list`, `execution.list` (current and a first recorded page), `interaction.pending`. Each shows when ready and has its own Retry; a failed query is not shown as empty. |
| Incompatible live core, or authentication or attachment error | The actual error, Retry, guidance to stop that core and start compatible software. Never kills or launches automatically. |
| Connection lost | Mark data *last observed*; disable invocation, replies, saves and restart; keep local drafts; **Reconnect**. A retry never repeats an invocation or edit. |
| Window closed | Detach only |
| **Stop core** | Confirmation with current counts ("active calls and questions in this core will end and not resume; saved information and records remain"), then `core.shutdown`; show *Core stopped* with **Start core**. This is an application-lifetime action, not an approval of any Operation. |

After stop or restart, the new session shows retained records under Activity with their previous-session identity. An uncompleted old record cannot be answered or resumed, and no execution is ever recreated.

## 13. Failure handling

| Situation | Presentation |
|---|---|
| Request rejected before an execution exists | Beside the control, with the core's message and field details; draft preserved; no Activity row |
| Execution failed | Row and inline result show type and message; the inspector shows the nested calls and effects reported before the failure |
| Operation-specific adverse result (non-zero exit, `NODE_LIMIT`, no selection, empty text) | A normal result, shown as such |
| Query failure | Local message and Retry; never an empty list |
| Invalid settings or Routine declaration | Per-field or per-row `problems`; draft preserved |
| Compile failure | Diagnostics by origin; saved source preserved; previous definition kept and labelled |
| Concurrent edit | `STALE_REVISION`: Reload or Overwrite |
| Unavailable implementation or resource | Reason from `settings.get` or the invocation failure; nothing is substituted and no green readiness is claimed where it is only known at invocation |
| Disconnected | *Last observed*; core-dependent actions disabled; local input preserved |

Failure presentation is local to the relevant control or row; there is no modal flood and no routine acknowledgement.

## 14. Verification

### 14.1 Executed for this design

A single targeted proof exercised the choices that depend on JavaFX and compiler behaviour: [`DashboardProofs.java`](../../.agents/orchestrator/dashboard-design/proofs/DashboardProofs.java), output in [`evidence.txt`](../../.agents/orchestrator/dashboard-design/proofs/evidence.txt). It ran on Windows 10 with Temurin OpenJDK 25.0.5.1 and the Gluon JavaFX 25.0.5.1 SDK (the archive used by the earlier JavaFX proof, SHA-256 `155946983c98…` matching its report) and passed all 28 checks. Previously executed [Plan #19 proofs](../../.agents/worker/technical-feasibility/) cover core independence, `core.shutdown`, ACL-protected descriptor, out-of-order responses, waiting owner calls and packaged compile/load.

| ID | Finding | Effect on the design |
|---|---|---|
| P1 | `TextArea` returns `\r\n` as `\n`, drops lone `\r` entirely, and drops NUL, BEL and form feed. LF, tabs, non-BMP characters and U+2028/U+0085 round-trip exactly by `setText`, `replaceText` and paste. | Editor text-fidelity rules (section 11) |
| P1 | `selectRange` and `getLength` use UTF-16 offsets. | Diagnostic offsets are UTF-16 and body-relative |
| P2 | `Diagnostic` start and end offsets map exactly to the offending token in the body for LF, CRLF with tabs and an emoji, and lone-CR bodies. A missing semicolon yields an empty range at the end of the previous token. javac's column expands tabs (33 against character column 12). Unclosed or extra braces put the error after the body. | Core maps offsets; dashboard derives line and column; wrapper origin has no body position |
| P2 | A body that closes `execute` and declares another method compiles without error. | The wrapper is not enforced (owner trust) |
| P3 | With a fresh child class loader: a call running during reload completes with the old definition, later lookups get the new one, same class name loads as distinct classes, and an invalid edit leaves the registered definition callable. Compile and load took about 70–90 ms for a one-method Routine on this machine. | Reload (D4) |
| P4 | A default `TableView` sort reorders its backing list; with a `SortedList` the backing order is retained while the display is sorted. | D10 |
| P5 | Overriding `paste()` on `TextArea` intercepts `Ctrl+V` before CR/control stripping while leaving plain LF/tab pastes unchanged; Unicode Control Pictures (`U+2400`+code, `U+2421`) preserve length and UTF-16 offsets; CRLF display with removed-CR offset mapping selects exact spans after `CRLF`, lone `CR`, `NUL` and non-BMP pairs; JSON-style escaped mode round-trips `CRLF`, lone `CR`, `NUL`/`BEL`/`FF` and backslashes losslessly through `TextArea` with exact-to-escaped offset mapping. | Exact string editors, viewers, copy, reuse and UTF-16 span highlights outside the Routine editor (D9, sections 7.1, 7.3) |

These prove the stated mechanisms, not the dashboard. They do not measure production Routines, the packaged application, a class-loader memory lifecycle or JavaFX responsiveness.

### 14.2 Required in the implementation (not yet executed)

The following are Stage 1 checks on the installed Windows build, in addition to those in [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md) and [READINESS.md](READINESS.md):

- Invoke every registration shape from both its mapped Form and Raw JSON modes: path with spaces, `documents.text` on PDF with required `charset:null`, `computer.program.run` with empty argument and `stdin`/`workingDirectory` `null` versus `""`, optional omitted versus explicit null, empty collections and strings, long and decimal values, duplicate candidate labels, enum validation, and CRLF, lone CR and control-character strings (`files.write-text`, `text.extract.*`). Verify a standalone `Path`-input Routine is directly invocable from the mapped editor, while non-convertible Routine types and unavailable resources produce explicit limitations.
- Representative journeys against real callables with the contract fixtures as expected values: file discovery then read, ranking comparison, regex versus generated evidence, PDF render and OCR with overlay, quantitative outcomes, an owner choice Routine with detach and reconnect.
- Inspector: a Routine making >500 nested calls (e.g. `files.properties` over 600 paths) and multiple sizeable retained values, verifying `nextCallCursor` paging and `deferred:true` → `callId` detail loading keep every retained call and value reachable; caught child failure, thrown root failure, partial program output, recognition absence, allocation budget status; request rejection distinguished from failure; exact against partial values, oversized values and rasters; exact copy, input reuse and UTF-16 evidence span highlighting on `CRLF`, lone `CR`, control-character and supplementary-character texts.
- Concurrency: events during invocation, answered question from a reopened dashboard, stale reply from a second frontend, lost invoke response, new core session with historical logs, no duplicate execution.
- Settings: each page's invalid and valid save, externally edited file conflict, restart application with active work warning, configured application `id` and independent `name` round trip (including executable with spaces) through discovery and launch, chooser `lead` exceeding score span rejected, unavailable model with no substitution.
- Routines: create, save (confirming returned `definition.state` distinguishes saved from active), reopen, apply standalone (including `Path` input) and family Routines; invalid body surviving restart; diagnostic ranges with tabs, multiline and non-ASCII text; `api.reference` listing families even with zero active implementations; apply during a running call; caller Routine using the stable ID; failed definition not blocking others; CRLF and control-character bodies opened as specified.
- JavaFX on Windows: native choosers, keyboard navigation and readable controls, large bounded tables, image zoom mapping, table sorting without changing submitted order, disconnect behavior. Verify the per-value recording cap, per-response byte budget (section 5.3) and class-loader lifecycle after repeated reloads.

## 15. Stage 1 coverage

| Owner capability | GUI path |
|---|---|
| Discover and call real built-in Operations (system and computational) | Home search and pins, `CallableBrowser`, `InvocationPane`; every registered callable is reachable by name, description, ID, family or type (sections 6, 7.1) |
| Select a compatible implementation | Family choice in the invocation pane; saved preference on `preferences` page (7.1, 10.1) |
| Supply inputs and see actual outcomes | `inputShape` editors, result renderers, request errors beside the form (7.1–7.3) |
| Edit information and configuration | Settings pages, Information page, ordinary tools for retained files (10) |
| Write Java bodies in a simple editor with accessible callable information | Routine editor, `TextArea`, API reference with copyable lookups (11) |
| Save, reopen, edit, run directly and from another Routine, run after reload | `routine.save`, `routine.get`, `routine.apply`, `InvocationPane`, stable ID lookup (11) |
| Inspect all inputs, outputs, nested calls, measurements and effects | `ExecutionInspector` and value viewers (7.3) |
| Compare executions | Playground tray and comparison (9) |
| Start execution that continues with the dashboard closed | Detach-only close; `execution.list` on reattach (3, 8, 12) |
| Use a result retained by one execution in a later one | Explicit retained file; Information page and Routines; no cross-execution binding (10.2) |
| Receive and answer an interaction | Questions indicator, Home, Activity and `QuestionPane` (7.4) |
| Detached and reconnected work; core stop and restart | Lifecycle table, historical addressing, restart flow (10.1, 12) |
| Failures | Section 13 |

## 16. Boundaries and open decisions

- **Not included:** visual refinement, companion, conversation surface, background or context triggers, cancellation, a workflow designer, benchmarking, generic schema editing, an artifact store, automatic retries or approvals, and any change to accepted Operation contracts.
- **Reconciled contract refinements** (section 5): `routine.list`, `routine.apply`, `settings.*`, `api.reference`, `core.shutdown`, `catalog.changed`, error `details`, and the specified descriptor, summary and paged/single-call inspection fields are aligned with [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md) and [CALLABLES-TECHNICAL.md](CALLABLES-TECHNICAL.md) on this Plan branch for engineer acceptance; `operation.invoke`, `interaction.*` and `hello` keep their existing shapes.
- **Implementation constants** to fix and verify: the maximum size of a recorded value and of one inspection batch response (the single-call response budget being at least one call's maximum recorded representation); default and maximum page sizes (initially 50/200 for executions and 200/500 for calls); the five-outcome Home subset.
- **Descriptor shapes** are produced by each built-in Operation's direct converter and mechanically derived for standalone Routines over the standard convertible types (section 5.2); extending the closed vocabulary requires only a new `kind` and editor.
