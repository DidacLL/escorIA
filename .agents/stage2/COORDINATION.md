# Working across Stage 2 branches

Use the [landing](PLAN.md) for ownership. Read only the part relevant to the assignment. The [accepted interview](../../documentation/STAGE-2-PRODUCT-EXPANSION.md) distinguishes product responsibilities from illustrative techniques and open questions.

## Activation and integration

The Stage 2 foundation (Core `AF_UNIX` IPC, OOP `Trigger` hierarchy in `escoria.db`, Run stop/bounded shutdown, publisher notification controls, Desktop Toolkit, Dashboard authoring/configuration/resource setup, Companion geometry/expressions/settings, and Windows MSI packaging) is integrated on `stage2` through PR `#212` (`b394b02`).

When connecting new everyday-assistance functionality across Core, Dashboard, and Companion:

1. **Core owns event declarations, persisted Triggers, and execution.** Keep the non-generic OOP `Trigger` hierarchy and ordinary `Core.run(...)` execution. Never duplicate event-to-Operation bindings in a frontend or invent a second dispatcher.
2. **Connect consumers to verified Core/protocol contracts.** Dashboard configures Triggers through `CoreClient`. Companion emits events or invokes its known surface Routines through `CoreClient` while keeping presentation preferences local in `companion.properties`. Do not invent substitute endpoints or mirror Dashboard's Run-tracking in Companion.
3. **Prove end-to-end handoffs.** Configure or seed a binding, exercise it with the other frontend closed (and headless where applicable), verify rebinding requires no Companion edit, and confirm disabling a Trigger stops future invocations without killing unrelated active Runs.
4. **Integrate producers before consumers.** Assign one writer per shared class, verify combined behaviour on Windows, and keep packaging edits coordinated under one writer.

## Parallel assignments

Start new domain work from current `stage2`. Each writer stays inside the named area and its corresponding tests.

| Owner | Focus | Required verification before connecting dependents |
|---|---|---|
| Core & Toolkit | Maintain Core execution, persistence, Triggers, and `local-protocol`; add concrete shared Toolkit helpers (such as Routine-scoped SQLite access or missing desktop capture/input methods) only when established by assigned functionality. | Keep `escoria.db` strictly Core runtime data and zero Core -> Toolkit leakage. Verify restart persistence, clean shutdown, and failure paths. |
| Functionality (`operations`, `families`, `routines`) | Build assigned everyday-assistance behaviours, composable Routines, internal model support (`escoria.operations.support`), and emergent task Families with availability-aware selectors. | Keep pure computational `Input` contracts plain data (reproducible in Playground and experiments). Verify both configured-model and zero-model fallback paths. |
| Dashboard | Maintain Home, Activity, Configuration, Playground, Routine authoring, and setup; expose surface assistance through declared events and Triggers. | Verify dirty-state preservation, non-blocking UI interaction, and reconnect after Core restart. |
| Companion | Connect progressive PromptBox search/prompting, contextual menu actions, window association, and Routine-driven expressions using [`.agents/stage2/design/LANDING.md`](design/LANDING.md). | Keep Companion lightweight (no local knowledge crawling, no generic `RunDTO` polling). Verify actual expressive/functional response and clean shutdown leaving Core Runs intact. |

### Functionality exploration areas (illustrative, not a fixed checklist)

These areas come from product discussion and remain optional unless explicitly assigned:

- **Progressive Companion PromptBox & expressive response selection:** layered decision/retrieval/learning flow with immediate non-blocking responses and optional background inference.
- **Dynamic Knowledge Areas & practical experience:** Routine-scoped SQLite (+ FTS5) storage and retrieval that improves later work without a generic universal semantic store.
- **Documents, extraction, personal information & project continuity:** composing existing extraction, OCR, classification, evidence evaluation, and `DesktopForms` / desktop actions into reusable middleware and editable example Routines.
- **Dashboard assistance:** setup/hardware advisor and deferred background Routine code suggestion sharing the same modular Operations and Routines.

Preserve explicit owner choices rather than forcing adaptive selection. No generic context record, shared semantic store, or model-controlled dispatcher.

### Installed verification

Before integrating packaging or cross-process changes, build with `distribution/build.ps1` and test an isolated Windows installation using a fresh Core root (`-Descoria.root` / `ESCORIA_ROOT`) and its own `AF_UNIX` endpoint. Do not share an owner installation or stop another session's Core. Verify startup, Javadoc, upgrade preservation, and real end-to-end journeys (including missing-resource failure handling).

## Active branches and historical context

- Compare live `origin/stage2` before writing (`git diff --name-status origin/stage2...HEAD`).
- Accepted design guides are now on `stage2` at `.agents/stage2/design/` (merged via `#128`).
- `stage2-experiments` (`#126`) and `stage2-mcp-experiments` (`V:\AI\escoria-mcp-experiments`) remain open for independent experimental work; leave their active runs and branches alone, and extract only `mcp/` or `experiments/` paths if a later authorized transfer occurs.
- Historical Stage 2 foundation timeline, rollback context (`207d133` / `306f004`), and archived Stage 1 working queues are preserved in [Stage 2 foundation engineering diary](../../documentation/research/Stage2_foundation_development_diary.md).
