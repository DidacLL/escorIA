# Stage 2

**Objective:** Develop escorIA's everyday assistance, product experience, and useful computational functionality on the Stage 1 application. Target code freeze: **Jan 7–8, 2027** (TFG deadline Jan 10).

**Primary sources (read these and actual Java code — not old PR threads or AI summaries):**
[NORTHSTAR](../../NORTHSTAR.md) · [PRODUCT](../../documentation/PRODUCT.md) · [ARCHITECTURE](../../documentation/ARCHITECTURE.md) · [TECHNICAL-DECISIONS](../../documentation/TECHNICAL-DECISIONS.md) · [INPUTS-OUTPUTS](../../documentation/INPUTS-OUTPUTS.md) · [DRIFT](../DRIFT.md) · [COORDINATION](COORDINATION.md).

## Rules for all contributors

- **One branch / one PR per domain area.** Work only inside your domain's owned paths. Never push directly to `stage2`.
- **Autonomy:** Make ordinary Java engineering decisions directly. Escalate to the engineer only for changes to `Operation`/`Routine`/`Run`/`Family`/`Trigger` contracts, `NORTHSTAR`/`ARCHITECTURE`, CI, visual identity, or merging into `stage2`/`main`.
- **Issues vs PRs:** Issues describe problems and outcomes only — do not put PR numbers inside issues. PRs reference issues (`Refs #...`). Open issues are not a mandatory release checklist.
- **Verification & CI discipline:** Keep pipeline CI (`java.yml`) strictly to lean, fast contract and build-integrity tests — keep local capability probes (models, PDFs, GUI, experiments) out of CI. Self-written tests prove compilation, not good design: inspect your diff critically for boundary leaks, concurrency bugs, and bloat; reserve independent anti-drift audits for milestone/pre-merge review rather than every commit.
- **Experiments lane (`stage2-experiments`, `stage2-mcp-experiments`):** Paired with the engineer and independent of other work. Do not block on it or touch it while runs are active.

## Domain areas

| Domain | Branch | Owned paths |
|---|---|---|
| Core | `stage2-core` | `local-protocol/`, `core/src/*/escoria/{core,application,toolkit}/`, `core/src/main/resources/` |
| Functionality | `stage2-functionality` | `core/src/*/escoria/{operations,families,routines}/` |
| Dashboard | `stage2-dashboard` | `dashboard/` |
| Companion | `stage2-companion` | `companion/` |
| Product design | `stage2-design` | `.agents/stage2/design/` |
| Distribution | `stage2-distribution` | `distribution/`, installer docs |
| Experiments | `stage2-experiments` / `stage2-mcp-experiments` | `experiments/`, `mcp/` |

Discover active PR numbers with `gh pr list --state open`.

## Shared Core contracts (`stage2-core` — lands first)

Read first: `Core.java`, `Run.java`, `RunExecutor.java`, `OwnerNotifications.java`, `Database.java`, `CoreEndpoints.java`, `schema.sql`, `WindowsAppWindows.java`, `DesktopAccess.java`.

1. **Triggers (`#156`):**
   - `public abstract class Trigger implements AutoCloseable` in `escoria.core`: holds `UUID id`, `String name`, `Class<? extends Operation<?, ?>> operationClass`, optional `Object input`, `volatile boolean enabled`, and `protected final void fire(Object eventData)` calling `core.run(operationClass, resolvedInput)` with `callerId = "trigger:" + id`.
   - One SQLite table `triggers(id, name, trigger_class, config_json, operation_class, input_json, enabled)` plus `declared_events(name, description)` in `escoria.db`.
   - Subclasses: `EventTrigger` (matches named events pushed via `core.emit(eventName, payload)` / `CoreClient.emit(...)`), `DirectoryTrigger` (shared `WatchService`, replaces hardcoded `DocumentInbox`), `HotkeyTrigger` (shared Win32 hotkey loop), `ScheduleTrigger` (shared `ScheduledExecutorService`). Shared OS listeners run only while enabled triggers of that kind exist.
   - `CoreEndpoints` / `CoreClient`: `getTriggers`, `saveTrigger`, `setTriggerEnabled`, `deleteTrigger`, `declareEvent`, `getEvents`, `emit`.
