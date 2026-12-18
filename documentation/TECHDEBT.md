# escorIA — Technical debt

Record concrete deferred engineering improvements. Keep unfinished application functionality in the implementation and its active Plan rather than treating every incomplete method as debt.

## Persistence

- **Persistence integration and write failures.** Verify the Jdbi/SQLite implementation, schema initialization, shutdown coordination and the effects of failed writes on recorded history. Verify asynchronous encoding, reconstruction of heterogeneous checkpoint values and access to history immediately after computation when recording is pending. Recording completion does not determine execution lifetime; no additional recovery policy is implied.


### Provisional contract consolidation

Verify canonical type names as Java source, particularly arrays and nested classes; retaining reflection Type for source generation is a valid alternative. Historical retrieval by UUID uses the current discovered output contract, with an additional SQL query and registry scan; combining queries is a valid alternative. Explicit Class and TypeReference overloads remain available for changed or missing contracts. Caller-inferred output types are not statically verified. Evaluate side consequences and test after skeleton closure. Fresh result access remains unresolved.
