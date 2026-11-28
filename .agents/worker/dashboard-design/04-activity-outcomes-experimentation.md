# Investigation 4 — Activity, Outcomes and Experimentation / Playground

**Basis checked:** post-PR-#49 `origin/main` (`47a852f093f0cea571968c95320cd4f1925065c2`) — `STAGE-1.md`, `documentation/PRODUCT.md`, `documentation/ARCHITECTURE.md`, `.agents/pm-peer/stage1/DECISIONS.md`, `.agents/DRIFT.md`, `documentation/design/READINESS.md`, `documentation/design/CALLABLES-TECHNICAL.md`, `documentation/design/APPLICATION-TECHNICAL.md`, `documentation/design/operations/*.md`, `.agents/worker/technical-feasibility/core-ipc/REPORT.md`, `.agents/worker/technical-feasibility/callable-java/REPORT.md`, and `.agents/orchestrator/dashboard-design/BRIEF.md`.

**Scope & Guardrails:**
- This investigation covers: (1) live, recent, detached, other-client, and reconnected activity; (2) non-blocking owner interactions (`owner.ask`, `owner.choose`, `requestOwner`); (3) nested `CallObservation` inspection and reusable presentation components; (4) the experimentation Playground and outcome comparison across 2+ executions using actual Operation data types; and (5) IPC/data reconciliation items for `APPLICATION-TECHNICAL.md`.
- **Explicit non-goals (`BRIEF.md:16,20`, `DECISIONS.md:5,15`):** No inferred Java dataflow graphs, no arbitrary Java statement instrumentation, no inferred side effects, no separate experiment runtime, no universal retained-object datastore or artifact handle registry, and no unilateral redefinition of core observation/IPC contracts (gaps are surfaced in §5 for reconciliation).

---

## 1. Live, Recent, Detached, Other-Client & Reconnected Activity

### 1.1 Ownership & Lifecycle Semantics

The resident core owns all execution tasks, active handles, pending interactions, and persisted `java.util.logging` (JUL) JSON-lines inspection logs (`APPLICATION-TECHNICAL.md:9,27,89`). Closing the dashboard ends only the dashboard JVM; in-memory executions continue in the core (`APPLICATION-TECHNICAL.md:10,27`, `core-ipc/REPORT.md:24`).

All activity views enforce the strict non-interchangeability of core identifiers (`APPLICATION-TECHNICAL.md:48`):
- `sessionId` — unique to one resident core process lifetime.
- `executionId` — identifies a top-level `operation.invoke` (or special `<unbound-thread>` bucket; see §3.1) independently of the initiating socket or `requestId`.
- `callId` / `parentCallId` — identifies individual observed `Operation.call(...)` invocations within an execution.
- `interactionId` — identifies a pending `owner.ask` prompt waiting on a `CompletableFuture`.

An execution can be in one of five concrete lifecycle states:

| Status | Session Scope | Meaning & Core Source | Allowed Dashboard Actions |
|---|---|---|---|
| `RUNNING` | Current `sessionId` | Top-level task is active in core and has zero open `interactionId`s | Inspect live call tree; filter; pin to Playground |
| `WAITING_OWNER` | Current `sessionId` | Top-level task is active in core and at least one nested/root `owner.ask` call has an open `interactionId` in `interaction.pending` | Same as `RUNNING` **plus** inline/drawer answer (`interaction.reply`) |
| `COMPLETED` | Current or prior `sessionId` | Root `CallObservation` has an exit record with a returned value (`output` / `EXACT` or `PARTIAL`) | Inspect full call tree & effects; pin to Playground; re-run input if `EXACT` |
| `FAILED` | Current or prior `sessionId` | Root `CallObservation` has an exit record with a thrown exception/error (`exceptionClass`, `message`) | Inspect call tree up to failure & effects; pin to Playground; re-run input if `EXACT` |
| `INTERRUPTED` | Prior `sessionId` only | Found in persisted JUL logs from a previous `sessionId` with an entry record (and possibly child calls) but **no root exit record** — core stopped or crashed mid-run (`APPLICATION-TECHNICAL.md:27,89,103`) | Inspect recorded calls/effects up to interruption; **never** shown as active or answerable; no resume action offered |

**Core restart boundary (`APPLICATION-TECHNICAL.md:27,89,103`):** When the dashboard detects a new `sessionId` on `hello` (core restarted), any cached in-memory `RUNNING`/`WAITING_OWNER` state from the prior session is immediately invalidated. Prior-session runs loaded from JUL logs via `execution.list` that lacked a root exit record are presented explicitly as `INTERRUPTED`, never falsely resumed or paired with pending questions.

### 1.2 Tracking Detached & Other-Client Executions

Multiple IPC clients (e.g., a second dashboard window or a future Stage 2 companion) can invoke `operation.invoke` on the same core (`APPLICATION-TECHNICAL.md:12,56`). Because `operation.invoke` returns `{"executionId": "..."}` immediately before completion (`APPLICATION-TECHNICAL.md:41-46`), the core treats all invocations uniformly.

To help the owner orient without requiring the core to manage persistent client identities:
- The dashboard JVM maintains an in-memory `Set<ExecutionKey>` (`sessionId`, `executionId`) of runs launched via `operation.invoke` from *this* dashboard window during its current attachment.
- Any active or recent run in the **current `sessionId`** returned by `execution.list` that is not in that set is tagged locally as **`Detached / Other client`** (e.g., started before this dashboard reopened, or started by another connected client). All executions belong to the owner equally and expose the same inspection, interaction, and Playground pinning capabilities.

### 1.3 Execution Summary Model & Activity Filtering

`execution.list` returns lightweight `ExecutionSummary` records so large payloads (`BufferedImage`, large `String`s, long `List`s) never travel in list queries (`APPLICATION-TECHNICAL.md:33,56`):

