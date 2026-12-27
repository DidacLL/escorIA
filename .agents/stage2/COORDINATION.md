# Working across Stage 2 branches

Use the [landing](PLAN.md) for ownership. Read only the part relevant to the assignment. The [accepted interview](../../documentation/STAGE-2-PRODUCT-EXPANSION.md) distinguishes product responsibilities from illustrative techniques and open questions.

## Activation and integration

For activation, integrate in this order. Other work proceeds independently.

1. **Core first for binding and execution.** At `207d133`, `Application` starts `DocumentInbox` and `CoreClient` has no trigger management or event emission. Core persists each Trigger in SQLite with its bound Operation class (including any Routine, since `Routine` extends `Operation`), optional input and enabled state. Keep the agreed non-generic Trigger hierarchy and ordinary Core invocation. Establish how the selected concrete source supplies data and how configured input applies. Verify two independent bindings to the same Routine, live disable and restart with real Runs. Keep ordinary Java values inside Core. No second dispatcher or frontend copy of bindings.
2. **Connect consumers to the verified Core revision.** The orchestrator supplies the same revision to Dashboard and Companion. Dashboard edits the Core configuration. Companion emits the event via CoreClient without naming an Operation. Frontend preferences such as geometry stay local. While that revision is pending, work on independent interaction, authoring, acquisition and Routine behaviour. Do not invent substitute endpoints.
3. **Prove the handoff.** Configure an event through Dashboard, close Dashboard, emit from Companion and inspect the resulting Run and effect. Change the target in Dashboard and repeat without modifying Companion. Disable it and confirm no new invocation. Separately exercise a background source with both frontends closed. Verify that stopping one Run leaves unrelated work intact when cancellation is in scope.
4. **Integrate by observed result.** The orchestrator checks the actual producer and consumer revisions together, resolves conflicting edits, returns failed behaviour to its owner and verifies the correction. Integrate the shared change before dependent changes. Keep packaging under one writer. Verify the resulting installation below. Workers do not accept their own integration or pass routine review to the engineer.

## Parallel assignments

Use the current target revision for new domain work. Bring forward only the reviewed domain diff from an existing branch. The orchestrator owns the cross-domain joins below. Each writer stays inside the named area and its corresponding tests.

| Owner | Start independently | Required result before connecting dependents |
|---|---|---|
| Core runtime | Own `Application`, `DocumentInbox`, Core execution, persistence, endpoints and local protocol. Replace the fixed inbox route through the assigned Trigger path. First exercise named events and directory arrivals. Add scheduled and hotkey sources for assigned consumers. | Preserve existing PDF/DOCX use. Exercise an incomplete arrival and a duplicate event. Show one intended effect and a useful failure when the file is unreadable. A new-entry watcher cannot establish later edits. |
| Same Core writer | Address `RunExecutor.awaitCompletion()` joining indefinitely before enabling continuous activity. Exercise interruption of an ongoing Run, a waiting question and a resumable checkpoint. `stopCore` is process shutdown. | Verify independent Runs survive an individual stop. A publisher currently loses the ID in `OwnerNotifications.post`. For an assigned update or withdrawal, preserve publisher identity and test with independent consumers. No automatic child cancellation or consumer registry. |
| Toolkit | Own `DesktopSelection`, `WindowsSelection` and desktop access. Preserve `DesktopText.watchSelectionHover` using the pointer for hover. For explicit invocation obtain the source selection before focus moves, or from the original control if still available. | Move the pointer across windows and invoke assistance. Demonstrate the correct original selection and an unavailable case without substituting unrelated material. Deliver this path to contextual assistance. Visual input and capture remain separate from recognition. |
| Dashboard | Own Home, configuration, Activity and authoring. Verify title and class handling, recompilation, existing optional inputs, result reuse and Run comparison before rewriting inherited UI. | Use the verified client for activation management and independent Run controls. Keep favorites and display titles separate from bindings. Check renamed or deleted targets and reconnect after Core restart. |
| Companion and Design | Design evaluates the existing studies with the engineer. Companion owns its geometry, expressions and presentation. Check the actual draft for focus interference and responses while work continues. | Emit the agreed event through the verified client. Rebinding must require no Companion edit. Attachment and listening are optional. Closing the frontend must leave unrelated activity intact. |

### Functionality

Start **knowledge, documents, personal information and commitments** independently. Each owns its retained facts and the ordinary Java access to them. Use `RetainedInformation` for editable material where useful and `ComputationalStateStore` for derived artifacts. Keep Run history separate. Verify edits and reuse after restart. Report a concrete limitation of those helpers to Toolkit instead of building another storage layer.

