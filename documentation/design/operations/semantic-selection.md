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

Lexical normalization: Unicode NFC, lower-case Locale.ROOT, NFC again, strip boundary whitespace. Tokenization uses maximal sequences of Unicode letters, marks or digits (Java Pattern Unicode categories). Preserve accents; no language-specific stemming, stop list, translation or diacritic removal. Useful for Catalan/Spanish/English lexical matching; unspaced languages and morphology are limitations. Exact and edit comparison can handle punctuation-only or empty inputs. The lexical measures use the normalization and tokenization specified here. All lexical techniques use the JDK only. Normalization, distance and dot-product calculations are ordinary Java helpers.

## Represent text

~~~java
record SparseText(List<String> terms) {}
enum E5Role { QUERY, PASSAGE }
record EncodeTextRequest(String text, E5Role role) {}
record DenseText(E5Role role, float[] values, String encoding) {}
~~~

`represent.lexical` produces sorted distinct normalized tokens as a sparse vector with implicit value one. An empty input can produce an empty vector. Java callers or Routines can retain this representation alongside the source association and supply it to prepared lexical retrieval later. The type identifies the lexical preparation through its token semantics.

A dense representation can independently contribute a reusable encoding. Each producer and consumer needs to agree on the encoding, including the actual weights, tokenizer, role and pooling where applicable. When prepared values are reused after changing resources, the inputs must carry enough information to distinguish incompatible encodings. Equality of length, norm and role alone is insufficient. Verify refusal to score mismatched inputs and parity with scoring the same representations while an encoder is available. The reusable data and its source association belong to the caller. The Stage 1 dense representation carries that identity in its encoding field.

**Dense encoding.** Select the locally configured multilingual E5-small computation for relevance under different wording and languages. It uses a compatible self-contained ONNX graph and its matching tokenizer, selected by the explicit absolute file values `modelPath` and `tokenizerPath` in the existing `encoder.e5` settings. The optional `threads` value supplies a positive intra-operation thread count. Omission uses the runtime default. Open the session on the first encoding and close it with the core. `represent.e5` returns the encoding identity, QUERY or PASSAGE role and normalized vector. `compare.e5` compares QUERY vectors for semantic resemblance. `rank.e5` and `retrieve.e5` compare a QUERY with PASSAGE vectors. These scores indicate relevance or resemblance according to the measure.