```
ExecutionSummary {
  sessionId: String
  executionId: String
  rootOperationId: String          // e.g. "documents.text" or "routine-42"
  rootImplementationId: String?    // resolved implementation if family/preferred
  displayName: String              // descriptor display name or fallback to rootOperationId
  status: RUNNING | WAITING_OWNER | COMPLETED | FAILED | INTERRUPTED
  startedAt: Instant               // ISO-8601
  endedAt: Instant?                // null while active
  elapsedNanos: Long?              // live duration estimate or final System.nanoTime() delta
  observedCallCount: int           // recorded CallObservation entries so far
  effectCount: int                 // explicit reportEffect(String) entries so far
  pendingInteractionIds: List<String> // non-empty when WAITING_OWNER in current session
  failureSummary: String?          // e.g. "IOException: File not found" when FAILED
}
```

**Activity view filtering & sorting:**
- **Default sort:** Active (`WAITING_OWNER` first, then `RUNNING`), followed by terminal/historical ordered by `startedAt` descending.
- **Filter controls** (backed by `execution.list` query parameters where reconciled in §5, plus instant client-side refinement on loaded pages):
  - **Status:** `All`, `Active (Running & Waiting)`, `Waiting for owner`, `Completed`, `Failed & Interrupted`.
  - **Session scope:** `Current session` vs `All recorded sessions (including prior restarts)`.
  - **Operation / Routine ID or name:** substring filter on `rootOperationId`, `rootImplementationId`, `displayName`.
  - **Special bucket toggle:** Show/hide `<unbound-thread>` bucket when present in logs (§3.1).
- **Welcome view activity strip (`STAGE-1.md:9`, `PRODUCT.md:21`):** Shows live counts (`N active`, `M waiting for owner`, `K recent failures`) plus the latest few `ExecutionSummary` rows; clicking any row opens its `execution.inspect` detail directly.

### 1.4 Synchronization & Refresh Protocol (`execution.list`, `execution.inspect`, `execution.changed`)

Socket I/O runs strictly on dedicated non-FX threads; UI state updates marshal to the JavaFX Application Thread via `Platform.runLater` (`APPLICATION-TECHNICAL.md:33,65`, `core-ipc/REPORT.md:13`).

1. **Authoritative hydration on attach/reconnect (`APPLICATION-TECHNICAL.md:27,59,89`):**
   - Immediately after `hello` succeeds (startup, core launch, or socket reconnect):
     - Issue `execution.list` (first page, current + recent sessions) and `interaction.pending` concurrently.
     - If an `ExecutionKey(sessionId, executionId)` is currently open in the Inspection pane or pinned in the Playground and `sessionId` matches the attached core's `sessionId`, immediately re-query `execution.inspect` for each pinned/open execution to recover any nested calls or completion missed during detachment.
2. **Advisory live updates (`execution.changed`):**
   - `execution.changed` is treated strictly as an **advisory invalidation/summary signal** (`APPLICATION-TECHNICAL.md:39,59`), never as the sole source of call trees.
   - **Coalescing / debouncing:** Rapid nested calls (e.g., 164+ calls noted in `computer-interaction.md:146` or tight loops in a Routine) can emit bursts of `execution.changed` events. A background coalescer buffers incoming `execution.changed` events per `executionId` over a short window (e.g., 75 ms) before updating the summary list model via `Platform.runLater` and—only for the currently inspected `executionId` (or active Playground slots)—issuing an `execution.inspect` refresh (never stacking overlapping in-flight `execution.inspect` requests for the same `executionId`).
   - When a `WAITING_OWNER` execution transitions via `execution.changed` to `RUNNING`, `COMPLETED`, or `FAILED` (for example, answered by another client), the dashboard also refreshes `interaction.pending` so stale prompts disappear promptly.
3. **Manual refresh control:** An explicit **Refresh** action is always available in the Activity toolbar to trigger an authoritative `execution.list` + `interaction.pending` + active `execution.inspect` query on demand.

---

## 2. Owner Interactions (`owner.ask`, `owner.choose`, `requestOwner`)

### 2.1 Core Contract & `owner.choose` Composition

- Only `owner.ask` (`OwnerQuestion(String prompt) -> String`) receives the core's `requestOwner(prompt, String.class)` bridge as a separate constructor dependency outside `RuntimeBindings` (`CALLABLES-TECHNICAL.md:62,133`, `computer-interaction.md:142`).
- `owner.choose` (`OwnerChoiceRequest(String prompt, List<String> alternatives) -> OwnerChoice(OptionalInt selectedIndex)`) is an ordinary built-in `Routine` that generates a numbered prompt (`1..n`, plus `0` for no selection) and calls `owner.ask` via `operations().require(...)` (`computer-interaction.md:144`).
- Consequently, at the IPC boundary (`interaction.pending`, `interaction.requested`, `interaction.reply`), **every pending interaction originates from an `owner.ask` call** carrying `{interactionId, executionId, callId, prompt, answerType}` (`APPLICATION-TECHNICAL.md:57,73`), even when initiated by `owner.choose`. The `callId` points directly to the `owner.ask` node, whose `parentCallId` (if called via `owner.choose`) points to `owner.choose`, which in turn links up to the calling Routine.

### 2.2 Discovery & Synchronization

- **On attach / reconnect:** Query `interaction.pending` immediately after `hello` (`APPLICATION-TECHNICAL.md:57,69`). Every returned item represents a live `CompletableFuture` in the current `sessionId`. Prior-session pending items do not exist after a core restart (`APPLICATION-TECHNICAL.md:73`).
- **While attached:** On receiving advisory `interaction.requested`, insert/update the item in the client's `ObservableList<PendingInteraction>` on the FX thread (or trigger `interaction.pending` if payload fields are minimal). On `execution.changed` indicating a `WAITING_OWNER` run changed state, refresh `interaction.pending`.

