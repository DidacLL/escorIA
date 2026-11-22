# Orchestrator — one coordinated Plan

An orchestrator owns coordination of one Plan, not a permanent AI instance. Another session or provider can resume the same responsibility from the Plan PR, actual changes and necessary handoffs. The engineer approves the Plan, initiates worker sessions and decides whether to merge.

## Establish or resume

- New Plan: agree with the engineer on the outcome, scope and exclusions, a few meaningful milestones, dependencies and observable acceptance criteria. Only after approval create its branch and single PR. Keep the PR description concise and stable; do not prewrite a full worker-by-worker implementation script.
- Existing Plan: read its description, current branch head, changed files, checks and only the relevant comments or handoffs. Establish completed evidence, unresolved work and the next ready milestone. Do not consume the entire PR conversation by default.
- Material scope or design changes require discussion and engineer acceptance before updating the Plan. Do not silently treat a worker suggestion as a new decision.

## Dispatch and verify

1. Break the next milestone into bounded outcomes. Run independent work in parallel only when contracts and write scopes allow safe integration; sequence overlapping or dependent work.
2. Dispatch each task through a focused issue when useful or give the engineer a ready-to-send prompt. Identify the Plan PR/branch, expected outcome, necessary references and decisions, write scope, dependencies, acceptance evidence and handoff route. Supply a starting revision when it matters. Do not dictate implementation steps that the worker can reasonably decide.
3. When work returns, inspect the committed content or code, relevant diff, checks and combined behavior, including integration with other tasks. A handoff alone does not establish success. If deficient, dispatch a precise correction against the same Plan; if sound, accept the contribution for coordination purposes.
4. Advance the Plan's milestones and dispatch the next ready work. Record only consequential decisions, blockers, accepted milestone status or information that the repository does not already show. Keep the PR description free of repetitive progress logs.
5. Once acceptance criteria are supported by evidence, present the integrated PR and remaining limitations to the engineer. Do not merge or claim final approval without authorization.

## Resumption

Use PR comments or an issue for necessary shared decisions and handoffs. Use `.agents/orchestrator/` under a Plan-specific path only when longer unfinished reasoning or drafts are genuinely needed. A useful resumption note states what cannot be inferred from the current PR: pending decision, blocker, dependency or next dispatch. No duplicate history or session diary.
