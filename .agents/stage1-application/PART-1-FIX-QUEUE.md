# escorIA Stage 1 Part 1 · Worker queue

The Windows reproduction notes below are the evidence behind this queue. The reviewed revision was `f4cecea`. Continue from the current head of [PR #118](https://github.com/DidacLL/escorIA/pull/118), branch `plan/stage1-application`. The user launches one worker at a time. Each worker delivers one Pending item and stops. A later worker starts from the published result of the preceding run. The engineer accepts the changes after review.

## Tracker

A worker updates only their row when handing off. Use **Ready for review** for a published change with its commit and verification. Use **Blocked** with a concrete reason and any available evidence. An item marked Implementation published is skipped by fix workers and retained for final verification. A task whose predecessor is blocked can still be picked if its stated dependency is satisfied. The feasibility question and the Home follow-up require their own instructions below.

| ID | Assignment | State | Commit and verification or blocker |
|---|---|---|---|
| 01 | Preserve unsaved Routine edits | Implementation published | [9627e05](https://github.com/DidacLL/escorIA/commit/9627e053d4f46aeddcb4cf06bea494472543b893) adds dirty tracking and Save, Discard and Cancel for navigation and close. Windows acceptance remains to be verified. |
| 02 | Keep the Dashboard usable with pending notifications | Pending | |
| 03 | Finish Core shutdown before relaunch | Pending | |
| 04 | Use short names in Dashboard presentation | Pending | |
| 05 | Show callable contracts in the Routine editor | Pending | |
| 06 | Put compiler diagnostics on the author’s source lines | Pending | |
| 07 | Make the working panes usable in compact windows | Pending | |
| 08 | Make recorded Runs easy to bring into Comparison | Pending | |
| 09 | Reuse input across interchangeable implementations | Pending | |
| F1 | Investigate IDE-grade Java completion | Separate feasibility question | |
| H1 | Confirm Home’s direct-functionality affordance | Engineer follow-up | |

## Implementation assignments

### 01 · Preserve unsaved Routine edits

**Outcome.** An ordinary navigation action cannot silently replace an unsaved Routine draft. Make unsaved state legible and preserve the draft or provide a way to save, discard or cancel the transition. Keep draft handling local to the editor. Save and Compile continue to use their existing paths.

**Verify.** Edit saved Routine A without saving, select B, then return to A. The draft must be recoverable or explicitly discarded. Check New, Refresh and closing the editor or Dashboard while dirty. Also check that a saved Routine switches normally, a failed compile still preserves editable source, and selection behaves correctly after Save or Compile.

### 02 · Keep the Dashboard usable with pending notifications

**Outcome.** Pending notices and questions use a bounded, scrollable area. Navigation and Core controls remain reachable. Identical messages can be distinguished using their originating Run where available. When the Core cannot be reached, show that a pending reply cannot currently be sent and give feedback when a send fails. Refresh the pending list when the Core is reachable again. Keep the existing Core notification and question behaviour.

**Verify.** At roughly 620 × 530 window pixels, start eight shipped InteractiveMatch Routines, which produce eight notices and eight questions. Reach the tabs and Core controls, find the last question, answer one, and confirm the corresponding Run finishes while unrelated work continues. Close and reopen the Dashboard against the same Core, then check the stopped and restarted Core states.

### 03 · Finish Core shutdown before relaunch

**Outcome.** The Dashboard gives an accurate stopping or restarting state until the previous Core has finished its established shutdown work. Both Restart and Stop followed by Start respect that boundary, including when the Dashboard did not launch the current Core. A released listener alone is insufficient. Preserve independent Core execution, orderly completion and checkpoint recovery from an actual interruption. If realizing the outcome needs a consequential lifecycle or architectural decision, identify the concrete choice for the engineer.

**Verify.** Use an isolated app image. Exercise idle and busy Restart, then direct Stop followed immediately by Start during a synthetic workload with queued SQLite writes. Verify the old process has completed its shutdown before the replacement begins, the history is present when the replacement becomes available, and no active Run is resumed by a replacement while the old process is still executing it. Repeat with a Core launched separately. Check a genuinely interrupted checkpointed Run as a distinct case.

### 04 · Use short names in Dashboard presentation

**Outcome.** Present Operations, Routines and families as `LiteralTextMatch`, `UiFamilyRoutine` and `TextMatch` in discovery, pickers and Run views. Present nested types as `TextMatch.Input` where helpful. Keep the qualified names available for disambiguation, copying and manual imports. Use actual class identity for selection, saved declarations, compilation and execution. Preserve the Java imports emitted by the editor and existing qualified-name search.

**Verify.** Check the Routine list, family and import pickers, Playground, Home, Activity and Comparison. Use two classes with the same simple name and verify the owner can tell them apart and run or import the intended one. Reopen an existing saved Routine and compile it using its existing imports.

### 05 · Show callable contracts in the Routine editor

**Outcome.** With the Java body in view, an author can inspect the selected family and the Operation they are about to call. Show input and output types, record field names and types, arrays and enum values where available, and the current body’s callable signature. Make the existing invocation, waiting and intermediate-output APIs discoverable in context. Reuse the Core’s existing contract metadata and the short-name display from 04. Inspect both family and Operation discovery before adding any necessary metadata. Keep installed Javadoc available for more detail.

**Verify.** Using only the editor for reference, author and compile a Routine that calls `LiteralTextMatch` with `TextMatch.Input` and uses `TextMatch.Result`. Verify the fields, a nested type and a shipped enum contract, then inspect an owner-authored Routine for which there is no static Javadoc. Verify a standalone Routine with explicit input and output types. This task needs no editor library or semantic completion.

### 06 · Put compiler diagnostics on the author’s source lines

**Outcome.** A compiler message about the owner’s body points to its editable line and column when the location can be mapped. Errors in class declarations, imports or generated code remain intelligible and preserve the original compiler detail. Reuse the existing compiler path and preserve failed-source saving.

**Verify.** Produce an error on body line 2 in a regular Routine and on a known body line in an explicitly resumable Routine. Check an import or declaration error, then correct each failure and compile successfully. Check the original Windows report case, where body line 2 appeared as line 18 of generated Java.

### 07 · Make the working panes usable in compact windows

**Outcome.** At the reported sizes, keep essential labels and actions readable and give the Java body practical editing space. Keep Run browsing, result inspection and log controls usable. Let the body, results and diagnostics scroll or resize sensibly where their contents need room. Work with the existing Dashboard views, including the notification layout from 02.

**Verify.** At approximately 825 × 790 and 620 × 530 window pixels, use the keyboard and pointer to switch tabs, edit and compile a Routine, inspect a Run, navigate its nested output and use log follow. Check the layout with both an empty diagnostics pane and multiple diagnostics. Check that the bounded notification area still leaves the active working pane usable.

### 08 · Make recorded Runs easy to bring into Comparison

**Outcome.** Give the owner a direct way to bring an inspected Run from Activity or Playground into Comparison and narrow the available Run list to find its counterpart. Keep the existing side-by-side details and duration. Use short labels with copyable exact identity in details. An owner should be able to find a relevant pair in a history dominated by the same Operation.

**Verify.** Populate a history with hundreds of lightweight Runs, including repeated calls to the same Operation. Bring a specific completed Run to Comparison, find a counterpart using the available narrowing controls, and verify both selected Run IDs and their outputs. Check a failed Run and compare across a Core restart. This is a discovery and presentation task. Use current measurements.

### 09 · Reuse input across interchangeable implementations

**Outcome.** Make it easy to repeat a Playground experiment with the same compatible input when moving between alternative implementations. Preserve values or provide a clear explicit reuse action. Let genuinely different input contracts use their own controls. Keep the association between each result and the exact implementation that produced it.

**Verify.** Enter text, a pattern and the case setting for one `TextMatch` implementation, run it, then use the same input with the other implementation. Check the recorded inputs and identities and inspect both outcomes. Switch to an incompatible Operation and confirm the new form is correct. Return to the original experiment and check that the owner can recover the input as intended.

## Separately launched questions

### F1 · Investigate IDE-grade Java completion

Run after 05 has been exercised so the feasibility work starts from an authoring journey that already exposes contracts. Deliver a short, evidence-based recommendation. Compare a native OpenJFX `CodeArea` or compatible RichTextFX editor surface with the use of javac for validation and Eclipse JDT Language Server or JDT for Java-aware completion. They solve different parts of the problem.

A useful spike uses a real escorIA-generated Routine and the installed application's classpath. Try completion of a member on the typed `input`, completion of an Operation or JDK type needing an import, and a diagnostic on a known line in the body. Explain how edits to imports and positions in generated source map back to the exposed body and imports. Record startup, memory or package impact if measured and distinguish estimates from observations. Keep the spike isolated. The decision to add an editor dependency or language server is separate from the nine fixes.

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

> Use GitHub to open DidacLL/escorIA PR #118. Read this queue, AGENTS.md, workflows/WORKER.md and the current sources on the PR head. Pick the earliest Pending numbered task whose prerequisites are available. Confirm the current behaviour, implement and verify that one task, and publish one coherent commit to the Part 1 branch with its tracker row and check evidence. Preserve intervening work. If Windows is unavailable, state which Windows checks remain. Hand back the revision and stop. F1 and H1 are separate assignments.