### 2.3 Non-Blocking, Non-Interrupting Presentation

`STAGE-1.md:15` and `APPLICATION-TECHNICAL.md:69-71` require that pending interactions reach the owner without blocking unrelated work or freezing the UI:

1. **No modal blocking dialogs:** Never open `Alert.showAndWait()` or modal `Stage`s on `interaction.requested`.
2. **Three coordinated, non-stealing UI surfaces** (sharing `PendingInteractionCard`; §3.4):
   - **Global header badge & non-stealing banner:** Persistent top-bar counter (`Questions: N`) opens the non-modal **Pending Interactions drawer/view**. When a new `interaction.requested` arrives while the owner is editing a Routine or inspecting Playground results, show a dismissible non-modal toast/banner with the prompt preview and `"Answer"` / `"Inspect Call"` buttons, **without stealing keyboard focus** from the active editor/control.
   - **Dedicated Pending Interactions queue:** Lists all open `PendingInteraction` cards ordered by `requestedAt` (FIFO), each independent with its own answer input field and Submit button so answering one leaves all others intact.
   - **Inline contextual card inside `execution.inspect`:** When viewing an execution whose `status == WAITING_OWNER`, the `CallDetailInspectorPane` for the waiting `callId` (and a top summary banner in the inspection pane) displays the live `PendingInteractionCard` directly next to the entry `OwnerQuestion(prompt)` and parent Routine call tree.

### 2.4 Validation, Reply Submission & Preservation on Invalid / Stale Reply

`interaction.reply` takes `{"interactionId": "...", "answer": ...}` (`APPLICATION-TECHNICAL.md:58,73`).

- **Stage 1 `answerType` (`String`):** Per `computer-interaction.md:142`, `owner.ask` accepts *any* `String`, **including an empty string `""`** (which `owner.choose` explicitly interprets as no selection alongside `"0"`). Therefore, the dashboard **must NOT** block empty-string submission on `owner.ask`! Only non-string JSON values (e.g., `null` or raw JSON object when `String` is expected) are invalid at the `requestOwner` bridge (`computer-interaction.md:142`, `APPLICATION-TECHNICAL.md:73`). For `owner.choose`-formatted prompts or future typed `answerType`s, the dashboard sends a JSON string from the text input (or validates typed JSON if a non-`String` `answerType` is introduced later), while **treating the core as the sole validation authority**.
- **Submission state machine per `PendingInteractionCard`:**
  1. **Submitting:** User clicks Submit on `interactionId`. Only that card enters `submitting = true` (disables its Submit button and shows an inline spinner); all other pending cards, the Routine editor, and invocation forms stay interactive.
  2. **Accepted (`ok: true`):** Remove `interactionId` from the pending list; if the user is inspecting `executionId`, trigger an `execution.inspect(executionId)` refresh so the completed `owner.ask` exit value (`String`), elapsed duration, and downstream Routine progress appear immediately.
  3. **Invalid reply (`ok: false`, validation error such as `INVALID_ANSWER`):** Re-enable the card (`submitting = false`), **keep the pending interaction visible in the queue, preserve the user's draft text in the input control**, and render `error.message` inline (`APPLICATION-TECHNICAL.md:73`, `core-ipc/REPORT.md:24`).
  4. **Already resolved / stale (`ok: false`, e.g., `ALREADY_RESOLVED` or `UNKNOWN_INTERACTION`):** Another client answered first, or the core restarted (`APPLICATION-TECHNICAL.md:71,73`). Display a clear non-destructive notice (`"Question already answered or session ended: <error.message>"`), offer a `"Copy draft & dismiss"` button so typed text is never silently lost, and refresh `interaction.pending` + `execution.list`.

### 2.5 Correlation Back to `executionId` and `callId`

Every `PendingInteractionCard` displays:
- `executionId` and originating `rootOperationId` / `displayName` (resolved from `execution.list` summary if not included directly in `interaction.pending` — see §5.4).
- `callId` (e.g., `owner.ask` call ID) and `requestedAt`.
- **"Inspect originating call" link:** Navigates directly to `execution.inspect(sessionId, executionId)` and auto-selects and scrolls to `callId` in `CallObservationTreeView` so the owner can inspect the exact inputs, parent Routine (`owner.choose` or custom Routine), and prior sibling calls before answering.

---

## 3. Nested Observation & Reusable Inspection Components

### 3.1 `CallObservation` Tree Model & `<unbound-thread>` Handling

Core observation records every installed `Operation.call` boundary (`final call` -> `RuntimeBindings.observe`) with (`CALLABLES-TECHNICAL.md:129-131`, `APPLICATION-TECHNICAL.md:85-87`, `callable-java/REPORT.md` P6):
- `sessionId`, `executionId`, `callId`, `parentCallId` (`null` for root call and unbound calls)
- `operationId` (stable ID; or `<unregistered:...>` fallback per `callable-java/REPORT.md` P7f)
- `familyInterface` (nullable, e.g., `"ChooseText"`, `"SummarizeText"`, `"RecognizeImageText"`) and `implementationId` (resolved concrete ID when invoked via `require(id, Family.class)` or `preferred(Family.class)`)
- `resolutionKind` (`DIRECT`, `FAMILY_REQUIRE`, `FAMILY_PREFERRED`, `STANDALONE_REQUIRE`, `UNREGISTERED`)
- `threadName` and `unboundThread: boolean`
- `entryInput` (`ObservedValue` captured **at entry before `execute()` mutates anything**; `CALLABLES-TECHNICAL.md:129,131`, `callable-java/REPORT.md` P6b)
- `exitOutcome`: `IN_PROGRESS` | `RETURNED(ObservedValue output)` | `THROWN(exceptionClass, message, causeSummary)`
- `startedAt` (`Instant`), `endedAt` (`Instant?`), `elapsedNanos` (`Long?` from `System.nanoTime()`)
- `effects: List<ReportedEffect>` — explicit `{timestamp, description}` entries from `reportEffect(String)`, strictly scoped to the `callId` that emitted them (`callable-java/REPORT.md` P6a)
- `logs: List<RoutineLogEntry>` — deliberate `java.util.logging` records (`timestamp`, `level`, `loggerName`, `message`) emitted by Routine code within that call scope

