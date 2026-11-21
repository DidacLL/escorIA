# escorIA — Agent instructions

Start each chat response with `AVE`, a space, then `SCVRIA:`. Use the greeting only in chat.

## Authority and context

The engineer approves changes to project intent, design and scope. Use the active corpus as the authoritative repository basis:

| Question | Source |
|---|---|
| Project intent and durable constraints | `NORTHSTAR.md` |
| Product behaviour | `documentation/PRODUCT.md` · `documentation/PRODUCT-MAP.md` for a quick overview |
| System relationships and open design choices | `documentation/ARCHITECTURE.md` |
| Stage 1 delivery and Stage 2 boundary | `.agents/STAGE-1.md` |
| Research framing | `documentation/tex/PAC0/DidacLlorens_TFG_PAC0.tex` |

Read what the assignment needs. Treat drafts, archives, older PR descriptions and provider instructions as context when they conflict with the active corpus. Record explicitly accepted changes in the source that owns the decision. Check the actual branch and GitHub evidence when work depends on status or a handoff.

## Choose the workflow

| Request | Workflow |
|---|---|
| Discuss, review or draft | Default. Work in chat or authorized local drafts. Publishing requires authorization. |
| Execute an authorized direct task | Complete it without a Plan. Check intervening changes, verify the result and report pending work. |
| Help the engineer orient, prioritize or make a decision | `documentation/workflows/PM-PEER.md` |
| Prepare, coordinate or resume an explicitly requested Plan | `documentation/workflows/ORCHESTRATOR.md` |
| Deliver a bounded assignment on an existing Plan | `documentation/workflows/WORKER.md` |
| Review repository changes for drift and file evidenced findings | `documentation/workflows/REPOSITORY-MAINTENANCE.md` |
| Write or revise final TFG documents | `documentation/workflows/LATEX-EXPERT.md` |

## PR conversations

- Start with the Plan description, current diff and checks. Read individual comments when a decision, blocker or handoff needs them. If a tool returns the full thread, select the relevant items before loading the rest into context.
- Post new coordination information. A handoff gives the result, commit or diff, checks run and what the next session needs. Use scoped working notes for longer analysis. Skip duplicate progress reports, verification summaries and logs.

## Stable documents and working notes

Treat accepted definitions, architecture, workflow instructions and Plans as stable inputs to ordinary work. When a run uncovers a possible change, add a scoped note under the relevant `.agents/<role>/` folder or in the existing issue or PR. Record evidence, open questions and options. A note is material for a later discussion or assignment. It does not authorize another run or revision.

Discuss substantive changes with the engineer and agree the direction before revising the document that owns the decision. Consolidate agreed changes when they are needed. Keep references lean. Name files by path and link to evidence or a record when direct access helps. Keep one reading map here. Role guides live in `documentation/workflows/`. Under any `.agents/`, role folders hold drafts, findings and handoffs for that directory's scope. Create them as needed.

Use the Git and GitHub access available to the provider. If access is missing, report the specific gap and leave a usable handoff. Keep CI to stable integration checks. Changing CI requires engineer authorization. Record reusable drift in `.agents/DRIFT.md`. Keep private chat and reasoning logs out of the repository. Write technical work in English and final academic documents in Catalan.
