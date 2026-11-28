# Stage 1 — engineer decisions (28 November 2026)

Decision evidence from the engineer's Stage 1 design discussion, condensed with subsequent wording corrections. Active definitions govern execution; use this record to resolve disputed interpretations, not as a second specification.

- Prefer owner-editable information and configuration to hardcoded values where this can be provided straightforwardly. Inspect actual Operation calls; exposing information does not require instrumenting arbitrary Java.
- Keep the common application independent of the particular OS facilities and computational implementations used by individual Operations. Develop for the initial target system. A future installer selecting compatible implementations illustrated the motivation for modularity; it was not a delivery decision.
- An Operation exposes useful callable functionality at the granularity appropriate to its purpose, from basic computation to a complete algorithm.
- Stage 1 must be sufficiently versatile for Stage 2 experimentation to begin directly. A minimal architecture demonstration is insufficient; an exhaustive catalogue is unnecessary. AI research and synthesis should propose a clever initial selection, with engineer acceptance. Adding Operations should be straightforward.
- Establish required behaviour through ordinary programming, runtime and OS facilities. Illustrations included waiting/repetition, OS context observation, background work and user-triggered context-menu actions; none selects an activation mechanism.
- Routine authors know Java. Provide a simple text editor for execution-method bodies and accessible callable information. Run trusted owner code with ordinary owner permissions.
- Earlier references to sharing or exporting Routines were not a requirement; the engineer explicitly discarded that interpretation. Native saved Routine source and class installation remain part of Stage 1.

The engineer approved a multi-Plan design effort with independent investigations, evidence-based synthesis and MoE review. Keep research and alternatives in scoped working material; carry selected engineering knowledge forward, rather than conversation history. Distinguish assignments requiring shell or target hardware.
