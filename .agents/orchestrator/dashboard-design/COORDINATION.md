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
