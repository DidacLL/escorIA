# Stage 1 dashboard design — coordination

**Plan branch:** `plan/stage1-dashboard-design` (branched from post-PR-#49 `origin/main` at `47a852f093f0cea571968c95320cd4f1925065c2`)  
**Plan brief:** [BRIEF.md](BRIEF.md) (do not modify the approved Plan wording without direct agreement with the engineer)

## Accepted starting basis

- Product and Stage 1 boundary: `NORTHSTAR.md`, `documentation/PRODUCT.md`, `STAGE-1.md`, `.agents/pm-peer/stage1/DECISIONS.md`
- Architecture and technical contracts: `documentation/ARCHITECTURE.md`, `documentation/design/CALLABLES-TECHNICAL.md`, `documentation/design/APPLICATION-TECHNICAL.md`, `documentation/design/TECHNOLOGY.md` (section 11), `documentation/design/READINESS.md`
- Repertoire and Operation contracts: `documentation/design/INITIAL-REPERTOIRE.md`, `documentation/design/operations/README.md`
- Prior proof evidence: PR `#19` (`.agents/worker/technical-feasibility/javafx-windows/REPORT.md`, `core-ipc/REPORT.md`, `packaged-routine/RESULT.md`) and PR `#38` (`.agents/worker/operation-design/windows-proof/REPORT.md`)
- Historical drift precedents: `.agents/DRIFT.md`

## Scoped investigation outputs

All worker investigation outputs are scoped under `.agents/worker/dashboard-design/`:

| # | Investigation | Output path |
|---|---|---|
| 1 | Application experience | `.agents/worker/dashboard-design/01-application-experience.md` |
| 2 | JavaFX engineering | `.agents/worker/dashboard-design/02-javafx-engineering.md` |
| 3 | Operation accessibility and presentation | `.agents/worker/dashboard-design/03-operation-accessibility-presentation.md` |
| 4 | Activity, outcomes and experimentation | `.agents/worker/dashboard-design/04-activity-outcomes-experimentation.md` |
| 5 | Configuration, information and resources | `.agents/worker/dashboard-design/05-configuration-information-resources.md` |
| 6 | Routine authoring | `.agents/worker/dashboard-design/06-routine-authoring.md` |

Targeted candidate proof scripts, command logs, environment records, actual results and limitations belong under `.agents/worker/dashboard-design/proofs/`.

## Isolation and boundary rules

1. **Independent discovery prior to comparison (1 & 2):** Investigations `01-application-experience.md` and `02-javafx-engineering.md` execute from separate starting contexts and must complete independently before their conclusions are compared or integrated.
2. **Accepted contracts only (3–6):** Investigations `03-operation-accessibility-presentation.md`, `04-activity-outcomes-experimentation.md`, `05-configuration-information-resources.md`, and `06-routine-authoring.md` receive only accepted repository contracts and prior proof evidence — never each other's unaccepted proposals.
3. **No shared infrastructure redefinition:** Workers must not independently redefine shared IPC, registration, observation, or frontend infrastructure. Any required contract changes or gaps are surfaced for cross-contract integration and reconciled with their owning documents.
4. **No copying unaccepted sources:** Workers must not copy or reuse text or designs from unaccepted proposals, archived drafts, unmerged PRs or branches, or external projects for core interaction specifications, nor treat illustrative layouts or examples as accepted requirements.
5. **Candidate proofs only where needed:** Reuse existing `#19` and `#38` evidence first. Execute targeted proofs in `.agents/worker/dashboard-design/proofs/` only when necessary to resolve material design uncertainties (representative input/output controls, compiler diagnostic mapping and editor integration, and complex observations/asynchronous GUI updates).
6. **Integration and scope discipline:** Integrate coherent conclusions before fixing shared interfaces, publish selected design knowledge under `documentation/design/` while keeping intermediate investigation notes in `.agents/worker/dashboard-design/`, and exclude Stage 2 companion design, Stage 2 visual refinement, and speculative implementation module decomposition.

## Post-rejection recovery (`377902c` against accepted basis `47a852f`)

The engineer rejected the initial integrated design at `377902c` because it altered previously accepted application behavior rather than strictly exposing existing functionality. The published design documents (`documentation/design/DASHBOARD.md`, `APPLICATION-TECHNICAL.md`, `CALLABLES-TECHNICAL.md`, and `READINESS.md`) were recovered directly against `47a852f`:

| Finding / Deviation | Recovery Applied |
|---|---|
| **Routine persistence, activation & lifecycle expansion** | Reverted `activation.json`, `active/` snapshots, `savedDigest`/`expectedSavedDigest`, `requestedSlug`, `routine.activate`/`deactivate`/`delete`, 5-state `RoutineActivationStatus`, and mandatory `INVALID_PRIOR_ACTIVE_RETAINED`. Restored `47a852f` persistence (`routines/<id>/definition.json` + `execute.body`) and one simple apply path (`routine.reload` or core restart) with optional prior-working-definition retention; kept `CP-1` 10-field `RoutineDiagnostic` mapping. |
| **Configuration activation infrastructure & `resources.status`** | Removed `config.update`, `applyMode`, `activationStatus` (`DEFERRED_BUSY`, `RESTART_REQUIRED`), `pendingReload`, `core.reload`, `config.changed`, synthetic `"logging"` config section, and `resources.status`/`runtimeState`. Replaced with thin `config.get`/`config.save` for the 11 Operation-defined settings sections and `operation.list(includeUnavailable: true)` + on-demand `computer.system.observe`/`computer.processes.list`. |
| **Full-result retention & `execution.exportResult`** | Removed `execution.exportResult`, `RESULT_NOT_RETAINED_IN_FULL`, and any core result-export cache; restored `47a852f` explicit file retention by Operations/Routines (`files.write-*` / `ImageIO.write`) plus client-side copy/reuse of already-observed `EXACT` JSON values. |
| **Benchmark figures promoted to GUI functionality** | Removed the "Single-Host Reference Footprint" UI panel and all `#19`/`#38` hardware measurement tables from Welcome and Configuration views; retained `#19`/`#38`/`CP-1`–`CP-3` only as engineering feasibility evidence in `DASHBOARD.md` §6 and `READINESS.md`. |
| **PID-based process termination & `core.json` `pid`** | Removed `pid` from `core.json` and `ProcessHandle.of(pid)` termination flows; restored `47a852f` incompatible-core error reporting and default detached core launch when no endpoint answers and `core.lock` is free (removing `autoLaunchCoreOnStart: false`). |
| **Contradictory JavaFX runtime module requirements** | Reconciled `DASHBOARD.md` §3.4 and `READINESS.md` to match `CP-1` `jar --describe-module` evidence: dashboard source and `module-info` have zero `java.desktop`/`javafx.swing` imports/requires, while OpenJFX 25 `javafx.graphics` transitively requires `java.desktop` into the `jlink` image (`56.27 MB`). |
| **Operation contract & other consequential deviations** | Fixed `62`-op count (`49` always-ready + `1` policy-gated JDK + `12` optional), `DocumentTextInput` nullable `String charset`, `OptionalLong`/`OptionalInt` fields, `RetrievalRequest.collection`, `UpdateMeanRequest.previous`, `WeightedMatch.matches`, `RenderPdfPageInput`/`recognition.ocr.tesseract` example `maxPixels`, zero-length `TextRange`, `TextEdits` direct range rendering (no second Myers diff), `float[]` observation cap (`4,096` so 384-dim `DenseText` is `EXACT`), `CALLABLES-TECHNICAL.md` `java.lang.reflect.Type` option and non-hardcoded package names, arbitrary Jackson `3.3.0` pin, and hardcoded `observations.jsonl`. |

Note: Milestone 1 worker investigation reports (`.agents/worker/dashboard-design/01-*.md`..`06-*.md`) remain preserved as historical exploratory records with superseded proposals unpromoted; `.agents/worker/dashboard-design/proofs/` (`CP-1`–`CP-3`) remains preserved intact.
