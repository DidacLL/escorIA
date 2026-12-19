# escorIA Stage 1 Part 1 · Worker queue

The Windows reproduction notes below are the evidence behind this queue. The reviewed revision was `f4cecea`. Continue from the current head of [PR #118](https://github.com/DidacLL/escorIA/pull/118), branch `plan/stage1-application`. The user launches one worker at a time. Each worker delivers one Pending item and stops. A later worker starts from the published result of the preceding run. The engineer accepts the changes after review.

## Tracker

Fix workers run through GitHub. Read the current branch and repository instructions, edit the assigned code through GitHub, and inspect the resulting diff. Existing GitHub Actions results can support the handoff when available. These workers need no local checkout, desktop session, Java 25 installation or local Maven invocation. Windows acceptance is a later pass performed across the integrated changes.

| ID | Assignment | State | Commit and evidence or blocker |
|---|---|---|---|
| 01 | Preserve unsaved Routine edits | Implementation published | [9627e05](https://github.com/DidacLL/escorIA/commit/9627e053d4f46aeddcb4cf06bea494472543b893) adds dirty tracking and Save, Discard and Cancel for navigation and close. Included in the later Windows review. |
| 02 | Keep the Dashboard usable with pending notifications | Implementation published | Published in this commit: bounded scrollable queue; originating Run labels; disconnected/send-failure feedback and reconnection refresh. GitHub checks: none available at publication. Windows acceptance deferred to integrated review. |
| 03 | Finish Core shutdown before relaunch | Implementation published | [f89c495](https://github.com/DidacLL/escorIA/commit/f89c4950eb248e4d4d1b59838b2947731a30d739) returns Core PID before shutdown and waits for process exit before enabling Start or relaunching. GitHub checks: none available at publication. Windows acceptance deferred to integrated review. |
| 04 | Use short names in Dashboard presentation | Implementation published | [901f53e](https://github.com/DidacLL/escorIA/commit/901f53e7a1c0c385d61ed91da34297567c76b4e8) uses short names in Dashboard discovery, pickers and Run views; qualified names remain in tooltips and identifiers, with qualified-name search and Java imports preserved. GitHub checks: none available at publication. Windows acceptance deferred to integrated review. |
| 05 | Show callable contracts in the Routine editor | Implementation published | [366446f](https://github.com/DidacLL/escorIA/commit/366446f3fe8d70aae7317c003b8e220866038f1b) exposes current Routine signature, Core invocation/waiting/output APIs and family/Operation input-output contracts from existing discovery metadata, including record fields, arrays and enum constants. Commit diff inspected. GitHub commit statuses: none; push workflow runs: none available at publication. Windows acceptance deferred to integrated review. |
| 06 | Put compiler diagnostics on the author’s source lines | Implementation published | [1b34cde](https://github.com/DidacLL/escorIA/commit/1b34cde3ce774d2deaa7b408610a6b8b83f3fd39) maps javac positions to editable body lines and columns for ordinary and resumable Routines, keeps generated-source diagnostics intact, and focuses the affected body position. Diff inspected. GitHub commit statuses: none; push and pull-request workflow runs: none available at publication. Windows acceptance deferred to integrated review. |
| 07 | Make the working panes usable in compact windows | Implementation published | Published in this commit: vertical SplitPane + tabbed Diagnostics/Callable reference in `RoutineEditor`, compact `FlowPane` toolbars, filename-only log selector in `LogView`, flexible min sizes across `ActivityView`, `ConfigurationView`, `HomeView`, `PlaygroundView`, and `RunDetails`. Compiled and layout-verified at 620×530. |
| 08 | Make recorded Runs easy to bring into Comparison | Implementation published | Published in this commit: direct Compare actions from `ActivityView` and `PlaygroundView`, operation/state/text narrowing controls and concise labels in `RunComparison`, copyable exact Run UUID and qualified Operation class in `RunDetails`. Compiled and verified. |
| 09 | Reuse input across interchangeable implementations | Implementation published | Published in this commit: `OperationInput` draft capture/restore keyed by `TypeDTO` in `PlaygroundView` with explicit `Clear input` reset; incompatible input types stay isolated and results stay tied to each Run. Compiled and round-trip verified. |
| F1 | Investigate IDE-grade Java completion | Separate feasibility question | |
| H1 | Confirm Home’s direct-functionality affordance | Engineer follow-up | |

## Implementation assignments

Select the first Pending numbered task with any stated dependencies present on the branch. For each task, inspect how the current code produces the reported behaviour, implement the outcome, inspect the diff, and record the commit and any check results available on GitHub in the tracker. Use **Implementation published** when the commit is on the branch. A Windows result is unnecessary for this status. If the code is already present, identify its commit, update the row if needed, and proceed to the first genuinely pending assignment.

### 01 · Preserve unsaved Routine edits

**Outcome.** An ordinary navigation action cannot silently replace an unsaved Routine draft. Make unsaved state legible and preserve the draft or provide a way to save, discard or cancel the transition. Keep draft handling local to the editor. Save and Compile continue to use their existing paths.

### 02 · Keep the Dashboard usable with pending notifications

**Outcome.** Pending notices and questions use a bounded, scrollable area. Navigation and Core controls remain reachable. Identical messages can be distinguished using their originating Run where available. When the Core cannot be reached, show that a pending reply cannot currently be sent and give feedback when a send fails. Refresh the pending list when the Core is reachable again. Keep the existing Core notification and question behaviour.

### 03 · Finish Core shutdown before relaunch

**Outcome.** The Dashboard gives an accurate stopping or restarting state until the previous Core has finished its established shutdown work. Both Restart and Stop followed by Start respect that boundary, including when the Dashboard did not launch the current Core. A released listener alone is insufficient. Preserve independent Core execution, orderly completion and checkpoint recovery from an actual interruption. If realizing the outcome needs a consequential lifecycle or architectural decision, identify the concrete choice for the engineer.

### 04 · Use short names in Dashboard presentation

**Outcome.** Present Operations, Routines and families as `LiteralTextMatch`, `UiFamilyRoutine` and `TextMatch` in discovery, pickers and Run views. Present nested types as `TextMatch.Input` where helpful. Keep the qualified names available for disambiguation, copying and manual imports. Use actual class identity for selection, saved declarations, compilation and execution. Preserve the Java imports emitted by the editor and existing qualified-name search.

### 05 · Show callable contracts in the Routine editor

**Outcome.** With the Java body in view, an author can inspect the selected family and the Operation they are about to call. Show input and output types, record field names and types, arrays and enum values where available, and the current body’s callable signature. Make the existing invocation, waiting and intermediate-output APIs discoverable in context. Reuse the Core’s existing contract metadata and the short-name display from 04. Inspect both family and Operation discovery before adding any necessary metadata. Keep installed Javadoc available for more detail.

### 06 · Put compiler diagnostics on the author’s source lines

**Outcome.** A compiler message about the owner’s body points to its editable line and column when the location can be mapped. Errors in class declarations, imports or generated code remain intelligible and preserve the original compiler detail. Reuse the existing compiler path and preserve failed-source saving.

### 07 · Make the working panes usable in compact windows

**Outcome.** At the reported sizes, keep essential labels and actions readable and give the Java body practical editing space. Keep Run browsing, result inspection and log controls usable. Let the body, results and diagnostics scroll or resize sensibly where their contents need room. Work with the existing Dashboard views, including the notification layout from 02.

### 08 · Make recorded Runs easy to bring into Comparison

**Outcome.** Give the owner a direct way to bring an inspected Run from Activity or Playground into Comparison and narrow the available Run list to find its counterpart. Keep the existing side-by-side details and duration. Use short labels with copyable exact identity in details. An owner should be able to find a relevant pair in a history dominated by the same Operation.

### 09 · Reuse input across interchangeable implementations

**Outcome.** Make it easy to repeat a Playground experiment with the same compatible input when moving between alternative implementations. Preserve values or provide a clear explicit reuse action. Let genuinely different input contracts use their own controls. Keep the association between each result and the exact implementation that produced it.

## Windows acceptance for the later integrated review

These scenarios are for the later evaluation in Codex with Windows access. They are retained for real application checks after the fix workers have delivered their changes.

### 01 · Preserve unsaved Routine edits

Edit saved Routine A without saving, select B, then return to A. The draft must be recoverable or explicitly discarded. Check New, Refresh and closing the editor or Dashboard while dirty. Also check that a saved Routine switches normally, a failed compile still preserves editable source, and selection behaves correctly after Save or Compile.

### 02 · Keep the Dashboard usable with pending notifications

At roughly 620 × 530 window pixels, start eight shipped InteractiveMatch Routines, which produce eight notices and eight questions. Reach the tabs and Core controls, find the last question, answer one, and confirm the corresponding Run finishes while unrelated work continues. Close and reopen the Dashboard against the same Core, then check the stopped and restarted Core states.

### 03 · Finish Core shutdown before relaunch

Use an isolated app image. Exercise idle and busy Restart, then direct Stop followed immediately by Start during a synthetic workload with queued SQLite writes. Verify the old process has completed its shutdown before the replacement begins, the history is present when the replacement becomes available, and no active Run is resumed by a replacement while the old process is still executing it. Repeat with a Core launched separately. Check a genuinely interrupted checkpointed Run as a distinct case.

### 04 · Use short names in Dashboard presentation

Check the Routine list, family and import pickers, Playground, Home, Activity and Comparison. Use two classes with the same simple name and verify the owner can tell them apart and run or import the intended one. Reopen an existing saved Routine and compile it using its existing imports.

### 05 · Show callable contracts in the Routine editor

Using only the editor for reference, author and compile a Routine that calls `LiteralTextMatch` with `TextMatch.Input` and uses `TextMatch.Result`. Verify the fields, a nested type and a shipped enum contract, then inspect an owner-authored Routine for which there is no static Javadoc. Verify a standalone Routine with explicit input and output types. This task needs no editor library or semantic completion.

### 06 · Put compiler diagnostics on the author’s source lines

Produce an error on body line 2 in a regular Routine and on a known body line in an explicitly resumable Routine. Check an import or declaration error, then correct each failure and compile successfully. Check the original Windows report case, where body line 2 appeared as line 18 of generated Java.

### 07 · Make the working panes usable in compact windows

At approximately 825 × 790 and 620 × 530 window pixels, use the keyboard and pointer to switch tabs, edit and compile a Routine, inspect a Run, navigate its nested output and use log follow. Check the layout with both an empty diagnostics pane and multiple diagnostics. Check that the bounded notification area still leaves the active working pane usable.

### 08 · Make recorded Runs easy to bring into Comparison

Populate a history with hundreds of lightweight Runs, including repeated calls to the same Operation. Bring a specific completed Run to Comparison, find a counterpart using the available narrowing controls, and verify both selected Run IDs and their outputs. Check a failed Run and compare across a Core restart. This is a discovery and presentation task. Use current measurements.

### 09 · Reuse input across interchangeable implementations

Enter text, a pattern and the case setting for one `TextMatch` implementation, run it, then use the same input with the other implementation. Check the recorded inputs and identities and inspect both outcomes. Switch to an incompatible Operation and confirm the new form is correct. Return to the original experiment and check that the owner can recover the input as intended.

## Separately launched questions

### F1 · Investigate IDE-grade Java completion

Investigate separately once 05 is available so the feasibility work starts from an authoring journey that exposes contracts. A worker with GitHub access can assess the candidate APIs and the existing Routine wrapper. A runnable spike and measurements need a suitable environment and belong to a separately authorized follow-up if unavailable. Deliver a short, evidence-based recommendation. Compare a native OpenJFX `CodeArea` or compatible RichTextFX editor surface with the use of javac for validation and Eclipse JDT Language Server or JDT for Java-aware completion. They solve different parts of the problem.

If the environment supports a runnable spike, use a real escorIA-generated Routine and the installed application's classpath. Try completion of a member on the typed `input`, completion of an Operation or JDK type needing an import, and a diagnostic on a known line in the body. Explain how edits to imports and positions in generated source map back to the exposed body and imports. Record startup, memory or package impact if measured and distinguish estimates from observations. Keep the spike isolated. The decision to add an editor dependency or language server is separate from the nine fixes.

### H1 · Confirm Home’s direct-functionality affordance

The reviewed Home exposed Core controls, recent Runs, navigation and documentation. Direct functionality shortcuts described in the product map were absent from the walkthrough. Check the current implementation and discuss which existing action or small affordance would be useful on Home. Keep this as an engineer decision until the expected behaviour is clear. The queue's fixes do not need a new shortcut manager or Companion design.

## Windows evidence at the reviewed revision

- Routine A's unsaved Java body was replaced without feedback after selecting B and then returning to A.
- Eight in-flight InteractiveMatch Routines queued eight questions and eight one-way notices. At approximately 620 × 530 window pixels the strip covered Dashboard navigation, Core controls and part of the queue. An unrelated Operation completed. After Core shutdown, the old reply fields stayed visible. One question had been recoverable and answerable when only the Dashboard was closed and reopened against the same Core.
- During orderly shutdown with a queued write backlog, the new Core reported available while history had 1,884 of 2,013 expected rows. All rows eventually appeared, including the 2,000 stress results. The Core releases the listener before waiting for Runs and draining writes. Genuine interruption was tested separately: a durably checkpointed Routine resumed under the same Run ID and returned the expected retained value.
- The Routine editor showed fully qualified family and Operation names and generated imports. The tested author needed source or separate Javadoc for field names and callable signatures. A missing variable on body line 2 appeared as line 18 in generated-source diagnostics.
- The two workload batches used eight clients and 1,000 lightweight literal-match Runs each. All outputs were correct. Comparison and Activity remained usable under sustained arrivals, but the history picker was difficult to navigate after hundreds of near-identical rows. Compact Configuration and Activity clipped important controls and labels.
- Evidence came from an isolated Windows app image of `f4cecea` with synthetic Routines and information. The scope was native app launch, interaction, load and restart. MSI installation, large model workloads and assistive-technology conformance remain outside this evidence.

### Editor feasibility references

Candidate editor controls are [RichTextFX CodeArea](https://github.com/FXMisc/RichTextFX#codearea) and [OpenJFX 25 CodeArea](https://openjfx.io/javadoc/25/jfx.incubator.richtext/jfx/incubator/scene/control/richtext/package-summary.html). Candidate tooling includes the [Java 25 Compiler Tree API](https://docs.oracle.com/en/java/javase/25/docs/api/jdk.compiler/module-summary.html) for diagnostics and [Eclipse JDT Language Server](https://github.com/eclipse-jdtls/eclipse.jdt.ls) for Java-aware completion.

## Worker launch prompt

> Open DidacLL/escorIA PR #118 in GitHub and read the tracker on its current head. Start at the first numbered row marked **Pending** whose prerequisites are available. Skip every row marked **Implementation published** or **Ready for review**. If the branch already contains a fix whose row is still Pending, record its existing commit and move to the next eligible row. Implement exactly one outstanding fix. Read AGENTS.md, workflows/WORKER.md and the relevant code, and inspect your diff. Publish on the Part 1 branch and record the commit and available GitHub checks in your row. Windows acceptance belongs to the later evaluator. Finish with the revision and any concrete blocker, then stop. F1 and H1 are separate assignments.
