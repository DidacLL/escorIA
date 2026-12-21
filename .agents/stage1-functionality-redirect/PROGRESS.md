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

## Completed slice — Phase 1 VectorSimilarity

Introduced standalone `core/src/main/java/escoria/operations/similarity/VectorSimilarity.java` with `Input(float[] left, float[] right)` and `Result(double score)`. This is a cosine similarity computation, not a `TextSimilarity` strategy or a new Family: cosine ranges from -1 to 1, so it must not be interpreted as the normalized text score contract.

Both arrays must be nonnull, nonempty, of equal dimension and entirely finite; invalid inputs raise `IllegalArgumentException`. Zero magnitude on either side returns 0.0 (undefined direction); other scores retain negative values for opposed directions. Computation scales components before accumulation and clamps rounding overflow to [-1, 1]. Neither input array is mutated. No model or retained-state dependency was introduced.

Source inspection against the Java 25 Operation contract and redirect completed. No new tests or Maven execution were performed in the connector-only environment; independent verification remains pending.

## Completed slice — Phase 1 retained computational state helper

Added `escoria.toolkit.ComputationalStateStore`, ordinary Java using the existing Jackson dependency. Named JSON artifacts live under `ApplicationPaths.INFORMATION/computational/<kind>/<name>.json`; an explicit root constructor permits independent verification. Each document contains typed payload and metadata (schema identifier including version, optional model identity and vector dimension). Reads require exact metadata compatibility; missing or incompatible artifacts fail rather than returning empty state. Producers remain responsible for validating payload shape and defining model identity. Writes serialize to a sibling temporary file and atomically replace the target; unsupported atomic moves fail rather than silently degrading. Names are portable ASCII identifiers, case sensitivity follows the filesystem. Concurrent replacements are last-writer-wins; read-modify-write coordination, if needed, belongs to the preparation Operation. JSON is the initial format; binary optimization is not implemented.

Source review against ApplicationPaths, existing Jackson usage and core dependencies completed. No new tests or Maven execution; restart persistence and Windows filesystem behavior remain for independent verification.

## Completed slice — Phase 1 LexicalIndexPrepare

Added standalone `escoria.operations.ranking.LexicalIndexPrepare` with the specified Input and PreparedState records. Reuses TextProcessing.termFrequencies and the corpus-statistics computation from LexicalTextRank. Persists per-document term frequencies, token lengths, corpus document frequencies and average length using ComputationalStateStore (kind lexical, format lexical-index-v1). Original text and zero-based item positions are retained so later ranking can return original matches and align with vectors prepared from the same ordered collection. Duplicate and blank items remain distinct; null items are rejected. Empty collections are valid and have average length zero; future BM25 scoring must handle zero average length. Re-preparing a name replaces the prior artifact. No ranking or Family changes in this slice.

Source inspection against Operation, TextProcessing, LexicalTextRank and ComputationalStateStore completed. No new tests or Maven execution; independent compilation and persistence verification pending.

## Completed slice — Phase 1 OnnxVectorPrepare

Added standalone OnnxVectorPrepare with the specified role, input and summary contracts. Retains ordered original items, role and normalized float matrix under vector/<name>, with onnx-vector-v1 metadata. OnnxTextEncoder reuses the existing OnnxEmbeddingRank pooling computation and OnnxSupport/ModelConfig. It is ordinary Java, not an Operation. Model identity hashes the ONNX and tokenizer file contents plus both prefixes, pooling, output and token limit. Assumes self-contained ONNX exports and unchanged files during execution; external tensor sidecars are not fingerprinted. Empty collections, null items, zero/nonfinite embeddings and inconsistent dimensions are rejected. Each preparation opens and closes one encoder, and replaces the artifact only after successful encoding. Existing cold ranking remains unchanged pending its own migration.

Source inspection only; no Maven execution or new tests. Native inference, compatibility and restart persistence require independent verification.

## Completed slice — Phase 1 NaiveBayesFit

