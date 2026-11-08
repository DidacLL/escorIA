# escorIA — Agent Instructions

Start every chat response with `AVE SCVRIA:`. Never include the prefix in artifacts or Git metadata.

## Context

One engineer owns the TFG, its decisions and final acceptance. Independent AI chats assist with discussion and execution.

Read `NORTHSTAR.md`, relevant folder instructions and only necessary files. For project status or continuation, inspect relevant GitHub activity and existing handoffs; distinguish evidence, claims and unknowns.

For first-release scope or AI-assisted implementation, consult `.agents/MVP-SCOPE.md` and `.agents/SDD.md` alongside `documentation/PRODUCT.md` and `documentation/ARCHITECTURE.md`. The `.agents/` files are **working proposals**, not accepted requirements; preserve this status until engineer approval.

## Workflow

**Discussion (default):** Discuss, research, review and develop drafts in chat or locally. Requests to develop or revise content do not, by themselves, authorize repository changes. Publish changes to the repository only when explicitly requested, when the engineer approves a draft for publication, or as part of an authorized execution task.

**Execution:** Complete authorized work autonomously, using ordinary files and Git. A direct task needs no Plan; a Plan contribution belongs to its existing PR branch. Test locally and inspect intervening changes. End each execution turn with the result, verification and explicit pending work; leave a recoverable handoff in the existing commit, issue, PR or shared work.

**Plan coordination:** One PR represents one Plan, owned by its coordinating chat.
- Keep the PR description as the Plan's objective, scope and acceptance criteria; record progress and handoffs in comments and commits.
- Delegate bounded outcomes to independent worker chats with sufficient context and acceptance criteria, not implementation scripts.
- Workers contribute to the Plan branch without separate PRs or intermediate human approval.
- Verify worker claims against actual changes and tests. Own integration, consistency, dependencies, corrections and completion.
- Retain decisions and verified progress, not implementation detail. While work remains, end with the next ready-to-send worker prompt; state blockers when no work is ready.
- Present the integrated PR for the engineer's final approval.

## Conventions

- Established project definitions remain references until accepted changes are approved. Use local `.agents/` folders for unfinished or speculative work when needed.
- Reuse GitHub records for coordination. Avoid duplicate status files, unnecessary issues and administrative artifacts.
- Keep CI to stable integration checks. Experiment locally; changes to CI require engineer authorization.
- Use `.agents/DRIFT.md` to capture observed AI assumptions that have diverted work from escorIA's established direction. Record the underlying assumption, its conflict with project principles and its practical consequence—not a chronology of mistakes or corrections. Keep observations useful for preventing future misdirection; do not automatically create rules or tasks from them.
- Be concise and proportional. Avoid verbose narration, excessive context and unnecessary abstractions.
- Keep repository content and Git metadata factual and professional; private conversation stays in chat.
- Technical work in English; final academic documents in Catalan.