Use the E5-small method documented by the model authors: role prefix, matching tokenization and special tokens, attention-masked mean of the token states and L2 normalization. The selected E5-small resource has 384 output dimensions and a context of 512 tokens, including prefixes and special tokens. Report incompatible graph or overlength input explicitly. Keep the original text so a caller can prepare appropriate passages using its source associations. The runtime validates graph input and output types and tensor shapes. The identity records a version of that encoding method and the SHA-256 digests of the self-contained graph and tokenizer. Compatibility is a data property, independent of which resources are currently configured. The tested encoder and native installation details are evidence about specific resources. [Model authors](https://huggingface.co/intfloat/multilingual-e5-small) · [Windows trial](https://github.com/DidacLL/escorIA/blob/4177e6a9ee3dc7c57e3387435792d21028f3e26d/.agents/orchestrator/stage1-computational-functionality/VERIFICATION.md)

`retrieve.prepared.e5` takes the existing DenseRetrievalRequest and scores validated QUERY and PASSAGE encodings without loading a model. Require matching nonempty identities in addition to roles and valid vectors. Retired artifacts lacking an identity require repreparation from their source. Keep their source and stored values intact. Compare prepared scores with scores using the same encoder and verify failure for a different identity even when both vectors have the same valid size and norm. Raw encoding calls become unavailable when the explicitly configured resources or tokenizer are absent. The lexical methods and prepared scoring still work.

## Retrieve and rank

| ID | Family | Calculation |
|---|---|---|
| retrieve.lexical / rank.lexical | RetrieveText / RankText | Token-set Jaccard, empty token set on either side scores 0 for relevance. Measure lexical-relevance-jaccard. |

Scan supplied alternatives; sort descending stably; retrieve returns first min(limit,n) including low/zero scores, not a relevance guarantee. No universal cutoff or mixing of scores. Blank candidates and queries fail validation. Lexical relevance assigns zero to tokenless material. Token-set comparison reports equality for two empty token sets. The relevance score is evidence for later work, and its meaning depends on its measure.

### Prepared retrieval

~~~java
record PreparedCandidate<V>(String id, V representation) {}
record SparseRetrievalRequest(SparseText query,
    List<PreparedCandidate<SparseText>> collection, int limit) {}
record DenseRetrievalRequest(DenseText query,
    List<PreparedCandidate<DenseText>> collection, int limit) {}
~~~

`retrieve.prepared.lexical` takes a SparseRetrievalRequest, validates token sets and original candidate IDs and returns the same scores and stable ordering as raw lexical retrieval with the corresponding text. A caller can retain ordinary rows containing an ID, representation and source information. The caller chooses passage boundaries, maps hits back to the material and can reprepare only the changed passages.

## Choose

Referent choosers implement ChooseText. The result is one original candidate ID or Optional.empty().

- choose.alias: normalize query, candidate text and supplied aliases using lexical normalization, compare complete normalized strings. Exactly one distinct matching candidate resolves; no matches or multiple matching IDs yield empty. Repeated matching aliases of the same ID count once. Aliases are caller-supplied information, not a global learned dictionary.
- choose.ranked.lexical: first apply exact-alias logic; if multiple exact matches, return empty. If none, call rank.lexical and apply an explicit policy: top score >= configured minimum and lead over runner-up >= configured positive margin. With only one candidate, minimum applies and lead is unnecessary. No candidate, tie or policy failure yields empty. Use ordinary observed nested rank call for a chooser Routine.

For the initial ranked lexical choice, the owner supplies a minimum in (0,1] and a lead in (0,1]. A single candidate requires only the minimum. The exact alias Operation is usable without settings. Each choice result is local to the supplied alternatives. An accepted relevance measure and the decision about whether its evidence is enough have separate meanings.

### Choice from known properties and evidence

A Routine can compose acquisition, extraction, judgment and choice. It can filter by known conditions and compare supplied quantities or other values with ordinary Java. Keep the original identity alongside each item and preserve the caller's meaning of equality, missing information and ties. This contributes the ability to make an exact decision on known data without introducing a public callable for each kind of ordering.

When the criterion is expressed in prose, `CriterionChoiceRequest` and `ChoiceResult` preserve the requested condition and the original alternatives. A method for this input must demonstrate how it applies the condition or relative preference and returns a justified original ID or an unresolved outcome. An implementation of this standalone contract applies the supplied condition or preference to the descriptions or facts of the actual alternatives. A known-criterion Routine is useful within its domain and can use this contract when it actually applies the caller's criterion. Referent lookup and lexical preference resolve a different question. A relevance score, an evidence verdict and an exact comparison are independently useful inputs to a decision. Verify the effect of changes in the condition, ambiguity and missing facts. Preserve candidate identity and avoid turning incidental input order into a decision.

The accepted Stage 1 design includes criterion-based choice as a separately callable contribution. The current draft registers referent choosers only. It needs a compatible criterion-choice implementation to cover this contribution. Establish the method against the conditions and preferences it can resolve from supplied material. This does not require unrestricted interpretation or a shared generator.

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

**Evidence judgment** accepts `EvidenceClaim` and returns `EvidenceVerdict`. Require supplied evidence and a nonblank declarative claim. SUPPORTED means the material supports the claim, CONTRADICTED means it supports the opposite, and UNDETERMINED covers missing, inconclusive or conflicting evidence. Blank evidence yields UNDETERMINED. The judgment concerns the supplied material. Known literal, regex, numeric and other exact conditions can be evaluated directly.

**Delivery status:** evaluating a declarative claim against supplied prose is an accepted Stage 1 contribution. The current draft provides `judge.text-condition`, which evaluates literal and regex predicates and returns `Judgment`. It has no implementation of the standalone `EvidenceClaim` → `EvidenceVerdict` contract. Keep both callable meanings. A composition may use known facts, rules, representations or a specialized discriminative computation. The implementation derives support, contradiction or insufficiency from the supplied material. The caller may use the result independently or in a choice. Unavailable resources and failed execution remain visible as such. The [retired NLI and criterion trials](https://github.com/DidacLL/escorIA/blob/4177e6a9ee3dc7c57e3387435792d21028f3e26d/.agents/orchestrator/stage1-computational-functionality/VERIFICATION.md) preserve observed errors, unresolved cases and artifact details.

## Registration, direct invocation and observation

Register concrete implementations explicitly using their own IDs. Raw rank, raw retrieve and referent choice use families. Built-in chooser can compose observed rank calls; other implementations can use ordinary shared helpers. No new callable infrastructure. All records have JSON-compatible explicit representations under the application design; nested callers use actual Java values. Examples:

| Input contract | Input JSON | Result JSON |
|---|---|---|
| TextPair | {"left":"Firefox","right":"firefox"} | {"measure":"unicode-exact","value":0} |
| TextInput | {"text":"Cafè cafè"} | {"terms":["cafè"]} |
| SelectionRequest | {"query":"firefox","candidates":[{"id":"app-17","text":"Mozilla Firefox","aliases":["Firefox"]}]} | {"items":[{"id":"app-17","score":{"measure":"lexical-relevance-jaccard","value":0.5}}]} or {"selectedId":"app-17"} |
| RetrievalRequest | query, same candidate objects under collection, integer limit | {"hits":[{"id":"app-17","score":{"measure":"lexical-relevance-jaccard","value":0.5}}]} |
| Prepared retrieval | query representation record, collection of {id,representation}, limit | Same hits shape |
| JudgeRequest | {"evidence":"ABC-123","criterion":{"mode":"MATCHES_REGEX","expression":"[A-Z]{3}-[0-9]{3}","ignoreCase":false}} | {"satisfied":true,"match":{"startInclusive":0,"endExclusive":7}} |

Absent Optional selectedId/match → JSON null; aliases may be []; all fields required. Log the actual call inputs, outputs, measures, vector values, candidate IDs and scores using the common call observation boundary.

## Representative compositions and integration

- Discover actual application records; map local IDs to their original launch identity and create TextCandidates with descriptions/aliases. choose.alias("firefox", candidates) returns e.g. app-17; use that ID to obtain the original object for launch. An empty result is handled by the Routine. No reconstruction from a display string.
- Prepare lexical terms for source passages and retain the original IDs and associations. On a later query, retrieve from the retained terms and map hits back to their material. Reprepare only the passages whose source text changed.
- Retrieve excerpts, map the hit ID to its exact text, judge.text-condition for an explicit literal/format, then use satisfied to filter candidates before choice. Rank does not establish the criterion.
- Learning and matching can consume the declared measures and representations when they contribute to their separate objectives.

## Verification

| Check | Concrete fixture / expected behavior |
|---|---|
| Comparison | Firefox/firefox → exact 0, edit 1, tokens 1; cat/cut → edit 2/3; a b/b c → Jaccard 1/3; composed/decomposed accent normalize equally, accents not stripped; two empty strings → edit/tokens 1. |
| Rank/retrieve | Query firefox; a=Mozilla Firefox, b=Firefox, c=Notes, d=Firefox: rank b,d,a,c with 1,1,0.5,0; limit 2 returns b,d. Duplicate descriptions with different IDs remain distinct. A limit above the count returns all candidates. A zero limit returns no hits. With a valid query and an empty collection, rank returns {"items":[]}, raw and prepared retrieval return {"hits":[]}, and either form of choice returns {"selectedId":null}. Reject duplicate IDs even with a zero limit. Reject a null collection, a negative retrieval limit or an invalid query, including an invalid prepared query representation, independently of collection size. |
| Choice | Unique exact alias → original ID; same alias on two IDs → empty; missing name → empty. With test min 0.5/lead 0.2, firefox browser vs Firefox web browser and Notes → first (2/3 vs 0); equal scores or only zero-score item → empty. Check invalid policy rejection, same-ID duplicate aliases, failure propagation. |
| Judge | Literal a.b does not match axb; x a.b y gives [2,5). Whole regex ABC-123 succeeds [0,7); ABC-1234 fails; invalid [ throws; empty regex may match [0,0). False differs from failure. |
| Composed choice | Supply original identities with observed data and use a known criterion. Check ties and missing evidence separately from failure, and verify that the returned ID names the same original item after candidate order changes. |
| Dense compatibility | Compare retrieved identities and scores from raw and prepared calls. Load compatible retained vectors without an encoder. Change a configured resource and reject mixing its results with the old prepared vectors. |
| Prose evidence judgment | Call the actual standalone implementation on supplied claim and evidence pairs, directly and within a Routine. Include support, negation, paraphrase, missing context and conflicting information. Vary decisive relationships while sharing wording between cases so literal matches and relevance cannot pass as judgment. Report false decisive verdicts, missed judgments and execution failures separately. |
| Criterion-based choice | Hold descriptions fixed and change the criterion. Check eligibility and preferences within the implementation's supported input domain. Exercise ties, ambiguity and missing evidence separately from failure, and verify that the returned ID names the same original item after an irrelevant order change. |
| Prepared lexical | JSON round trip; identical raw/prepared IDs and scores including punctuation-only text. Reject invalid terms. Edit one source passage, prepare its new token set and replace the corresponding retained row; retrieve again. |
| Semantic usefulness | Independently label a small multilingual corpus, paraphrases, distractors, similar wording with opposite meaning, absent referents and duplicate names. Query termini de lliurament, relevant fecha límite de entrega, distractor configuración del navegador. Measure ranking position/recall@k versus lexical; test negation to expose relevance vs entailment. Evaluate held-out false selection/coverage separately from threshold tuning. No expected numeric model score asserted. |
| Callable integration | Explicit registrations; direct JSON and nested Java calls, observe nested rank when invoked by a chooser Routine, original ID unchanged, absence and thrown failure distinguishable. Round-trip enums, arrays and Optional. |

Expected deterministic results are derived from specified algorithms, not executed tests. Research verifies documented API/model paths, not installed compatibility or quality. [PR #19 resource measurements](https://github.com/DidacLL/escorIA/blob/b738fce1694b11fe6cc8fb2de9c38585d88ac2e7/.agents/worker/technical-feasibility/resources/REPORT.md) measured ~46 MiB core working set and ~204–205 MiB combined with JavaFX, with considerably larger private bytes; no encoder included. Model download size is not runtime RAM.

For a candidate dense implementation, verify producer and consumer compatibility after a restart and resource change. Compare useful relevance on the same collection and report latency and memory for the actual resource in use.