| Writer and scope | Work and evidence | Connect when ready |
|---|---|---|
| Knowledge and practical experience | Capture material with minimal interruption. Keep symptom, circumstances, attempted intervention and observed outcome distinct. Use topic selection and appropriate retrieval. Recover a working solution after restart and reject a misleading near-match. | Supplies applicable past evidence to contextual assistance and decisions to the project peer. A completed Run is no proof of resolution. |
| Documents and structural extraction | Use `DocumentRecognizeRoutine` for native and scanned pages. Own common label, identifier and quantity recognition. Recover supported facts from contrasting layouts, such as academic references and administrative notices. Preserve observations through moves and distinguish changed content. | For incoming documents use the Core arrival source. Check the real path-to-input conversion. `DocumentTextExtract.Input` takes a path, while recognition also accepts a language. Keep document preparation in the Routine, never a document-specific branch inside Core. |
| Personal information | Use a single editable profile for aliases, field values and consistent reversible substitutions. Exercise repeated values, unknown identifiers and restoration. Explain residual indirect disclosure. | Text transformation stands alone. Add visual completion after Toolkit access works. Combine OCR word positions with label and control evidence. Allow repeated values such as email confirmation. Verify the visible effect after a layout change. |
| Commitments and project continuity | Own the common temporal interpretation used here and by documents. Retain the original intention, deadlines or undated opportunities, decisions and pending work. Resume an interrupted project. A modified file alone cannot prove completion. | Documents supply observed facts. Use the same temporal method for dates. Integrate with Core events or schedules to reconsider unresolved work and avoid redundant notices. Verify that a changed deadline alters a later reminder. |
| Contextual assistance | Start with real acquired examples. Compare structural evidence, application context and successful prior use to prioritize applicable behaviour. Vary material in one application and keep the material fixed across applications. | Connect Toolkit acquisition and the knowledge writer's retrieval. Companion emits the event. The bound Routine can use the result internally without displaying a menu or waiting for a question. |
| Immediate and deferred assistance | Give a useful inexpensive result, continue another interaction during deeper work and handle a conflicting late result. Check ordinary use with no generative resource. Measure actual local inference quality, loading and lifetime before adopting a method. | Use verified Core lifetime controls for ongoing work. Retain useful additional evidence for later activity. Keep generation independent of the activation mechanism. |
| Adaptation | Trace actual calls to existing family selectors before adding selection code. Verify explicit owner choice, unavailable resources and the selected implementation. | Once another writer supplies corrections or independently observed outcomes, compare a prepared index or refitted classifier on later cases, including unfamiliar input. Retain negative findings. |

The orchestrator assigns one writer for each shared class and integrates producers before consumers. Preserve explicit choices instead of forcing adaptive selection. No generic context record, shared semantic store or model-controlled dispatcher.

### Installed verification

Distribution owns packaging edits, including reconciliation of the Companion draft’s root Maven and build script hunks. Check installer startup, resource discovery, Javadoc and upgrade preservation independently. Once the relevant changes are integrated, use an isolated Windows installation without checkout defaults. Check the combined work through ordinary use. Receive a document with both frontends closed, then verify that its facts influence resumed work. Invoke assistance on selected material, reuse a prior resolution and repeat with different circumstances after restart. Repeat with a relevant resource missing. Inspect Run history for missed or duplicate execution. If only direct execution works, report the missing everyday path explicitly.

An independent reviewer should try a changed input or circumstance outside the author's examples. Report the first failing step and responsible path. Leave fixes to the assigned owner unless also authorized to implement them.

## What survived the rollback

At [207d133](https://github.com/DidacLL/escorIA/commit/207d133ff622ae6570db34c31c96393b38b97842), only planning and drift documentation differs from [306f004](https://github.com/DidacLL/escorIA/commit/306f00472198fbd99bd1e3ee1492ab5cfa6b72c4). The Core, Dashboard and local protocol trees match the [pre-sanitization snapshot](https://github.com/DidacLL/escorIA/commit/02276220045b96c348b70dec2b0ad0890e055d8c). Inspect inherited code where the assignment relies on it. Survival establishes neither acceptance nor a defect.

The later Trigger, stop and notification changes through `81711b8` were withdrawn. The closed replacement at `4bf72b3` also removed tests. Do not recover either contribution by merging an old head. A historical GitHub merge badge or a stale local tracking ref can outlive a rollback.

## When a branch already exists

Compare the live target and head before writing. From a checkout with current refs, use `git diff --name-status origin/stage2...HEAD` for the contribution and `git diff origin/stage2 HEAD -- <path>` for the actual difference at a disputed path. Check the working tree for concurrent edits. Preserve unrelated work. If the branch diverged, isolate the intended changes before integration.

- The Companion draft at `dc908b1` also changes the root `pom.xml` and `distribution/build.ps1`. The orchestrator isolates those hunks for Distribution before integrating Companion. Do not include them twice.
- The Distribution head at `c5a5ab0` changes an installer design note. Verify the actual installed application independently.
- The experimental lineage through `757e2b8` includes unrelated application history. Leave active experiments alone. For any later authorized transfer, inspect the exact commits and paths. Keep the experimental model server out of product code.

For an isolated Windows check use a fresh Core root and verify the configured port is free. Do not share an owner installation or stop another session's Core. Report the observed outcome, revision and any unverified dependency directly in the working contribution.
