# Dashboard — proposed work plan

Status: proposal within Stage 2, for engineer review. PR #124 targets stage2. The Dashboard is the advanced interface and computational playground, distinct from the desktop pet. Use current PRODUCT-MAP, ARCHITECTURE, INPUTS-OUTPUTS, TECHNICAL-DECISIONS and actual current code; the owner can inspect, configure, develop, compose and experiment without the Dashboard defining the Operation model.

## Establish current behaviour

Use the current integrated revision on Windows. Walk through Home, Activity, Configuration/Routine authoring and Playground using actual available Operations and Routines, including an alternate implementation and retained information. Read the 19 December Windows review and PART-1-FIX-QUEUE as historical evidence: draft preservation, notification bounds, restart, authoring references, diagnostics, names and comparison received subsequent work. Check present code and behaviour before classifying any of those as unresolved. Record specific triggers, effects, revision and evidence; do not assume past fixes or failures survive.

## Refine the experience

- Make discovery, descriptions and actual input/output structures understandable; preserve concrete values and avoid guessing semantics from names or local IDs. Keep full identities accessible when relevant.
- Make the Routine loop practical: edit unrestricted Java, understand available Operations and their contracts, save and reopen, inspect meaningful diagnostics, compile and know when a class becomes available. Preserve drafts and ordinary code. Investigate editor assistance or completion if it solves actual pain; compare feasibility, packaging, cost and usability rather than promising IDE completion.
- Make experiments repeatable and comparable: select relevant prior Runs, reuse compatible inputs, inspect intermediate/final values, exceptions, durations and alternatives. Assess which resource costs are actually available and what additional measurement is useful; do not invent a universal benchmark or telemetry mechanism.
- Refine Home, Activity, configuration, retained-information access and questions/notifications around concrete use. Protect interaction across disconnection, long-running work, resizing, high DPI and keyboard use where relevant. Do not require owner supervision of normal operations.

## Dependencies and verification

Work from actual integrated Core endpoints; describe missing capabilities to #125 with a user journey and evidence instead of forcing a frontend workaround into the architecture. Coordinate presentation shared with the pet without making either frontend depend on the other. Check the Windows UI with representative real Operations and Routines, independent frontend closure, saved edits, meaningful errors, comparison and settings. Add focused automated checks when they protect observed behaviour. Existing tests, fixes and user information must be preserved. Report residual limitations and whether any change needs a shared design decision.

## Coordination and boundaries

The Dashboard independently uses CoreClient for shared application actions and may access ordinary local files and documentation directly. Preserve owner-written Java, drafts, diagnostics and the Core's ownership of Runs and retained information. Do not introduce a private backend, a competing application-database connection or blocking UI polling.

For a real need to change the shared Core runtime, protocol or application Database, describe the affected journey and existing behaviour to Core #125; Core can accept, decline or refine an in-scope change. Continue UI work that does not depend on it. Coordinate actual experience and data needs directly with Companion #123 and experiments #126. Follow the [shared coordination guide](https://github.com/DidacLL/escorIA/blob/stage2/.agents/stage2/COORDINATION.md).
