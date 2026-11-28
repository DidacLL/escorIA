# Semantic selection — initial Operation design

The linked Java runtime ran the pinned E5 export and tokenizer. Six reference inputs matched the Python tokenizer IDs, and the minimum cosine to the official float export was 0.99484. [Windows proof](../../../.agents/worker/operation-design/windows-proof/REPORT.md) · [Integrated contracts](README.md)

Issue [#41](https://github.com/DidacLL/escorIA/issues/41), Plan [#38](https://github.com/DidacLL/escorIA/pull/38). Implementation design for integration, not implemented functionality. Basis: [initial repertoire](../INITIAL-REPERTOIRE.md), [callable design](../CALLABLES-TECHNICAL.md), [application design](../APPLICATION-TECHNICAL.md), [technology](../TECHNOLOGY.md#11-final-technology-selection--accepted).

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

Public records/interfaces in the callable API; built-ins extend Operation<I,O> and implement the indicated family, if any. Standalone contracts use the existing typed lookup overload. Candidate IDs are opaque caller-assigned strings, unique within a supplied collection; no global identity service. A decimal index can be an ID. Duplicate descriptions/aliases are valid and do not collapse candidate identity. The caller retains the original objects and maps IDs back to them. All fields are non-null, lists/maps contain no nulls, IDs and queries are nonblank, candidate text is nonblank, aliases are nonblank (list may be empty). Immutable collection snapshots and defensive array copies prevent later mutation changing observed values.

- Compare evaluates two items under a particular measure. Score carries the measure's actual identity; it is not confidence, probability or truth. Different measures need not share an interchangeable family.
- Rank estimates relevance to a text query and orders all supplied alternatives. Retrieve returns at most limit references from a supplied collection, not newly generated material. Initial implementations score both using the same relevance objective; rank returns all items, retrieve a bounded selection. Neither promises that a returned item is relevant. Arbitrary sorting criteria (e.g. price) are not text relevance.
- Choose returns an original candidate ID or no resolution. ChooseText takes a referent query (such as an application name or description). Criterion-based choice takes a condition or preference to apply to the supplied alternatives. These inputs have different meanings even when both are written in natural language.
- Rank/retrieve consider candidate text; choice may also exploit aliases. Equal rank/retrieval scores preserve input order, never resolve a choice tie by ordering. Retrieve limit >= 0; limit zero or empty collection returns no hits, rank empty collection returns no items, choice empty collection returns empty.
- Invalid input, duplicate IDs, incompatible representations or invalid configuration cause argument errors. Missing/unavailable resources or failed computation are failures, not no selection or false judgment; propagate informative exceptions through the existing observed call boundary. No automatic fallback across implementations.

## Compare

Each row registers a standalone TextPair → Score Operation. Sharing the record shape does not establish a common functional measure.

| ID | Measure and implementation |
|---|---|
| compare.exact | unicode-exact-v1: String.equals, 1 if equal, otherwise 0. No normalization. |
| compare.edit | normalized-codepoint-edit-v1: Levenshtein insertion/deletion/substitution cost 1, normalized score = 1 - distance/max(code-point lengths); two empty normalized strings score 1. Two DP rows, O(mn) time and O(min(m,n)) working storage. |
| compare.tokens | lexical-set-jaccard-v1: intersection size / union size of distinct normalized tokens; two empty sets score 1, one empty scores 0. |
| compare.e5 | e5-qq-cosine:<profile>: cosine of E5 QUERY/QUERY vectors, symmetric semantic resemblance. Blank or overlength input rejected; optional encoder below. |

Lexical normalization: Unicode NFC, lower-case Locale.ROOT, NFC again, strip boundary whitespace. Tokenization uses maximal sequences of Unicode letters, marks or digits (Java Pattern Unicode categories). Preserve accents; no language-specific stemming, stop list, translation or diacritic removal. Useful for Catalan/Spanish/English lexical matching; unspaced languages and morphology are limitations. Exact and edit comparison can handle punctuation-only or empty inputs. These choices are versioned in the measure/profile, not silently changed by configuration. All lexical techniques use the JDK only. Normalization, distance and dot-product calculations are ordinary Java helpers.

## Represent text

~~~java
record SparseText(String profile, String textSha256, List<String> terms) {}
enum E5Role { QUERY, PASSAGE }
record EncodeTextRequest(String text, E5Role role) {}
record DenseText(String profile, String textSha256, E5Role role, float[] values) {}
~~~

| ID | Input → output | Initial implementation |
|---|---|---|
| represent.lexical | TextInput → SparseText | Sorted distinct tokens, a binary sparse vector with implicit value 1 for every term; profile lexical-set-v1. Empty input yields empty terms. |
| represent.e5 | EncodeTextRequest → DenseText | 384-dimensional finite, L2-normalized float32 vector; encoder/profile/role defined below. Blank or overlength text rejected. |

Standalone contracts: representation spaces are not interchangeable. textSha256 is the SHA-256 hex of the exact source's UTF-8 bytes, not its source identity. Use strict UTF-8 encoding (reject malformed surrogate sequences). Validate hash format and recompute where source text is available. Sparse terms sorted, distinct and valid under the token policy; dense arrays copied on construction/access, 384 finite components and nonzero norm within 1e-4 of unity. Do not equate array reference equality with vector equality.

### Optional shared multilingual encoder

Select multilingual E5-small for the semantic alternatives and representation Operation, not separate models per contribution. The [upstream MIT model card](https://huggingface.co/intfloat/multilingual-e5-small) documents 12 layers, 384 dimensions, multilingual training, query/passage objectives, masked mean pooling and normalization. Catalan, Spanish and English usefulness must be checked on actual examples; language coverage alone is not quality evidence.

Initial proof artifact: [Xenova/multilingual-e5-small revision 761b726](https://huggingface.co/Xenova/multilingual-e5-small/tree/761b726dd34fb83930e26aab4e9ac3899aa1fa78), onnx/model_quantized.onnx and tokenizer.json, config/tokenizer configuration and special tokens from the same revision. The [published artifact](https://huggingface.co/Xenova/multilingual-e5-small/blob/main/onnx/model_quantized.onnx) lists 118 MB and SHA-256 f80102d3f2a1229f387d3c81909990d8945513e347b0eab049f7de3c6f98c193. Verify pinned bytes and conversion provenance/redistribution notices before enabling. The [official export](https://huggingface.co/intfloat/multilingual-e5-small/tree/main/onnx) offers a 470 MB unquantized reference; its listed 118 MB variant targets AVX512-VNNI, not the reference i7-8750H. Prefer the smaller Xenova candidate subject to verification; do not make the larger artifact mandatory.

Use CPU Maven artifact com.microsoft.onnxruntime:onnxruntime (MIT) and ai.djl.huggingface:tokenizers (Apache-2.0 plus native tokenizer dependencies). Initial proof versions 1.22.0 and 0.34.0 respectively; pin verified versions and native binaries after integration/license checks. No Python, GPU, DJL inference engine or hosted API is needed by the installed encoder. Sources: [ORT Java](https://onnxruntime.ai/docs/get-started/with-java.html), [DJL tokenizer](https://docs.djl.ai/master/extensions/tokenizers/index.html), [tokenizer Java API](https://github.com/deepjavalibrary/djl/blob/master/extensions/tokenizers/src/main/java/ai/djl/huggingface/tokenizers/HuggingFaceTokenizer.java).

1. Load matching local tokenizer.json via HuggingFaceTokenizer.newInstance(Path). Prefix the original text with the literal English "query: " or "passage: " according to role, even for non-English text. Add special tokens. Disable truncation or detect overflow; reject >512 encoded tokens including prefix/special tokens, so callers can split text explicitly and retain passage IDs. Do not apply lexical normalization to model input.
2. Open one CPU OrtSession. Inspect graph input/output names, element types and shapes. Expected inputs int64 input_ids, attention_mask and token_type_ids if required; use corresponding Encoding arrays, not invented segment IDs. Expected float last_hidden_state [1, sequence, 384]. Sum only mask=1 vectors, divide by mask count, then L2-normalize. Reject invalid graph/output/zero norm; establish tokenization/pooling parity with upstream reference before enabling. Close tensors/results with try-with-resources and close session/tokenizer on controlled reload or core shutdown.
3. Share one lazily initialized encoder helper among semantic Operations. Process one text at a time initially; serialize model inference to avoid concurrent heavy native work. Explicit intra-op threads (initial 2, editable), inter-op threads 1, sequential execution, disable idle spinning where supported ([ORT threading](https://onnxruntime.ai/docs/performance/tune-performance/threading.html)). Unrelated work can proceed through existing core execution facilities. No inference service or general model manager. Measure native/resident footprint and post-call idle behavior.
4. Dense profile identifies actual model and tokenizer hashes and prefix/pooling/normalization/encoding policy version, e.g. e5-small:<model-sha256>:<tokenizer-sha256>:masked-mean-l2-v1. QUERY/QUERY for symmetric comparisons or example features, QUERY/PASSAGE for asymmetric relevance. Only matching profiles with appropriate roles can be scored together. Changing model, tokenizer, quantization or encoding policy requires re-encoding affected data; do not assume alternate native runtimes are numerically identical.

Owner-editable settings: model directory, explicit enablement, positive thread count; read at startup/reload. Keep verified artifact hashes and upstream licenses/notices. Package matching CPU tokenizer native binary/cache explicitly; DJL can otherwise download native libraries automatically. Verify fully offline operation and supported OS/CPU binaries (Windows x64 first, separately verify other platforms). Missing weights/native library leave encoder-dependent Operations unavailable, not the JDK baseline. Failures after lookup throw; no automatic downloads or algorithm substitution. No need to keep an optional model loaded before use.

## Retrieve and rank

| ID | Family | Calculation |
|---|---|---|
| retrieve.lexical / rank.lexical | RetrieveText / RankText | Token-set Jaccard, empty token set on either side scores 0 for relevance. Measure lexical-relevance-jaccard-v1. |
| retrieve.e5 / rank.e5 | RetrieveText / RankText | Encode query as QUERY, candidates as PASSAGE, normalized dot product in double precision (cosine, [-1,1] up to rounding). Measure e5-qp-cosine:<profile>. |

Scan supplied alternatives; sort descending stably; retrieve returns first min(limit,n) including low/zero scores, not a relevance guarantee. No universal cutoff or mixing of scores. E5 length limit is an explicit implementation limitation/failure, discoverable in its description. Blank candidate/query rejected consistently across raw family members. The lexical score's empty-set handling and E5's asymmetric objective differ from corresponding comparison measures. The E5 model card notes concentration of cosine scores; absolute values are not calibrated confidence.

### Prepared retrieval

~~~java
record PreparedCandidate<V>(String id, V representation) {}
record SparseRetrievalRequest(SparseText query,
    List<PreparedCandidate<SparseText>> collection, int limit) {}
record DenseRetrievalRequest(DenseText query,
    List<PreparedCandidate<DenseText>> collection, int limit) {}
~~~

- retrieve.prepared.lexical: SparseRetrievalRequest → RetrievedResult; validate lexical-set-v1 and matching profiles, use same lexical relevance score as raw lexical retrieval.
- retrieve.prepared.e5: DenseRetrievalRequest → RetrievedResult; validate matching recognized E5 profile, query role QUERY and candidate role PASSAGE, compute the same dot product as raw retrieval for the same vectors. Prepared scoring requires no loaded model/native dependency; earlier results can remain useful offline. Accept matching older profiles with the same supported encoding/metric semantics and label the actual profile, not whichever model is installed.
- Both standalone; their concrete request records avoid erased generic class-token lookup. Validate supplied IDs/shapes/profiles even for zero limit; scan and return the same bounded stable ordering. Relevance computation remains separate from the source-text association.

Caller retains ordinary JSON/JSONL rows containing original ID, source identity (e.g. Path and page number), exact source text hash and representation. Producer chooses passage boundaries/IDs; consumer maps results back to source metadata/text. Compare stored hash to current source text and replace affected rows explicitly when needed. No semantic store, automatic invalidation or index subsystem. Simple lexical and O(n*d) dense scans are sufficient initial methods; bounded heap or index only if repeated-search evidence justifies it. 10,000 dense vectors contain 15,360,000 bytes (~14.65 MiB) of raw floats; Java overhead, JSON, IDs, sorting and model memory are additional. Prepared passages avoid n model evaluations per later query, not query encoding unless it was also retained.

## Choose

The three referent choosers implement ChooseText. Return one original candidate ID or Optional.empty(), never generated text.

- choose.alias: normalize query, candidate text and supplied aliases using lexical normalization, compare complete normalized strings. Exactly one distinct matching candidate resolves; no matches or multiple matching IDs yield empty. Repeated matching aliases of the same ID count once. Aliases are caller-supplied information, not a global learned dictionary.
- choose.ranked.lexical: first apply exact-alias logic; if multiple exact matches, return empty. If none, call rank.lexical and apply an explicit policy: top score >= configured minimum and lead over runner-up >= configured positive margin. With only one candidate, minimum applies and lead is unnecessary. No candidate, tie or policy failure yields empty. Use ordinary observed nested rank call for a chooser Routine.
- choose.ranked.e5: same logic with rank.e5, separately configured minimum/margin tied to its exact profile and score measure. Enable only with verified encoder and explicit policy. No lexical cutoff reused as a semantic cutoff, no hidden fallback.

Editable policy per ranked implementation: expected measure/profile, finite minimum and positive finite lead (lexical minimum in (0,1], E5 minimum in [-1,1], lead no larger than score span). Check returned measure before using numeric thresholds, fail on mismatch. No universal default threshold: alias chooser works unconfigured, ranked alternatives require a supplied policy. Example lexical min 0.5/lead 0.2 is a test fixture, not a calibrated default. Tune against representative cases with absent referents and ambiguities; evaluate false selections and resolved coverage on held-out examples. Exact-match uniqueness and thresholds are heuristics, not correctness certification. A Routine may implement its own composition at the same choice boundary. For a decision such as “choose the train departing before 09:00”, comparing the instruction with the names of trains does not evaluate their departure times. A Routine with structured times can compare them directly and return the ID of the sole eligible train or no selection. For criteria expressed in prose, the following bounded alternative uses the existing text-generation adapter.

~~~java
record CriterionChoiceRequest(String criterion, List<TextCandidate> candidates) {}
~~~

**choose.criterion.qwen** is a standalone CriterionChoiceRequest → ChoiceResult implementation. The criterion is nonblank and states the requested condition or preference. The descriptions supply the evidence for the decision. Apply the existing candidate validation, then return empty immediately for an empty list. Number the remaining candidates in input order as C0, C1, … and keep their original IDs in Java. Send the criterion and the numbered descriptions as data. Request a single label from that finite set plus NONE, meaning that the evidence does not distinguish a single justified choice. The model sees neither the original IDs nor a means to dispatch an action. Map a valid label back to the original ID, including when that ID happens to be “NONE”. Treat malformed or incomplete output as a failed call. The aliases field remains available to referent choosers and is unused by this implementation.

For example, direct input `{"criterion":"Which train departs before 09:00?","candidates":[{"id":"trip-42","text":"11:00 departure","aliases":[]},{"id":"trip-17","text":"08:00 departure","aliases":[]}]}` has intended result `{"selectedId":"trip-17"}`. The reference CPU produced an in-set label on every nonempty fixture. Reversing the same two candidates changed the selected train, and the model also picked candidates on tied and insufficient evidence. A caller can check a structured departure time independently. The finite label set enforces candidate identity, while decision accuracy remains measurable for each implementation.

## Judge evidence against a criterion

~~~java
enum TextCriterionMode { CONTAINS_LITERAL, CONTAINS_REGEX, MATCHES_REGEX }
record TextCriterion(TextCriterionMode mode, String expression,
                     boolean ignoreCase) {}
record JudgeRequest(String evidence, TextCriterion criterion) {}
record TextRange(int startInclusive, int endExclusive) {}
record Judgment(boolean satisfied, Optional<TextRange> match) {}
~~~

judge.text-condition: JudgeRequest → Judgment, standalone JDK Operation. Unlike similarity, evaluate an explicitly specified condition. Pattern.quote for literal containment; Java Pattern for regex; CASE_INSENSITIVE | UNICODE_CASE for ignoreCase, otherwise case sensitive. Use find() for containment, matches() for whole-input condition. No implicit normalization; return first actual match range in original UTF-16 indices, including zero-length match; false with no range when no match. Reject empty literal or invalid regex; valid empty regex and empty evidence are allowed. Owner-authored regex may have pathological runtime; do not claim a timeout from Java Pattern. Use literal mode for untrusted/generated expressions. Numeric threshold checks on known measures are ordinary Java, not extra Operations.

A regex can establish whether a passage contains “Sunday”. Both “runs on Sunday” and “does not run on Sunday” contain that word. Retrieval relevance likewise cannot settle which claim the passage supports. Keep judge.text-condition for its exact, inspectable result. For a claim expressed in prose, evaluate its relationship to the supplied evidence:

~~~java
record EvidenceClaim(String evidence, String claim) {}
enum EvidenceVerdict { SUPPORTED, CONTRADICTED, UNDETERMINED }
~~~

**judge.support.qwen** is a standalone EvidenceClaim → EvidenceVerdict implementation. Require a non-null evidence string and a nonblank declarative claim. Return UNDETERMINED for blank evidence. Otherwise ask the existing adapter for one enum label: SUPPORTED when the material supports the claim, CONTRADICTED when it supports the opposite, and UNDETERMINED when evidence is insufficient or conflicting. The label is the implementation's assessment of that material. Direct input `{"evidence":"Service A does not run on Sunday.","claim":"Service A runs on Sunday."}` has intended JSON output `"CONTRADICTED"`. The observed model returned SUPPORTED on a negated-service fixture. Keep the evidence and claim available to the calling Routine, which can use a domain rule when a structured condition is available. An undetermined verdict can remain unresolved in a subsequent choice.

Both optional Operations reuse the [text transformation adapter](text-transformation.md) with the same pinned model, CPU process, single slot, deadlines and context limits. Serialize input as data, constrain the response to a one-field JSON object with an enumerated label, and validate completion, shape, type and membership before mapping it. Reject an over-budget request in full. Unavailability, inference failure and invalid output follow the existing callable failure path. The [selection fixtures](../../../.agents/worker/operation-design/windows-proof/REPORT.md#criterion-choice-and-evidence-judgment) distinguish validated output shape from agreement with the supplied expected decisions.

## Registration, direct invocation and observation

Register the IDs above explicitly; only raw rank, raw retrieve and choose use families. Built-in chooser can compose observed rank calls; other implementations can use ordinary shared helpers. No new callable infrastructure. All records have JSON-compatible explicit representations under the application design; nested callers use actual Java values. Examples:

| Input contract | Input JSON | Result JSON |
|---|---|---|
| TextPair | {"left":"Firefox","right":"firefox"} | {"measure":"unicode-exact-v1","value":0} |
| TextInput | {"text":"Cafè cafè"} | {"profile":"lexical-set-v1","textSha256":"<64 hex digits>","terms":["cafè"]} |
| EncodeTextRequest | {"text":"obrir navegador","role":"QUERY"} | profile, textSha256, role, values (384 numbers) |
| SelectionRequest | {"query":"firefox","candidates":[{"id":"app-17","text":"Mozilla Firefox","aliases":["Firefox"]}]} | {"items":[{"id":"app-17","score":{"measure":"lexical-relevance-jaccard-v1","value":0.5}}]} or {"selectedId":"app-17"} |
| RetrievalRequest | query, same candidate objects under collection, integer limit | {"hits":[{"id":"app-17","score":{"measure":"lexical-relevance-jaccard-v1","value":0.5}}]} |
| Prepared retrieval | query representation record, collection of {id,representation}, limit | Same hits shape |
| JudgeRequest | {"evidence":"ABC-123","criterion":{"mode":"MATCHES_REGEX","expression":"[A-Z]{3}-[0-9]{3}","ignoreCase":false}} | {"satisfied":true,"match":{"startInclusive":0,"endExclusive":7}} |

Absent Optional selectedId/match → JSON null; aliases may be []; all fields required. Placeholder hash above is illustrative, not valid input. Preserve actual measure/profile, vector values, identities and scores in observation. Existing IPC payload limits apply; Routines can load larger retained collections directly in process. Any partial inspection representation must be labeled as such.

## Representative compositions and integration

- Discover actual application records; map local IDs to their original launch identity and create TextCandidates with descriptions/aliases. choose.alias("firefox", candidates) returns e.g. app-17; use that ID to obtain the original object for launch. An empty result is handled by the Routine. No reconstruction from a display string.
- Earlier, acquire DocumentParts (file/document design proposes SourceRef(Path,pageNumber)), assign passage IDs and retain actual text and source association. Call represent.e5(PASSAGE) for each. Later represent.e5(QUERY) for "termini de lliurament" and pass the retained DenseText records directly to retrieve.prepared.e5; map hit IDs to exact text/source for extraction or opening. The lexical counterpart uses SparseText, not vector coercion. Raw retrieval on the same passages is an experimental control.
- Retrieve excerpts, map the hit ID to its exact text, judge.text-condition for an explicit literal/format, then use satisfied to filter candidates before choice. Rank does not establish the criterion.
- Learning may reuse QUERY-role DenseText for example features or SparseText for lexical features, checking profiles. Matching may use a comparator's declared measure as pair evidence under its own objective. Neither group is required to adopt these records.

Integration: reconcile local candidate IDs with actual file/application/owner-choice contracts; confirm exposed Java API package and naming (TextRange aligns with proposed half-open UTF-16 offsets; SourceRef remains with the producer); agree IPC converters for concrete records, float arrays and Optional. Coordinate shared encoder and native CPU usage only where objectives/roles agree. No universal source representation, score, model resource service or required dependency for other groups.

## Verification

| Check | Concrete fixture / expected behavior |
|---|---|
| Comparison | Firefox/firefox → exact 0, edit 1, tokens 1; cat/cut → edit 2/3; a b/b c → Jaccard 1/3; composed/decomposed accent normalize equally, accents not stripped; two empty strings → edit/tokens 1. |
| Rank/retrieve | Query firefox; a=Mozilla Firefox, b=Firefox, c=Notes, d=Firefox: rank b,d,a,c with 1,1,0.5,0; limit 2 returns b,d. Duplicate descriptions with different IDs remain distinct. A limit above the count returns all candidates. A zero limit returns no hits. With a valid query and an empty collection, rank returns {"items":[]}, raw and prepared retrieval return {"hits":[]}, and either form of choice returns {"selectedId":null}. Reject duplicate IDs even with a zero limit. Reject a null collection, a negative retrieval limit or an invalid query, including an invalid prepared query representation, independently of collection size. |
| Choice | Unique exact alias → original ID; same alias on two IDs → empty; missing name → empty. With test min 0.5/lead 0.2, firefox browser vs Firefox web browser and Notes → first (2/3 vs 0); equal scores or only zero-score item → empty. Check mismatched measure/config rejection, same-ID duplicate aliases, failure propagation. |
| Judge | Literal a.b does not match axb; x a.b y gives [2,5). Whole regex ABC-123 succeeds [0,7); ABC-1234 fails; invalid [ throws; empty regex may match [0,0). False differs from failure. |
| Criterion choice | Run the before-09:00 fixture in both orders, retaining IDs. Check missing evidence, duplicate descriptions with different IDs, an original ID equal to NONE, empty candidates, and duplicate-ID rejection. Exercise invalid labels and length termination as failures. Record model decisions separately from the expected answer. |
| Evidence judgment | Check support under paraphrase, explicit negation, absent evidence, uncertainty and conflicting material. Empty evidence with a valid claim yields UNDETERMINED. Blank claim or malformed model output fails. Compare with the literal predicate on the same negated text. |
| Prepared lexical | JSON round trip; identical raw/prepared IDs and scores including punctuation-only text. Reject profile mismatch/invalid terms. Change source text, detect different hash and replace one row explicitly. |
| E5 vectors | English, Spanish, Catalan samples → finite dimension 384 and norm within 1e-4; vector self-dot ~1. Reject query used as passage, wrong profile/dimension, overlength, invalid artifact, zero/NaN vectors. Same-vector raw/prepared scores within 1e-5, ordering stable except numerical near-ties. Save/reload; prepared-only scoring with encoder disabled. |
| Semantic usefulness | Independently label a small multilingual corpus, paraphrases, distractors, similar wording with opposite meaning, absent referents and duplicate names. Query termini de lliurament, relevant fecha límite de entrega, distractor configuración del navegador. Measure ranking position/recall@k versus lexical; test negation to expose relevance vs entailment. Evaluate held-out false selection/coverage separately from threshold tuning. No expected numeric model score asserted. |
| Callable integration | Explicit registrations; direct JSON and nested Java calls, observe nested rank when invoked by a chooser Routine, original ID unchanged, absence and thrown failure distinguishable. Round-trip enums, arrays and Optional. |

Expected deterministic results are derived from specified algorithms, not executed tests. Research verifies documented API/model paths, not installed compatibility or quality. [PR #19 resource measurements](https://github.com/DidacLL/escorIA/blob/b738fce1694b11fe6cc8fb2de9c38585d88ac2e7/.agents/worker/technical-feasibility/resources/REPORT.md) measured ~46 MiB core working set and ~204–205 MiB combined with JavaFX, with considerably larger private bytes; no encoder included. Model download size is not runtime RAM.

The linked Windows proof verified the selected graph hash, offline native loading, graph I/O, tokenization, pooled-vector parity, short multilingual retrieval, overlength handling and one/two-thread inference. Keep E5 optional and require an evaluated profile-specific policy for ranked choice. Check installer notices, working memory with the dashboard and held-out retrieval/abstention quality during implementation.