Added standalone NaiveBayesFit, adapting the sufficient-statistics computation from NaiveBayesClassifier. Uses the same TextProcessing tokenization, empirical class priors and multinomial term counts. Retains class example counts, long token totals, per-class term counts and vocabulary size under naive-bayes/<name> with multinomial-naive-bayes-v1 metadata. The vocabulary can be recovered as the union of class term keys. Labels are exact, case-sensitive strings and the summary is sorted lexically. Duplicate examples count separately; blank text is allowed, null text and blank labels are rejected. Empty example sets are rejected; tokenless models can be retained but prediction must abstain without vocabulary evidence. Re-fitting replaces the named artifact. The static fit computation is reusable by later inline classification; existing prediction remains unchanged pending its own migration. LabeledText and FittedModel are local records pending shared classification contract migration.

Source inspection only; no Maven execution or new tests. Independent compilation, persistence and prediction verification remain pending.

## Completed slice — Phase 1 VectorCentroidFit

Added standalone VectorCentroidFit with the specified input and summary. Reads the prepared vector artifact once, without loading an encoder, and groups vectors by positional labels. Normalizes each class sum (equivalent to normalizing its arithmetic mean), using double accumulation. Retains centroids, example count and source encoding role under vector-centroid/<name> with vector-centroid-v1 metadata preserving source model identity and dimensions. Labels are exact and case-sensitive, sorted in the summary. Rejects mismatched counts/dimensions, blank labels, nonfinite vectors, squared norms differing from unity by more than 1e-5, and exactly cancelling class sums. Labels must correspond to the current collection order; no separate collection revision is supplied by the accepted contract. Re-fitting replaces the named model.

Extended ComputationalStateStore with a typed read returning metadata and payload together, necessary because the fit contract supplies a collection name rather than its encoder identity/dimensions. Existing exact-match load retains its compatibility check. The fit checks source format and vector metadata before computation; future prediction must check its encoder compatibility. No new dependencies or prediction implementation.

Source inspection only; no Maven execution or new tests. Independent compilation, numerical and persistence verification pending.

## Completed slice — Phase 1 NumericBaselineFit

Added standalone NumericBaselineFit with the specified input and summary. Retains original observations, summary and quartiles under numeric-baseline/<name> with numeric-baseline-v1 metadata. Append reads the previous observations and recomputes exact statistics over the combined collection; a missing file initializes a baseline, while incompatible or unreadable state fails. Replacement does not read previous state. Uses population standard deviation (scaled Welford accumulation), type-7 interpolated quartiles, IQR and unscaled median absolute deviation. Rejects empty combined collections, null/nonfinite observations and nonfinite summary statistics. Singleton and constant baselines have zero dispersion. Observations are retained in input order; sorting uses a separate array. Append is a read-modify-write operation; concurrent writers to the same name are not coordinated across processes or filesystem aliases. Exact recomputation costs O(n log n) time and O(n) memory; no approximate streaming quantiles introduced.

Source inspection against Operation and ComputationalStateStore completed. No new dependencies, tests or Maven execution. Independent numerical, append and restart verification pending. DescriptiveStats and BaselineDeviation remain separate slices and must use consistent statistical conventions.

## Completed slice — Phase 1 EmbeddingTextSimilarityRoutine

Added the composed Routine implementing TextSimilarity and exposed it through TextSimilarity.best(). Uses the existing OnnxTextEncoder with one encoder per pair, both texts encoded with the passage role to preserve symmetry, then invokes VectorSimilarity through core.run(). Negative cosine is clipped to zero; positive cosine is preserved. Null means empty, identical strings score one, and blank versus nonblank scores zero. Unlike deterministic alternatives, nonblank text is passed intact to the tokenizer. best() selects semantic comparison, not a measured universal accuracy winner; nontrivial comparisons require configured compatible model files and inference failures propagate. No persistent temporary collections or new dependencies. Model loading and fingerprinting per pair may be expensive; prepared comparisons remain separate work.

Source inspection against Routine, Family, ModelConfig, OnnxTextEncoder and VectorSimilarity completed. No Maven execution or new tests; independent inference and compilation verification pending.

## Completed slice — Phase 1 DescriptiveStats

