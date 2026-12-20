# Stage 1 Functionality — Computational Redirect Progress

## Governing source

`.agents/stage1-functionality-redirect/COMPUTATIONAL-REDIRECT.md` on `escoria_computational_implementation_review`. The current development branch originally pointed to `dbf50494`; that older implementation does not establish completion of the redirected three-phase plan. Record only migrated and reconciled work as completed here.

## Completed slice

**Phase 1 — LineDiff standalone structural comparison.**

Preserved the linear-space Myers implementation and its original line-edit semantics. Moved its `Input`, `Result`, `Edit`, and `Kind` declarations into `LineDiff`, removed its `TextDiff` Family association, and removed the redundant `TraceLineDiff` alternative and `TextDiff` family. This is a standalone Operation rather than an artificial interchangeable Family.

Files:
- `core/src/main/java/escoria/operations/comparison/LineDiff.java` — adapted from the implementation already on the branch at `dbf50494`.
- `core/src/main/java/escoria/operations/comparison/TraceLineDiff.java` — deleted.
- `core/src/main/java/escoria/families/TextDiff.java` — deleted.
- `.agents/stage1-functionality-redirect/PROGRESS.md` — created.

Verification and assumptions:
- Source signatures and dependency on `java-diff-utils` 4.12 were inspected; no new tests were added, as verification is assigned independently.
- This slice does not claim that the rest of `dbf50494` satisfies the redirect: remaining capability families, state preparation and model work still require review and migration.
- No assumptions about the semantic compatibility of different diff algorithms have been introduced; the selected algorithm is the existing linear-space Myers diff.

## Exact next pending slice

**Phase 1 — `TextSimilarity` base family:** introduce the shared plain-text pair input and normalized score contract with `ExactNormalizedSimilarity`, `EditDistanceSimilarity` and `LexicalSimilarity`, ensuring all accept identical input semantics. Leave embedding/model-backed composition and other Phase 1 groups pending. Do not retain `TextMatch` as a substitute for this contract.