2. **Ongoing-Run termination (`#175`):**
   - `Run.stop()` interrupts the Run thread; `Core.stop()` stops `CoreServer`, closes `OwnerNotifications`, interrupts non-checkpointed active Runs, emits `core.shutdown`, closes triggers, and awaits completion with a bounded grace period (preserving checkpointed `ResumableRoutine`s). Expose `stopRun(UUID)`.
3. **Notification control (`#176`):**
   - `Core.notifyOwner(String)` returns the `UUID` already generated in `OwnerNotifications.register(...)`. Add `updateNotification(UUID, String)` and `withdrawNotification(UUID)`.
4. **RoutineSource compound inputs (`#159`):**
   - Optional compound input record support in `RoutineSource` / `RoutineCompiler` if justified by Routine authoring needs.
5. **Toolkit OS helpers (`escoria.toolkit`, plain Java helpers — not Operations):**
   - `WindowsAppWindows`: add `GetWindowRect` and `WindowFromPoint` (FFM on existing `user32.dll` lookup).
   - `DesktopAccess.captureWindow(handle)` + `DesktopInput` (thin `java.awt.Robot` mouse/keyboard helper).
   - **Local `llama.cpp` execution (`stage2-functionality`):** direct `ProcessBuilder` invoking owner-configured `llama-completion` / `llama-cli` (`llama.bin`, `llama.model`, `-ngl`, `-c`, `-t`, `--grammar-file`). **Forbidden:** never wrap `llama.cpp` behind an HTTP server/JSON transport, and do not overengineer custom native `llama.dll` bindings.

## Domain briefs

### `stage2-dashboard`
Read first: `Dashboard.java`, `HomeView.java`, `ActivityView.java`, `ConfigurationView.java`, `RoutineEditor.java`, `CoreClient.java`.
- Preserve `Playground`, `Routines` editor, `Activity`, and `ConfigurationView` (already edits `configuration/` and `information/` directly). Do not recreate already-merged `#124` editor work.
- **Active Assistance (`#171`):** manage all `triggers` via `CoreClient` (create from Core/Companion/Dashboard triggers and declared events, edit optional input, toggle `enabled` live without restart, delete), clearly separated from executing Runs.
- **Home & organization (`#130`, `#131`):** owner-selected Home shortcuts (firing Dashboard events via `CoreClient.emit(...)`), favorites, editable display titles preserving Java class names, and grouping so everyday Routines stand apart from internal Operations (`dashboard.properties`).
- **Activity & remaining findings (`#175`, `#133`, `#136`, `#137`, `#140`, `#142`, `#143`, `#144`, `#148`, `#139`):** stop button on active Runs (`#175`); resource readiness & failure clarity (`#136`); understandable Run history (`#140`); OS capability discovery (`#142`); owner interaction during Runs (`#143`); Core startup/reconnection (`#144`); selecting retained files where relevant (`#148`); optional `# key=value` template parsing in `ConfigFileStore` and plain-English editor diagnostics.

