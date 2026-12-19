# escorIA — Technical debt

Record concrete deferred engineering improvements. Keep unfinished application functionality in the implementation and its active Plan rather than treating every incomplete method as debt.

## Operations and computational resources

- **Model asset management and availability checks.** Model-backed Operations (ONNX encoders/classifiers/QA, `llama.cpp` GGUF models, Tesseract `traineddata`, Vosk speech models) currently resolve model paths from editable configuration files under `ApplicationPaths.CONFIGURATION` (or owner-supplied locations). Two larger engineering topics remain deferred for engineer discussion:
  1. **Resource availability probing:** Operations do not yet expose a standard availability check (reporting whether required local models, native libraries, or local servers are present/ready) that discovery and family selection strategies (`best`, `adaptive`, `fastest`) can query automatically without failing at execution time.
  2. **Model download and lifecycle:** escorIA does not yet provide built-in model downloading, integrity verification, or storage management inside `ApplicationPaths` folders.

## Execution

- **Bounded waiting on `Run.await()`.** `Run.await()` currently joins the Run thread unconditionally, with no timeout or alternative waiting method. Keep it simple until real Operations or Routines require bounded waiting; treat timeout/cancellation support as an expansion point for future passes.
- **Session Run memory cleanup.** `RunExecutor` currently retains all session `Run` objects in `Map<UUID, Run> runs` so finished Runs remain reusable in memory without SQLite/JSON overhead. Once real Stage 1 Part 2 workloads exist, determine a suitable cleanup criterion (e.g. age, memory budget, or count) for completed, persisted Runs.

## Routine compilation and continuation

- **Checkpoint generation and restoration verification.** Basic `RoutineCompiler` `switch` generation and `Database.checkpointMapper` restoration have been verified across Core restarts for primitives, `String`, `UUID`, arrays and records; keep verifying edge cases (such as `Collection` locals and multi-checkpoint branches) once real Stage 1 Part 2 Routines exercise them. Reconstructing an interrupted resumable Run is an uncommon startup-only path, so latency and efficiency are not the concern here — semantic correctness of the generated code and restored values is.

## Persistence

- **Persistence integration and write failures.** Verify the Jdbi/SQLite implementation, schema initialization, shutdown coordination and the effects of failed writes on recorded history. Verify asynchronous encoding and the shutdown recording cutoff. Recording completion does not determine execution lifetime; no additional recovery policy is implied.

## Dashboard

- **Adaptive layout and display scaling.** Avoid fixed pixel dimensions or font sizes that can clip content or make controls inaccessible on different devices, window sizes, or display scaling settings. Use JavaFX layout sizing, content-derived preferred sizes, relative bounds and inherited fonts. The notification queue now adapts to available window height; audit remaining Dashboard layouts and verify resizing, small windows and Windows display scaling during integrated review.

- **Continuous Run observation cost.** Evaluate the current 250 ms polling interval and full session summary transfer against real computational workloads. Incremental retrieval is an option, not an accepted requirement.
- **Scalar input implementation.** `OperationInput.isSupported()` and `getScalarValue()` enumerate supported leaf types separately. The recursive controls now support structured records, collections and enums through `TypeDTO`; revisit the scalar duplication only when justified by actual additional types. Nullable record components and other leaf values are not yet universally editable.
- **Log inspection.** The current reader assumes appended text. Verify character encoding against Core logging, handle file replacement/truncation and evaluate bounded presentation for large logs. Future distinct Core log sources and source-specific parsing for richer rendering are deferred; no new logging contract has been decided.

- **Computational cost measurement.** Playground currently compares elapsed Run duration. CPU consumption, memory consumption and other resource measurements are not exposed by the current protocol. Investigate suitable measurement and attribution during real computational workloads; no instrumentation design is accepted yet.
