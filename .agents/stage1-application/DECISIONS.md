# Stage 1 application — architectural discussion

Temporary working record for PR #112, based on [309f786](https://github.com/DidacLL/escorIA/commit/309f786bc39a54553a372b2730190289e88bec01). This is not a second specification. Collect agreements and unresolved design questions here before reconciling the owning documents as a coherent whole. Remove the record once consumed.

## Agreements

- One execution model: Core starts Runs of Operations, whether called from Java or through the common endpoint. A caller identifies the Operation and provides its input; caller identity is not part of the execution design. Ordinary Java construction is not an architectural mechanism.
- Runs execute the supplied Operation with its actual Java input and make results available independently of recording. No additional execution abstraction. The recorded concurrency choice is directly started platform threads, justified by local CPU-intensive and native workloads rather than waiting-intensive server scalability.
- All Runs are tracked and retained, including complex inputs and results where representable. Continuation does not establish a separate category of Run or determine which data is recorded. The continuation boolean belongs to the Operation.
- SQLite is the local Run store. Use established database facilities, including caching, batching and concurrent access as appropriate; no application-wide storage bottleneck or custom scheduling machinery. Recording must not block computation or live result access.
- Do not retain all completed computations in memory or reconstruct historical values at startup. Inspect and retrieve the information needed, when needed.
- Use local resources directly. The Core can acquire local context itself; do not capture and serialize it in an interface merely to pass it back to the same computer. Actual complex Java values remain valid inputs and results.

## Reconcile before further implementation guidance

- The previous edits already recorded much of this in ARCHITECTURE and PRODUCT-MAP. Preserve the existing documents rather than rewriting them after each discussion point. Do not interpret the record as authorizing changes to AGENTS, NORTHSTAR, PRODUCT or the approved Plan scope.
- [a162291](https://github.com/DidacLL/escorIA/commit/a1622918e9693c1e0ba8e01f51d22a16b0189cd3) replaced editable completed-Run retention with retention until owner removal. That policy change was not explicitly agreed; preserve the earlier editable-retention intent when reconciling the documents. The same revision expanded Stage 1 verification wording; assess that against the existing scope rather than adding a new assignment.
- The assistant introduced bounded caching, direct Dashboard database reads, particular Java-value conversion choices and normal-shutdown/replay details. These need to be assessed together for necessity, resource use and consistency with the actual requirements; their presence in the draft architecture does not establish individual engineer acceptance.
- The implementation at [8e365a9](https://github.com/DidacLL/escorIA/commit/8e365a9afa4e4e56940ec59fdb0bc64b015063e2) does not yet realize the corrected model. The open design question is the minimal complete information and execution contract that supports composition, inspection, continuation and experimentation without burdening ordinary computation. Resolve actual shared contracts rather than inventing mechanisms for hypothetical cases.
