# Semantic selection — initial Operation design

The linked Java runtime ran the pinned E5 export and tokenizer. Six reference inputs matched the Python tokenizer IDs, and the minimum cosine to the official float export was 0.99484. [Windows proof](https://github.com/DidacLL/escorIA/blob/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/worker/operation-design/windows-proof/REPORT.md) · [Integrated contracts](README.md)

Issue [#41](https://github.com/DidacLL/escorIA/issues/41), Plan [#38](https://github.com/DidacLL/escorIA/pull/38). This specifies the semantic selection contracts for Stage 1. Basis: [initial repertoire](../INITIAL-REPERTOIRE.md), [callable design](../CALLABLES-TECHNICAL.md), [application design](../APPLICATION-TECHNICAL.md), [technology](../TECHNOLOGY.md#11-final-technology-selection--accepted).

## Callable values and semantics

Java 25 declarations (java.util imports; each exposed type in its own file):

~~~java
record TextPair(String left, String right) {}
record TextInput(String text) {}
record TextCandidate(String id, String text, List<String> aliases) {}
record SelectionRequest(String query, List<TextCandidate> candidates) {}
record RetrievalRequest(String query, List<TextCandidate> collection, int limit) {}
record Score(String measure, double value) {}
record ScoredId(String id, Score score) {}
record RankedResult(List<ScoredId> items) {}
record RetrievedResult(List<ScoredId> hits) {}
record ChoiceResult(Optional<String> selectedId) {}

interface RankText extends OperationCall<SelectionRequest, RankedResult> {}
interface RetrieveText extends OperationCall<RetrievalRequest, RetrievedResult> {}
interface ChooseText extends OperationCall<SelectionRequest, ChoiceResult> {}
~~~

Public records/interfaces in the callable API; built-ins extend Operation<I,O> and implement the indicated family, if any. Standalone contracts use the existing typed lookup overload. Candidate IDs are opaque caller-assigned strings, unique within a supplied collection; no global identity service. A decimal index can be an ID. Duplicate descriptions/aliases are valid and do not collapse candidate identity. The caller retains the original objects and maps IDs back to them. All fields are non-null, lists/maps contain no nulls, IDs and queries are nonblank, candidate text is nonblank, aliases are nonblank (list may be empty). Use ordinary immutable collection copies and defensive array copies for these computational values.

- Compare evaluates two items under a particular measure. Score carries the measure's actual identity; it is not confidence, probability or truth. Different measures need not share an interchangeable family.
- Rank estimates relevance to a text query and orders all supplied alternatives. Retrieve returns at most limit references from a supplied collection, not newly generated material. Initial implementations score both using the same relevance objective; rank returns all items, retrieve a bounded selection. Neither promises that a returned item is relevant. Arbitrary sorting criteria (e.g. price) are not text relevance; weighted ranking below evaluates supplied numerical attributes.
- Choose returns an original candidate ID or no resolution. ChooseText takes a referent query (such as an application name or description). Criterion-based choice takes a condition or preference to apply to the supplied alternatives. These inputs have different meanings even when both are written in natural language.
- Rank/retrieve consider candidate text; choice may also exploit aliases. Equal rank/retrieval scores preserve input order, never resolve a choice tie by ordering. Retrieve limit >= 0; limit zero or empty collection returns no hits, rank empty collection returns no items, choice empty collection returns empty.
- Invalid input, duplicate IDs, incompatible representations or invalid configuration cause argument errors. Missing/unavailable resources or failed computation are failures, not no selection or false judgment; propagate informative exceptions through the existing observed call boundary. No automatic fallback across implementations.

## Compare

Each row registers a standalone TextPair → Score Operation. Sharing the record shape does not establish a common functional measure.

| ID | Measure and implementation |
|---|---|
| compare.exact | unicode-exact: String.equals, 1 if equal, otherwise 0. No normalization. |
| compare.edit | normalized-codepoint-edit: Levenshtein insertion/deletion/substitution cost 1, normalized score = 1 - distance/max(code-point lengths); two empty normalized strings score 1. Two DP rows, O(mn) time and O(min(m,n)) working storage. |
| compare.tokens | lexical-set-jaccard: intersection size / union size of distinct normalized tokens; two empty sets score 1, one empty scores 0. |
| compare.e5 | e5-qq-cosine: cosine of E5 QUERY/QUERY vectors, symmetric semantic resemblance. Blank or overlength input rejected; optional encoder below. |

Lexical normalization: Unicode NFC, lower-case Locale.ROOT, NFC again, strip boundary whitespace. Tokenization uses maximal sequences of Unicode letters, marks or digits (Java Pattern Unicode categories). Preserve accents; no language-specific stemming, stop list, translation or diacritic removal. Useful for Catalan/Spanish/English lexical matching; unspaced languages and morphology are limitations. Exact and edit comparison can handle punctuation-only or empty inputs. The lexical measures use the normalization and tokenization specified here. All lexical techniques use the JDK only. Normalization, distance and dot-product calculations are ordinary Java helpers.

## Represent text

~~~java
record SparseText(List<String> terms) {}
enum E5Role { QUERY, PASSAGE }
record EncodeTextRequest(String text, E5Role role) {}
record DenseText(E5Role role, float[] values) {}
~~~

| ID | Input → output | Initial implementation |
|---|---|---|
| represent.lexical | TextInput → SparseText | Sorted distinct tokens, a binary sparse vector with implicit value 1 for every term. Empty input yields empty terms. |
| represent.e5 | EncodeTextRequest → DenseText | Nonempty finite L2-normalized float32 vector of the configured encoder's dimension; encoder and role defined below. Blank or overlength text rejected. |

Standalone contracts: SparseText contains the lexical token set defined above; DenseText contains an E5 vector and its encoding role. Sparse terms are sorted, distinct and valid under the token policy; dense arrays are copied on construction/access, with a nonempty array of finite components and norm within 1e-4 of unity. The dimension is values.length; 384 is a property of the reference E5-small artifact, not a condition of the value type. Do not equate array reference equality with vector equality. These are different computational representations, not interchangeable types.

### Optional shared multilingual encoder

Use the E5 encoding technique for the existing semantic alternatives and representation Operation; multilingual E5-small is the initial reference checkpoint. Configure a compatible artifact, not a hardcoded checkpoint. The [upstream MIT model card](https://huggingface.co/intfloat/multilingual-e5-small) documents 12 layers, 384 dimensions, multilingual training, query/passage objectives, masked mean pooling and normalization. Catalan, Spanish and English usefulness must be checked on actual examples; language coverage alone is not quality evidence.

Initial proof artifact: [Xenova/multilingual-e5-small revision 761b726](https://huggingface.co/Xenova/multilingual-e5-small/tree/761b726dd34fb83930e26aab4e9ac3899aa1fa78), onnx/model_quantized.onnx and tokenizer.json, config/tokenizer configuration and special tokens from the same revision. The [published artifact](https://huggingface.co/Xenova/multilingual-e5-small/blob/main/onnx/model_quantized.onnx) lists 118 MB and SHA-256 f80102d3f2a1229f387d3c81909990d8945513e347b0eab049f7de3c6f98c193. Retain this artifact reference and digest as feasibility evidence; check the selected artifact and redistribution notices during implementation. The [official export](https://huggingface.co/intfloat/multilingual-e5-small/tree/main/onnx) offers a 470 MB unquantized reference; its listed 118 MB variant targets AVX512-VNNI, not the reference i7-8750H. Prefer the smaller Xenova candidate subject to verification; do not make the larger artifact mandatory.

Use CPU Maven artifact com.microsoft.onnxruntime:onnxruntime (MIT) and ai.djl.huggingface:tokenizers (Apache-2.0 plus native tokenizer dependencies). Initial proof versions 1.22.0 and 0.34.0 respectively; pin verified versions and native binaries after integration/license checks. No Python, GPU, DJL inference engine or hosted API is needed by the installed encoder. Sources: [ORT Java](https://onnxruntime.ai/docs/get-started/with-java.html), [DJL tokenizer](https://docs.djl.ai/master/extensions/tokenizers/index.html), [tokenizer Java API](https://github.com/deepjavalibrary/djl/blob/master/extensions/tokenizers/src/main/java/ai/djl/huggingface/tokenizers/HuggingFaceTokenizer.java).

1. Load matching local tokenizer.json via HuggingFaceTokenizer.newInstance(Path). Prefix the original text with the literal English "query: " or "passage: " according to role, even for non-English text. Add special tokens. Disable silent truncation; determine the supported sequence length from the configured model/tokenizer and actual graph, or an explicit owner setting within the resource's supported capacity when metadata does not establish it. Reject actual overflow including prefix/special tokens; callers can split text explicitly and retain passage IDs. The reference E5-small model has a 512-token capacity; this is not a fixed limit of the Operation. Do not apply lexical normalization to model input.
2. Open an OrtSession using the CPU provider by default. Allow an installed compatible execution provider if configured; the initial CPU distribution does not require additional provider binaries. Inspect graph input/output names, element types and shapes. Expected inputs int64 input_ids, attention_mask and token_type_ids if required; use corresponding Encoding arrays, not invented segment IDs. Expected token-level floating output (reference graph: last_hidden_state [1, sequence, hiddenSize]); determine the actual positive hiddenSize from the configured graph/output. Sum only mask=1 vectors, divide by mask count, then L2-normalize. Reject invalid graph/output/zero norm; establish tokenization/pooling parity with upstream reference before enabling. Close tensors/results with try-with-resources and close session/tokenizer on controlled reload or core shutdown.
3. Share one lazily initialized encoder helper and its selected resource among the initial E5 Operations that reuse each other's encodings. Process one text at a time initially; serialize model inference to avoid concurrent heavy native work. Explicit intra-op threads (initial 2, editable), inter-op threads 1, sequential execution, disable idle spinning where supported ([ORT threading](https://onnxruntime.ai/docs/performance/tune-performance/threading.html)). Unrelated work can proceed through existing core execution facilities. No inference service or general model manager. Measure native/resident footprint and post-call idle behavior.
4. Use QUERY/QUERY for symmetric comparisons or example features, QUERY/PASSAGE for asymmetric relevance. Vectors compared together must come from compatible encoders, tokenization, prefix, pooling and normalization. Dimension and role alone do not establish this compatibility. The E5 encoding contract provides the common method; the named E5-small checkpoint is the initial reference artifact, not a hardcoded model identity. Compatible checkpoints must satisfy the actual graph, role, pooling and normalization contract; they need not have the same dimension as the reference checkpoint. Require equal nonzero dimensions for any dot product; callers must not mix incompatible representations even if dimensions match. Compatibility is a precondition of prepared scoring, managed by the caller that retains and supplies the representations. Keep the applicable encoding method with retained vectors when needed, using ordinary caller-owned data; recompute when changing to an incompatible encoding. Do not infer compatibility from shape or introduce application-level versioning.

Owner-editable settings: local graph path and matching tokenizer/config location, explicit enablement, positive thread count, supported execution provider (CPU default) and a sequence-length setting if needed to establish the actual resource capacity; read at startup/reload. Keep upstream licenses/notices and record the tested artifacts in implementation evidence. For Windows, stage the win-x86_64 CPU DLLs from the DJL 0.34.0 JAR beside tokenizers.dll. Set the DJL `RUST_LIBRARY_PATH` property to the absolute path of that file before initializing the tokenizer. Explicitly load the configured local tokenizer/model files; no common offline-mode property is required. The directory form failed on the CPU path in the pinned build. The [installed Windows witness](../READINESS.md#installed-windows-feasibility) passed with the DLL file and a cold cache. Verify supported OS/CPU binaries separately on other platforms. Missing weights/native library leave encoder-dependent Operations unavailable, not the JDK baseline. Failures after lookup throw; no automatic downloads or algorithm substitution. No need to keep an optional model loaded before use.

## Retrieve and rank

| ID | Family | Calculation |
|---|---|---|
| retrieve.lexical / rank.lexical | RetrieveText / RankText | Token-set Jaccard, empty token set on either side scores 0 for relevance. Measure lexical-relevance-jaccard. |
| retrieve.e5 / rank.e5 | RetrieveText / RankText | Encode query as QUERY, candidates as PASSAGE, normalized dot product in double precision (cosine, [-1,1] up to rounding). Measure e5-qp-cosine. |

Scan supplied alternatives; sort descending stably; retrieve returns first min(limit,n) including low/zero scores, not a relevance guarantee. No universal cutoff or mixing of scores. The configured E5 resource's actual length limit is discoverable in its effective configuration or description; overflow is a computation failure, not a family limit. Blank candidate/query rejected consistently across raw family members. The lexical score's empty-set handling and E5's asymmetric objective differ from corresponding comparison measures. The E5 model card notes concentration of cosine scores; absolute values are not calibrated confidence.

### Weighted ranking and choice

~~~java
record WeightedCandidate(String id, Map<String, Double> attributes) {}
record WeightedSelectionRequest(List<WeightedCandidate> candidates,
                                Map<String, Double> weights) {}
~~~

| ID | Input → output | Method |
|---|---|---|
| rank.weighted | WeightedSelectionRequest → RankedResult | Weighted sum of supplied attributes |
| choose.weighted | WeightedSelectionRequest → ChoiceResult | Unique highest weighted score |

Use a nonempty weight map with finite signed coefficients and at least one nonzero coefficient. Require unique candidate IDs and finite values for every weighted attribute of every candidate; extra attributes are ignored. Compute sum(weight × attribute) in a consistent key order, reject nonfinite results, preserve input order for ranking ties, and return no selection for an empty collection or tied maximum. Use measure `weighted-sum` (not confidence). A caller chooses units, scaling and weights, and supplies eligible alternatives; a negative weight expresses a preference for a lower value. A Routine may filter by domain predicates, assemble attributes from other Operations, or retain weights learned from previous choices. No criterion parser, optimization framework or mandatory normalization. This typed contribution is distinct from relevance ranking.

### Prepared retrieval

~~~java
record PreparedCandidate<V>(String id, V representation) {}
record SparseRetrievalRequest(SparseText query,
    List<PreparedCandidate<SparseText>> collection, int limit) {}
record DenseRetrievalRequest(DenseText query,
    List<PreparedCandidate<DenseText>> collection, int limit) {}
~~~

- retrieve.prepared.lexical: SparseRetrievalRequest → RetrievedResult; validate the supplied token sets, use the same lexical relevance score as raw lexical retrieval.
- retrieve.prepared.e5: DenseRetrievalRequest → RetrievedResult; validate nonempty equal vector dimensions, norm and roles (query QUERY, candidate PASSAGE), compute the same dot product as raw retrieval for the same vectors. The caller supplies vectors prepared with compatible E5 encoding. Prepared scoring requires no loaded model/native dependency; earlier results can remain useful offline.
- Both standalone; their concrete request records avoid erased generic class-token lookup. Validate supplied IDs and representation contents even for zero limit; scan and return the same bounded stable ordering. Relevance computation remains separate from the source-text association.

A caller can retain ordinary JSON/JSONL rows containing an ID, representation and useful source information (e.g. Path, page number and passage text). The caller chooses passage boundaries and maps results back to the material; it can prepare changed passages again when needed. No semantic store, automatic invalidation or index subsystem. Simple lexical and O(n*d) dense scans are sufficient initial methods; bounded heap or index only if repeated-search evidence justifies it. For the reference 384-dimensional encoder, 10,000 dense vectors contain 15,360,000 bytes (~14.65 MiB) of raw floats; Java overhead, JSON, IDs, sorting and model memory are additional. Prepared passages avoid n model evaluations per later query, not query encoding unless it was also retained.

## Choose

The three referent choosers implement ChooseText. Return one original candidate ID or Optional.empty(), never generated text.

- choose.alias: normalize query, candidate text and supplied aliases using lexical normalization, compare complete normalized strings. Exactly one distinct matching candidate resolves; no matches or multiple matching IDs yield empty. Repeated matching aliases of the same ID count once. Aliases are caller-supplied information, not a global learned dictionary.
- choose.ranked.lexical: first apply exact-alias logic; if multiple exact matches, return empty. If none, call rank.lexical and apply an explicit policy: top score >= configured minimum and lead over runner-up >= configured positive margin. With only one candidate, minimum applies and lead is unnecessary. No candidate, tie or policy failure yields empty. Use ordinary observed nested rank call for a chooser Routine.
- choose.ranked.e5: same logic with rank.e5, separately configured minimum/margin appropriate to the selected encoder and E5 relevance measure. Enable only with verified encoder and explicit policy. No lexical cutoff reused as a semantic cutoff, no hidden fallback.

Editable policy per ranked implementation: finite minimum and positive finite lead (lexical minimum in (0,1], E5 minimum in [-1,1], lead no larger than score span). Apply each policy only to its corresponding rank measure; re-evaluate the thresholds if the underlying computation changes. No universal default threshold: alias chooser works unconfigured, ranked alternatives require a supplied policy. Example lexical min 0.5/lead 0.2 is a test fixture, not a calibrated default. Tune against representative cases with absent referents and ambiguities; evaluate false selections and resolved coverage on held-out examples. Exact-match uniqueness and thresholds are heuristics, not correctness certification. A Routine may implement its own composition at the same choice boundary. For a decision such as “choose the train departing before 09:00”, comparing the instruction with the names of trains does not evaluate their departure times. A Routine with structured times can compare them directly and return the ID of the sole eligible train or no selection. For criteria expressed in prose, an available implementation can assess the supplied descriptions directly.

~~~java
record CriterionChoiceRequest(String criterion, List<TextCandidate> candidates) {}
interface ChooseByCriterion extends OperationCall<CriterionChoiceRequest, ChoiceResult> {}
~~~

**Criterion-based choice:** `ChooseByCriterion` accepts `CriterionChoiceRequest` and returns `ChoiceResult`. The nonblank criterion states a condition or preference used to choose among the supplied descriptions, including relative preferences. Return an original candidate ID or no resolution; validate identities as above. Unlike `ChooseText`, the request is not a referent query. Both families share useful value types but not an objective. Implementations need not have equal quality, supported languages or computational limits. Do not equate absence with execution failure.

The choice is among supplied objects, not generated descriptions. An implementation may resolve some cases better than others. Explicit structured conditions can be evaluated directly by ordinary software; relevance alone does not establish criterion satisfaction. See the [historical Windows proof](https://github.com/DidacLL/escorIA/blob/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/worker/operation-design/windows-proof/REPORT.md) for the distinction between allowed labels and useful choices.

| ID | Family | Initial method and resource |
|---|---|---|
| choose.criterion.rules | ChooseByCriterion | Owner-retained eligibility and preference rules, evaluated in Java |
| choose.criterion.logits | ChooseByCriterion | One forward pass through a compatible causal ONNX model, score alternative completion labels |
| choose.criterion.constrained | ChooseByCriterion | Constrained decoding over supplied alternatives using a compatible local model |

**Rule-based choice.** Use an owner-editable ordinary JSON file mapping criterion strings to definitions: `required` and `excluded` arrays of Java regex strings, and `preferences` array of objects with `pattern` and finite signed `weight`. Match the criterion key exactly. Evaluate all required patterns with Matcher.find against the candidate description and reject a candidate if any excluded pattern matches. Sum the weights of matching preference patterns for eligible candidates (each pattern contributes once; fail on a nonfinite sum); choose the unique highest eligible score, with no selection for ties, no eligibility or an unknown criterion. Empty predicate lists are allowed; without preferences a unique eligible alternative resolves. Validate regex syntax and finite weights when reading the rule file. This is direct computation over explicit owner knowledge, with no model or inference. It supports retained criteria for textual alternatives, not arbitrary prose interpretation. The owner can select other compatible members for other criteria, or choose.weighted for actual numerical attributes. Settings: path to the owner rule file, effective on the next invocation. Read and validate that ordinary file for each call; a changed file supplies the next call's rules. Without a configured path the member is unavailable; an inaccessible or malformed configured file is a descriptive call failure, distinct from an unknown criterion. A Routine can write the same file using ordinary file functionality, without a core restart or rule-management API.

**Scored discrimination.** Use a configured compatible causal ONNX model exposing vocabulary logits. Initial reference resource: the [official SmolLM2-135M-Instruct quantized ONNX export](https://huggingface.co/HuggingFaceTB/SmolLM2-135M-Instruct/tree/main/onnx), `model_quantized.onnx`, matching tokenizer/config, Apache-2.0. Use the already selected ORT/DJL Java libraries. SmolLM2 is primarily English; October's restricted-output trials motivate the low-cost experiment but do not establish this method's accuracy. Construct the task text from the criterion and all supplied descriptions (including useful aliases), plus a no-resolution alternative. Render it in the configured model's single-turn input format as described under local computational resources. Assign private distinct completion labels, verify single-token identity at the actual completion boundary, and evaluate the final position's raw vocabulary logits. Supply graph-required masks, position IDs and, if required, empty initial KV tensors using the matching configuration and graph metadata; no iterative decoding or KV reuse is needed. Read the finite logits for all labels, including no resolution. Return empty for a tied maximum, the unresolved label, or a lead over the runner-up below the configured nonnegative minimum (initial 0: unique maximum); otherwise map the winning label to its original ID. The lead is an editable abstention parameter, not calibrated confidence. Empty candidates return empty without inference. The tokenizer's available distinct labels, model context and tensor memory determine actual limits; do not impose an arbitrary eight-candidate cap. Check actual graph inputs, tokenizer and logits shape, not the model name. Compatible alternative models may be configured. Document language limitations, sensitivity to wording/order and model quality.

**Constrained choice.** Use a configured compatible instruction model with grammar-constrained decoding (local invocation below). Supply the criterion, full alternatives and explicit unresolved option. Assign consecutive private decimal labels, independent of input IDs; generate one selected label from a GBNF grammar containing exactly those labels and the unresolved option. Use the actual model's instruction format and greedy decoding initially. Parse the label and map it in Java; empty candidates return empty without inference. The grammar makes the result an in-set ID, not a correct decision. No arbitrary fixed number of candidates; actual context and runtime limits apply. Actual cost depends on the configured model and method. All three members remain independently selectable; evaluate actual comparative and no-resolution cases.

A Routine can alternatively compose evidence judgments and ordinary selection logic for a criterion that decomposes into individual claims. That is useful for independent conditions, not a substitute for the general comparative contribution.

## Judge evidence against a criterion

~~~java
enum TextCriterionMode { CONTAINS_LITERAL, CONTAINS_REGEX, MATCHES_REGEX }
record TextCriterion(TextCriterionMode mode, String expression,
                     boolean ignoreCase) {}
record JudgeRequest(String evidence, TextCriterion criterion) {}
record TextRange(int startInclusive, int endExclusive) {}
record Judgment(boolean satisfied, Optional<TextRange> match) {}
~~~

judge.text-condition: JudgeRequest → Judgment, standalone JDK Operation. Unlike similarity, evaluate an explicitly specified condition. Pattern.quote for literal containment; Java Pattern for regex; CASE_INSENSITIVE | UNICODE_CASE for ignoreCase, otherwise case sensitive. Use find() for containment, matches() for whole-input condition. No implicit normalization; return first actual match range in original UTF-16 indices, including zero-length match; false with no range when no match. Reject empty literal or invalid regex; valid empty regex and empty evidence are allowed. Java Pattern may have pathological runtime; do not claim a timeout from it. The caller chooses literal or regex semantics. A Routine can compare a known numeric measure directly in Java, or call the reusable numerical bounds judgment below.

**Numerical conditions:** a standalone Operation evaluates supplied observations against explicit inclusive bounds, independently of textual judgment.

~~~java
record NumericBounds(Optional<Double> minimum, Optional<Double> maximum) {}
record NumericJudgmentRequest(Map<String, Double> observations,
                              Map<String, NumericBounds> bounds) {}
~~~

`judge.bounds`: NumericJudgmentRequest → EvidenceVerdict. Require a nonempty bounds map, nonblank attribute names, finite observations and bounds, at least one bound per specified attribute, and minimum <= maximum when both exist. For every supplied bound, compare the observation directly. A known violation yields CONTRADICTED; if all required observations are present and satisfy their bounds, return SUPPORTED; otherwise return UNDETERMINED. Extra observations are irrelevant to that condition. The caller chooses consistent units and obtains actual attributes from ordinary Operations or other data. This supports reusable threshold checks for resource observations, eligibility and other domain conditions. It is not a natural-language interpreter, does not require a solver, and complements rather than replaces textual judgment.

A regex can establish whether a passage contains “Sunday”. Both “runs on Sunday” and “does not run on Sunday” contain that word. Retrieval relevance likewise cannot settle which claim the passage supports. Keep judge.text-condition for its exact, inspectable result. For a claim expressed in prose, evaluate its relationship to the supplied evidence:

~~~java
record EvidenceClaim(String evidence, String claim) {}
enum EvidenceVerdict { SUPPORTED, CONTRADICTED, UNDETERMINED }
interface JudgeEvidence extends OperationCall<EvidenceClaim, EvidenceVerdict> {}
~~~

**Evidence judgment:** `JudgeEvidence` accepts `EvidenceClaim` and returns `EvidenceVerdict`. Require non-null evidence and a nonblank declarative claim; blank evidence yields UNDETERMINED. SUPPORTED means the material supports the claim, CONTRADICTED means it supports the opposite, and UNDETERMINED means insufficient or conflicting evidence. These are best-effort assessments of the material, not truth. Literal/regex condition checks remain useful distinct Operations. Neither the family nor the caller assumes a particular technique.

The [November fixtures](https://github.com/DidacLL/escorIA/blob/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/worker/operation-design/windows-proof/REPORT.md#criterion-choice-and-evidence-judgment) returned valid labels in 8/8 requests but only 2/8 expected decisions; this is negative evidence, not implementation acceptance. An implementation's actual result and limitations remain inspectable. See [computational recovery](../../../.agents/pm-peer/stage1/COMPUTATIONAL-RECOVERY.md).

| ID | Family | Initial method and resource |
|---|---|---|
| judge.evidence.rules | JudgeEvidence | Explicit support and contradiction predicates from owner-retained knowledge |
| judge.evidence.nli | JudgeEvidence | Direct entailment classifier with compatible ONNX graph and label mapping |
| judge.evidence.constrained | JudgeEvidence | Joint interpretation of evidence and claim, constrained verdict from a compatible local model |

**Rule-based judgment.** Use an owner-editable JSON map from claim strings to definitions containing `support` and `contradict` lists of Java regexes. Each list expresses alternative sufficient observed patterns; use Matcher.find on the supplied evidence. When only support matches return SUPPORTED, when only contradiction matches return CONTRADICTED, otherwise UNDETERMINED (including unknown claims, neither or both). Empty lists are permitted. These patterns encode the owner's explicit criteria, not inferred factual truth; exact rule lookup does not paraphrase claims. Configure the path independently of the choice-rule file, effective on the next invocation. Read and validate the file for each call, so edits or updates from another Routine are usable without restart. Without a configured path the member is unavailable; an inaccessible or malformed configured file is a call failure, distinct from an unknown claim. The caller can construct claims from other computations and the owner can retain reusable domain knowledge. No generic rule language or automated rule generation.

**Direct entailment.** Use a configured compatible ONNX premise/hypothesis classifier. Initial reference resource: the [MoritzLaurer quantized mDeBERTa-v3-base-xnli-multilingual-nli-2mil7 export at 08e97d4](https://huggingface.co/MoritzLaurer/mDeBERTa-v3-base-xnli-multilingual-nli-2mil7/blob/08e97d4/onnx/model_quantized.onnx), matching tokenizer and config, with ORT/DJL. The reference graph is about 339 MB; other compatible graphs and tokenizers are allowed. Encode the evidence as premise and claim as hypothesis using the tokenizer's actual pair encoding, attention mask and required graph inputs. Use the label mapping from the configured resource's metadata or an explicit mapping supplied with that resource, not an assumed numeric order. Evaluate the actual finite logits for entailment, contradiction and neutral. Return UNDETERMINED for a tied maximum, a winning neutral label, or a lead below the configured nonnegative minimum (initial 0); otherwise map the unique winning entailment or contradiction label to SUPPORTED or CONTRADICTED. The editable minimum allows an owner to trade resolved coverage for abstention; use the raw logits consistently, not a purported truth probability. Reject actual input overflow rather than silently discard evidence. No mandatory inverse or opposed-sentence probes, automatic fragment voting or rule-based certification. The discarded trials established local execution but also serious semantic limitations (19/30 expected on the recorded holdout, ten missed decisive cases and one wrong support under its different policy). These justify a comparative specialist implementation, not a quality claim or selection of those trial policies.

**Joint textual judgment.** Supply the actual evidence and declarative claim together to a configured compatible instruction model, requesting a verdict using a three-literal GBNF grammar. Interpret the returned literal as the corresponding enum; use the whole supplied material within the actual supported context. This method can consider relations across sentences or comparative wording, but may be wrong. It offers an independent method beside entailment and can be evaluated on the same contract. All three are selected initial implementations, not model requirements for the family.

### Local computational resources for these implementations

Use ordinary owning settings and helper classes, not an inference service. One-pass scoring, entailment and extractive QA each configure their own enablement, local graph path and matching tokenizer/config location, positive intra-op thread count (initial 2), supported execution provider (CPU default), actual input-length capacity and applicable scoring parameters. Determine the capacity from the selected resource or an explicit compatible setting where needed, rather than a hardcoded model-specific constant. Read owning resource settings at startup; report actual configured values. Reuse ORT 1.22.0 and DJL tokenizer 0.34.0 native setup; lazily open each applicable session on demand and close owned resources. Use actual graph input/output and matching artifacts. Initial reference resources identify concrete development and evaluation configurations, not model-name requirements or limits on resource substitution. An incompatible graph is not made compatible by its filename; select another Operation if the computational method differs. No shared model-loading framework is required.

For the selected local generation and constrained-decoding methods, use [llama.cpp b12835](https://github.com/ggml-org/llama.cpp/releases/tag/b12835) `llama-completion` via ordinary ProcessBuilder with a configured compatible local GGUF. Initial reference resources for comparison: [Granite-4.1-3B Q4_K_M](https://huggingface.co/ibm-granite/granite-4.1-3b-GGUF) (~2.18 GB; its [model card](https://huggingface.co/ibm-granite/granite-4.1-3b) lists English and Spanish), and [Qwen3-4B-Instruct-2507 Q4_K_M](https://huggingface.co/bartowski/Qwen_Qwen3-4B-Instruct-2507-GGUF/blob/main/Qwen_Qwen3-4B-Instruct-2507-Q4_K_M.gguf) ([source model](https://huggingface.co/Qwen/Qwen3-4B-Instruct-2507), non-thinking multilingual instruction tuning). Neither model is required by any Operation. The owner can configure either or another compatible model per method, including different models for different Operations. Changing only weights or supported decoding settings does not create a new implementation. The reference Windows executable has historical stdio evidence; verify actual artifact/runtime/template compatibility and Catalan quality during development. Record actual artifact origins, revisions, digests and notices for distributed resources.

Configure the executable path and GGUF path per applicable Operation, positive context size and thread count, and supported backend/offload options through ordinary owning settings. A practical initial CPU configuration is 4096 context tokens and four threads, editable; choose output budget for the actual contribution and requested result size, not a universal application cap. Permit supported acceleration, with CPU available. For single-turn causal scoring and completion, use the configured model's actual input format: when the selected library/executable provides a usable template facility, use it; otherwise configure two literal strings, promptPrefix and promptSuffix, surrounding the Operation's task text (either may be empty). This accommodates ordinary single-turn instruction formats without implementing a template language. Use the actual reference model's format and special-token handling in initial configurations. Do not insert BOS/EOS or other control tokens twice; obtain the token sequence at the actual completion boundary. No model-name dispatch; a method needing a different invocation contract can be a different implementation. Apply the relevant owning configuration at startup. Supply the UTF-8 prompt via file or stdin as supported, no shell; read stdout and stderr separately, check process status and actual completion limits. `--no-conversation --no-display-prompt --simple-io` with a rendered prompt and grammar file where applicable are the relevant [completion interface](https://github.com/ggml-org/llama.cpp/blob/master/tools/completion/README.md) options. Use the documented options of the pinned binary; verify output separation and termination, including token/context exhaustion, rather than treating truncated text as complete. No resident listener, authentication, fixed global queue, refusal-marker filters or compulsory JSON protocol. A shared private process-launch helper is ordinary code, not a common model abstraction. Start per call initially, release process and temporary input files at completion/failure. Cold start and memory cost are part of the evaluation. If a resource cannot run, report its own unavailability/failure; unrelated Operations remain usable. Model choice, context and decoding parameters are implementation configuration, not family parameters.

## Registration, direct invocation and observation

Register concrete implementations explicitly using their own IDs. Raw rank, raw retrieve, referent choice, criterion choice and evidence judgment use their respective families. Built-in chooser can compose observed rank calls; other implementations can use ordinary shared helpers. No new callable infrastructure. All records have JSON-compatible explicit representations under the application design; nested callers use actual Java values. Examples:

| Input contract | Input JSON | Result JSON |
|---|---|---|
| TextPair | {"left":"Firefox","right":"firefox"} | {"measure":"unicode-exact","value":0} |
| TextInput | {"text":"Cafè cafè"} | {"terms":["cafè"]} |
| EncodeTextRequest | {"text":"obrir navegador","role":"QUERY"} | role, values (actual configured encoder dimension) |
| SelectionRequest | {"query":"firefox","candidates":[{"id":"app-17","text":"Mozilla Firefox","aliases":["Firefox"]}]} | {"items":[{"id":"app-17","score":{"measure":"lexical-relevance-jaccard","value":0.5}}]} or {"selectedId":"app-17"} |
| RetrievalRequest | query, same candidate objects under collection, integer limit | {"hits":[{"id":"app-17","score":{"measure":"lexical-relevance-jaccard","value":0.5}}]} |
| Prepared retrieval | query representation record, collection of {id,representation}, limit | Same hits shape |
| WeightedSelectionRequest | {"candidates":[{"id":"a","attributes":{"cost":10,"quality":4}},{"id":"b","attributes":{"cost":8,"quality":5}}],"weights":{"cost":-1,"quality":3}} | {"selectedId":"b"} for choose.weighted |
| CriterionChoiceRequest | {"criterion":"prefer the quieter machine","candidates":[{"id":"a","text":"quiet fan","aliases":[]},{"id":"b","text":"loud fan","aliases":[]}]} | {"selectedId":"a"} (illustrative intended result) |
| NumericJudgmentRequest | {"observations":{"freeGiB":8},"bounds":{"freeGiB":{"minimum":4,"maximum":null}}} | "SUPPORTED" |
| EvidenceClaim | {"evidence":"The office is closed on Sundays.","claim":"The office is open on Sundays."} | "CONTRADICTED" (illustrative intended result) |
| JudgeRequest | {"evidence":"ABC-123","criterion":{"mode":"MATCHES_REGEX","expression":"[A-Z]{3}-[0-9]{3}","ignoreCase":false}} | {"satisfied":true,"match":{"startInclusive":0,"endExclusive":7}} |

Absent Optional selectedId/match → JSON null; aliases may be []; all fields required. Log the actual call inputs, outputs, measures, vector values, candidate IDs and scores using the common call observation boundary.

## Representative compositions and integration

- Discover actual application records; map local IDs to their original launch identity and create TextCandidates with descriptions/aliases. choose.alias("firefox", candidates) returns e.g. app-17; use that ID to obtain the original object for launch. An empty result is handled by the Routine. No reconstruction from a display string.
- Earlier, acquire DocumentParts (the file and document design supplies SourceRef(Path,pageNumber)), assign passage IDs and retain actual text and source association. Call represent.e5(PASSAGE) for each. Later represent.e5(QUERY) for "termini de lliurament" and pass the retained DenseText records directly to retrieve.prepared.e5; map hit IDs to exact text/source for extraction or opening. The lexical counterpart uses SparseText, not vector coercion. Raw retrieval on the same passages is an experimental control.
- Retrieve excerpts, map the hit ID to its exact text, judge.text-condition for an explicit literal/format, then use satisfied to filter candidates before choice. Rank does not establish the criterion.
- Learning may reuse QUERY-role DenseText for example features or SparseText for lexical features, using compatible encoders and roles. Matching may use a comparator's declared measure as pair evidence under its own objective. Neither group is required to adopt these records.

## Verification

| Check | Concrete fixture / expected behavior |
|---|---|
| Comparison | Firefox/firefox → exact 0, edit 1, tokens 1; cat/cut → edit 2/3; a b/b c → Jaccard 1/3; composed/decomposed accent normalize equally, accents not stripped; two empty strings → edit/tokens 1. |
| Rank/retrieve | Query firefox; a=Mozilla Firefox, b=Firefox, c=Notes, d=Firefox: rank b,d,a,c with 1,1,0.5,0; limit 2 returns b,d. Duplicate descriptions with different IDs remain distinct. A limit above the count returns all candidates. A zero limit returns no hits. With a valid query and an empty collection, rank returns {"items":[]}, raw and prepared retrieval return {"hits":[]}, and either form of choice returns {"selectedId":null}. Reject duplicate IDs even with a zero limit. Reject a null collection, a negative retrieval limit or an invalid query, including an invalid prepared query representation, independently of collection size. |
| Numerical judgment | Inclusive endpoints, one-sided bounds, known violation with missing unrelated required observation, missing without violation, nonfinite and inverted bounds. |
| Weighted decisions | Two attributes with signed weights; verify rank and unique best choice, tied maximum/no candidates, missing/nonfinite values, and reuse of retained weights. |
| Rule-based choice and judgment | Named reusable criteria with required/excluded predicates, multiple signed preferences, unknown criterion, ties, conflicting support/contradiction, and edited owner rules effective on the next execution without restart. Retain rules through ordinary file writes in one Routine and exercise the rule-based member in a separate execution; distinguish missing/corrupt configured files from unknown criteria or claims. |
| Choice | Unique exact alias → original ID; same alias on two IDs → empty; missing name → empty. With test min 0.5/lead 0.2, firefox browser vs Firefox web browser and Notes → first (2/3 vs 0); equal scores or only zero-score item → empty. Check invalid policy rejection, same-ID duplicate aliases, failure propagation. |
| Judge | Literal a.b does not match axb; x a.b y gives [2,5). Whole regex ABC-123 succeeds [0,7); ABC-1234 fails; invalid [ throws; empty regex may match [0,0). False differs from failure. |
| Criterion choice | Include the existing departure-time fixture, but do not design around it. Compare choices among document readiness states (ready / not ready), alternative item descriptions meeting a compatibility condition, and competing alternatives under a relative preference (e.g. lower memory use among eligible configurations). Include no eligible alternative, ambiguous/tied alternatives, missing attributes, duplicate descriptions with different IDs, original ID NONE, empty candidates and duplicate-ID rejection. Where applicable, vary candidate order and method-specific label assignments. Use English, Spanish and Catalan inputs. Record semantic agreement, unresolved coverage, false selections, actual failures and cost separately from output validity. |
| Evidence judgment | Include paraphrased compatibility or policy statements, status updates, negative statements, numerical conditions stated in prose, uncertain commitments and contradictory material across sentences. Distinguish SUPPORTED, CONTRADICTED and UNDETERMINED, including multilingual material. Empty evidence with a valid claim yields UNDETERMINED. Blank claim or invalid implementation output fails. Compare actual semantic methods and literal predicates where the comparison is meaningful; record class confusion, abstention and actual resource costs. |
| Prepared lexical | JSON round trip; identical raw/prepared IDs and scores including punctuation-only text. Reject invalid terms. Edit one source passage, prepare its new token set and replace the corresponding retained row; retrieve again. |
| E5 vectors | English, Spanish, Catalan samples → actual configured dimension (384 for the reference) and norm within 1e-4; vector self-dot ~1. Reject query used as passage, unequal dimensions, actual resource overflow, invalid artifact, empty/zero/NaN vectors. Exercise prepared scoring on valid normalized vectors of another dimension without loading an encoder; verify the correct dot product. Same-vector raw/prepared scores within 1e-5, ordering stable except numerical near-ties. Save/reload; prepared-only scoring with encoder disabled. |
| Semantic usefulness | Independently label a small multilingual corpus, paraphrases, distractors, similar wording with opposite meaning, absent referents and duplicate names. Query termini de lliurament, relevant fecha límite de entrega, distractor configuración del navegador. Measure ranking position/recall@k versus lexical; test negation to expose relevance vs entailment. Evaluate held-out false selection/coverage separately from threshold tuning. No expected numeric model score asserted. |
| Callable integration | Explicit registrations; direct JSON and nested Java calls, observe nested rank when invoked by a chooser Routine, original ID unchanged, absence and thrown failure distinguishable. Round-trip enums, arrays, maps with string keys and Optional. For a model-backed method, configure a second compatible resource where available and invoke the same registration and contract; show the actual effective resource and outcome. |

Expected deterministic results are derived from specified algorithms, not executed tests. Research verifies documented API/model paths, not installed compatibility or quality. [PR #19 resource measurements](https://github.com/DidacLL/escorIA/blob/b738fce1694b11fe6cc8fb2de9c38585d88ac2e7/.agents/worker/technical-feasibility/resources/REPORT.md) measured ~46 MiB core working set and ~204–205 MiB combined with JavaFX, with considerably larger private bytes; no encoder included. Model download size is not runtime RAM.

The linked Windows proof verified the selected graph hash, offline native loading, graph I/O, tokenization, pooled-vector parity, short multilingual retrieval, overlength handling and one/two-thread inference. Keep E5 optional and require an evaluated policy appropriate to the selected encoder for ranked choice. Check installer notices, working memory with the dashboard and held-out retrieval/abstention quality during implementation.