Added standalone DescriptiveStats with the specified input and result records. Extracted the existing NumericBaselineFit computation into ordinary Java NumericStatistics so both use population standard deviation, type-7 interpolated quartiles and unscaled median absolute deviation. Variance is the square of population standard deviation (subject to double rounding). Empty, null or nonfinite observations and nonrepresentable statistics are rejected; variance overflow is rejected by DescriptiveStats only. The shared computation retains the baseline's finite-IQR requirement. Baseline persistence format and append behavior remain unchanged. No new dependencies or tests; source inspection only, compilation and numerical verification pending.

## Completed slice — Phase 1 BaselineDeviation

Added standalone BaselineDeviation with the specified input and result records. Reads NumericBaselineFit state using exact metadata compatibility and does not modify observations. Computes signed population z-score and modified z-score (normal-consistency factor 0.6744897501960817 applied to raw MAD). Interprets outsideIqr as strictly outside Tukey inner fences (1.5 IQR), not merely outside the middle half of observations. Zero spread at the corresponding center returns zero; zero spread away from the center rejects the computation because the specified primitive-double result has no explicit undefined representation. Nonfinite observations and unrepresentable scores are rejected. This convention limits deviation checks for constant or zero-MAD baselines and requires independent review. Missing/incompatible artifacts fail. No new dependencies or tests; source inspection only.

## Completed slice — Phase 1 LinearTrend

Added standalone LinearTrend with the specified paired-list input and slope, intercept and R-squared output. Ordinary least squares with intercept uses centered online covariance and variance accumulation, with power-of-two scaling to reduce overflow. Requires at least two finite pairs and nonconstant x; constant y returns slope zero and R-squared one (perfect constant fit convention, rather than undefined R-squared). Rejects nonfinite results. Floating-point rounding, extreme dynamic ranges and near-degenerate inputs remain numerical limitations. No retained state, dependencies or new tests. Source inspection only; independent compilation and numerical verification pending.

## Completed slice — Phase 1 DocumentTextExtract

Added standalone DocumentTextExtract with the specified Input and Result and PageText(int page, String text, boolean hasNativeText). Reuses PDFBox extraction from Documents and the existing POI Documents.readDocx helper. PDF pages retain one-based physical page numbers, including empty pages; native text availability means nonblank extractable text, not proof of a complete or accurate text layer. Mixed text/image pages with any extractable text are not identified as needing OCR. DOCX is flow-based and POI does not render physical pages: returns one logical document unit, not fabricated pagination. This is a partial limitation of the requested per-page DOCX contract; true physical pagination requires a rendering capability not present in the existing dependencies. PDF extraction iterates the document per page and may be inefficient for large documents. Unsupported extensions and unreadable files fail. No OCR, new dependencies or changes to existing consumers. Source inspection only; independent compilation and document verification pending.

## Completed slice — Phase 1 OcrRecognize

Upgraded the existing standalone Operation to return text, language and word-level TextBox records with one-based page identity, top-left pixel coordinates and native Tesseract confidence (0–100, not a calibrated probability). PDF pages are rendered individually at 300 DPI using existing PDFBox; images use ImageIO, including multiple frames where supported by the reader. Text retains page boundaries using form feeds. Existing language and tessdata configuration and static recognize entry point are preserved. Text and boxes are obtained through separate Tess4J calls on the same raster; this incurs extra recognition work and does not guarantee exact text-to-box alignment. Image format support depends on installed ImageIO readers. No new dependencies or OCR composition. Source inspection only; native execution, compilation and geometry verification pending.

## Completed slice — Phase 1 SpeechRecognize

Reconciled the existing standalone Vosk Operation with the specified Input(filePath, modelPath), Result(transcript, words) and Word(word, startSeconds, endSeconds, confidence) record names. Preserved the existing cached model, configured default model path, Java Sound conversion to mono 16 kHz PCM, segment accumulation and final flush. Zero-length reads are not passed to Vosk. Timings are seconds from audio start and confidence is native Vosk output, not calibrated. Audio support remains limited to formats readable and convertible by Java Sound; no new codecs or dependencies. Renamed record components change serialized field names; consumers must use the accepted contract. Source inspection only; no Maven execution or new tests. Native recognition and timing verification remain pending.