### `stage2-companion`
Read first (authoritative design sources): [Companion design landing](https://github.com/DidacLL/escorIA/blob/stage2-design/.agents/stage2/design/LANDING.md#companion--everyday-presence), `stage2-design` visual studies (`escorIA-design.html` §4–10, `escoria-concept.html`, `escorIA-vector-studies.zip`), [Interview §6, §12 & §12.1](../../documentation/STAGE-2-PRODUCT-EXPANSION.md#12-companion-functionality), [PRODUCT](../../documentation/PRODUCT.md), and [ARCHITECTURE](../../documentation/ARCHITECTURE.md). Treat existing code on `stage2-companion` as an **unaccepted first draft** to evaluate and revise against these sources — never as specification authority.
- **Established sketched direction:** single-eyed geometric artificial life separating permanent morphology from **temporary expressions** and purposeful **geometric animation**, radial unfolding into framing/readable surfaces, brief **emoji reactions** (§12.1), **window framing/attachment** (`WindowsAppWindows` `WindowFromPoint` / `GetWindowRect`), and **continuous active-listening / push-to-talk option** (§6.2, §12). The Companion is not a reduced Dashboard (keep its panel purposeful), not a chatbot UI, and not a button-remote menu. Closing Companion never stops Core or unrelated Runs. Preserve unrelated keys when writing `companion.properties`. Verify Windows packaging when changed.
- **Events (`#154`, `#161`):** declare Companion events (`CoreClient.declareEvent`) and emit them (`CoreClient.emit`) with attached window context (`pid`, `title`, `bounds`) when attached. Companion never assigns or knows which Operations are bound; Dashboard manages all triggers.
- **Surface, expressions & lifecycle:** present notifications, brief results, emoji reactions, and geometric expressions via Companion's own surfaces, `DesktopText`, and `DesktopForms` without adding Companion semantics to Core. Ongoing Companion-related Routines (such as continuous listening) check Companion's PID with `ProcessHandle`.

### `stage2-functionality`
Read first: `Operation.java`, `Routine.java`, `Family.java`, `RetainedInformation.java`, `ComputationalStateStore.java`, `DesktopForms.java`, `DesktopSelection.java`, `OcrRecognize.java`.
- Keep every stage modular (reusable Operations, Families where genuinely substitutable, composable Routines). Operations and Routines acquire context and perform actions directly in Java; `input` and `output` are not everything a computation uses or does.
- Areas meant to grow later ship real, working simpler implementations today — not throwaway demos and not abstract plugin frameworks.
- **Missing reusable Operations (open to what concrete Routines need):** `llama.cpp`-backed Operations (currently absent from `core` — generation, logit/constrained selection, reranking, summarization, reformulation, extraction, semantic checks, etc.), visual/spatial Operations (`OcrRecognize` word boxes, frame-diff, matching), speech synthesis (TTS), deterministic structural/temporal/quantity extractors, and incremental learning helpers.
- **Everyday assistance Routines (sharing `RetainedInformation` and `ComputationalStateStore`):**
  - Contextual Routine selection from active/attached window, `DesktopSelection`, structural cues, and retained usage history.
  - Personal information profile: field resolution + visual form filling (`DesktopAccess`/`DesktopInput`/`OcrRecognize`/`WeightedMatch`/`DesktopForms`), and reversible text anonymization + optional semantic check before external services.
  - Modular personal recall (topic selection before per-topic retrieval) and practical experience capture/recall (problem, context, working solution).
  - Domain-specialized multi-level document extraction (distinct Routines per document category over snapshots/hashes, no filesystem sync).
  - Undated, deadline, and contextual reminders and change observation over files/text/numeric series (`LineDiff`, `BaselineDeviation`, `LinearTrend`, `StructuredPredicateEvaluate`).
  - Personal project tracking (stage, progress, where you left off, decisions, next steps).
  - Fast response with concurrent background local inference via `core.run(...)`, plus background Routines inspecting accumulated examples/outcomes across namespaces/Runs to propose topics or refit classifiers (`NaiveBayesFit`, `VectorCentroidFit`) after verifying against retained examples.

### `stage2-design`, `stage2-distribution`, `mcp`
- `stage2-design`: settle brand direction, visual identity, and layout polish with the engineer for Dashboard and Companion ([design landing](https://github.com/DidacLL/escorIA/blob/stage2-design/.agents/stage2/design/LANDING.md)).
- `stage2-distribution`: Windows MSI bundling Core, Dashboard, Companion, Javadoc, and resource-adapted default setup (`#160`, `#144`).
- `mcp` (after active experiments finish): rebase onto `stage2` and expose `triggers`, Toolkit Javadoc lookup, and `RetainedInformation`/config alongside the existing 14 Core tools.
