# Working across Stage 2 branches

Use the [landing](PLAN.md) for ownership. Read only the part relevant to the assignment. The [accepted interview](../../documentation/STAGE-2-PRODUCT-EXPANSION.md) distinguishes product responsibilities from illustrative techniques and open questions.

## Activation and integration

The orchestrator settles the shared path once. The following order applies to work using activation. Other functionality proceeds independently.

1. **Core first for binding and execution.** At `207d133`, `Application` starts `DocumentInbox` and `CoreClient` has no trigger management or event emission. The target is a persisted Trigger in Core with an Operation class, optional invocation input and enabled state. Establish how the selected concrete source supplies data and how configured input applies. Verify two independent bindings, live disable and restart with real Runs. Keep ordinary Java values inside Core. No second dispatcher or frontend copy of bindings.
2. **Connect consumers to the verified Core revision.** The orchestrator supplies the same revision to Dashboard and Companion. Dashboard edits the Core configuration. Companion emits the event via CoreClient without naming an Operation. Frontend preferences such as geometry stay local. While that revision is pending, work on independent interaction, authoring, acquisition and Routine behaviour. Do not invent substitute endpoints.
3. **Prove the handoff.** Configure an event through Dashboard, close Dashboard, emit from Companion and inspect the resulting Run and effect. Change the target in Dashboard and repeat without modifying Companion. Disable it and confirm no new invocation. Separately exercise a background source with both frontends closed. Verify that stopping one Run leaves unrelated work intact when cancellation is in scope.
4. **Integrate by observed result.** The orchestrator checks the actual producer and consumer revisions together, resolves conflicting edits, returns failed behaviour to its owner and verifies the correction. Integrate the shared change before dependent changes. Keep packaging under one writer. Verify the resulting installation below. Workers do not accept their own integration or pass routine review to the engineer.

## Parallel assignments

### Core, Dashboard and Companion

- **Core activation.** Start at `Application` → `DocumentInbox` → `Core.run`. At `207d133` this watches new PDF/DOCX entries and calls `DocumentTextExtract`. It does not observe edits or select a Routine. When replacing the inbox, avoid running both listeners. Directory, hotkey, schedule and named-event sources have different acquisition needs. Implement only those assigned.
- **Core lifecycle.** Examine `Core.stop`, `RunExecutor`, resumable work and `OwnerNotifications`. At this base `CoreClient.stopCore` stops the application. Individual Run cancellation and notification replacement are absent. Test outstanding work, blocked owner interaction and checkpoint recovery separately. Agree any new shared API before consumers implement it. One Core contributor edits shared endpoints, database and protocol for both assignments.
- **Dashboard.** Independently verify authoring, recompilation, editable information, Home shortcuts, resource failures and Activity history. Once Core exposes the agreed controls, distinguish an enabled association with zero Runs from an active Run. Check that disabling one preserves unrelated work. Do not invent a frontend trigger store.
- **Companion and Design.** Evaluate the geometric draft against the design landing. Check permanent form, temporary expression and readability during real activity. Establish how an interaction preserves its source when focus changes. Verify that brief results can arrive after the owner continues working. Emit the event once Core supports it. No Operation catalogue in Companion and no assumed two-way session protocol.

### Functionality

The orchestrator splits edits by concrete classes and assigns one writer for shared methods. Compare the actual semantics before sharing a computation. Keep domain decisions in the responsible Routines. The choices below are candidates for an assigned outcome. They do not set release scope. A Family requires substitutable implementations.

