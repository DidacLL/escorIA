# escorIA — Technical debt

Record concrete deferred engineering improvements. Keep unfinished application functionality in the implementation and its active Plan rather than treating every incomplete method as debt.

## Execution

- **Bounded waiting on `Run.await()`.** `Run.await()` currently joins the Run thread unconditionally, with no timeout or alternative waiting method. Keep it simple until real Operations or Routines require bounded waiting; treat timeout/cancellation support as an expansion point for future passes.

## Routine compilation and continuation

- **Checkpoint generation and restoration verification.** Verify `RoutineCompiler`'s generated `switch` cases and retained-variable declarations against representative Routines (including primitives, `String`, `UUID`, arrays, records and collections), and verify `Database.checkpointMapper` reconstructs those retained types cleanly. Reconstructing an interrupted resumable Run is an uncommon startup-only path, so latency and efficiency are not the concern here — semantic correctness of the generated code and restored values is.

## Persistence

- **Persistence integration and write failures.** Verify the Jdbi/SQLite implementation, schema initialization, shutdown coordination and the effects of failed writes on recorded history. Verify asynchronous encoding and the shutdown recording cutoff. Recording completion does not determine execution lifetime; no additional recovery policy is implied.