## Completed slice — Phase 1 DocumentRecognizeRoutine

Added DocumentRecognize family and composed Routine. Native extraction runs once; only PDF pages with blank extracted text invoke OCR through Core.run. Native pages retain their text and empty boxes; OCR pages retain original page numbers and word boxes. DOCX remains one logical native text unit, including empty documents; embedded DOCX images are not rendered. Mixed native/image content on a page with native text is not OCRed. Extended OcrRecognize.Input with nullable one-based PDF page selection, retaining the two-argument constructor and all-page default; this adds an optional serialized input field. Each selected page opens the PDF separately; no temporary files or duplicate rendering code. Source inspection only; no Maven or new tests. Independent compilation and mixed PDF verification pending.

## Completed slice — Phase 2 Rank and LexicalRank

Added the inline Rank Family and LexicalRank, harvesting the existing BM25 computation and reusing RankedPassages ordering. Original indices, duplicates, zero scores and stable ties are preserved. Nonpositive topK returns all candidates; null query/list/items are rejected by the shared input record, blank texts and empty collections are valid. Scores are native BM25, not normalized probabilities. Legacy TextRank consumers remain unchanged during incremental migration; BM25 code is temporarily duplicated and ordering adapts legacy match records. No new dependencies or tests. Source inspection only; compilation and independent ranking verification pending. best() awaits the hybrid implementation.

## Completed slice — Phase 2 FuzzyRank

Added FuzzyRank implementing the same Rank input and result as LexicalRank. Reuses EditDistanceSimilarity directly as a stateless computation within the Operation, without creating a Core run for each candidate. Compares whole normalized texts, rather than the legacy FuzzyTextRank token-overlap heuristic. Scores are in [0,1]; all candidates (including zero scores and duplicates) participate, with original indices, stable ties and shared topK semantics. No changes to legacy consumers or dependencies. Source inspection only; no Maven execution or new tests. Independent compilation and substitutability verification pending.

## Completed slice — Phase 2 VectorRank

Added VectorRank under the existing inline Rank contract. Reuses OnnxTextEncoder and VectorSimilarity, encoding the query once with query role and each candidate once with passage role. A single encoder is opened and closed per execution; no retained state or model cache. Empty collections return immediately without loading a model. Raw cosine scores in [-1,1] preserve negative values, original indices, duplicates, stable ties and topK semantics. VectorSimilarity is invoked directly as a stateless computation. Model configuration failures propagate rather than silently switching strategies; isConfigured checks file presence only, not model compatibility. Legacy consumers unchanged. No new dependencies or tests. Source inspection only; compilation and configured-model verification pending.

## Completed slice — Phase 2 HybridRankRoutine

Added HybridRankRoutine composing LexicalRank and VectorRank through Core.run and exposed it via Rank.best(). Shortlist size is min(candidate count, max(32, 4 * requested result count)); all-results requests retain every candidate. Shortlist is restored to original index order before dense ranking to preserve original-order ties, and dense indices are mapped back to original positions, including duplicates. Scores are raw vector scores, not blended scores. Lexical pruning can exclude semantically relevant candidates; the shortlist heuristic is an initial implementation choice, not an empirically validated optimum. Model failures propagate. No new dependencies or tests. Source inspection only; compilation and independent retrieval verification pending.

## Completed slice — Phase 2 PreparedRank and PreparedLexicalRank

Added separate PreparedRank input (query, collectionName, topK) and result reusing Rank.Match; fastest() selects PreparedLexicalRank. Loads the typed lexical-index-v1 artifact through ComputationalStateStore, tokenizes only the query, and scores retained statistics. Extracted the existing inline BM25 formula into package-private Bm25 so both alternatives use identical scoring, including repeated query terms and zero average-length handling. Original positions, duplicates, stable ties and topK semantics preserved; invalid retained positions and missing/incompatible state fail explicitly. Legacy TextRank unchanged. Retained JSON is loaded per execution, not cached. No new dependencies or tests. Source inspection only; compilation and inline/prepared equivalence verification pending.

## Completed slice — Phase 2 PreparedVectorRank

