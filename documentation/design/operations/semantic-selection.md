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
- Rank estimates relevance to a text query and orders all supplied alternatives. Retrieve returns at most limit references from a supplied collection, not newly generated material. Initial implementations score both using the same relevance objective; rank returns all items, retrieve a bounded selection. Neither promises that a returned item is relevant. Arbitrary sorting criteria (e.g. price) are not text relevance.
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
| represent.e5 | EncodeTextRequest → DenseText | 384-dimensional finite, L2-normalized float32 vector; encoder and role defined below. Blank or overlength text rejected. |

Standalone contracts: SparseText contains the lexical token set defined above; DenseText contains an E5 vector and its encoding role. Sparse terms are sorted, distinct and valid under the token policy; dense arrays are copied on construction/access, with 384 finite components and norm within 1e-4 of unity. Do not equate array reference equality with vector equality. These are different computational representations, not interchangeable types.

### Optional shared multilingual encoder

Select multilingual E5-small for the semantic alternatives and representation Operation, not separate models per contribution. The [upstream MIT model card](https://huggingface.co/intfloat/multilingual-e5-small) documents 12 layers, 384 dimensions, multilingual training, query/passage objectives, masked mean pooling and normalization. Catalan, Spanish and English usefulness must be checked on actual examples; language coverage alone is not quality evidence.

Initial proof artifact: [Xenova/multilingual-e5-small revision 761b726](https://huggingface.co/Xenova/multilingual-e5-small/tree/761b726dd34fb83930e26aab4e9ac3899aa1fa78), onnx/model_quantized.onnx and tokenizer.json, config/tokenizer configuration and special tokens from the same revision. The [published artifact](https://huggingface.co/Xenova/multilingual-e5-small/blob/main/onnx/model_quantized.onnx) lists 118 MB and SHA-256 f80102d3f2a1229f387d3c81909990d8945513e347b0eab049f7de3c6f98c193. Retain this artifact reference and digest as feasibility evidence; check the selected artifact and redistribution notices during implementation. The [official export](https://huggingface.co/intfloat/multilingual-e5-small/tree/main/onnx) offers a 470 MB unquantized reference; its listed 118 MB variant targets AVX512-VNNI, not the reference i7-8750H. Prefer the smaller Xenova candidate subject to verification; do not make the larger artifact mandatory.

Use CPU Maven artifact com.microsoft.onnxruntime:onnxruntime (MIT) and ai.djl.huggingface:tokenizers (Apache-2.0 plus native tokenizer dependencies). Initial proof versions 1.22.0 and 0.34.0 respectively; pin verified versions and native binaries after integration/license checks. No Python, GPU, DJL inference engine or hosted API is needed by the installed encoder. Sources: [ORT Java](https://onnxruntime.ai/docs/get-started/with-java.html), [DJL tokenizer](https://docs.djl.ai/master/extensions/tokenizers/index.html), [tokenizer Java API](https://github.com/deepjavalibrary/djl/blob/master/extensions/tokenizers/src/main/java/ai/djl/huggingface/tokenizers/HuggingFaceTokenizer.java).

1. Load matching local tokenizer.json via HuggingFaceTokenizer.newInstance(Path). Prefix the original text with the literal English "query: " or "passage: " according to role, even for non-English text. Add special tokens. Disable truncation or detect overflow; reject >512 encoded tokens including prefix/special tokens, so callers can split text explicitly and retain passage IDs. Do not apply lexical normalization to model input.
2. Open one CPU OrtSession. Inspect graph input/output names, element types and shapes. Expected inputs int64 input_ids, attention_mask and token_type_ids if required; use corresponding Encoding arrays, not invented segment IDs. Expected float last_hidden_state [1, sequence, 384]. Sum only mask=1 vectors, divide by mask count, then L2-normalize. Reject invalid graph/output/zero norm; establish tokenization/pooling parity with upstream reference before enabling. Close tensors/results with try-with-resources and close session/tokenizer on controlled reload or core shutdown.
3. Share one lazily initialized encoder helper among semantic Operations. Process one text at a time initially; serialize model inference to avoid concurrent heavy native work. Explicit intra-op threads (initial 2, editable), inter-op threads 1, sequential execution, disable idle spinning where supported ([ORT threading](https://onnxruntime.ai/docs/performance/tune-performance/threading.html)). Unrelated work can proceed through existing core execution facilities. No inference service or general model manager. Measure native/resident footprint and post-call idle behavior.
4. Use QUERY/QUERY for symmetric comparisons or example features, QUERY/PASSAGE for asymmetric relevance. Vectors compared together must come from compatible encoders, tokenization, prefix, pooling and normalization. Dimension and role alone do not establish this compatibility. The selected E5 implementation provides the common method; a caller reusing prepared data must use compatible encodings and can prepare the data again if it changes the computation. There is no application-level version or compatibility mechanism.

Owner-editable settings: model directory, explicit enablement, positive thread count; read at startup/reload. Keep upstream licenses/notices and record the tested artifacts in implementation evidence. For Windows, stage the win-x86_64 CPU DLLs from the DJL 0.34.0 JAR beside tokenizers.dll. Set the DJL `RUST_LIBRARY_PATH` property to the absolute path of that file before initializing the tokenizer. The earlier proof enabled offline mode; use explicit local native/tokenizer assets and do not require the owner's environment to assert a particular DJL offline-mode value before loading them. Preserve the local implementation's ability to run without downloads. The directory form failed on the CPU path in the pinned build. The [installed Windows witness](../READINESS.md#installed-windows-feasibility) passed with the DLL file and a cold cache. Verify supported OS/CPU binaries separately on other platforms. Missing weights/native library leave encoder-dependent Operations unavailable, not the JDK baseline. Failures after lookup throw; no automatic downloads or algorithm substitution. No need to keep an optional model loaded before use.

## Retrieve and rank

| ID | Family | Calculation |
|---|---|---|
| retrieve.lexical / rank.lexical | RetrieveText / RankText | Token-set Jaccard, empty token set on either side scores 0 for relevance. Measure lexical-relevance-jaccard. |
| retrieve.e5 / rank.e5 | RetrieveText / RankText | Encode query as QUERY, candidates as PASSAGE, normalized dot product in double precision (cosine, [-1,1] up to rounding). Measure e5-qp-cosine. |

Scan supplied alternatives; sort descending stably; retrieve returns first min(limit,n) including low/zero scores, not a relevance guarantee. No universal cutoff or mixing of scores. E5 length limit is an explicit implementation limitation/failure, discoverable in its description. Blank candidate/query rejected consistently across raw family members. The lexical score's empty-set handling and E5's asymmetric objective differ from corresponding comparison measures. The E5 model card notes concentration of cosine scores; absolute values are not calibrated confidence.

### Prepared retrieval

~~~java
record PreparedCandidate<V>(String id, V representation) {}
record SparseRetrievalRequest(SparseText query,
    List<PreparedCandidate<SparseText>> collection, int limit) {}
record DenseRetrievalRequest(DenseText query,
    List<PreparedCandidate<DenseText>> collection, int limit) {}
~~~

- retrieve.prepared.lexical: SparseRetrievalRequest → RetrievedResult; validate the supplied token sets, use the same lexical relevance score as raw lexical retrieval.
- retrieve.prepared.e5: DenseRetrievalRequest → RetrievedResult; validate vector shape, norm and roles (query QUERY, candidate PASSAGE), compute the same dot product as raw retrieval for the same vectors. The caller supplies vectors prepared with compatible E5 encoding. Prepared scoring requires no loaded model/native dependency; earlier results can remain useful offline.
- Both standalone; their concrete request records avoid erased generic class-token lookup. Validate supplied IDs and representation contents even for zero limit; scan and return the same bounded stable ordering. Relevance computation remains separate from the source-text association.

A caller can retain ordinary JSON/JSONL rows containing an ID, representation and useful source information (e.g. Path, page number and passage text). The caller chooses passage boundaries and maps results back to the material; it can prepare changed passages again when needed. No semantic store, automatic invalidation or index subsystem. Simple lexical and O(n*d) dense scans are sufficient initial methods; bounded heap or index only if repeated-search evidence justifies it. 10,000 dense vectors contain 15,360,000 bytes (~14.65 MiB) of raw floats; Java overhead, JSON, IDs, sorting and model memory are additional. Prepared passages avoid n model evaluations per later query, not query encoding unless it was also retained.

## Choose

The three referent choosers implement ChooseText. Return one original candidate ID or Optional.empty(), never generated text.

- choose.alias: normalize query, candidate text and supplied aliases using lexical normalization, compare complete normalized strings. Exactly one distinct matching candidate resolves; no matches or multiple matching IDs yield empty. Repeated matching aliases of the same ID count once. Aliases are caller-supplied information, not a global learned dictionary.
- choose.ranked.lexical: first apply exact-alias logic; if multiple exact matches, return empty. If none, call rank.lexical and apply an explicit policy: top score >= configured minimum and lead over runner-up >= configured positive margin. With only one candidate, minimum applies and lead is unnecessary. No candidate, tie or policy failure yields empty. Use ordinary observed nested rank call for a chooser Routine.
- choose.ranked.e5: same logic with rank.e5, separately configured minimum/margin appropriate to the selected encoder and E5 relevance measure. Enable only with verified encoder and explicit policy. No lexical cutoff reused as a semantic cutoff, no hidden fallback.

Editable policy per ranked implementation: finite minimum and positive finite lead (lexical minimum in (0,1], E5 minimum in [-1,1], lead no larger than score span). Apply each policy only to its corresponding rank measure; re-evaluate the thresholds if the underlying computation changes. No universal default threshold: alias chooser works unconfigured, ranked alternatives require a supplied policy. Example lexical min 0.5/lead 0.2 is a test fixture, not a calibrated default. Tune against representative cases with absent referents and ambiguities; evaluate false selections and resolved coverage on held-out examples. Exact-match uniqueness and thresholds are heuristics, not correctness certification. A Routine may implement its own composition at the same choice boundary. For a decision such as “choose the train departing before 09:00”, comparing the instruction with the names of trains does not evaluate their departure times. A Routine with structured times can compare them directly and return the ID of the sole eligible train or no selection. For criteria expressed in prose, an available implementation can assess the supplied descriptions directly.

~~~java
record CriterionChoiceRequest(String criterion, List<TextCandidate> candidates) {}
~~~

**Criterion-based choice** accepts `CriterionChoiceRequest` and returns `ChoiceResult`. The nonblank criterion states a condition or preference; descriptions supply evidence. This field is domain information, not an instruction to an LLM; any expectation of arbitrary prose instruction-following must be reassessed against the useful domain and the technique's demonstrated capabilities. Validate candidate IDs; return no selection for empty input and preserve the original ID of a resolved choice. For known structured conditions, ordinary software can determine eligibility and uniqueness. For prose, investigate bounded discrimination or composition that distinguishes supported, unsupported and unresolved alternatives; relevance alone does not establish criterion satisfaction. The former Qwen prompt/JSON implementation is not selected. The recovery proposes the following concrete alternatives under the unchanged `CriterionChoiceRequest` → `ChoiceResult` contract; the candidate methods require the feasibility/quality checks below before becoming selected registrations.

For example, direct input `{"criterion":"Which train departs before 09:00?","candidates":[{"id":"trip-42","text":"11:00 departure","aliases":[]},{"id":"trip-17","text":"08:00 departure","aliases":[]}]}` has intended result `{"selectedId":"trip-17"}`. The Windows Qwen trial produced an in-set label on every nonempty fixture. Reversing the same two candidates changed the selected train, and the model also picked candidates on tied and insufficient evidence. A caller can check a structured departure time independently. The finite label set enforces candidate identity, while decision accuracy remains measurable for each implementation.

### Candidate implementation methods for criterion choice

The choice is among supplied objects, not among generated descriptions. Evaluate the criterion with all relevant candidate descriptions available, including comparative preferences; independent relevance scores do not solve the general contract.

- **Finite-alternative likelihood discrimination:** construct a representation of the criterion, alternatives and an explicit unresolved alternative. Assign distinct private label tokens, including the unresolved label, with the selected tokenizer; verify each is a single distinct token at the exact completion boundary. Evaluate the raw next-token scores of every assigned label at that boundary, without letting a grammar or a post-sampling filter erase evidence about other labels. Java compares the scores, applies a method-specific evaluated decision/abstention policy and maps the resolved label back to the original ID. Missing scores are not zero probabilities; an interface that exposes only an insufficient top-k list is not adequate for this method. If the context or number of labels cannot be represented, report the actual implementation limitation. This is a scored computational decision, not a JSON-generating call. A native logits interface or a completion interface that returns all required pre-sampling scores can realize it.
- **Constrained label selection:** the same input alternatives can be represented as a finite output set, including unresolved, using a supported native constrained-decoding or structured-output facility. Decode only that outcome and map it in Java. This gives a distinct technique to compare with likelihood discrimination, including on the same compatible model. Grammar-valid output is not evidence that the criterion was satisfied. Retain the November result as a negative control; do not simply restore its old implementation.
- **Reasoned selection:** where the chosen model and interface support a reasoning mode and an identifiable final output, evaluate the same alternatives with that mode and an explicit unresolved outcome. Compare actual usefulness and total cost against direct selection. Do not equate reasoning text, a longer output or a particular model name with a better choice. A plain-text response or a native structured final result can be appropriate depending on the interface; use the method's actual output format.

The direct token-score and constrained-decoding results from Plan K show real technique differences and missed selections on held-out conditions. Preserve those observations at their tested revision. The server-backed implementations are withdrawn. A replacement must derive its computation from the stated criterion and evidence, handle ambiguity and comparative conditions, and communicate with owned computational resources through direct library calls or stdio. The existing callable types remain the basis. A Routine with typed candidate attributes can solve a structured criterion directly.

## Judge evidence against a criterion

~~~java
enum TextCriterionMode { CONTAINS_LITERAL, CONTAINS_REGEX, MATCHES_REGEX }
record TextCriterion(TextCriterionMode mode, String expression,
                     boolean ignoreCase) {}
record JudgeRequest(String evidence, TextCriterion criterion) {}
record TextRange(int startInclusive, int endExclusive) {}
record Judgment(boolean satisfied, Optional<TextRange> match) {}
~~~

judge.text-condition: JudgeRequest → Judgment, standalone JDK Operation. Unlike similarity, evaluate an explicitly specified condition. Pattern.quote for literal containment; Java Pattern for regex; CASE_INSENSITIVE | UNICODE_CASE for ignoreCase, otherwise case sensitive. Use find() for containment, matches() for whole-input condition. No implicit normalization; return first actual match range in original UTF-16 indices, including zero-length match; false with no range when no match. Reject empty literal or invalid regex; valid empty regex and empty evidence are allowed. Owner-authored regex may have pathological runtime; do not claim a timeout from Java Pattern. Use literal mode when the supplied expression is intended as literal text; regex mode evaluates the supplied regex according to its declared semantics, regardless of its origin. Numeric threshold checks on known measures are ordinary Java, not extra Operations.

A regex can establish whether a passage contains “Sunday”. Both “runs on Sunday” and “does not run on Sunday” contain that word. Retrieval relevance likewise cannot settle which claim the passage supports. Keep judge.text-condition for its exact, inspectable result. For a claim expressed in prose, evaluate its relationship to the supplied evidence:

~~~java
record EvidenceClaim(String evidence, String claim) {}
enum EvidenceVerdict { SUPPORTED, CONTRADICTED, UNDETERMINED }
~~~

**Evidence judgment** accepts `EvidenceClaim` and returns `EvidenceVerdict`. Require non-null evidence and a nonblank declarative claim; blank evidence yields UNDETERMINED. SUPPORTED means the material supports the claim, CONTRADICTED means it supports the opposite, and UNDETERMINED means insufficient or conflicting evidence. These are assessments of the material, not truth. Use direct domain rules where the condition is known; examine specialized entailment or discrimination for prose, including language coverage and negation. The former prompt-driven implementation is withdrawn. The recovery proposes direct three-class entailment and finite-alternative likelihood discrimination for this contract; unlike criterion choice, the claim is explicitly declarative.

### Candidate implementation methods for evidence judgment

- **Specialized entailment:** feed evidence as premise and the declarative claim as hypothesis to a sequence classifier trained for entailment/neutral/contradiction. Use its actual tokenizer pair encoding, mask and graph input types; read the classifier's label mapping from the artifact configuration, never assume a numeric class order. Interpret neutral as UNDETERMINED; return SUPPORTED or CONTRADICTED only under a policy evaluated for the selected artifact, allowing abstention for ambiguity. Do not equate a softmax value with a calibrated probability of truth. Do not silently truncate a premise or combine separate fragment verdicts by an arbitrary vote. The existing ONNX Runtime/tokenizer integration is a plausible reuse point. [Multilingual MiniLMv2 MNLI/XNLI](https://huggingface.co/MoritzLaurer/multilingual-MiniLMv2-L6-mnli-xnli) has a published ONNX export and is a concrete trial candidate; exact graph, tokenizer parity, language suitability (especially Catalan), footprint and quality are unverified in escorIA. The English-oriented DeBERTa candidate in the prior discovery is not a multilingual quality guarantee.
- **Likelihood discrimination:** compare raw scores of three distinct verified label tokens for support, contradiction and unresolved at a common completion boundary, using the evidence and claim as material. The label score rules above apply; there is no need to generate a JSON enum. A native constrained verdict or reasoning-enabled final verdict may be compared where the actual interface supports it. Evaluate these independently from the specialized classifier, including the same LLM in different modes if useful.

These methods are proposed for validation, not accepted model or dependency choices. Evaluate contradiction, uncertain wording, conflicting and missing evidence separately; an entailment model trained on sentence pairs may fail on longer or conflicting material. Keep literal/regex judgment as its distinct exact computation.

The owner selects compatible available implementations through ordinary callable lookup. Java owns candidate identity, mapping and result construction. Do not require generated structured responses where finite alternatives, scores or specialized outputs suffice. Validate actual implementation outputs and report failures through the existing callable boundary. The [November fixtures](https://github.com/DidacLL/escorIA/blob/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/worker/operation-design/windows-proof/REPORT.md#criterion-choice-and-evidence-judgment) returned valid labels in 8/8 requests but only 2/8 correct decisions; this is negative evidence, not implementation acceptance. See [computational recovery](../../../.agents/pm-peer/stage1/COMPUTATIONAL-RECOVERY.md).

## Selected Stage 1 methods and settings

Plan K implements the standalone criterion decision as **choose.criterion.likelihood** with Qwen ChatML token scoring through a local CPU llama.cpp. Java verifies the label token boundary, reads all assigned scores, and requires the same original candidate to win in both input orders by a configured minimum log lead. A weak score, unresolved label or inconsistent winner returns an empty result. The initial implementation accepts up to eight candidates. Select the local executable and model in **models.llamaCpp** (llama-model.json) with executablePath, modelPath, threads and contextTokens. **choose.criterion.likelihood** (criterion-likelihood.json) supplies minimumLogLead. Both settings take effect at startup. The tested lead of four reduces false decisions at the cost of missed selections. The local process uses ordinary loopback communication without an additional authorization gate. Literal model control-marker spellings are not prohibited inputs; their interpretation by this model/template is a quality limitation to measure, not an owner access restriction. Use explicit ordinary Java for known typed comparisons when correctness requires it.

**judge.evidence.nli** uses the quantized multilingual mDeBERTa sequence classifier with its original three-class mapping. Pair tokenization includes both supplied strings and rejects input beyond 512 tokens. A winning class score below 0.60 or decisive opposing sentences yields UNDETERMINED. **semantic.nli** (nli.json) takes modelDirectory and threads at startup. The implementation uses one lazily opened CPU session and the local tokenizer. Proof cases include contradictory and insufficient evidence and identify material limitations on arithmetic and temporal conditions. [Plan K measurements and artifacts](../../../.agents/orchestrator/stage1-computational-functionality/VERIFICATION.md)

**encoder.e5** (e5.json) takes enabled, threads and modelDirectory at startup. The directory supplies tokenizer.json and model_quantized.onnx, either directly or under onnx/ for the model. The same quantized encoder serves comparison, ranking, retrieval, representation and focused text work. Retained prepared scores can be computed without model assets when the caller supplied compatible vectors.

## Registration, direct invocation and observation

Register concrete implementations explicitly using their own IDs. Raw rank, raw retrieve and referent choice use families. Built-in chooser can compose observed rank calls; other implementations can use ordinary shared helpers. No new callable infrastructure. All records have JSON-compatible explicit representations under the application design; nested callers use actual Java values. Examples:

| Input contract | Input JSON | Result JSON |
|---|---|---|
| TextPair | {"left":"Firefox","right":"firefox"} | {"measure":"unicode-exact","value":0} |
| TextInput | {"text":"Cafè cafè"} | {"terms":["cafè"]} |
| EncodeTextRequest | {"text":"obrir navegador","role":"QUERY"} | role, values (384 numbers) |
| SelectionRequest | {"query":"firefox","candidates":[{"id":"app-17","text":"Mozilla Firefox","aliases":["Firefox"]}]} | {"items":[{"id":"app-17","score":{"measure":"lexical-relevance-jaccard","value":0.5}}]} or {"selectedId":"app-17"} |
| RetrievalRequest | query, same candidate objects under collection, integer limit | {"hits":[{"id":"app-17","score":{"measure":"lexical-relevance-jaccard","value":0.5}}]} |
| Prepared retrieval | query representation record, collection of {id,representation}, limit | Same hits shape |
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
| Choice | Unique exact alias → original ID; same alias on two IDs → empty; missing name → empty. With test min 0.5/lead 0.2, firefox browser vs Firefox web browser and Notes → first (2/3 vs 0); equal scores or only zero-score item → empty. Check invalid policy rejection, same-ID duplicate aliases, failure propagation. |
| Judge | Literal a.b does not match axb; x a.b y gives [2,5). Whole regex ABC-123 succeeds [0,7); ABC-1234 fails; invalid [ throws; empty regex may match [0,0). False differs from failure. |
| Criterion choice | Include the existing departure-time fixture, but do not design around it. Compare choices among document readiness states (ready / not ready), alternative item descriptions meeting a compatibility condition, and competing alternatives under a relative preference (e.g. lower memory use among eligible configurations). Include no eligible alternative, ambiguous/tied alternatives, missing attributes, duplicate descriptions with different IDs, original ID NONE, empty candidates and duplicate-ID rejection. Permute candidate order and private label assignments. Use English, Spanish and Catalan inputs. Record semantic agreement, unresolved coverage, false selections, actual failures and cost separately from output validity. |
| Evidence judgment | Include paraphrased compatibility or policy statements, status updates, negative statements, numerical conditions stated in prose, uncertain commitments and contradictory material across sentences. Distinguish SUPPORTED, CONTRADICTED and UNDETERMINED, including multilingual material. Empty evidence with a valid claim yields UNDETERMINED. Blank claim or invalid implementation output fails. Compare the literal predicate and each actual semantic method on the same cases; record class confusion, abstention and actual resource costs. |
| Prepared lexical | JSON round trip; identical raw/prepared IDs and scores including punctuation-only text. Reject invalid terms. Edit one source passage, prepare its new token set and replace the corresponding retained row; retrieve again. |
| E5 vectors | English, Spanish, Catalan samples → finite dimension 384 and norm within 1e-4; vector self-dot ~1. Reject query used as passage, wrong dimension, overlength, invalid artifact, zero/NaN vectors. Same-vector raw/prepared scores within 1e-5, ordering stable except numerical near-ties. Save/reload; prepared-only scoring with encoder disabled. |
| Semantic usefulness | Independently label a small multilingual corpus, paraphrases, distractors, similar wording with opposite meaning, absent referents and duplicate names. Query termini de lliurament, relevant fecha límite de entrega, distractor configuración del navegador. Measure ranking position/recall@k versus lexical; test negation to expose relevance vs entailment. Evaluate held-out false selection/coverage separately from threshold tuning. No expected numeric model score asserted. |
| Callable integration | Explicit registrations; direct JSON and nested Java calls, observe nested rank when invoked by a chooser Routine, original ID unchanged, absence and thrown failure distinguishable. Round-trip enums, arrays and Optional. |

Expected deterministic results are derived from specified algorithms, not executed tests. Research verifies documented API/model paths, not installed compatibility or quality. [PR #19 resource measurements](https://github.com/DidacLL/escorIA/blob/b738fce1694b11fe6cc8fb2de9c38585d88ac2e7/.agents/worker/technical-feasibility/resources/REPORT.md) measured ~46 MiB core working set and ~204–205 MiB combined with JavaFX, with considerably larger private bytes; no encoder included. Model download size is not runtime RAM.

The linked Windows proof verified the selected graph hash, offline native loading, graph I/O, tokenization, pooled-vector parity, short multilingual retrieval, overlength handling and one/two-thread inference. Keep E5 optional and require an evaluated policy appropriate to the selected encoder for ranked choice. Check installer notices, working memory with the dashboard and held-out retrieval/abstention quality during implementation.
