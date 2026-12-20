# Stage 1 Part 2 — Computational Implementation Redirect

**Status:** Active redirect for Stage 1, Part 2 (Functionality and experimentation)  
**Superseded reference:** `plan/stage1-functionality` at `dbf50494` (PR #120)  
**Authoritative project sources:** `NORTHSTAR.md`, `STAGE-1.md`, `documentation/PRODUCT.md`, `documentation/ARCHITECTURE.md`, `documentation/TECHNICAL-DECISIONS.md`, `documentation/RESEARCH.md`, `.agents/DRIFT.md`

---

## 1. Motivation: Why This Redirect Exists

The problem in `plan/stage1-functionality` (`dbf50494`) is **not** that the Java code is broken, nor that ONNX, NLP, heuristic, or compound Operations are forbidden in escorIA.

The problem is **the basis on which the computational layer was built**:

1. **Leaked Stage 2 assistant assumptions and NLP-model mirroring.**  
   Stage 1 is **not** an assistant. Everyday assistance and the Companion belong to Stage 2. Stage 1 Part 2 exists to build a solid, versatile foundation of **computationally capable software**. Instead of starting from the computational capabilities worth having, `dbf50494` treated conventional AI/NLP task templates (NLI, extractive QA, text summarization, stateless RAG-style text ranking) as the blueprint and tried to mirror those model tasks with brittle Java shortcuts (`ExplicitEvidenceJudge`, `LabeledFieldExtract`).
2. **Missing minimal building blocks, not forbidden optional operations.**  
   escorIA allows any Operation a developer or owner wants — including optional, monolithic, heuristic, or model-specific Operations (such as `OnnxNliJudge`, `OnnxQaExtract`, or future `llama.cpp` Operations tied to specific models and parameters). Those are valid optional additions. What failed in `dbf50494` is that **the required minimal computational building blocks were missing**, leaving ad-hoc NLP wrappers as the de facto baseline.
3. **False 1-to-1 pairing instead of engineered interchangeability.**  
   Base deterministic blocks are **not** naturally interchangeable with broad semantic models. Putting a lone regex parser (`ExplicitEvidenceJudge` or `LabeledFieldExtract`) behind the same `Family` as an ONNX model (`OnnxNliJudge` or `OnnxQaExtract`) does not create a real counterpart — it creates "cheap AI." Interchangeability at a higher capability level is **engineered**, typically by chaining multiple minimal Operations and retained state inside a **`Routine` that implements the same `Family`** as the model Operation.
4. **Stateless one-shot assumption.**  
   Operations do not have to be stateless request-response queries returning raw algorithm outputs. An Operation's purpose may be to compute, update, or retain reusable computational state (vector matrices, lexical indexes, fitted models, statistical baselines) and return a handle, summary, confirmation, or nothing. Conversely, plain I/O utilities (`NoteStore`, `Files.readString`) are ordinary Java/toolkit code, not computational Operations.

**Core directive for all workers executing this redirect:**  
Define and build **capabilities first**, with **incremental computation strategies** (deterministic / prepared → statistical / structural / composed `Routine` → specialized model), grounded in strict `Family<I, O>` input/output interchangeability.

---

## 2. Audit and Disposition of `dbf50494` (PR #120)

Workers may inspect and harvest verified code from commit `dbf50494`, subject to the disposition below. Do not carry over the broken contracts or demo routines.

| Component in `dbf50494` | Disposition | Reason |
|---|---|---|
| `PairAssignment` (`WeightedMatch`, `GreedyWeightedMatch`, `CandidatePairs`) | **Keep & extend** | Sound, semantically independent base family with genuine optimal vs. greedy trade-off. Add upstream weight-building `Routine` from `Similarity`. |
| `SpeechRecognize` | **Keep** | Clean recognition Operation returning transcript plus timed `Word(word, start, end, conf)`. |
| `OcrRecognize` | **Keep & upgrade** | Currently calls `tesseract.doOCR(...)` and discards spatial layout. Upgrade output to preserve word/line bounding boxes alongside text. |
| `LineDiff` | **Keep (standalone)** | Clean Myers linear-space structural diff. Drop redundant `TraceLineDiff` and the `TextDiff` family wrapper. |
| `OnnxSupport`, `ModelConfig` | **Keep** | Reusable ONNX Runtime / DJL tokenizer infrastructure. |
| `OnnxNliJudge`, `OnnxQaExtract` | **Keep as optional model strategies** | Valid broad-model implementations once paired with *engineered* composed `Routine`s under clean capability contracts (not paired with 1-class regex hacks). |
| `OnnxEmbeddingRank`, `LexicalTextRank`, `FuzzyTextRank` | **Split & rework** | Currently stateless and discard vectors/term stats on every run. Separate preparation (`OnnxVectorPrepare`, `LexicalIndexPrepare`), similarity (`VectorSimilarity`, `LexicalSimilarity`, `EditDistanceSimilarity`), and ranking (inline vs. prepared). |
| `NaiveBayesClassifier`, `NearestExampleClassifier` | **Split & rework** | Currently refit from raw `List<Example>` on every run (even inside `ClassifyRetainedTextRoutine`). Separate fitting (`NaiveBayesFit`, `VectorCentroidFit`) from prediction against retained state. |
| `OptionResolve` (`ExactOptionResolve`, `OneEditOptionResolve`) | **Rework** | Replace hardcoded 1-edit check with parameterized similarity-based resolution (`SimilarityOptionResolve`) and a cascade `Routine`. |
| `TextMatch` (`LiteralTextMatch`, `RegexTextMatch`) | **Drop family** | `pattern` has incompatible semantics (literal vs. regex syntax), breaking `Family` substitutability. Literal search is ordinary Java; regex pattern extraction belongs in structured extraction without a fake family. |
| `ExplicitEvidenceJudge`, `LabeledFieldExtract` | **Drop from baseline** | Hardcoded English/DSL regex shortcuts masquerading as NLI/QA. Replace with typed structured Operations + composed `Routine`s. |
| `ExplicitThenNliJudgeRoutine`, `LabeledThenQaExtractRoutine`, `DocumentQaRoutine`, `NarrowAndJudgeRoutine` | **Drop from baseline** | Exist only to patch the regex shortcuts or stage an NLP/RAG assistant demo. |
| `TextSummarize` (`ExtractiveSummarize`, `CoverageSummarize`) | **Drop from baseline** | Ad-hoc sentence-scoring heuristics returning flat concatenated strings; not a foundational computational block. |
| `NoteStore`, `InteractiveMatchRoutine`, `ResumableResearchRoutine` | **Drop from baseline** | Plain file I/O wrapper and Core-plumbing demos, not computational baseline blocks. |

---

## 3. Input/Output Relations and Family Interchangeability Rules

This is the most critical architectural constraint for workers. Every `Family<I, O>` and `Operation<I, O>` must obey these four rules:

### Rule 1 — Strict semantic substitutability (LSP) on `Family<I, O>`
Two implementations may implement the same `Family<I, O>` **only if any valid value of `I` has the same semantic meaning across every implementation in that family**.
- **Invalid:** `Input(String text, String pattern)` where one implementation treats `pattern` as literal text and another compiles it as a regex (throws `PatternSyntaxException` on valid literals; silently fails on regex metacharacters in literal mode).
- **Invalid:** `Input(String premise, String hypothesis)` where one implementation expects a `key <= value unit` DSL and another expects natural-language prose.
- **Valid:** `PairAssignment.Input(leftItems, rightItems, weights)` where `ExactKeyMatch`, `GreedyWeightedMatch`, and `WeightedMatch` all operate on the exact same graph contract and trade off speed vs. optimality.

### Rule 2 — Three distinct structural roles
1. **Preparation / state-producing Operations** (`PrepareInput -> StateHandle / PrepareSummary`):
   - Compute and persist reusable computational artifacts under an owner-accessible store/collection name (e.g., under `ApplicationPaths.INFORMATION` or a dedicated writable computational state directory): lexical indexes, normalized vector matrices (with model/dimension compatibility metadata), fitted classifier tables, class centroids, numeric baselines.
   - Their output is a lightweight summary/handle/confirmation (or void/status), **not** the entire raw matrix.
   - They are standalone Operations (or narrow preparation families when multiple encoders/indexers produce a compatible artifact format).
2. **Base computational Families & standalone Operations**:
   - Minimal, composable, domain-independent computations.
   - Form a `Family<I, O>` when multiple base strategies share the exact same `I` and `O` semantics and offer incremental speed/quality/resource trade-offs.
   - Remain a standalone `Operation<I, O>` when the input semantics are unique to that technique (e.g., `LineDiff`, `OcrRecognize`, `SpeechRecognize`, regex extraction).
3. **Engineered Capability Families (where `Routine` meets Model)**:
   - Higher-level capabilities (`Extract`, `Evaluate`, `Rank`, `OptionResolve`, `Classify`) define a clean capability contract `<I, O>`.
   - A broad model (`OnnxQaExtract`, `OnnxNliJudge`, etc.) can implement `<I, O>` directly.
   - A non-model counterpart implements the **exact same `Family<I, O>`** as a **`Routine` that chains multiple base Operations and/or retained state** — never as a single-class regex shortcut pretending to understand prose.

### Rule 3 — Separate inline (cold) and prepared (stateful) contracts when inputs differ
Do not force a prepared implementation to accept raw `List<String>` or `List<Example>` on every call just to match a stateless implementation's signature:
- **Inline contract:** takes raw candidates/examples in `I` (cold computation every run).
- **Prepared contract:** takes a `collectionName` / `modelName` / `baselineName` in `I` and reads retained state produced by a Preparation Operation.
- Within each contract, all implementations are 100% interchangeable and directly comparable in the Dashboard Playground — and experiments can honestly compare cold inline execution against `prepare once + query N times`.

### Rule 4 — Simple family selection is sufficient
Static family selection methods (`fastest()`, `best()`, `adaptive()`) use simple, explicit, predefined orderings (plus availability checks like `isConfigured()`). Do **not** build automatic benchmarking, telemetry-learning, or meta-orchestration subsystems.

---

## 4. Capability Baseline: Contracts, Incremental Strategies, and Composition Graph

### 4.1. Data-flow overview

```mermaid
flowchart LR
    subgraph Prep["A. Preparation / State-Producing Operations"]
        LP["LexicalIndexPrepare"]
        VP["OnnxVectorPrepare"]
        NBF["NaiveBayesFit"]
        VCF["VectorCentroidFit"]
        NMF["NumericBaselineFit"]
    end

    subgraph Base["B. Base Computational Capabilities"]
        SIM["Similarity"]
        NUM["NumericAnalysis"]
        DIFF["LineDiff"]
        REC["Recognize (Doc / OCR / Speech)"]
        PAT["PatternExtract"]
        PRED["StructuredPredicateEvaluate"]
    end

    subgraph Core["C. Algorithmic & Prepared Families"]
        RANK["Rank (Inline & Prepared)"]
        OPT["OptionResolve"]
        CLS["Classify (Inline & Prepared)"]
        CLU["Cluster"]
        ASN["PairAssignment"]
    end

    subgraph Eng["D. Engineered Capability Routines vs. Models"]
        EXT["Extract: LocateAndExtractRoutine vs. OnnxQaExtract"]
        EVL["Evaluate: ExtractAndEvaluateRoutine vs. OnnxNliJudge"]
    end

    LP --> RANK
    VP --> SIM
    VP --> RANK
    VP --> VCF
    VP --> CLU
    NBF --> CLS
    VCF --> CLS
    NMF --> NUM
    SIM --> RANK
    SIM --> OPT
    SIM --> CLU
    SIM --> ASN
    REC --> RANK
    REC --> PAT
    RANK --> EXT
    PAT --> EXT
    EXT --> EVL
    PRED --> EVL
```

### 4.2. Detailed capability contracts and incremental strategies

#### A. Preparation & Retained State Operations

| Operation | Input `I` | Output `O` | Retained State Produced |
|---|---|---|---|
| `LexicalIndexPrepare` | `(String collectionName, List<String> items)` | `PreparedState(String name, int itemCount, String kind)` | Tokenized term frequencies, document frequencies, lengths, and item references for BM25/TF-IDF. |
| `OnnxVectorPrepare` | `(String collectionName, List<String> items, Role role)` (`QUERY` or `PASSAGE`) | `PreparedState(String name, int itemCount, int dimensions, String modelId)` | Normalized `float[][]` vector matrix + model/dimension compatibility metadata. |
| `NaiveBayesFit` | `(String modelName, List<LabeledText> examples)` | `FittedModel(String name, int exampleCount, List<String> labels)` | Class priors, per-class token frequencies, vocabulary size. |
| `VectorCentroidFit` | `(String modelName, String vectorCollectionName, List<String> labels)` | `FittedModel(String name, int exampleCount, List<String> labels)` | Normalized centroid vector per label + source `modelId` metadata. |
| `NumericBaselineFit` | `(String baselineName, List<Double> values, boolean append)` | `BaselineSummary(String name, long count, double mean, double stdDev, double median, double iqr, double mad)` | Retained baseline observations/summary for repeated deviation checks. |

---

#### B. Base Computational Capabilities

##### 1. `Similarity` (Family — pair comparison)
- **Contract:**
  - Text pair: `TextSimilarity` — `Input(String left, String right)` → `Result(double score)` (normalized to `[0.0, 1.0]` where higher = more similar).
  - Vector pair: `VectorSimilarity` — `Input(float[] left, float[] right)` → `Result(double score)` (cosine similarity; standalone or alongside Euclidean/dot distance).
- **Incremental strategies for `TextSimilarity`:**
  1. `ExactNormalizedSimilarity` (`fastest()`): case/whitespace/diacritic-normalized equality (`1.0` or `0.0`).
  2. `EditDistanceSimilarity`: normalized Levenshtein / Jaro-Winkler similarity.
  3. `LexicalSimilarity`: token Jaccard / TF-IDF overlap.
  4. `EmbeddingTextSimilarityRoutine` (`best()`, composed `Routine`): encodes both texts via ONNX encoder (or reads prepared vectors) → `VectorSimilarity`.
- **Interchangeability note:** Every `TextSimilarity` implementation accepts two plain strings with identical semantics and returns a `[0.0, 1.0]` similarity score.

##### 2. `NumericAnalysis` (Standalone Operations / narrow families — pure Java)
- `DescriptiveStats`: `Input(List<Double> values)` → `Result(long count, double min, double max, double mean, double variance, double stdDev, double median, double q1, double q3, double mad)`
- `BaselineDeviation`: `Input(String baselineName, double value)` → `Result(double zScore, double modifiedZScore, boolean outsideIqr, double baselineMean, double baselineMedian)` (reads `NumericBaselineFit` state)
- `LinearTrend`: `Input(List<Double> xs, List<Double> ys)` → `Result(double slope, double intercept, double rSquared)`
- **Interchangeability note:** These are distinct mathematical computations, not alternative strategies for one family; keep them as clean standalone Operations in pure Java (no heavy external math dependency required).

##### 3. `LineDiff` (Standalone Operation)
- **Contract:** `Input(String original, String revised)` → `Result(int unchanged, int inserted, int deleted, List<Edit> edits)` (Myers linear-space diff, harvested from `dbf50494`).
- **Interchangeability note:** No `TextDiff` family wrapper until a genuinely different diff capability (e.g., word-level or structured record diff with the same contract) exists.

##### 4. `Recognize` (Media → structured recognized content, independent of interpretation)
- `DocumentTextExtract` (standalone): `Input(String filePath)` → `Result(List<PageText> pages)` (native PDF/DOCX text per page, indicating whether each page has a native text layer).
- `OcrRecognize` (standalone, upgraded from `dbf50494`): `Input(String filePath, String language)` → `Result(String text, String language, List<TextBox> boxes)` where `TextBox(String text, int page, int x, int y, int width, int height, float confidence)`.
- `SpeechRecognize` (standalone, harvested from `dbf50494`): `Input(String filePath, String modelPath)` → `Result(String transcript, List<Word> words)` where `Word(String word, double startSeconds, double endSeconds, double confidence)`.
- `DocumentRecognizeRoutine` (composed `Routine` for `DocumentRecognize` family): runs `DocumentTextExtract` → for any page lacking a native text layer, invokes `OcrRecognize` → returns unified `List<RecognizedPage>` with native or OCR text + optional boxes.

---

#### C. Algorithmic & Prepared Families

##### 5. `Rank` (Inline) and `PreparedRank` (Stateful)
- **Inline contract (`Rank`):** `Input(String query, List<String> candidates, int topK)` → `Result(List<Match> matches)` where `Match(int index, String text, double score)`.
  - `LexicalRank` (`fastest()`): BM25 over inline candidates.
  - `FuzzyRank`: edit-distance ranking via `EditDistanceSimilarity`.
  - `VectorRank`: cold ONNX encoding + `VectorSimilarity`.
  - `HybridRankRoutine` (`best()`, composed `Routine`): `LexicalRank` (top-$N$ shortlist) → `VectorRank` (rerank shortlist).
- **Prepared contract (`PreparedRank`):** `Input(String query, String collectionName, int topK)` → `Result(List<Match> matches)`.
  - `PreparedLexicalRank` (`fastest()`): scores query against `LexicalIndexPrepare` state without re-tokenizing corpus.
  - `PreparedVectorRank` (`best()`): encodes **only the query** and scans stored `OnnxVectorPrepare` vectors via `VectorSimilarity` (zero passage re-encoding; compatible with encoder-offline verification when query vector is supplied).
  - `PreparedHybridRankRoutine` (composed `Routine`): `PreparedLexicalRank` shortlist → score shortlisted IDs against `OnnxVectorPrepare` vectors.

##### 6. `OptionResolve` (Family)
- **Contract:** `Input(String reference, List<Option> options)` → `Result(Status status, String optionId, List<String> ambiguousIds)` where `Option(String id, String name, List<String> aliases)` and `Status { SELECTED, AMBIGUOUS, UNRESOLVED }`.
- **Incremental strategies:**
  1. `ExactAliasResolve` (`fastest()`): exact normalized name/alias match.
  2. `SimilarityOptionResolve`: parameterized similarity threshold + ambiguity margin using `EditDistanceSimilarity` (replaces hardcoded 1-edit `OneEditOptionResolve`).
  3. `CascadeOptionResolveRoutine` (`best()`, composed `Routine`): `ExactAliasResolve` → if unresolved, `SimilarityOptionResolve` (edit distance) → if still unresolved and encoder configured, vector similarity with explicit margin check.

##### 7. `Classify` (Inline) and `PreparedClassify` (Stateful)
- **Inline contract (`Classify`):** `Input(String text, List<LabeledText> examples)` → `Result(String label, double score, boolean abstained)`.
  - `NearestExampleClassify`: lazy similarity against supplied examples (using `LexicalSimilarity` or `EditDistanceSimilarity`).
  - `InlineNaiveBayesClassify`: fresh fit + classify when no prepared model exists.
- **Prepared contract (`PreparedClassify`):** `Input(String text, String modelName)` → `Result(String label, double score, boolean abstained)`.
  - `RuleClassify` (`fastest()`): owner-editable keyword/pattern rules stored under `modelName`.
  - `FittedNaiveBayesClassify`: reads `NaiveBayesFit` state (zero refitting).
  - `CentroidClassify` (`best()`): encodes input text and compares against `VectorCentroidFit` centroids via `VectorSimilarity`.

##### 8. `Cluster` (Family — unsupervised grouping & deduplication)
- **Contract:** `Input(List<String> items, int maxClusters, double similarityThreshold)` (for inline text) and/or `VectorCluster.Input(String vectorCollectionName, int k)` (for prepared vectors) → `Result(List<Group> groups)` where `Group(int groupId, List<Integer> itemIndices)`.
- **Incremental strategies:**
  1. `ExactGroup` (`fastest()`): exact/normalized hash grouping (deduplication).
  2. `SimilarityGraphCluster`: builds pairwise edges above `similarityThreshold` using `TextSimilarity` and returns connected components.
  3. `VectorKMeansCluster` (`best()`): deterministic-seed k-means over prepared `OnnxVectorPrepare` vectors (reuses retained vectors without re-encoding).

##### 9. `PairAssignment` (Family — semantically independent joint assignment)
- **Contract:** `Input(List<String> leftItems, List<String> rightItems, List<PairWeight> weights)` → `Result(double totalWeight, List<PairWeight> matches, List<String> unmatchedLeft, List<String> unmatchedRight)`.
- **Incremental strategies:**
  1. `ExactKeyMatch` (`fastest()`): exact-key 1-to-1 matching (`weight = 1.0` when normalized keys match).
  2. `GreedyWeightedMatch` (harvested from `dbf50494`): highest-weight greedy assignment.
  3. `WeightedMatch` (`best()`, harvested from `dbf50494`): JGraphT `MaximumWeightBipartiteMatching` optimal assignment.
- **Composed `Routine` (`SimilarityAssignmentRoutine`):** takes `(List<String> leftItems, List<String> rightItems, double minWeight)` → computes pairwise weights via `TextSimilarity` (or `VectorSimilarity` over prepared collections) → invokes `PairAssignment.best()` → returns `PairAssignment.Result`. Demonstrates semantic independence + composition cleanly.

---

#### D. Engineered Capability Families (Where Composed Routines Meet Optional Models)

##### 10. `Extract` (Capability Family)
- **Contract:** `Input(String sourceText, ExtractionTarget target)` → `Result(String value, int start, int end, double score, boolean found)` where `ExtractionTarget(String fieldName, String description, String patternHint)`.
  - Notice: **No hardcoded English `"What is the ...?"` question syntax.** `fieldName` / `patternHint` gives deterministic and composed strategies clean structured targets; a model strategy (`OnnxQaExtract`) can form its own query from `fieldName` / `description` internally.
- **Incremental strategies:**
  1. `PatternExtract` (base Operation): typed/structured extraction (explicit regex capture from `patternHint`, labeled `key: value` / `key = value` lookup by `fieldName`, ISO dates, numeric quantities with units) returning verified character offsets `(start, end)`.
  2. `LocateAndExtractRoutine` (composed `Routine`): chunks `sourceText` → runs `Rank` (`LexicalRank` or `HybridRankRoutine`) using `fieldName`/`description` to locate the best passage → runs `PatternExtract` on the narrowed passage → maps offsets back to original `sourceText`.
  3. `OnnxQaExtract` (optional model strategy, harvested & adapted from `dbf50494`): extractive QA model for unstructured prose where no structural pattern applies.

##### 11. `Evaluate` (Capability Family)
- **Contract:** Two clearly separated levels so structured facts are never forced into prose:
  - **Base Operation — `StructuredPredicateEvaluate`:** `Input(Map<String, TypedValue> facts, PredicateSpec predicate)` → `Result(Verdict verdict, String explanation)` where `TypedValue` supports numbers (+ optional unit), dates/times, booleans, strings, and `PredicateSpec` supports `==`, `!=`, `<`, `<=`, `>`, `>=`, `IN`, `CONTAINS`. Pure deterministic Java — zero text parsing.
  - **Capability Family — `EvidenceEvaluate`:** `Input(String sourceText, Claim claim)` → `Result(Verdict verdict, Double score, String explanation)` where `Claim(String statement, PredicateSpec structuredPredicate, ExtractionTarget extractionTarget)` (`Verdict { SUPPORTED, CONTRADICTED, NEUTRAL, UNRESOLVED }`).
    1. `ExtractAndEvaluateRoutine` (composed `Routine`): when `structuredPredicate` and `extractionTarget` are present, runs `LocateAndExtractRoutine` to obtain the value from `sourceText` → parses typed value → runs `StructuredPredicateEvaluate` → returns deterministic `SUPPORTED` / `CONTRADICTED` / `UNRESOLVED`.
    2. `OnnxNliJudge` (optional model strategy, harvested & adapted from `dbf50494`): evaluates `(sourceText, claim.statement())` for unstructured linguistic claims.
    3. `StructuredThenNliRoutine` (optional composed `Routine`): runs `ExtractAndEvaluateRoutine` when structured predicate applies, and only invokes `OnnxNliJudge` for unstructured linguistic claims (never silently overriding an explicit conflict/abstention).

---

## 5. Execution Plan for One-Shot Workers

Workers should execute in **three ordered phases** on a clean Stage 1 Part 2 branch (harvesting verified code from `dbf50494` as noted in Section 2). Each phase is independently verifiable via Maven tests and Dashboard Playground runs.

### Phase 1 — Preparation State & Base Primitives
- **Scope:**
  - Retained computational state storage helper (ordinary Java in `escoria.toolkit` / `escoria.operations.support`, under `ApplicationPaths.INFORMATION` or dedicated writable subdir, storing JSON/binary artifacts cleanly with model/dimension compatibility checks).
  - Preparation Operations: `LexicalIndexPrepare`, `OnnxVectorPrepare` (reusing `OnnxSupport` / `ModelConfig`), `NaiveBayesFit`, `VectorCentroidFit`, `NumericBaselineFit`.
  - Base capabilities: `TextSimilarity` (`ExactNormalizedSimilarity`, `EditDistanceSimilarity`, `LexicalSimilarity`, `EmbeddingTextSimilarityRoutine`), `VectorSimilarity`, `NumericAnalysis` (`DescriptiveStats`, `BaselineDeviation`, `LinearTrend`), `LineDiff`, `Recognize` (`DocumentTextExtract`, upgraded `OcrRecognize` with bounding boxes, `SpeechRecognize`, `DocumentRecognizeRoutine`).
- **Verification:**
  - Unit tests for every Operation, including restart persistence of prepared state (write state → new instance/process → read state).
  - Verify `OnnxVectorPrepare` stores vectors once and `VectorSimilarity` runs without re-invoking the encoder.
  - Verify `OcrRecognize` returns non-empty bounding boxes on controlled test images and `DocumentRecognizeRoutine` falls back to OCR only on image-only PDF pages.

### Phase 2 — Algorithmic & Prepared Families
- **Scope:**
  - `Rank` (`LexicalRank`, `FuzzyRank`, `VectorRank`, `HybridRankRoutine`) and `PreparedRank` (`PreparedLexicalRank`, `PreparedVectorRank`, `PreparedHybridRankRoutine`).
  - `OptionResolve` (`ExactAliasResolve`, `SimilarityOptionResolve`, `CascadeOptionResolveRoutine`).
  - `Classify` (`NearestExampleClassify`, `InlineNaiveBayesClassify`) and `PreparedClassify` (`RuleClassify`, `FittedNaiveBayesClassify`, `CentroidClassify`).
  - `Cluster` (`ExactGroup`, `SimilarityGraphCluster`, `VectorKMeansCluster`).
  - `PairAssignment` (`ExactKeyMatch`, `GreedyWeightedMatch`, `WeightedMatch`) + `SimilarityAssignmentRoutine`.
- **Verification:**
  - Every `Family` test suite verifies **strict substitutability**: the exact same valid inputs run cleanly across all implementations of the family without syntax errors or hidden DSL assumptions.
  - Verify `PreparedVectorRank` and `FittedNaiveBayesClassify` execute without re-encoding corpus items or refitting examples.
  - Exhaustive oracle checks preserved for `WeightedMatch` vs. `GreedyWeightedMatch` and `LineDiff` reconstruction.

### Phase 3 — Engineered Capability Routines, Optional Model Comparisons, and Playground Verification
- **Scope:**
  - `Extract` (`PatternExtract`, `LocateAndExtractRoutine`, `OnnxQaExtract`).
  - `Evaluate` (`StructuredPredicateEvaluate`, `EvidenceEvaluate`: `ExtractAndEvaluateRoutine`, `OnnxNliJudge`, `StructuredThenNliRoutine`).
  - Verify Dashboard discovery, family selection (`fastest()`, `best()`), and Playground comparison across:
    1. Cold inline vs. prepared-once + queried-$N$-times (`Rank` vs. `PreparedRank`, `Classify` vs. `PreparedClassify`).
    2. Representation reuse (one `OnnxVectorPrepare` run feeding `PreparedVectorRank`, `CentroidClassify`, `VectorKMeansCluster`, and `SimilarityAssignmentRoutine`).
    3. Engineered composed `Routine` vs. ONNX model inside `Extract` and `Evaluate`.

---

## 6. Explicit Anti-Drift Guardrails for Workers

1. **No Stage 2 assistant features.** Do not build assistant workflows, chatbots, OS/window automation, or conversational demos in Stage 1.
2. **No single-class regex shortcuts pretending to be NLI or QA.** Deterministic counterparts to broad models must operate on clean structured contracts or chain real base Operations in a `Routine`.
3. **No false families.** Do not put incompatible input languages (e.g., literal vs. regex syntax) behind one `Family<I, O>`, and do not invent redundant second implementations (like `TraceLineDiff`) just to pad a family.
4. **No plain I/O utilities as Operations.** File read/write helpers stay in ordinary Java / toolkit.
5. **No meta-frameworks.** Keep ordinary Java, simple static family selection (`fastest()`, `best()`, `adaptive()`), and direct library usage (`JGraphT`, `java-diff-utils`, `ONNX Runtime`, `DJL`, `Tess4J`, `Vosk`, `PDFBox`/`POI`).
6. **Verify actual runtime behavior.** Record exact conditions, preparation cost separately from query cost, abstentions, and failures alongside successes.