Added PreparedVectorRank and PreparedRank.best(). Reads retained passage vectors, checks artifact format, role, model identity, dimensions and item/vector correspondence. Encodes only the query, closes the encoder before scanning, and reuses VectorSimilarity and RankedPassages. Preserves raw cosine, original positions, duplicates, ties and topK semantics. No passage encoding or refitting. Retained JSON and encoder are opened per execution; model identity hashing still incurs file I/O. Offline supplied-query-vector verification is not exposed through the text-only PreparedRank contract and remains pending. Missing or incompatible state fails explicitly. No new dependencies or tests. Source inspection only; compilation and inline/prepared equivalence verification pending.

## Completed slice — M0 Branch Alignment, Test Harness Setup, and Legacy Cleanup

Aligned the active development branch on `plan/stage1-functionality` with `.agents/stage1-functionality-redirect/COMPUTATIONAL-REDIRECT.md`, configured Maven JUnit 5 + Surefire test execution in the root `pom.xml`, and removed the dropped `dbf5049` legacy files scheduled for M0.

Changes:
- `pom.xml`: added `org.junit.jupiter:junit-jupiter` (`5.13.4`, `test` scope) and `maven-surefire-plugin` (`3.5.4`).
- `core/src/main/java/escoria/operations/ranking/RankedPassages.java` and its callers (`LexicalRank`, `FuzzyRank`, `VectorRank`, `PreparedLexicalRank`, `PreparedVectorRank`): migrated from `TextRank` to `Rank.Match` / `Rank.Result`.
- Deleted M0 legacy `dbf5049` families (`TextMatch`, `TextSummarize`, `TextRank`), operations (`LiteralTextMatch`, `RegexTextMatch`, `ExplicitEvidenceJudge`, `LabeledFieldExtract`, `CoverageSummarize`, `ExtractiveSummarize`, `SummarySentences`, `NoteStore`, `LexicalTextRank`, `FuzzyTextRank`, `OnnxEmbeddingRank`), and routines (`DocumentQaRoutine`, `ExplicitThenNliJudgeRoutine`, `LabeledThenQaExtractRoutine`, `NarrowAndJudgeRoutine`, `InteractiveMatchRoutine`, `ResumableResearchRoutine`).
- Restored `documentation/ARCHITECTURE.md`, `documentation/TECHDEBT.md`, and `documentation/UXDEBT.md` to `origin/plan/stage1` (`5ca243c`) and updated `README.md` to reference `Rank` and `OnnxTextEncoder`.
- Phase 1 cleanup: added `OnnxTextEncoder.isConfigured()`, updated `TextSimilarity.best()` and added `TextSimilarity.adaptive()` with `OnnxTextEncoder.isConfigured()` fallback to `LexicalSimilarity`, and added null `input` checks in `LineDiff` and `EmbeddingTextSimilarityRoutine`.

Verification:
- `mvn.cmd test-compile` passed across `escoria`, `local-protocol`, `core`, and `dashboard`.

## Completed slice — Phase 2 Algorithmic and Prepared Capability Families (M1 & M2)

Completed all Phase 2 algorithmic and prepared capability families with strict `Family<I, O>` substitutability, availability-aware selectors (`fastest()`, `best()`, `adaptive()`), and zero re-encoding/refitting in prepared variants:
- `Rank` (`LexicalRank`, `FuzzyRank`, `VectorRank`, `HybridRankRoutine`) and `PreparedRank` (`PreparedLexicalRank`, `PreparedVectorRank` with `rankWithVector(...)` offline helper, `PreparedHybridRankRoutine`).
- `OptionResolve` (`ExactAliasResolve`, `SimilarityOptionResolve`, `CascadeOptionResolveRoutine`, shared `OptionNames` helper; deleted legacy `ExactOptionResolve`, `OneEditOptionResolve`).
- `PairAssignment` (`ExactKeyMatch`, `GreedyWeightedMatch`, `WeightedMatch`) plus `SimilarityAssignmentRoutine` and `VectorSimilarityAssignmentRoutine`.
- `Classify` (`NearestExampleClassify`, `InlineNaiveBayesClassify`) and `PreparedClassify` (`RuleClassify`, `FittedNaiveBayesClassify`, `CentroidClassify`; deleted legacy `TextClassify`, `NaiveBayesClassifier`, `NearestExampleClassifier`, `TrainingExamples`, `ExampleStore`, `ClassifyRetainedTextRoutine`).
- `Cluster` (`ExactGroup`, `SimilarityGraphCluster`) and `VectorCluster` (`VectorKMeansCluster`).