**Tree reconstruction rules (`CallObservationTreeView`):**
1. **Standard synchronous & core-propagated calls:** Group by `parentCallId`. Root node has `parentCallId == null` and `unboundThread == false`. Any child whose `parentCallId` is not yet present (e.g., mid-stream or paged window) renders temporarily under an explicit `"Parent call (<parentCallId>) not loaded"` placeholder node until loaded—never silently dropped.
2. **Owner-spawned unbound threads (`<unbound-thread>`):** Per `CALLABLES-TECHNICAL.md:129` and `callable-java/REPORT.md:43,88-90`, if Routine code creates `new Thread(...)` without core-managed context propagation, `RuntimeBindings.observe` records those calls under the explicit `<unbound-thread>` execution marker with `parentCallId = null`.
   - In `execution.list`, `<unbound-thread>` appears as a clearly labeled special entry: **`Unbound Owner-Spawned Threads (<unbound-thread>)`** with a tooltip explaining that these calls ran on Java threads without propagated execution context (`parentCallId = null`).
   - In `execution.inspect`, each call in `<unbound-thread>` renders as an independent top-level tree item tagged **`[Unbound Thread: <threadName>]`**, strictly **without** fabricating a dashed parent link to any Routine execution (`BRIEF.md:16`, `CALLABLES-TECHNICAL.md:129`).
3. **Ordinary Java statements/helpers:** Not present in the tree unless the Routine author explicitly emitted `java.util.logging` entries (`CALLABLES-TECHNICAL.md:127,131`, `APPLICATION-TECHNICAL.md:83,87`). The tree header includes a concise caption: `"Shows observed Operation calls, reported effects, and explicit Routine logs only"`.

### 3.2 Honest Partial & Bounded Value Labeling

Per `CALLABLES-TECHNICAL.md:131`, `APPLICATION-TECHNICAL.md:91`, `files-documents.md:129`, `computer-interaction.md:110`, `recognition.md:96`, and `learning-structural.md:178`, non-JSON or oversized Java values (`BufferedImage`, `PageImage`, long `String`, large `byte[]`, large collections, `NbModel`, `DenseText`) must never pretend to be complete reconstructed objects.

Each observed input/output value uses an explicit representation tag (`EXACT` vs bounded forms; reconciled in §5.2):
- **`EXACT`:** Full JSON-native or contract-converted value matching the actual Java boundary object.
- **`TRUNCATED_TEXT`:** Prefix of a `String` exceeding the observation cap; displays a non-dismissible warning badge: **`PARTIAL TEXT — showing X of Y UTF-16 chars`**.
- **`PARTIAL_IMAGE_PREVIEW`:** Bounded/downscaled PNG preview + exact metadata (`actualWidth × actualHeight px`, Java `BufferedImage` type, `dpi`/`SourceRef` if `PageImage`); displays **`PARTIAL IMAGE PREVIEW — actual W×H px (preview W'×H')`**.
- **`BOUNDED_COLLECTION` / `TRUNCATED_BYTES`:** Prefix items/bytes + exact `actualCount` / `actualByteLength`; displays **`PARTIAL COLLECTION — showing N of M items`**.
- **`TEXTUAL_SUMMARY`:** Explicit `Operation`/type summary string (`javaType` + `summaryText`) when no structured preview exists; displays **`TEXTUAL REPRESENTATION ONLY — <javaType>`**.

**Safety rule:** Whenever `entryInput` has a non-`EXACT` representation, actions that reuse the observed input (`"Re-run in Playground"` / `"Copy full input JSON"`) are disabled with an explicit explanation (`"Entry input was partially recorded over IPC; re-run requires providing the original input or file"`).

### 3.3 Separation of Outcome, Effects, Duration, and Failure

In `CallDetailInspectorPane`, the four facets of a `CallObservation` are strictly separated into distinct visual regions (`STAGE-1.md:13`, `READINESS.md:19`, `files-documents.md:129`):
1. **Entry Input & Exit Outcome:** Shows pre-mutation `entryInput` alongside `exitOutcome`:
   - `Optional.empty()` / `null` (e.g., `ChoiceResult(Optional.empty())`, `Classification(Optional.empty())`, `Estimate(Optional.empty(), 0)`) renders explicitly as a neutral **`Absent / Empty`** state (`null` / `Optional.empty`), visually distinct from **`THROWN FAILURE`** (`IOException`, `IllegalArgumentException`, etc.) and from `AllocationStatus.INFEASIBLE` / `NODE_LIMIT` / `TIME_LIMIT`.
2. **Reported Effects (`reportEffect`):** Dedicated section listing only the explicit strings emitted by *this* `callId` (`files.write-text`, `files.copy`, `computer.apps.launch`, `computer.program.run`, `computer.clipboard.write`, etc.). If `effects` is empty, state `"No effects reported by this call (unreported Java code side effects are not inferred)"`. Optionally show a secondary badge `"Descendant calls reported K effects"` linking to those child nodes without attributing them to the parent.
3. **Explicit Routine Logs:** Dedicated chronological table of JUL records (`timestamp`, `level`, `message`) emitted within this `callId`.
4. **Call Identity & Timing:** `sessionId`, `executionId`, `callId`, `parentCallId`, `threadName`, declared `operationId` vs `implementationId` & `familyInterface`, `startedAt`, `endedAt`, and `elapsedNanos` (formatted e.g. `142.3 ms` with exact `142,318,400 ns` tooltip; noting when duration includes waiting on `owner.ask` or an implementation permit such as OCR/Vosk/Qwen).

