# Parallel assignment index

Read [README.md](README.md) once. Each worker reads its own standalone brief, not the other briefs. The engineer can start A–F concurrently; the drafts must be complete prose, not proposals. G starts once drafts A–F are available (can check progress and prepare a partial review earlier). H can inspect toolchain immediately and integrates after G. H validates and finalizes F's attachment list. No repeated interventions from the engineer are expected.

| Task | Owns | Dependency | Brief |
|---|---|---|---|
| A | Memòria chapters 1–2 | none | [A-CONTEXT.md](A-CONTEXT.md) |
| B | Chapter 3; computational research support | none | [B-COMPUTATION.md](B-COMPUTATION.md) |
| C | Chapter 4; design support contribution | none | [C-DESIGN.md](C-DESIGN.md) |
| D | Chapter 5; engineering/verification support contribution | none | [D-ENGINEERING.md](D-ENGINEERING.md) |
| E | Chapter 6; AI-assisted development support | none | [E-AI-METHOD.md](E-AI-METHOD.md) |
| F | PAC3 follow-up and submission manifest draft | none | [F-PAC3.md](F-PAC3.md) |
| G | Chapters 7–9, front matter, coherence and evidence review | A–F | [G-SYNTHESIS.md](G-SYNTHESIS.md) |
| H | Typeset, compile, inspect PDFs and package submission | G, F | [H-PRODUCTION.md](H-PRODUCTION.md) |

Use one contributor session per letter, or combine A and C if necessary; keep B and D separate because their source evidence differs. No contributor needs to ingest the entire diary. Prioritize completed main narrative over expansive supporting documents: support draft can be compact and selectively detailed; do not generate giant duplicative appendices. For tonight, the required products are the two PDF documents and verifiable partial outputs. Supporting reports are useful only if they improve clarity and are ready in time.

## Copy-paste launch instruction

> Continue escorIA's authorized PAC3 documentation Plan on DidacLL/escorIA branch `plan/pac3-documentation`. Read `.agents/pac3/README.md` and the assignment brief for task **[LETTER]** in `.agents/pac3/ASSIGNMENTS.md`. Execute that task fully, publish only its designated outputs, and hand off the exact commit and unresolved evidence limitations. Do not reread unrelated material, request approval for ordinary writing, edit shared TeX unless assigned H, or alter application code. The deadline is tonight.

For G/H, use the same instruction with the corresponding letter when required drafts have arrived. Work against pinned evidence, read the current documentation branch to find sibling drafts. Finish, publish, and report; no plan-only response.