## Completed slice — Phase 3 Engineered Capability Routines and Optional Models (M3)

Implemented Phase 3 engineered capability families, composed routines, and ONNX model migrations, removing the legacy `TextExtract` and `EvidenceJudge` contracts:
- `Extract` (`core/src/main/java/escoria/families/Extract.java`): `ExtractionTarget`, `Input`, `Result` (UTF-16 offsets, exclusive `end`, uniform `new Result("", -1, -1, 0.0, false)` on null/blank `sourceText`, null `target`, or miss), and `fastest()` / `best()` / `adaptive()` selectors.
- `PatternExtract` (`core/src/main/java/escoria/operations/extraction/PatternExtract.java`): deterministic extraction via explicit `patternHint` regex (group 1 else group 0), labeled `fieldName: value` / `fieldName = value`, ISO-8601 dates/timestamps, and numeric quantities with optional units, verifying `sourceText.substring(start, end).equals(value)`.
- `LocateAndExtractRoutine` (`core/src/main/java/escoria/routines/LocateAndExtractRoutine.java`): splits text into overlapping surrogate-pair-safe windows (`1200` chars, `300` overlap), ranks passages via `Rank.fastest()`, runs `PatternExtract`, and maps spans back to `sourceText`.
- `OnnxQaExtract` (`core/src/main/java/escoria/operations/extraction/OnnxQaExtract.java`): migrated from `TextExtract` to `Extract`, building its internal query from `description` falling back to `fieldName` while preserving `isConfigured()`.
- `StructuredPredicateEvaluate` (`core/src/main/java/escoria/operations/evidence/StructuredPredicateEvaluate.java`): deterministic typed evaluation (`Kind`, `TypedValue` + `parse`, `Operator`, `PredicateSpec`, `Fact`, `Input(List<Fact>, PredicateSpec)` + `Input.of(Map<String, TypedValue>, PredicateSpec)` for Dashboard `OperationInput` compatibility).
- `EvidenceEvaluate` (`core/src/main/java/escoria/families/EvidenceEvaluate.java`): `Verdict`, `Claim`, `Input`, `Result`, and `fastest()` / `best()` / `adaptive()` selectors.
- `ExtractAndEvaluateRoutine` (`core/src/main/java/escoria/routines/ExtractAndEvaluateRoutine.java`): treats blank `factKey` or `fieldName` as absent for Dashboard `OperationInput` compatibility; extracts via `LocateAndExtractRoutine`, parses via `TypedValue.parse` using target kind/unit hints, and evaluates via `StructuredPredicateEvaluate`.
- `StructuredThenNliRoutine` (`core/src/main/java/escoria/routines/StructuredThenNliRoutine.java`): runs `ExtractAndEvaluateRoutine` whenever a non-blank `structuredPredicate` is present (never overriding `CONTRADICTED`/`UNRESOLVED`), and invokes `OnnxNliJudge` only for unstructured linguistic claims.
- `OnnxNliJudge` (`core/src/main/java/escoria/operations/evidence/OnnxNliJudge.java`): migrated from `EvidenceJudge` to `EvidenceEvaluate`, evaluating `(input.sourceText(), input.claim().statement())` while preserving `isConfigured()`.
- Deleted legacy `core/src/main/java/escoria/families/TextExtract.java` and `core/src/main/java/escoria/families/EvidenceJudge.java`.

## Exact next pending slice

Phase 3 black-box verification (`Extract`, `StructuredPredicateEvaluate`, `EvidenceEvaluate`, Core discovery, wire JSON round-trips, `RoutineCompiler`, and Dashboard `OperationInput` / Playground checks).
