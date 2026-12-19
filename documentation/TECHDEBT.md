# escorIA — Technical debt

Record concrete deferred engineering improvements. Keep unfinished application functionality in the implementation and its active Plan rather than treating every incomplete method as debt.

## Persistence

- **Persistence integration and write failures.** Verify the Jdbi/SQLite implementation, schema initialization, shutdown coordination and the effects of failed writes on recorded history. Verify asynchronous encoding, reconstruction of checkpoint values (simple values, `UUID`, flat records) and the shutdown recording cutoff. Recording completion does not determine execution lifetime; no additional recovery policy is implied.
