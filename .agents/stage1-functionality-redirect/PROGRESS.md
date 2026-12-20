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

## Completed slice — Phase 1 TextSimilarity deterministic alternatives

Added the shared plain-text pair contract and three interchangeable deterministic strategies:
- `escoria/families/TextSimilarity.java`
- `escoria/operations/similarity/ExactNormalizedSimilarity.java`
- `escoria/operations/similarity/EditDistanceSimilarity.java`
- `escoria/operations/similarity/LexicalSimilarity.java`
- `escoria/operations/similarity/SimilarityText.java`

Reuses existing TextProcessing normalization, tokenization and two-row Levenshtein computation (also used in dbf50494 ranking code). No new dependencies. Null text is empty; whitespace runs collapse, case and diacritics are ignored. Equal normalized strings score 1; distinct tokenless strings score 0 in Jaccard. Edit distance uses UTF-16 code units. Lexical scores ignore token order and multiplicity. Scores are not calibrated probabilities. Only fastest() is provided until the embedding strategy exists.

Source review only; independent tests and CI compilation remain pending. Existing TextMatch and ranking code are not used by this family; their disposition remains separate work.

## Exact next pending slice

Phase 1 — VectorSimilarity: implement the vector-pair cosine contract before embedding composition. Retained vector preparation and EmbeddingTextSimilarityRoutine remain pending.
