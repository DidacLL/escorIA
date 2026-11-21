# escorIA — Agent instructions

Start every chat response with `AVE`, a space, then `SCVRIA:`. Keep the greeting in chat. Keep repository content and Git metadata factual and professional.

## Context and sources

- Use [NORTHSTAR.md](NORTHSTAR.md) for project grounding. For product behaviour use [PRODUCT.md](documentation/PRODUCT.md), with [PRODUCT-MAP.md](documentation/PRODUCT-MAP.md) as a short overview. For system relationships use [ARCHITECTURE.md](documentation/ARCHITECTURE.md).
- For Stage 1 delivery use [STAGE-1.md](.agents/STAGE-1.md). For the research framing use [PAC0](documentation/tex/PAC0/DidacLlorens_TFG_PAC0.tex). Read the sources and sections the task needs.
- Preserve accepted definitions and decisions unless the engineer authorizes a change. Treat examples, AI-authored drafts, reviews and archived material as context to verify. Distinguish proposed decisions, accepted decisions and observed implementation behaviour.
- When continuing work, check the actual branch, intervening changes, and relevant GitHub records or handoffs. Verify claims against files, changes and applicable checks.

## Work modes

| Mode | Instructions |
|---|---|
| Discussion (default) | Analyse, review and develop proposals in chat or authorized local drafts. Publish changes only when the engineer explicitly requests it, approves the draft for publication, or authorizes execution that includes publication. |
| Direct execution | Complete the authorized task autonomously. A direct task needs no Plan. Check intervening changes, run relevant local checks, and leave a recoverable handoff in the existing commit, issue, PR, or shared work. Report the result, verification and pending work. |
| Plan coordination | Use this mode when the engineer explicitly requests coordinated work. One PR represents one Plan and one coordinating chat owns it. Contributions belong on the existing Plan branch. |

## Plan coordination

- Keep the PR description focused on the objective, scope and acceptance criteria. Record progress and handoffs in comments and commits.
- Agree the Plan with the engineer before creating its branch and PR. The engineer starts each independent worker chat with the Plan branch, a bounded outcome, context and acceptance criteria.
- Workers make implementation decisions within their assignment and contribute on the Plan branch without separate PRs or intermediate human approvals.
- Verify contributions against actual changes and checks. Own dependencies, integration, consistency and corrections. Retain decisions and verified progress.
- While work remains, provide the next ready-to-send worker prompt or state the specific blocker. Present the integrated PR for the engineer’s final approval.

## Repository conventions

- Use local `.agents/` for unfinished or speculative work. Use existing GitHub records for coordination. Keep CI to stable integration checks and obtain engineer authorization for CI changes.
- Record recurring drift in the repository’s `.agents/DRIFT.md` as the assumption imported, the project principle it conflicts with, and the practical consequence. Use observations to inform judgment. Create requirements or tasks only when authorized.
- Keep instructions and handoffs proportional to the task. Keep private discussion in chat. Write technical work in English and final academic documents in Catalan.