### 3.4 Modular Reusable Presentation Components

To keep frontend components modular, replaceable, and shared identically across ordinary invocation/activity and the Playground (`STAGE-1.md:16,18`, `DECISIONS.md:15-16`, `BRIEF.md:16`), define five presentation components under a pure-presentation boundary (consuming immutable frontend DTOs, zero socket/core coupling):

| Component | Responsibility | Reused Where |
|---|---|---|
| `ExecutionActivityList` | Filterable list/table of `ExecutionSummary` rows with status badges, session/origin tags, duration, call/effect counts | Welcome (compact recent strip), Activity view (full), Playground (run picker / history drawer) |
| `CallObservationTreeView` | Hierarchical `TreeTableView` of `CallObservation` nodes (`callId`/`parentCallId` + `<unbound-thread>` top-level items), duration bar, operation/impl identity, status & effect badges | Ordinary Execution Inspection, Playground Execution Drill-Down (per pinned run) |
| `CallDetailInspectorPane` | 4-facet inspector for a selected `CallObservation` (Input/Outcome via `TypedValueView`, Reported Effects & Routine Logs, Identity/Timing Metadata, Inline `PendingInteractionCard` when waiting) | Ordinary Execution Inspection, Playground Execution Drill-Down |
| `TypedValueView` | Extensible registry mapping `(javaType / operationId / value shape)` → focused structured/visual JavaFX node + **Raw JSON** toggle + honest `PARTIAL` warning banner | Ordinary Invocation immediate outcome preview, `CallDetailInspectorPane`, Playground single/comparison renderers |
| `PendingInteractionCard` & `PendingInteractionQueue` | Non-blocking prompt card with `executionId`/`callId` correlation link, draft preservation on invalid reply, stale handling | Global non-modal banner, Pending Interactions drawer, Inline inside `CallDetailInspectorPane` |

**Extensibility contract for new Operations (`STAGE-1.md:5,18`, `PRODUCT.md:21`):** `TypedValueView` registers renderers by declared Java type / structural shape (e.g., `RankedResult`, `EvidenceResult`, `OcrResult`), with a built-in fallback renderer that formats any unknown Java record/list/map/scalar as a collapsible structured key-value tree + Raw JSON view. Adding a new Operation in Stage 1 or Stage 2 requires zero dashboard changes unless a custom visualization is desired, in which case a single renderer implementation is registered for its record type.

---

## 4. Playground Experimentation & Comparison

### 4.1 Ordinary Execution Reuse (No Separate Experiment Runtime)

Per `BRIEF.md:16`, `STAGE-1.md:16`, and `DECISIONS.md:15`:
- The Playground has **no** separate execution engine, shadow registry, or experiment datastore.
- Every run started from the Playground dispatches an ordinary `operation.invoke` request to the resident core, receives an ordinary `executionId`, is tracked in `execution.list`, and is inspected via `execution.inspect`.
- Runs launched from the Playground remain ordinary executions visible in Activity and persisted in JUL logs (recoverable across dashboard detach/reconnect and viewable after core restart).

### 4.2 Supported Experimentation Workflows

The Playground workspace organizes **Comparison Slots** (`Slot A`, `Slot B`, optional `Slot C+`) backed by two entry paths:

