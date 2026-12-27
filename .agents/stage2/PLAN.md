# Stage 2

**Objective:** Develop escorIA's everyday assistance, product experience, and useful computational functionality on the Stage 1 application. Target code freeze: **Jan 7–8, 2027** (TFG deadline Jan 10).

**Primary sources (read these and actual Java code — not old PR threads or AI summaries):**
[NORTHSTAR](../../NORTHSTAR.md) · [PRODUCT](../../documentation/PRODUCT.md) · [ARCHITECTURE](../../documentation/ARCHITECTURE.md) · [TECHNICAL-DECISIONS](../../documentation/TECHNICAL-DECISIONS.md) · [INPUTS-OUTPUTS](../../documentation/INPUTS-OUTPUTS.md) · [DRIFT](../DRIFT.md) · [COORDINATION](COORDINATION.md).

## Rules for all contributors

- **One branch / one PR per domain area.** Work only inside your domain's owned paths. Never push directly to `stage2`.
- **Autonomy:** Make ordinary Java engineering decisions directly. Escalate to the engineer only for changes to `Operation`/`Routine`/`Run`/`Family`/`Trigger` contracts, `NORTHSTAR`/`ARCHITECTURE`, CI, visual identity, or merging into `stage2`/`main`.
- **Issues vs PRs:** Issues describe problems and outcomes only — do not put PR numbers inside issues or hardcode mutable issue/PR checklists in plans. Query GitHub live when needed. Open issues are not a mandatory release checklist.
- **Verification & CI discipline:** Keep pipeline CI (`java.yml`) strictly to lean, fast contract and build-integrity tests — run heavy local capability probes (models, PDFs, GUI, experiments) locally on demand. Self-written tests prove compilation, not good design: inspect your diff critically for boundary leaks, concurrency bugs, and bloat.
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

## Shared Core contracts (`stage2-core` — lands first)

Read first: `Core.java`, `Run.java`, `RunExecutor.java`, `OwnerNotifications.java`, `Database.java`, `CoreEndpoints.java`, `schema.sql`, `WindowsAppWindows.java`, `DesktopAccess.java`.

1. **Triggers:**
   - `public abstract class Trigger implements AutoCloseable` in `escoria.core` (non-generic): an instantiated and persisted `Trigger` holds its `UUID id`, `String name`, bound `Class<? extends Operation<?, ?>>`, optional input, and `enabled` state, with `protected final void fire(Object eventData)` invoking the bound Operation through `Core`. No separate association class/table, no `.properties` trigger registry, and no string-prefix ID encoding/parsing.
   - Persisted in `escoria.db` alongside declared event names.
   - Subclasses cover named events (`EventTrigger`, matched against events emitted via Core/`CoreClient`), directory watching (`DirectoryTrigger`, replacing hardcoded `DocumentInbox`), global hotkeys (`HotkeyTrigger`), and schedules (`ScheduleTrigger`). Shared OS/timer listeners run only while enabled triggers of that kind exist.
   - Expose trigger management and event declaration/emission over `CoreEndpoints` / `CoreClient`.
2. **Ongoing-Run termination:**
   - Support stopping an active Run (`Run.stop()` + `Core.stopRun(UUID)` over `CoreEndpoints`/`CoreClient`).
   - On `Core.stop()`, emit shutdown event if listeners exist, stop accepting new requests/triggers, interrupt non-checkpointed active Runs, and await completion with a bounded grace period while preserving checkpointed `ResumableRoutine`s.
3. **Notification control:**
   - `Core.notifyOwner(String)` returns the notification `UUID` already generated in `OwnerNotifications`. Add `updateNotification(UUID, String)` and `withdrawNotification(UUID)`.
4. **RoutineSource compound inputs:**
   - Optional compound input record support in `RoutineSource` / `RoutineCompiler` if justified by Routine authoring needs.
5. **Toolkit OS helpers (`escoria.toolkit`, plain Java helpers — not Operations):**
   - `WindowsAppWindows`: window bounds and window-at-point lookup.
   - `DesktopAccess` / desktop input helpers: window capture and desktop input where needed by concrete Routines.

## Domain briefs

