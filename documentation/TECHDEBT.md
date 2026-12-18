# escorIA — Technical debt

Record concrete deferred engineering improvements. Keep unfinished application functionality in the implementation and its active Plan rather than treating every incomplete method as debt.

## Persistence

- **Persistence integration and write failures.** Verify the Jdbi/SQLite implementation, schema initialization, shutdown coordination and the effects of failed writes on recorded history. Verify asynchronous encoding, reconstruction of heterogeneous checkpoint values and access to history immediately after computation when recording is pending. Recording completion does not determine execution lifetime; no additional recovery policy is implied.


### Operation input and output contracts — unresolved design

Neither the previous implementation nor the provisional contract consolidation constitutes an accepted solution.

The application currently employs several mechanisms for resolving, representing and retrieving Operation and Family input and output types. Their combined necessity, correctness and consequences for ordinary Java programming have not been established.

The central unresolved problem is providing natural, safe and intelligible access to Operation results when developing and composing functionality, without introducing unnecessary type machinery, conversions, execution overhead or management responsibilities for the author.

Ordinary execution must use Java values directly. JSON conversion serves persistence and communication, not computational composition.

The provisional consolidation explores reusing discovered contracts. It does not resolve fresh result access, guarantee type-safe historical retrieval or establish that Jackson's type representation is appropriate for Java source generation.

Evaluate the previous and provisional approaches together, including reflection, Jackson type resolution, mapping declared contracts, explicit retrieval types and simpler alternatives. Assess their actual necessity and consequences through representative Operations and Routines.

Neither implementation should be treated as an architectural precedent or extended on the assumption that its design is correct. The issue remains open pending engineering assessment, empirical verification and explicit acceptance.
