# Learning and quantitative/structural computation

Issue [#43](https://github.com/DidacLL/escorIA/issues/43), Plan [#38](https://github.com/DidacLL/escorIA/pull/38). Implementation design for integration, not implemented functionality. Basis: [initial repertoire](../INITIAL-REPERTOIRE.md), [callable model](../CALLABLES.md), [callable technical design](../CALLABLES-TECHNICAL.md), [application technical design](../APPLICATION-TECHNICAL.md), [accepted technology](../TECHNOLOGY.md#11-final-technology-selection--accepted). Coordinate with [semantic selection](semantic-selection.md) and [files/documents](files-documents.md).

## 1. Callable boundary

The following declarations are Java 25 API designs (public records/interfaces in separate files; java.util and java.math imports omitted). Each installed implementation extends the existing Operation<I,O> and is registered explicitly by stable ID. A family uses a concrete reifiable interface token; standalone signatures use reifiable request/result record classes. No generic runtime, model registry, solver language or training service.

All record fields are non-null, including Optional values and collections; collection contents are non-null and defensively copied, including nested collections. Identifiers are opaque nonblank strings, compared exactly, scoped to the supplied collection; the caller retains original objects and maps their IDs back to them. Duplicate IDs within an identity collection are invalid. Lists retain order except where an explicit output order is specified. Labels are exact strings, not generated descriptions. Validate both direct-input conversion and the typed call boundary. Invalid domain values or incompatible artifacts fail with informative argument errors; I/O, interruption, unavailable resources and computation failures propagate through the existing observed call boundary. No implicit retries, prompts or substitution.

## 2. Classification from examples

~~~java
record LabeledText(String label, String text) {}
record ClassifyExamplesRequest(String text, List<LabeledText> examples) {}
record Classification(Optional<String> label) {}
interface ClassifyExamples
        extends OperationCall<ClassifyExamplesRequest, Classification> {}

record FitNbRequest(List<LabeledText> examples) {}
record NbLabel(String label, long documentCount, Map<String, Long> termCounts) {}
record NbModel(String profile, List<NbLabel> labels) {}
record ClassifyNbRequest(String text, NbModel model) {}
~~~

The classification target is one of the labels in the supplied examples (or fitted artifact), rather than a candidate description chosen for a criterion. Examples can repeat: their frequency contributes to fitted statistics. Labels must be nonblank; example text must be nonblank. A query may be empty; a query without known lexical evidence gives no resolution. No examples, ambiguity under the implementation's decision policy, or insufficient evidence yields Optional.empty(), not a fabricated new label or an execution failure. A single supported label is a legitimate result where evidence exists. No claim of calibrated confidence or correctness.

| ID | Input → output | Initial implementation |
|---|---|---|
| classify.examples.nearest | ClassifyExamplesRequest → Classification | ClassifyExamples; nearest lexical labeled example, aggregated by label. |
| classify.examples.nb | ClassifyExamplesRequest → Classification | ClassifyExamples; fit multinomial naive Bayes in memory and classify. |
| classify.nb.fit | FitNbRequest → NbModel | Standalone; produce reusable fitted sufficient statistics. |
| classify.nb.fitted | ClassifyNbRequest → Classification | Standalone; classify with supplied fitted statistics, without rereading the examples. |

The two raw-example implementations are interchangeable at the ClassifyExamples boundary: they estimate the same kind of label using the same evidence set, not necessarily the same answer. The fitted input is intentionally a different signature; no artificial universal model class or requirement that all classifiers expose fitting.

### Nearest lexical example

Use the semantic-selection lexical token policy: NFC, lower-case Locale.ROOT, NFC, strip boundary whitespace; maximal runs of Unicode letters, marks or digits. Keep accents. Use ordinary shared Java helper if reconciled in integration. The token policy must be identical for producer and consumer; lexical limitations include morphology, unspaced languages and synonyms.

Compute Jaccard similarity between distinct token sets of query and each example. Empty token set on either side scores zero for classification. Each label's evidence is the maximum score of its examples; multiple identical examples of one label do not create extra votes, and duplicate labels are not candidate collisions. Select the unique highest label if its score is positive and reaches the configured minimum; when there are competitors, the lead must reach the configured margin and be strictly positive. Otherwise return empty. Compare double scores with a fixed 1e-12 tie tolerance (differences within that tolerance are unresolved). Initial editable minimum 0 and margin 0 are conservative only about zero evidence and ties, not about weak positive matches; these are uncalibrated experimental defaults. Minimum and margin are finite in [0,1]. Expose the actual settings in the implementation descriptor/configuration; no score is presented as a probability.

Tokenize the query once; use set membership, scan each example, retain one maximum per label. No model or index needed. Reusing tokenized examples is possible in ordinary Java; avoid a second prepared-neighbor Operation until repeated-use measurements justify it. An encoder-based classifier can later implement the raw family using the semantic worker's compatible QUERY/QUERY vectors; no additional encoder is selected here. The initially selected alternative is the fitted lexical classifier, which tests a different computational method and retains prior work without requiring an encoder.

### Fitted multinomial naive Bayes

Use the same lexical normalization and token boundaries, but retain token occurrences, not only distinct tokens. Set artifact profile to "nb-multinomial-lexical-v1" (includes token policy, empirical class priors and Laplace alpha=1). Fit counts in Java HashMaps: document count per label, occurrence count per term per label. Persist the counts, not a Java-serialized model, opaque third-party object or executable code. Sort labels and term keys for reproducible JSON and scoring. Vocabulary V is the union of terms with positive counts; derive the total document count D and per-class token count T_c with checked long sums. Nonempty examples without tokens still contribute a document count, but not a token count. Empty example list produces an empty model; any query against an empty vocabulary returns no label.

For each query term in V, let f_t be its occurrence count. Score each label c by

    log(D_c / D) + sum_t f_t * (log(N_ct + 1) - log(T_c + |V|))

where absent N_ct is zero. Compute using doubles and log differences, including log(D_c)-log(D) to avoid multiplication underflow; convert checked integer counts to double before adding smoothing terms. Iterate distinct query terms in sorted order. Ignore out-of-vocabulary terms, but require at least one known term before evaluating priors. Return the unique greatest finite score if its lead over the next class exceeds a 1e-9 absolute log-score tie tolerance and meets a configured nonnegative finite minimum log lead (initial 0, uncalibrated); a single class with known evidence has no runner-up requirement. Fail on nonfinite computation rather than return absence. This is a MAP decision with an explicit reject rule, not posterior calibration. The default may accept weak evidence; evaluate false resolutions as well as accuracy.

Fit and classify share ordinary private helpers with classify.examples.nb; the explicit fit and fitted invocations are available for experiments and reuse. Validate supplied models: exact supported profile, unique nonblank labels, positive document counts, canonical nonempty single-token keys, positive integral counts, checked totals, no nulls. Empty labels list is valid; a class can have no token counts. Do not equate example frequency with certainty. Counts can be edited as ordinary data if the owner understands their meaning; changing examples or the token policy requires refitting. No automatic training, invalidation, update or background activity.

Resource cost: fitting O(total tokens) expected map work, storage O(distinct label/term pairs plus labels); inference O(classes × distinct known query terms) after deriving vocabulary/totals from the supplied model. Validate/prepare each supplied artifact once per call, not per term; reuse the prepared maps in a Routine's ordinary helper code if justified. The validation/derivation still scans model counts, but avoids rereading and tokenizing original documents. Do not promise constant-time inference or trained-model memory residency. No Smile, external ML library, weights, Python, GPU or service needed for this specific classifier. Standard add-one multinomial NB and log scoring are documented in [Stanford IR, Naive Bayes text classification](https://nlp.stanford.edu/IR-book/html/htmledition/naive-bayes-text-classification-1.html); the rejection rule and artifact layout are this design's choices.

### Retention and use

Owner examples can be ordinary JSON/JSONL of LabeledText, e.g. {"label":"invoice","text":"invoice amount due"}. Fit in an independent execution and explicitly write the model using files.write-text or ordinary NIO and the application's chosen JSON codec. Later read it, decode to NbModel, validate at invocation, and use Classification.label as a key into the caller's existing label-to-action/destination mapping. Do not interpret a label as a path or command. Example model:

~~~json
{"profile":"nb-multinomial-lexical-v1","labels":[{"label":"invoice","documentCount":1,"termCounts":{"invoice":2}},{"label":"meeting","documentCount":1,"termCounts":{"meeting":2}}]}
~~~

Classify text "invoice" with either raw-example implementation on the corresponding examples, or with this fitted model: label "invoice". Fitted class scores have equal prior and term likelihood 3/4 versus 1/4. Query "unseen" gives no label; query "invoice meeting" ties in this fixture. Actual usefulness on owner data remains to be measured with held-out examples, including novel labels, multilingual wording, unbalanced class frequencies and ambiguous examples. Retain the source examples if editing/refitting is intended; the artifact is insufficient to reconstruct individual documents.

## 3. Estimate quantity, including prepared mean

Select a sample arithmetic mean (estimate of expected level for a comparable population) and a sample median (robust estimate of its central level). Neither predicts a trend or establishes future observations' distribution. Caller selects a meaningful sample with common units and comparable conditions. Empty sample is ordinary absence. No automatic time window, anomaly detector, forecasting or unit conversion.

~~~java
record Observations(List<BigDecimal> values) {}
record Estimate(Optional<BigDecimal> value, long count) {}
record MeanState(long count, BigDecimal sum) {}
record UpdateMeanRequest(MeanState previous, List<BigDecimal> added) {}
~~~

| ID | Input → output | Initial implementation |
|---|---|---|
| estimate.mean | Observations → Estimate | Standalone; sum exact decimal observations; divide by count. |
| estimate.median | Observations → Estimate | Standalone; sort a copy numerically; odd central value or average of the two central values. |
| estimate.mean.update | UpdateMeanRequest → MeanState | Standalone; add a batch to explicitly supplied sufficient statistics. |
| estimate.mean.prepared | MeanState → Estimate | Standalone; derive mean from the supplied state, no raw observations. |

Mean and median answer different statistical questions and do not form a family merely because both return Estimate. Raw/prepared mean use the same arithmetic but different inputs. For count=0 return Estimate(empty,0); empty mean state must have numerical sum zero. Count is nonnegative, cannot overflow (Math.addExact); sum uses exact BigDecimal addition, never a recursively rounded mean. MeanState(0,BigDecimal.ZERO) starts a new accumulation; an empty added batch leaves it unchanged. Final divide uses MathContext.DECIMAL128 (34 significant digits, HALF_EVEN). Median uses BigDecimal.compareTo rather than equals, sorts a copy, and computes even midpoint by exact addition followed by exact division by 2 (terminating decimal); round final value to DECIMAL128 for the same exposed precision as mean. Odd median rounded likewise. Numerical equality in tests is compareTo==0, not scale equality. Negative and zero values are legitimate, not missing.

Bound decimal size explicitly to avoid hostile or accidental huge exponents/allocations: editable maximum precision and absolute scale, both initially 1024, check before arithmetic and serialization (including nested calls); parse plain decimal strings with an appropriate length bound before allocating BigDecimal. Guard derived sums against the same configured bounds; if exceeded, fail rather than round retained state or present a partial update. A count of zero with nonzero sum or negative count is invalid; nonzero-count state is accepted as caller-supplied statistics, not certified against its original observations. No Infinity/NaN or silent parsing to double. These are implementation resource limits, not product units or accuracy claims.

A mean is O(n) decimal additions (arithmetic cost depends on digit count), a median O(n log n) comparisons and O(n) copied references. Prepared mean state is one sum and one count, not the sample or its distribution. Each update adds O(batch size) observations; a later estimate is one division. Quantile sketch, regression, streaming median, EJML and Smile are not necessary for this initial scope. An incremental median cannot in general be derived from count and median alone. Use [Java 25 BigDecimal](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/math/BigDecimal.html) and [MathContext](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/math/MathContext.html) contracts.

Retain e.g. {"count":3,"sum":"30"} plus caller-chosen ordinary metadata (unit, sampling definition and source identity) in an owner-controlled file. Metadata is the producer's data, not a new Operation parameter or global schema. Separate executions read, update with non-duplicated new observations and explicitly write the state; updates are not idempotent and concurrent writers to the same file require ordinary caller coordination. No automatic deduplication, checkpoint or transaction subsystem. A changed sample definition requires a new state/recomputation. Example: file sizes 10, 12, 8 bytes yield sum 30/count 3; later append 20 → 50/4, value 12.5 bytes. A Routine can compare a later file size to that baseline using BigDecimal.subtract; the deviation is not an anomaly judgment.

## 4. Match corresponding items

One-to-one correspondence between two supplied collections. Unmatched items are valid outcomes. Preserve original IDs, never reconstruct an item from text. Initial Operations cover exact unambiguous keys and joint maximization of supplied pair evidence. They have different evidence contracts and therefore no shared family yet.

~~~java
record KeyedItem(String id, String key) {}
record MatchKeysRequest(List<KeyedItem> left, List<KeyedItem> right) {}
record PairEvidence(String leftId, String rightId, int weight) {}
record WeightedMatchRequest(List<String> leftIds, List<String> rightIds,
                            List<PairEvidence> evidence) {}
record MatchedPair(String leftId, String rightId) {}
record Correspondences(List<MatchedPair> pairs, List<String> unmatchedLeft,
                       List<String> unmatchedRight) {}
record WeightedMatch(Correspondences matches, long totalWeight) {}
~~~

| ID | Input → output | Initial implementation |
|---|---|---|
| match.keys | MatchKeysRequest → Correspondences | Standalone; group exact keys in each collection; pair keys that occur exactly once on both sides. |
| match.weighted | WeightedMatchRequest → WeightedMatch | Standalone; maximum-total-weight bipartite matching over explicitly supplied eligible edges. |

Exact keys must be nonblank; use exact String equality, no normalization or fuzzy equality. Callers may normalize explicitly. Repeated keys on either side remain unmatched on both sides for that key, not arbitrary occurrence pairing. Group by key in maps, iterate left input order. Expected O(n+m) map work. Empty collection yields empty pairs and all members of the other side unmatched.

Weighted match: unique IDs per side, same string may appear on both sides; each evidence edge names one known left and one known right ID, no duplicate edge, integer weight 1..1,000,000. Missing edge means ineligible; there is no zero/negative edge or implicit complete graph. Score units are a caller-selected common scale across all supplied edges. Weights express additive relative pairing preference, not probabilities or calibrated semantic scores. Maximize sum of selected edge weights subject to each endpoint occurring at most once. Neither maximum cardinality nor individual highest-score selection is the objective. Distinct optimal assignments may exist; any optimum satisfies the contract, no promise of unique semantic identity. Empty graph returns no pairs, totalWeight=0. Sort returned pairs by left input order and unmatched IDs by respective input order. Recompute the checked integer sum from the original edges, and validate uniqueness and membership before returning; do not rely on a floating total as evidence of optimality.

Select org.jgrapht:jgrapht-core:1.5.3 (candidate version for integration) [MaximumWeightBipartiteMatching](https://jgrapht.org/javadoc-1.5.3/org.jgrapht.core/org/jgrapht/alg/matching/MaximumWeightBipartiteMatching.html) rather than implementing a second assignment algorithm. Construct a SimpleWeightedGraph<InternalVertex,DefaultWeightedEdge> with disjoint tagged left/right vertices (internal record of side and ID), add all vertices including isolated ones, and add exactly the supplied positive-weight edges. Integer weights within the above range convert exactly to double at the graph API. Call new MaximumWeightBipartiteMatching<>(graph,leftPartition,rightPartition).getMatching().getEdges(), map endpoints back through tags and original evidence; handle empty sides/edge set before calling. The documented implementation uses exact arithmetic with O(v(e+v log v)) running time. It handles partial matching directly, unlike a minimum-cost perfect matching reduction requiring dummy vertices. [Project distribution/licensing](https://jgrapht.org/) and [Maven release metadata](https://central.sonatype.com/artifact/org.jgrapht/jgrapht/1.5.3): EPL-2.0 or LGPL-2.1-or-later; Java library, package its resolved runtime transitive dependencies and corresponding notices under a compatible distribution choice verified at integration. No native binary or external solver. Exact version resolution, packaging, behavior and CPU/memory cost are not tested here.

Graph object memory scales with supplied vertices/edges plus algorithm state; default editable limits 512 total vertices and 16,384 edges before graph construction, not measured throughput guarantees. Reject over-limit graph as a resource/argument failure, never return an alleged optimum from a greedy truncation. No hard wall-time guarantee from the library API; no promise of mid-algorithm cancellation. This is a bounded-input initial implementation; if measurements require a lower budget or an interruptible implementation, change that implementation/configuration on evidence. Keys operation can handle larger collections within ordinary input limits.

Composition with semantic comparison: a Routine maps e.g. current file IDs and prior retained file IDs to TextPair of selected descriptions; compare.tokens returns Score(measure,value). Check measure is lexical-set-jaccard-v1 and finite value in [0,1]; apply a caller-chosen eligibility threshold, e.g. 0.4 for an experiment, then quantize to integer weight via Math.round(value*1_000_000) (omit zero). Use the same scoring rule for all edges. Compare with exact-key matching for known stable names; use actual Path/source associations from the caller's map for later work. Do not assign arbitrary meaning to incomparable Score.measure values or treat matching as proof of same physical file. Threshold, quantization and pair generation are ordinary Routine logic; sparse evidence avoids requiring all pairs.

Conflicting fixture: left A,B; right X,Y; A-X=9, A-Y=8, B-X=8, B-Y omitted. Greedy highest first yields total 9 with B and Y unmatched; joint optimum A-Y and B-X yields 16. For A-X=100, A-Y=1, B-X=1, optimum has only A-X, illustrating that total weight is not maximum cardinality. A duplicate-key fixture with two left items for key "k" and one right "k" must return all three unmatched for match.keys.

## 5. Construct a feasible allocation

Allocate all supplied indivisible items to eligible destinations subject to one shared scalar capacity per destination. Demands and capacities are exact integers in a common caller-defined unit. No objective to minimize costs, balance loads, maximize fulfilled items or solve arbitrary constraints. A successful result is a complete feasible witness, not a preference ranking. A caller needing multiple resource dimensions or fractional assignment has a different contract.

~~~java
record AllocationItem(String id, long demand, List<String> eligibleDestinations) {}
record AllocationDestination(String id, long capacity) {}
record AllocationRequest(List<AllocationItem> items,
                         List<AllocationDestination> destinations,
                         long maxNodes, long maxMillis) {}
record Placement(String itemId, String destinationId) {}
enum AllocationStatus { FEASIBLE, INFEASIBLE, NODE_LIMIT, TIME_LIMIT }
record AllocationResult(AllocationStatus status, List<Placement> placements,
                        long visitedNodes) {}
~~~

Register allocate.feasible.search as standalone Operation<AllocationRequest,AllocationResult>. Demands strictly positive, capacities nonnegative, unique IDs per side, eligible IDs known and nonduplicated within each item; empty eligibility is valid evidence of infeasibility. Empty items are feasible with an empty witness, including no destinations. Positive budgets required. Unknown IDs, negative capacity, malformed data or resource failure throw; infeasibility is not exception. NODE_LIMIT/TIME_LIMIT mean search stopped without a witness and without a proof of infeasibility, never an approximate infeasible result. Non-FEASIBLE outcomes carry empty placements. Return feasible placements in original item order. The caller owns any later file moves or other effects; this Operation applies none.

Initial direct Java depth-first backtracking, using an explicit stack and a remaining-capacity array, per-item eligible index list and current placement array:

1. Validate inputs and translate destination IDs to local indices. Fix search item order by ascending eligible count, descending demand, then original order. Consider eligible destinations in original destination order. This deterministic heuristic is not a completeness restriction.
2. Start a monotonic elapsed timer before search; each entered partial assignment (including root and complete leaf) consumes one node. Before entering another node check node budget and elapsed limit; also check elapsed time and thread interruption during long candidate/pruning loops. A witness/proof already completed within the permitted search is returned, not overwritten by a later budget check. TIME_LIMIT takes precedence if both limits are observed before entering a node. Timer is cooperative, not a guaranteed wall-clock deadline; validation/serialization and a Java scheduling pause may add latency. Thread interruption is an execution failure, not infeasibility or a budget outcome.
3. At a node with all items placed, return the witness. Otherwise safely prune if any remaining item has no eligible destination with sufficient remaining capacity, or total remaining demand exceeds total remaining capacity. For totals use BigInteger or an overflow-safe comparison; never sum unchecked longs. Both are necessary conditions only, not a proof of feasibility when they pass.
4. For the next item enumerate every currently eligible destination with sufficient capacity. Subtract demand, record placement, descend, then undo on backtrack (restore the exact previous capacity). No branch is omitted for an unproven heuristic. If all choices have failed or been soundly pruned and there is no unvisited branch, return INFEASIBLE. If a budget interrupts exploration, return the corresponding limit immediately, propagating it rather than treating it as a failed branch. No partial assignment escapes.
5. Before returning FEASIBLE independently check every item occurs exactly once, assigned destination is eligible, and each destination's total demand is within its original capacity (checked subtraction or BigInteger). A failed internal witness check is an implementation failure.

Completeness for an exhausted search follows from enumerating every possible eligible destination for each unpruned partial assignment; each pruning condition excludes only assignments that cannot be extended. Worst-case search exponential in item count; bounded nodes and time prevent an unbounded attempt but not a worst-case latency guarantee. Working state scales with items, destinations and eligibility edges, not the number of visited nodes. Default editable input ceilings: 256 items, 128 destinations and 32,768 eligibility edges; default direct-call budget suggestion 100,000 nodes/1,000 ms (explicit fields in request); configured upper ceilings initially 1,000,000 nodes and 10,000 ms. Reject over-ceiling request before search; owner can edit ceilings on reload. These are provisional cost controls, not measured capacity or performance requirements. No resource manager, global job scheduler or persistent search continuation. Choco is an alternative if measured cases justify propagation/dependency cost; its [search status](https://choco-solver.org/docs/solving/solving/) and [limits](https://choco-solver.org/docs/solving/limits/) explicitly distinguish unsolved limited search from proven infeasibility. Do not add a generic constraint solver or its DSL for this scalar problem now.

Example: destinations X=5,Y=4, items a=4,b=3,c=2, all eligible for both. The first placement a→X cannot extend to completion; backtracking discovers a→Y,b→X,c→X. A fixed greedy first-fit may fail even though a solution exists. X=4,Y=4 with demands 3,3,2 all eligible has total demand equal to capacity and no individual oversize, but no packing; exhaustive search must prove infeasible. A one-node budget for the first fixture yields NODE_LIMIT, not INFEASIBLE. Example real data compatibility: from files.discover collect known regular-file sizeBytes; exclude unknown sizes explicitly, choose byte-capacity budgets for existing destinations from computer.system.observe or owner configuration, filter eligibility by intended destination rules, assign caller IDs mapped to original Path values. Handle zero-byte files separately in ordinary Java or choose a positive demand unit (e.g. minimum allocation unit) and document it. Available disk bytes are observations, not reservations; do not promise a later move succeeds. Use a feasible witness to decide subsequent calls and recheck actual file conditions as needed. Limit/failure results do not authorize any move.

## 6. Direct invocation and configuration

All registered contracts are reifiable record classes or ClassifyExamples.class, compatible with the existing lookup design. Expose actual inputs and outputs via operation descriptors and arguments.input conversion; nested callers pass Java values. Use record field names, JSON arrays for lists, objects for maps with String keys, exact integer numbers for counts/weights/demands/budgets (lossless parse to long/int, no double intermediary), enums as names, Optional.empty as null. BigDecimal values use explicit plain decimal strings to preserve decimal precision through IPC and retained JSON; this is a contract-specific conversion, not a universal numeric representation. For classification and matching results the returned label/ID is the exact input label/ID. Required fields must be present; no arbitrary class instantiation. Existing IPC payload checks apply. Direct sample JSON (outer request envelope omitted):

| Operation | Input | Result |
|---|---|---|
| classify.examples.nearest / nb | {"text":"invoice","examples":[{"label":"invoice","text":"invoice invoice"},{"label":"meeting","text":"meeting meeting"}]} | {"label":"invoice"} |
| classify.nb.fit | {"examples":[{"label":"invoice","text":"invoice invoice"}]} | {"profile":"nb-multinomial-lexical-v1","labels":[{"label":"invoice","documentCount":1,"termCounts":{"invoice":2}}]} |
| classify.nb.fitted | {"text":"invoice","model":{"profile":"nb-multinomial-lexical-v1","labels":[{"label":"invoice","documentCount":1,"termCounts":{"invoice":2}}]}} | {"label":"invoice"} |
| estimate.mean / median | {"values":["10","12","8"]} | {"value":"10","count":3} |
| estimate.mean.update | {"previous":{"count":3,"sum":"30"},"added":["20"]} | {"count":4,"sum":"50"} |
| estimate.mean.prepared | {"count":4,"sum":"50"} | {"value":"12.5","count":4} |
| match.keys | {"left":[{"id":"a","key":"k"}],"right":[{"id":"x","key":"k"}]} | {"pairs":[{"leftId":"a","rightId":"x"}],"unmatchedLeft":[],"unmatchedRight":[]} |
| match.weighted | {"leftIds":["A","B"],"rightIds":["X","Y"],"evidence":[{"leftId":"A","rightId":"X","weight":9},{"leftId":"A","rightId":"Y","weight":8},{"leftId":"B","rightId":"X","weight":8}]} | {"matches":{"pairs":[{"leftId":"A","rightId":"Y"},{"leftId":"B","rightId":"X"}],"unmatchedLeft":[],"unmatchedRight":[]},"totalWeight":16} |
| allocate.feasible.search | {"items":[{"id":"a","demand":2,"eligibleDestinations":["x"]}],"destinations":[{"id":"x","capacity":2}],"maxNodes":10,"maxMillis":1000} | {"status":"FEASIBLE","placements":[{"itemId":"a","destinationId":"x"}],"visitedNodes":2} (assuming budget not elapsed) |

Use ordinary owner-editable per-implementation settings in the existing application-data directory (JSON or existing settings codec), read/validate at startup/reload; no configuration framework. Classifier thresholds are algorithm-specific, decimal and graph limits and allocation ceilings are resource controls. Classifier settings invalid or dependency absent leaves corresponding implementation unavailable or throws on invocation as appropriate to the existing callable design; do not silently substitute. Apart from JGraphT, everything uses java.base and the application's existing JSON support. CPU-only, platform-independent Java algorithms, no model weights, OS-specific API, native runtime or persistent worker thread. Verify Java 25 packaged Windows first; other platforms are not verified merely by this choice. Classifier sample/model sizes and observation payloads remain bounded by available resources; avoid preloading all retained artifacts. Process sequentially on the calling CPU task, using ordinary existing execution facilities.

Observe actual input/result values including the fitted profile/counts, state and pair IDs, allocation status/visited count, and elapsed time under the existing call observer. For large model/example/graph payloads use the existing honestly labelled partial observation path if transport limits require it; do not silently truncate the Java input/result, pretend a partial model is reusable, or introduce object handles. All Operations here are pure with respect to external state; explicit file retention in a Routine is separate observed functionality. Reopening stored artifacts does not create cross-execution call links.

## 7. Representative Routine compositions

Illustrative bodies using the proposed typed contracts; local variables such as examples, newText, oldState and source maps come from the Routine's declared input or explicitly read retained files, not a runtime memory service.

~~~java
// Earlier work: fit and return a reusable model to explicitly save.
var model = operations().require("classify.nb.fit",
        FitNbRequest.class, NbModel.class).call(new FitNbRequest(examples));
return model;

// Later call after reading/parsing that saved artifact:
var inferred = operations().require("classify.nb.fitted",
        ClassifyNbRequest.class, Classification.class)
        .call(new ClassifyNbRequest(newText, model));
return inferred.label(); // caller maps to existing label; no inferred action
~~~

If a Routine exposing this Optional dynamically is registered, use a reifiable result record (e.g. return inferred) or the accepted full generic-type metadata approach. To compare raw approaches use operations().require("classify.examples.nearest",ClassifyExamples.class).call(request) and the same request with classify.examples.nb; both return Classification. No unchecked generic class token.

~~~java
var state = operations().require("estimate.mean.update",
        UpdateMeanRequest.class, MeanState.class)
        .call(new UpdateMeanRequest(oldState, newValues));
// explicitly retain state if desired using ordinary JSON and file access
var baseline = operations().require("estimate.mean.prepared",
        MeanState.class, Estimate.class).call(state);
return baseline;
~~~

For matching/retention, a Routine reads actual retained TextParts and current parts, associates distinct local IDs to each Path/page and exact text, computes eligible PairEvidence using compare.tokens (TextPair → Score), calls match.weighted with those IDs/edges and maps returned pairs back to the original records. A later Routine can reuse old descriptions only where independently justified; a semantic match alone is not proof of unchanged text. For allocation, use real file and destination observations as described above; inspect AllocationStatus before considering any effect. No shared item superclass needed; IDs and mapping are normal Java values.

## 8. Verification

The following are planned tests, not executed results. Small numerical/algorithmic expected outcomes are derived from the contracts above. Public documentation supports the chosen APIs and algorithm properties, not installed behavior or quality. PR [#19 resource proof](https://github.com/DidacLL/escorIA/blob/b738fce1694b11fe6cc8fb2de9c38585d88ac2e7/.agents/worker/technical-feasibility/resources/REPORT.md) measured isolated idle core ~46 MiB working set and core+JavaFX ~204–205 MiB summed working sets on Windows reference hardware; no computation here was measured by that proof.

| Area | Concrete checks |
|---|---|
| Nearest classification | Exact invoice/meeting fixture; empty examples, empty/tokenless query, unknown terms and same maximum across labels return empty; duplicate examples within one label don't create tie; labels with same text remain distinct; Unicode NFC and Locale.ROOT case tests, accents retained; verify editable minimum/lead boundary and no hidden fallback. |
| NB | Hand-check counts and log-score fixture above, repeated tokens, class imbalance, single class, empty vocabulary, no known terms, ties; compare batch-fit+classify vs raw NB on same examples/settings. Fit, serialize, reload in separate JVM and infer same results. Reject unsupported profile, duplicate label, zero/negative counts, malformed terms, overflow. Held-out real labels with unseen/ambiguous data: report correct/wrong/resolved/abstained counts, not training accuracy or calibrated confidence. Measure repeated fit+infer vs artifact read+validate+infer; report artifact bytes, cold/warm times and peak memory. |
| Mean/median | Empty absent; [1,2] yields 1.5 for both, [1,2,100] mean rounds 103/3 and median 2; negative/zero and duplicate values; [0.1,0.2] mean 0.15; nonterminating divide; different scales; batch partition/update order equals one exact sum; round only output. Test zero-state invalid sum, count overflow, decimal limits, explicit JSON round trip and restart, no automatic double coercion. |
| Match keys | Exact/Unicode keys, repeated ambiguous key, distinct IDs with same text, empty sides, unmatched output order, duplicate ID rejection. |
| Match weighted | Two conflicting fixtures above; isolated vertices, rectangular partitions, repeated IDs across sides, all absent edges, multiple equal optima; reject duplicate edge, unknown ID, nonpositive/out-of-range weight and size ceiling. For small random graphs (e.g. up to 5 vertices each side), independently enumerate all legal partial matchings and compare optimum integer total; validate witness and unmatched lists, not a particular equal-optimum permutation. Measure sparse and dense inputs under configured limits and compare greedy on conflicting evidence. |
| Allocation | Greedy counterexample, impossible packing despite sufficient total, impossible eligibility, empty inputs, zero capacity, exactly full bins, long bounds/overflow-safe totals, duplicates/invalid IDs. NODE_LIMIT fixture; controlled monotonic clock seam or slow search verifies TIME_LIMIT without flaky sleep assertions. Test budgets at final witness/exhaustion, backtracking restore, interruption propagates. Compare exhaustive small instances against independent brute-force assignment oracle; any FEASIBLE witness independently validates, INFEASIBLE only when oracle finds none; budget results never imply infeasible. Report search nodes, latency and resource usage across increasing constrained cases. |
| Integration | Resolve each ID by typed lookup; raw classifier via concrete family; invoke each from JSON and nested Routine, inspect actual outcomes/failures/timings; save/reopen data independently and test malformed retained input; ensure unrelated work progresses under CPU load. Build Maven and packaged Java 25 runtime with resolved JGraphT dependencies/licenses; offline CPU-only on Windows, no model or external executable. Measure representative computation and large observation overhead separately from PR #19 idle fixtures. |

No new pre-implementation executable proof is necessary to choose the JDK arithmetic/counting/search methods: their semantics are explicit and small-instance oracle tests can be run with implementation. JGraphT integration is the only third-party API/dependency choice here; a bounded Java 25 shell verification on Windows x64 (or a portable JVM check followed by packaged Windows verification) should resolve the pinned Maven artifact, compile the tagged-vertex adapter, run the two matching fixtures and small exhaustive oracle, and inspect dependency tree/licenses and actual resource costs. Treat any API/version incompatibility or unacceptable memory/time as evidence to adjust this specific matching implementation, not to reopen the application architecture. No shell execution, performance benchmark, package build or Java compilation is claimed here.

## 9. Integration decisions

- Use semantic-selection lexical normalization/token boundaries unchanged; counts and token sets are distinct representations. Reconcile helper visibility and names, not a universal text representation. No encoder-specific model dependency added; future compatible encoder classification can reuse that group's profile and role checks.
- Align caller-scoped IDs with semantic selection and explicit Path/page mappings with files/documents; pair evidence is quantized caller policy, not a global Score conversion or source identity. Classification labels are distinct from selection candidate IDs.
- Confirm record/Optional/BigDecimal/long JSON conversion and observation support in the existing registration mechanism; decimal strings are explicit for these contracts only. Retained artifacts are ordinary caller-owned JSON and require no shared storage schema. Shared Java types should be reconciled in the existing callable API; all other records are group-specific.
- Integrate JGraphT candidate version and transitive dependencies once, with license notices and bounded adapter verification. All other selected implementations use the JDK. Initial thresholds, limits, numerical precision, exact-key ambiguity semantics, matching objective and scalar indivisible allocation are scoped design choices for engineer acceptance; they establish no new requirement on other groups.