| Assigned outcome | Independent work and evidence | Integration dependency |
|---|---|---|
| Relevant assistance | Compare structural cues, examples and previous outcomes. Vary material within one application and vary application with material fixed. Check that irrelevant suggestions recede. | Toolkit owns acquisition. Reproduce the pointer moving off selected text via `DesktopText` and `DesktopSelection`. Functionality owns applicability. |
| Practical knowledge | Retain a problem, circumstances, intervention and outcome. Recover it in a later activity and reject a misleading near-match. Compare topic selection before retrieval with direct retrieval. | Share relevant evidence with other Routines. Keep editable information in `RetainedInformation` distinct from rebuildable indexes in `ComputationalStateStore`. |
| Documents | Inspect `DocumentRecognizeRoutine` before building recognition. It already uses selective OCR. Exercise changed layouts and scanned material. Extract domain facts with supporting passages and reuse them after a file moves. | Coordinate incoming material with Core. A snapshot can outlive a path. Test changed content separately. |
| Personal information | Resolve aliases, consistent substitutions and local restoration using the same editable facts. Test repeated identifiers and unknown values. Report residual uncertainty. | Visual completion adds label–control association, reusable values and verification of actual visible changes. It depends on desktop access. Text transformation can proceed alone. |
| Intentions and project continuity | Distinguish an undated intention, a time window and a relevant future event. Resume a real project from decisions and observed results. Test a changed document that does not establish completion. | Share temporal recognition with document work where meanings coincide. Connect autonomous reconsideration to the agreed activation source. |
| Immediate and deferred assistance | Deliver a useful first result while a deeper investigation continues. Exercise another interaction during it and a late answer that conflicts with earlier evidence. Verify useful behaviour without an LLM. | Measure actual local inference cost and lifetime before adopting an integration method. Additional computation may affect later decisions without displaying a message. |
| Improvement from experience | Use independently observed outcomes or corrections. Compare later decisions before and after preparation or classifier refitting on separate examples. Include an unfamiliar case. | Depends on meaningful observations from another activity. Do not train on Run completion as a proxy for correctness. |

### Installed verification

Distribution can test the existing installer, resource discovery, Javadoc and upgrade preservation immediately. Once the relevant changes are integrated, use an isolated Windows installation without checkout defaults. Verify one assigned activity from normal activation through the observed effect, restart and subsequent use. Repeat with a relevant resource missing. Inspect Run history for missed or duplicate execution. If only direct execution works, report the missing everyday path explicitly.

An independent reviewer should try a changed input or circumstance outside the author's examples. Report the first failing step and responsible path. Leave fixes to the assigned owner unless also authorized to implement them.

## What survived the rollback

At [207d133](https://github.com/DidacLL/escorIA/commit/207d133ff622ae6570db34c31c96393b38b97842), only planning and drift documentation differs from [306f004](https://github.com/DidacLL/escorIA/commit/306f00472198fbd99bd1e3ee1492ab5cfa6b72c4). The Core, Dashboard and local protocol trees match the [pre-sanitization snapshot](https://github.com/DidacLL/escorIA/commit/02276220045b96c348b70dec2b0ad0890e055d8c). Inspect inherited code where the assignment relies on it. Survival establishes neither acceptance nor a defect.

The later Trigger, stop and notification changes through `81711b8` were withdrawn. The closed replacement at `4bf72b3` also removed tests. Do not recover either contribution by merging an old head. A historical GitHub merge badge or a stale local tracking ref can outlive a rollback.

## When a branch already exists

Compare the live target and head before writing. From a checkout with current refs, use `git diff --name-status origin/stage2...HEAD` for the contribution and `git diff origin/stage2 HEAD -- <path>` for the actual difference at a disputed path. Check the working tree for concurrent edits. Preserve unrelated work. If the branch diverged, isolate the intended changes before integration.

- The Companion draft at `dc908b1` also changes the root `pom.xml` and `distribution/build.ps1`. Reconcile those hunks with Distribution before either side edits packaging.
- The Distribution head at `c5a5ab0` changes an installer design note. Verify the actual installed application independently.
- The experimental lineage through `757e2b8` includes unrelated application history. Leave active experiments alone. For any later authorized transfer, inspect the exact commits and paths. Keep the experimental model server out of product code.

For an isolated Windows check use a fresh Core root and verify the configured port is free. Do not share an owner installation or stop another session's Core. Report the observed outcome, revision and any unverified dependency directly in the working contribution.
