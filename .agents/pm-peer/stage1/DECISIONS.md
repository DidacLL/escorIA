# Stage 1 — engineer decisions (28 November 2026)

Decision evidence from the engineer's Stage 1 design discussion, condensed with subsequent wording corrections. Active definitions govern execution; use this record to resolve disputed interpretations, not as a second specification.

- Prefer owner-editable information and configuration to hardcoded values where this can be provided straightforwardly. Inspect actual Operation calls; exposing information does not require instrumenting arbitrary Java.
- Keep the common application independent of the particular OS facilities and computational implementations used by individual Operations. Develop for the initial target system. A future installer selecting compatible implementations illustrated the motivation for modularity; it was not a delivery decision.
- An Operation exposes useful callable functionality at the granularity appropriate to its purpose, from basic computation to a complete algorithm.
- Stage 1 must be sufficiently versatile for Stage 2 experimentation to begin directly. A minimal architecture demonstration is insufficient; an exhaustive catalogue is unnecessary. AI research and synthesis should propose a clever initial selection, with engineer acceptance. Adding Operations should be straightforward.
- Establish required behaviour through ordinary programming, runtime and OS facilities. Illustrations included waiting/repetition, OS context observation, background work and user-triggered context-menu actions; none selects an activation mechanism.
- Routine authors know Java. Provide a simple text editor for execution-method bodies and accessible callable information. Run trusted owner code with ordinary owner permissions.
- Earlier references to sharing or exporting Routines were not a requirement; the engineer explicitly discarded that interpretation. Native saved Routine source and class installation remain part of Stage 1.

- The dashboard is escorIA's complete GUI; all available functionality is accessible. The companion offers lighter, more immediate access to selected functionality, with distinctive presentation in Stage 2. Conversation is only a possible capability, not a priority or an organizing principle.
- Provide a straightforward welcome view with preferred functionality and useful information, access to current activity, recent outcomes and problems, interactions, and configuration. Names and applicable context can suffice to make functionality accessible; no bespoke UI authoring system is required.
- Routine authoring belongs to application configuration. Ordinary invocation and experimentation should reuse functionality and presentation components; a dedicated Playground supports understandable inspection and comparison of executions. Proposed layouts and examples do not select a navigation structure or new Operations.
- Require clean, modular, extensible and replaceable components throughout development. Stage 1 emphasizes understandable, helpful use; refinement and additional capabilities may follow Stage 2 experience. Keep CI stable and do not couple routine integration checks to machine-dependent experiments.

The engineer approved a multi-Plan design effort with independent investigations, evidence-based synthesis and MoE review. Keep research and alternatives in scoped working material; carry selected engineering knowledge forward, rather than conversation history. Distinguish assignments requiring shell or target hardware.
