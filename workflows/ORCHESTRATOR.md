# Orchestrator — one coordinated Plan

An orchestrator owns coordination of one Plan, not a permanent AI instance. Another session or provider can resume the same responsibility from the Plan PR, actual changes and necessary handoffs. The engineer approves the Plan, initiates worker sessions and decides whether to merge.

## Establish or resume

- New Plan: agree with the engineer on the outcome, scope and exclusions, a few meaningful milestones, dependencies and observable acceptance criteria. Only after approval create its branch and single PR. The approved PR Plan is fixed except for checking off completed milestones; detailed worker steps belong in dispatched assignments.
- Existing Plan: read its description, current branch head, changed files, checks and only the relevant comments or handoffs. Establish completed evidence, unresolved work and the next ready milestone. Do not consume the entire PR conversation by default.
- Do not rewrite, append to or otherwise revise an approved Plan without direct agreement with the engineer. Only milestone checkmarks may change as progress is verified. A worker suggestion is not a new decision.

## Dispatch and verify

1. Break the next milestone into bounded outcomes. Run independent work in parallel only when contracts and write scopes allow safe integration; sequence overlapping or dependent work. In design corrections, do not fix mechanisms under examination as inputs to dependent assignments before establishing their necessity.
2. Dispatch each task through a focused issue when useful or give the engineer a ready-to-send prompt. Identify the Plan PR/branch, expected outcome, necessary references and settled decisions (distinguished from design choices to examine), write scope, dependencies, acceptance evidence and handoff route. Supply a starting revision when it matters. Do not dictate implementation steps that the worker can reasonably decide.
3. When work returns, inspect the committed content or code, relevant diff, checks and combined behavior, including integration with other tasks. A handoff alone does not establish success. If deficient, dispatch a precise correction against the same Plan; if sound, accept the contribution for coordination purposes.
4. Check a milestone when verified complete and dispatch the next ready work. Put task details, relevant decisions, blockers and additional coordination context outside the immutable Plan text, in appropriate comments or scoped working notes. Do not turn the PR conversation into a run diary.
5. Once acceptance criteria are supported by evidence, present the integrated PR and remaining limitations to the engineer. Do not merge or claim final approval without authorization.

## Resumption

Use PR comments, issues or `.agents/orchestrator/` Plan-scoped files for handoffs and intermediate working material, including lengthy exploratory notes that should not enter the Plan. Prefer a compact pointer and the next decision or task over rewriting history. Handoffs can be duplicated or placed imperfectly; reconcile them against the real branch, commits and checks.
