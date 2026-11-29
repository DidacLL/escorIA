# Dashboard Plan #51 — integration and boundary reconciliation

Working note for coordination; not part of the Plan text. Frontend design: `documentation/design/DASHBOARD.md`. Contributions (unchanged, at `8544718`): `.agents/worker/dashboard-design/` — `OWNER-EXPERIENCE.md` (#52), `INVOCATION-AND-EXPERIMENTATION.md` (#53), `CONFIGURATION.md` (#55). Review: `.agents/maintenance/dashboard-design/REVIEW.md` (#54, `1d2aa13`).

## Dependency direction

escorIA's functionality, configuration, callable contracts and core IPC are owned by `ARCHITECTURE.md`, `CALLABLES.md`, `APPLICATION.md`, `CALLABLES-TECHNICAL.md`, `APPLICATION-TECHNICAL.md` and `documentation/design/operations/`. Neither technical contract cites or delegates authority to `DASHBOARD.md`. The dashboard consumes those interfaces over IPC and shares only the pure Java callable API types (public request/result `record`s, `enum`s and `OperationCall` family interfaces).

## Core contract audit (retained vs removed)

| Item | Disposition |
|---|---|
| Downward references to `DASHBOARD.md` in `APPLICATION-TECHNICAL.md` / `CALLABLES-TECHNICAL.md` | **Removed.** Core and callable specs are frontend-independent. |
| 13-kind `inputShape` UI-widget DSL, `settingsPage` links and `preferred` flags on `operation.list` | **Removed from core.** `operation.list` exposes callable facts (`id`, `kind`, optional `name`/`description`, Java `inputType`/`outputType`, optional `family`, `directInputSupported`). The dashboard derives forms locally from shared Java callable API types plus modular frontend `PresentationCatalog` adapters and Raw JSON mode. |
| `api.reference` RPC and `catalog.changed` event | **Removed from core.** `ApiReferencePane` reads the packaged shared Java callable API module and `operation.list` locally; projections refresh via snapshot queries. |
| `settings.list` / `pageKey` GUI page registry, `routineRevision` in `RuntimeBindings.observe`, and `savedRevision` / `STALE_REVISION` protocol | **Removed from core.** `RuntimeBindings.observe` and `CALLABLES-TECHNICAL.md` reload-vs-restart latitude remain intact. |
| `core.shutdown`, `routine.list` / `routine.reload`, `preference.get`/`set`, `config.get`/`save`, `(sessionId, executionId)` + paged/`callId` inspection, standard direct-conversion parity on standalone Routines, and body-relative compiler diagnostic offsets | **Retained as minimal refinements in owning specs** (`APPLICATION-TECHNICAL.md`, `CALLABLES-TECHNICAL.md`): enable existing Stage 1 and Operation capabilities (clean owner stop, reopening non-callable saved Routines, reload activation option, IPC access to family preferences and Operation-defined settings, bounded reachability of all retained nested calls/values across sessions, direct invocation of `Path`/record standalone Routines, and wrapper-adjusted compiler offsets). |

## Review `#54` findings under restored boundaries

- **F1 (retained call/value reachability):** `execution.inspect` supports bounded call pagination (`cursor`, `limit`) and single-call lookup (`callId`) in `APPLICATION-TECHNICAL.md`; `ExecutionInspector` walks pages and loads full single-call detail on selection.
- **F2 (JavaFX `TextInputControl` CR/control-character loss):** handled strictly in the JavaFX frontend (`DASHBOARD.md` §§7.1, 7.3, 14.1; verified by `DashboardProofs.java` checks `E1`–`E7`, 28/28 passing) via authoritative model strings, `paste()` interception into JSON-escaped mode, and UTF-16 offset mapping onto CRLF-mapped / Control-Picture display or escaped views.
- **F3 (configured applications `name`, chooser `lead <= score span`, optional stopword files):** `ConfigurationView` consumes the exact schemas and bounds owned by `computer-interaction.md`, `semantic-selection.md` and `text-transformation.md` via `config.*` and ordinary file paths.
- **F4 (nullable vs optional inputs, Raw JSON mode, `Path`-input standalone Routines):** `APPLICATION-TECHNICAL.md` applies standard direct conversions uniformly to built-ins and standalone Routines; `InputEditor` maps shared Java types + frontend Operation adapters (including `documents.text` `charset: null` and `Optional` toggles) alongside **Form \| Raw JSON** mode.
- **IPC clarifications:** `routine.save` preserves `APPLICATION-TECHNICAL.md`'s active-definition status return; `api.reference` is eliminated in favor of the shared Java callable API module.
