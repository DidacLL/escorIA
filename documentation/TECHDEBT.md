# escorIA — Technical debt

Record concrete deferred engineering improvements. Keep unfinished application functionality in the implementation and its active Plan rather than treating every incomplete method as debt.

## Execution

- **Interruption in `Run.await()`.** The current method delegates to `Thread.join()` and declares `InterruptedException`, whereas `Operation.execute()` does not declare checked exceptions. Review interruption handling when implementing and verifying Routine composition. Preserve the thread interruption semantics.

## Persistence

- **Mutable values in asynchronous recording.** `Database` currently queues Java references and serializes them on the writer thread. Inputs, intermediate outputs and explicitly retained checkpoint values can change between publication and serialization. Establish appropriate value capture at publication without introducing a general copying framework. Preserve independent computation and asynchronous database writes.

- **Persistence integration and write failures.** Verify the Jdbi/SQLite implementation, schema initialization, shutdown coordination and the effects of failed writes on recorded history. Instance release after the final recording attempt is already established; no additional recovery policy is implied.