### `stage2-dashboard`
Read first: `Dashboard.java`, `HomeView.java`, `ActivityView.java`, `ConfigurationView.java`, `RoutineEditor.java`, `CoreClient.java`.
- Preserve `Playground`, `Routines` editor, `Activity`, and `ConfigurationView` (which already edits `configuration/` and `information/` directly).
- **Active Assistance:** manage all triggers via `CoreClient` (create from available triggers and declared events, edit optional input, toggle `enabled` live without restart, delete), clearly separated from executing Runs.
- **Home & organization:** owner-selected Home shortcuts (emitting Dashboard events via `CoreClient`), favorites, editable display titles preserving Java class names, and grouping so everyday Routines stand apart from internal Operations (`dashboard.properties`).
- **Activity & usability:** stop control on active Runs; clear resource readiness and failure reporting; readable Run history; OS capability discovery; owner interaction during Runs; clean Core startup/reconnection; selecting retained files where relevant; and plain-English Routine editor diagnostics.

### `stage2-companion`
Read first (authoritative design sources): the `stage2-design` branch (`.agents/stage2/design/`), [Interview §6 & §12](../../documentation/STAGE-2-PRODUCT-EXPANSION.md), [PRODUCT](../../documentation/PRODUCT.md), and [ARCHITECTURE](../../documentation/ARCHITECTURE.md). Treat existing code on `stage2-companion` as an **unaccepted first draft** to evaluate and revise against these sources — never as specification authority.
- **Established direction:** single-eyed geometric artificial life separating permanent morphology from temporary expressions and purposeful geometric animation, radial unfolding into framing/readable surfaces, brief emoji reactions, window framing/attachment, and continuous active-listening / push-to-talk support. The Companion is not a reduced Dashboard, not a chatbot UI, and not a button-remote menu. Closing Companion never stops Core or unrelated Runs.
- **Events:** declare and emit Companion interaction events (including attached window context when attached) through `CoreClient`. Companion never assigns or knows which Operations are bound; Dashboard manages all triggers.
- **Presentation:** present notifications, brief results, emoji reactions, and geometric expressions via Companion's own surfaces, `DesktopText`, and `DesktopForms` without adding Companion semantics to Core.

### `stage2-functionality`
Read first: `Operation.java`, `Routine.java`, `Family.java`, `RetainedInformation.java`, `ComputationalStateStore.java`, `DesktopForms.java`, `DesktopSelection.java`, `OcrRecognize.java`.
- Keep every stage modular (reusable Operations, Families where genuinely substitutable, composable Routines). Operations and Routines acquire context and perform actions directly in Java; `input` and `output` are not everything a computation uses or does.
- Areas meant to grow later ship real, working simpler implementations today — not throwaway demos and not abstract plugin frameworks.
- **Missing reusable Operations (open to what concrete Routines need):** local `llama.cpp`-backed Operations (currently absent from `core` — generation, logit/constrained selection, reranking, summarization, reformulation, extraction, semantic checks, etc.; **strictly forbidden:** never wrap `llama.cpp` behind an HTTP server / JSON transport), visual/spatial Operations (`OcrRecognize` word boxes, frame-diff, matching), speech synthesis (TTS), deterministic structural/temporal/quantity extractors, and incremental learning helpers.
- **Candidate everyday assistance directions (design and scope incrementally with the engineer; sharing `RetainedInformation` and `ComputationalStateStore`):**
  - Contextual Routine selection from active/attached window, `DesktopSelection`, structural cues, and retained usage history.
  - Personal information profile: field resolution + visual form filling (`DesktopAccess`/`OcrRecognize`/`WeightedMatch`/`DesktopForms`), and reversible text anonymization + optional semantic check before external services.
  - Modular personal recall (topic selection before per-topic retrieval) and practical experience capture/recall (problem, context, working solution).
  - Domain-specialized multi-level document extraction (distinct Routines per document category over snapshots/hashes, no filesystem sync).
  - Undated, deadline, and contextual reminders and change observation over files/text/numeric series (`LineDiff`, `BaselineDeviation`, `LinearTrend`, `StructuredPredicateEvaluate`).
  - Personal project tracking (stage, progress, where you left off, decisions, next steps).
  - Fast response with concurrent background local inference via `core.run(...)`, plus background Routines inspecting accumulated examples/outcomes across namespaces/Runs to propose topics or refit classifiers (`NaiveBayesFit`, `VectorCentroidFit`) after verifying against retained examples.

### `stage2-design`, `stage2-distribution`, `mcp`
- `stage2-design`: settle brand direction, visual identity, and layout polish with the engineer for Dashboard and Companion (`.agents/stage2/design/` on `stage2-design`).
- `stage2-distribution`: Windows MSI bundling Core, Dashboard, Companion, Javadoc, and resource-adapted default setup.
- `mcp` (after active experiments finish): rebase onto `stage2` and expose `triggers`, Toolkit Javadoc lookup, and `RetainedInformation`/config alongside the existing Core tools.
