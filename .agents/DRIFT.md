# Agent collaboration observations

Observations from the initial repository foundation work, reviewed on 2026-11-02. These are factual records for later review, not new policies or tasks. Status refers to the review branch unless noted otherwise.

- **Project definitions:** Product and architecture material was initially placed among editable development drafts and separated by an academic/engineering distinction. This obscured the boundary between project references and agent exploration. **Status:** repository now keeps definitions in `documentation/` and provisional work in local `.agents/`.
- **Source fidelity:** A supplied detailed product definition was replaced by an abbreviated rewrite during restructuring. The replacement omitted source detail and appeared as project material. **Status:** the supplied consolidated definition has been restored in `documentation/PRODUCT.md`; architecture reference material is in `documentation/ARCHITECTURE.md`.
- **Acceptance ambiguity:** Agent-authored descriptions sometimes presented proposed architecture, scope or decisions as established without confirming the engineer's approval. **Status:** project references retain explicit certainty; acceptance remains with the engineer.
- **Unnecessary coordination files:** Multiple status documents and a staged work hierarchy were introduced before they supported actual development. They added competing places for progress information. **Status:** removed; GitHub activity and existing work surfaces carry handoffs.
- **Navigation overhead:** Manually maintained internal links and indexes were introduced to connect files that could be found by directory and filename. Reorganizing files then required repairing references. **Status:** removed from collaboration guidance.
- **Context canary:** Several tokens and reload procedures were introduced for an instruction-context check. **Status:** consolidated to one chat-only prefix in root `AGENTS.md`.
- **Progress reporting:** Empty GitHub issues, PRs and CI history were treated as a complete account of project progress, despite work outside those records. **Status:** status guidance now distinguishes recorded activity from unknown or unrecorded work.
- **Repository publication:** An earlier review PR and repository-facing descriptions included language derived from internal collaboration rather than neutral project content. **Status:** the earlier PR was closed; publication wording is reviewed before new Git changes.
- **Document automation:** LaTeX compatibility and source-import assumptions expanded workflow setup before the current document sources were available. **Status:** CI is limited to affected document builds; it has not yet been validated with escorIA LaTeX inputs.
- **Recording observations:** The first drift register was created empty although the preceding foundation revisions already provided concrete examples. **Status:** these observations are now recorded.