1. **Launch & Compare (Experiment Runner):**
   - **Axis 1 — Compare Implementations (Family or Equivalent Domain):**
     - Select a family (`RankText`, `RetrieveText`, `ChooseText`, `ExtractEvidence`, `SummarizeText`, `ReformulateText`, `ClassifyExamples`, `RecognizeImageText`, `TranscribeSpeech`) or a group of Operations sharing compatible semantics (`compare.exact` / `compare.edit` / `compare.tokens` / `compare.e5`; `judge.text-condition` vs `judge.support.qwen`; `estimate.mean` vs `estimate.median`; `match.keys` vs `match.weighted`).
     - Select 2+ available implementations (showing availability status—e.g., if `rank.e5` or `text.summarize.qwen` is disabled/missing model, display its unavailable state clearly rather than hiding why it cannot run; `semantic-selection.md:78`, `text-transformation.md:102`).
     - Enter the input **once** using the shared ordinary invocation input form (for matching input records like `SelectionRequest`, `EvidenceRequest`, `SummaryRequest`, `ClassifyExamplesRequest`, `TextPair`, `Observations`), or adjust per-slot input fields where contracts differ (e.g., `PatternExtractionRequest.regex` for `text.extract.regex` vs `EvidenceRequest.criterion` for `text.extract.qwen`; `JudgeRequest.criterion` vs `EvidenceClaim.claim`).
     - Click **Run Selected (N)** → sends N ordinary `operation.invoke` requests (each with its chosen `operationId` / `selectedImplementation`), pins the returned `executionId`s into Slots A, B, … as they run concurrently or sequentially (e.g., Qwen's `--parallel 1` slot serializes in core while lexical runs finish immediately; `text-transformation.md:98`).
   - **Axis 2 — Compare Arguments (Same Operation):**
     - Pick one Operation (e.g., `documents.render-pdf-page`, `allocate.feasible.search`, `recognition.ocr.tesseract`, `text.summarize.extractive`).
     - Clone Slot A's input into Slot B, modify specific arguments (e.g., `dpi: 150` vs `300`; `maxNodes: 100` vs `100_000`; `layout: AUTO` vs `SPARSE_TEXT`; `focus: "Cost"` vs `""`), and run both.
   - **Axis 3 — Compare Routine Revisions Across Edits:**
     - Pin an earlier execution `e1` of `routine-42` (even from before a `routine.save` + reload/core restart!).
     - After saving and activating the revised `routine-42`, click **"Re-run Slot A's input with current Routine"** (enabled whenever `e1`'s entry input is `EXACT`) → dispatches `operation.invoke("routine-42", e1.entryInput)` yielding `e2`, and pins `e2` in Slot B for side-by-side comparison of outputs, nested call trees, timings, and reported effects.

2. **Pin Any Existing Execution:**
   - From `ExecutionActivityList` or `execution.inspect`, any execution (`COMPLETED`, `FAILED`, `RUNNING`, `WAITING_OWNER`, or prior-session `COMPLETED`/`FAILED`) can be pinned to any Playground slot via **"Compare in Playground"**.

### 4.3 Side-by-Side Execution Comparison Layout

For 2+ pinned executions (`Slot A`, `Slot B`, …):
1. **Comparison Summary Table (Top Strip):**
   - Columns per slot: `executionId` (+ `sessionId` if different), `operationId` / `implementationId`, `status`, `elapsedNanos` (plus delta/multiplier vs Slot A, e.g., `12.4 ms` vs `480.2 ms (+467.8 ms / 38.7×)`), `observedCallCount`, `effectCount`, and outcome/failure headline.
   - Failures (`FAILED`) render their `exceptionClass` and `message` side-by-side with successful slots (e.g., E5 rejecting >512 tokens while lexical succeeds) without breaking comparison.
2. **Outcome Comparison View (Type-Aware Visual/Structured Diff):**
   - Automatically selects the **Comparison Renderer** matching the root outputs (or lets the owner pick any nested `CallObservation` from each slot to compare, e.g., comparing the nested `rank.lexical` call inside `choose.ranked.lexical` against `rank.e5` inside `choose.ranked.e5`!).
   - Also provides a **Raw JSON Side-by-Side / Line Diff** tab for any pair of outputs (using unified/split text diff on canonicalized JSON).
3. **Call Tree Drill-Down:**
   - Synchronized or side-by-side `CallObservationTreeView` + `CallDetailInspectorPane` instances so the owner can inspect why two Routines or implementations diverged at a specific nested call, effect, or duration.

### 4.4 Concrete Visual & Structured Representations by Actual Operation Data Type

Every visual and structured representation below derives **strictly** from actual Stage 1 Operation input/output records in `documentation/design/operations/*.md` (joining entry input and exit output only within the same observed `CallObservation`, never fabricating provenance or confidence):

| Operation Data Type(s) | Single-Execution View (`TypedValueView`) | 2+ Execution Comparison View (Playground) | Contract Safeguards & Labels |
|---|---|---|---|
| **`Score` / `ScoredId` / `RankedResult` / `RetrievedResult`** (`semantic-selection.md:17-21`) | Horizontal score bar chart + table (`Rank`, `id`, `score.value`, `score.measure`). Joins `id` with `entryInput.candidates`/`collection` (`text`, `aliases`) when available. | **Rank-alignment bump table** keyed by `id`: shows `(Rank A, Score A)` vs `(Rank B, Score B)`, `Rank Δ` (`▲`/`▼`), and top-k overlap. | **Never** treat `Score.value` as calibrated probability (`semantic-selection.md:30,87`). Show `score.measure`; compute numeric `Score Δ` **only** when `measure` is identical, otherwise compare ranks with an explicit `"Different measures — raw scores not directly comparable"` notice. |
| **`TextSpan` / `EvidenceResult` / `SummaryResult` / `TextRange` / `Judgment`** (`text-transformation.md:13,31,53`, `semantic-selection.md:130-131`) | Renders each `entryInput.sources` `TextPart` (`sourceId`, `text`) with inline color-coded highlights at exact UTF-16 half-open `[start, end)` intervals (`TextRange` on `evidence` for `Judgment`). Synchronized span list (`sourceId`, `[start, end)`, `text`); click-to-scroll. `SummaryResult` also shows summary `text` + `maxChars` meter + `excerpts` count. | Dual-lane / overlay highlights on shared `sourceId` text distinguishing **Slot A only**, **Slot B only**, and **Overlapping/Matched** spans; side-by-side summary `text` + length/excerpt comparison (`extractive` vs `qwen` where `excerpts` is empty). | Half-open UTF-16 `String` indices only (`text-transformation.md:16`); surrogate-pair-safe JavaFX range highlighting. Explicitly note `"Abstractive summary: excerpts empty by contract"` when `text.summarize.qwen` runs (`text-transformation.md:58`). |
| **`TextEdits` (`LineEdit` / `LineRange`)** (`files-documents.md:40-42`) | Reconstructed unified or split **line-diff view** from `entryInput` (`TextVersions(before, after)`) and `LineEdit(before, after)`: red `-` removed, green `+` inserted, amber `~` replaced, collapsible unchanged gaps; 0-based indices (+ optional 1-based line gutter). | Side-by-side diff summaries (`+ins / -del / ~rep` counts) and synced diff panes. | Indices are 0-based half-open line indices (`startInclusive..endExclusive`) in original `before`/`after` lists (`files-documents.md:108`). |
| **`OcrResult` (`OcrWord`)** (`recognition.md:15-18`) | Split pane: (Left) interactive canvas rendering input image (if available) or `imageWidth × imageHeight` coordinate frame with exact pixel bounding boxes `(left, top, width, height)` for each `OcrWord`, clickable/hoverable with `confidence` tooltip; (Right) `OcrResult.text` preserving line breaks + `OcrWord` table. | Side-by-side image+box canvases + line-level text diff of `OcrResult.text` + word count / non-null confidence summary. | Pixel coords relative to raster top-left; `confidence` is nullable `[0,1]` (render `"N/A"` when `null`, never fabricate); `OcrWord.text` is an engine token, not a substring offset into `OcrResult.text` (`recognition.md:39`). |
| **`Transcript` (`SpeechWord`)** (`recognition.md:22-24`) | Horizontal proportional **time-axis strip** (`0.00s`..max `endSeconds`) plotting `SpeechWord` blocks (`startSeconds`..`endSeconds`) + full `Transcript.text` + sortable word-time table (`text`, `startSeconds`, `endSeconds`, `confidence`). | Stacked time-aligned word strips + side-by-side transcript text / word count comparison. | Timestamps are recording seconds (`recognition.md:39`); nullable `confidence` labeled `"N/A"` if null; empty word list allowed if engine omits locations. |
| **`AllocationResult` (`AllocationStatus`, `Placement`, `visitedNodes`)** (`learning-structural.md:140-143`) | Distinct status banner (`FEASIBLE`, `INFEASIBLE`, `NODE_LIMIT`, `TIME_LIMIT`) + **Destination Utilization** stacked horizontal bars (`usedDemand / capacity`, assigned item IDs) joined from `entryInput` (`AllocationRequest`) + `visitedNodes` vs `maxNodes`. | Side-by-side status, `visitedNodes`, `elapsedNanos`, and destination utilization bars. | **`NODE_LIMIT` and `TIME_LIMIT` must explicitly state `"Search stopped at budget — NOT proven infeasible"`** (`learning-structural.md:141,146`). |
| **`Estimate` (`Optional<BigDecimal>`, `count`) & `MeanState`** (`learning-structural.md:76-79`) | Exact plain-decimal `BigDecimal` readout (no IEEE-754 `double` conversion!), `count`, and explicit `"Empty sample (count = 0)"` when `Optional.empty()`. Optional input distribution strip from `Observations.values`. | Side-by-side exact `BigDecimal` cards + exact `BigDecimal.subtract()` difference (`Slot B - Slot A`) and `count` comparison. | Never round or convert `BigDecimal` to `double` (`learning-structural.md:91,162`). |
| **`BufferedImage` / `PageImage`** (`files-documents.md:38,129`, `computer-interaction.md:110`) | Zoomable/pannable image viewport (`Fit`, `100%`, zoom control) + metadata strip (`width × height`, Java image type, `dpi` & `SourceRef(path, pageNumber)` for `PageImage`). | Side-by-side synchronized zoomable image viewports + pixel dimensions, `dpi`, and render duration comparison. | When core returns a bounded preview, show prominent **`PARTIAL / DOWNSCALED PREVIEW`** banner with actual dimensions vs preview dimensions (`files-documents.md:129`). |
| **`ProgramResult` (`CapturedText`, `ProgramCompletion`, `exitCode`)** (`computer-interaction.md:74-79`) | Status header (`PID`, `completion`: `EXITED`/`TIMED_OUT`, `exitCode` or `null`, `processAliveAtReturn` warning) + separate `stdout` and `stderr` monospace panes with explicit `truncated`, `complete`, and `decodingReplacement` flag badges. | Side-by-side status/exitCode/duration + line diff of `stdout` and `stderr` streams. | Note `"Stream ordering between stdout and stderr is not guaranteed"` (`computer-interaction.md:84`). |
| **Other Stage 1 Types (`ChoiceResult`, `OwnerChoice`, `Classification`, `EvidenceVerdict`, `Correspondences`, `WeightedMatch`, `NbModel`, `SparseText`, `DenseText`, `DiscoverFilesResult`, `ApplicationCatalog`, `ProcessSnapshot`, `SystemObservation`, `DocumentTextResult`, `FileInfo`, receipts, `byte[]`)** | Choice/Classification/Verdict: explicit resolution pill vs `Optional.empty()`/`UNDETERMINED`. Match: paired table + unmatched lists + `totalWeight`. Discovery/Processes/System/Catalog: filterable tables + `problems`/`incompleteSources`/`limitReached` banners. `DocumentTextResult`: part/page tabs (`SourceRef`). `SparseText`/`DenseText`/`NbModel`: profile, SHA-256, token/count tables, 384-dim norm & preview. `byte[]`: length + Base64/hex preview. | Side-by-side structured diff / key-matched comparison (e.g., matched pairs gained/lost in `Correspondences`, label agreement in `Classification`/`ChoiceResult`, file count/problem differences in `DiscoverFilesResult`). | Preserve exact Java/JSON types, null/empty distinctions, and explicit partial banners throughout. |

---

## 5. Reconciliation Items for `APPLICATION-TECHNICAL.md`

The current `APPLICATION-TECHNICAL.md` (lines 48–92) and `core-ipc/REPORT.md` establish the two-process protocol and core methods, but leave five concrete details underspecified for implementing the dashboard's Activity, Inspection, Interaction, and Playground workflows. **Do not treat these as unilaterally decided**—reconcile the following with `APPLICATION-TECHNICAL.md`:

### 5.1 Execution Identification Across Core Restarts & `execution.list` / `execution.inspect` Pagination & Filtering

- **Cross-session `executionId` disambiguation:** `APPLICATION-TECHNICAL.md:45,48,89` illustrates `executionId: "e1"` and notes JUL logs remain inspectable after core restart. If `executionId` resets to `"e1"` on core restart, `execution.inspect({"executionId":"e1"})` becomes ambiguous across sessions.
  - **Proposal to reconcile:** Either make `executionId` globally unique across restarts (e.g., UUID or `<sessionId>-<seq>`) **or** require/accept optional `sessionId` in `execution.inspect` params (`{"sessionId":"...","executionId":"..."}`, defaulting to current `sessionId` when omitted).
- **`execution.list` filter & pagination contract (`APPLICATION-TECHNICAL.md:56`):** Currently described only as `"Execution ID/filter; current run summary and recorded call observations"`.
  - **Proposal to reconcile:** Fix request params `{ "sessionScope": "CURRENT" | "ALL", "statuses": [...], "rootOperationId": "...", "limit": 100, "cursor": "..." }` and response `{ "currentSessionId": "...", "executions": [ExecutionSummary...], "nextCursor": "..." | null, "hasMore": boolean }`, including `<unbound-thread>` entries when present and classifying prior-session runs lacking a root exit record as `INTERRUPTED`.
- **`execution.inspect` pagination for large call trees (`APPLICATION-TECHNICAL.md:56,89`):** Routines looping over hundreds of files/pages can generate hundreds or thousands of `CallObservation` entries (`computer-interaction.md:146` cites 164 calls in a single #19 proof run), risking NDJSON frame/memory spikes.
  - **Proposal to reconcile:** Support paginated/bounded inspection `{ "sessionId": "...", "executionId": "...", "offset": 0, "limit": 200 }` returning `{ "execution": ExecutionSummary, "observations": [CallObservation...], "totalCalls": int, "hasMore": boolean }`, plus optional single-call lookup `{ "callId": "..." }` if needed for deep inspection.

### 5.2 Wire Representation & Caps for Partial / Bounded Observation Values

- `APPLICATION-TECHNICAL.md:33,91` and `files-documents.md:129` require bounding large IPC payloads and **labeling partial or textual representations honestly**, without specifying the JSON structure or cap sizes.
- **Proposal to reconcile:** Define an explicit `ObservedValue` JSON envelope for `CallObservation.entryInput` and `CallObservation.exitOutput` in `execution.inspect` (and JUL logs), distinct from raw user JSON maps:
  ```json
  {
    "javaType": "java.awt.image.BufferedImage",
    "representation": "EXACT" | "PARTIAL_IMAGE_PREVIEW" | "TRUNCATED_TEXT" | "BOUNDED_COLLECTION" | "TRUNCATED_BYTES" | "TEXTUAL_SUMMARY",
    "value": ...,
    "metadata": {
      "actualWidth": 4120,
      "actualHeight": 5840,
      "previewWidth": 800,
      "previewHeight": 1134,
      "actualLength": 182450,
      "shownLength": 4096,
      "actualCount": 1420,
      "shownCount": 100,
      "reason": "Exceeds IPC observation limit"
    }
  }
  ```
- **Reconcile concrete Stage 1 core caps:** Confirm numeric defaults in `APPLICATION-TECHNICAL.md` (suggested starting bounds: max NDJSON line size e.g. `4 MiB`, max inline `String` per observed value `32,768` UTF-16 chars, max inline `byte[]` `65,536` bytes, max inline `BufferedImage` lossless PNG `512 KiB` or downscaled preview `<= 1024 px` max edge, max inline collection elements `200`). Note: live in-process Java calls remain unclipped (`CALLABLES-TECHNICAL.md:131`).

### 5.3 Retained-Result Reuse & Direct Large-File Inspection Without Object Handles

- `STAGE-1.md:14` requires using a result retained by one execution in a later execution, while `APPLICATION-TECHNICAL.md:77` and `files-documents.md:129` reject a universal datastore or object handle registry.
- **Proposal to reconcile:**
  - Confirm that when a direct invocation or Playground run needs to inspect or pass a large retained artifact (e.g., an `NbModel` JSON file, `DenseText` JSONL file, or saved PNG from `files.write-text` / `files.write-bytes`), the dashboard uses existing path-based Operations (`files.properties`, `files.read-text`, `computer.image.read`) or passes the retained `Path` string directly into follow-up `operation.invoke` requests.
  - Reconcile the UI rule that `"Re-run / Tweak in Playground"` is enabled **only** when `entryInput.representation == "EXACT"`, never silently re-invoking with a `PARTIAL` or `TRUNCATED` observation snapshot.

### 5.4 Advisory Event & Interaction Enrichments

- **`interaction.pending` & `interaction.requested` (`APPLICATION-TECHNICAL.md:57,59`):** Include `rootOperationId` (nullable/string) and `requestedAt` (`Instant`) alongside `{interactionId, executionId, callId, prompt, answerType}` so non-blocking toast banners can immediately display *which* Routine/Operation is asking without waiting for a separate `execution.list` round-trip.
- **`interaction.resolved` vs `execution.changed`:** Reconcile whether the core emits an optional advisory `interaction.resolved` event (`{interactionId, executionId}`) when an interaction is completed (useful when multiple clients are attached), or whether clients rely solely on `execution.changed` + `interaction.pending` refresh.
- **`execution.changed` payload (`APPLICATION-TECHNICAL.md:59`):** Reconcile exact fields `{sessionId, executionId, status, observedCallCount, effectCount, updatedAt}` so the Activity view can update summary badges cleanly while coalescing `execution.inspect` calls.

### 5.5 Core Stop / Restart / Activation IPC Methods

- `APPLICATION-TECHNICAL.md:21-22,61` requires owner-controlled stop/restart (on incompatible core handshake or Routine activation) and `core-ipc/REPORT.md:13` proved a `core.shutdown` IPC method, yet `core.shutdown` (and any live `routine.reload` method if reload-in-place is chosen over core restart) is not yet listed in `APPLICATION-TECHNICAL.md:50-59`. Reconcile exact method names and error responses in `APPLICATION-TECHNICAL.md`.
