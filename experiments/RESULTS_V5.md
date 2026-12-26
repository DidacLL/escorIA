# When can structure replace stronger local inference?

[The correspondence study](RESULTS_V4.md) found that a valid assignment constraint can compensate for weaker scores. Here the same research question is tested on two different computations. Directed reachability asks how far dependencies must propagate to prove a fact. Binary inference asks how to combine fallible evidence when no algorithm can always recover the truth. Neither requires an assignment solver. The test is whether exploiting a known law improves the attainable decision at fixed evidence, and whether choosing what to read changes the evidence needed. These are separate hypotheses from whether a specific local model can execute the computation unaided.

[PAC0](../documentation/tex/PAC0/DidacLlorens_TFG_PAC0.tex) motivates measuring substitution. [PAC1](../documentation/tex/PAC1/DidacLlorens_TFG_PAC1.tex) OE2/3 concern decomposition and computational reach, OE6/7 costs and limits. OE4 motivates measuring the marginal return to successive work. Here each budget is a prefix of one task. Neither conversational deferral nor cross-task retention follows from these results.

## Full information

The [fixed protocol](v5/PROTOCOL.md) uses 400 instances per row, balanced by truth. Each algorithm receives the same observations within a row. Intervals are paired 95% case bootstraps stratified by truth. Two-sided exact McNemar tests for correctness and paired sign flips for area share a 12-test Holm adjustment. See [confusion matrices, discordant cases and curves](v5/primary.json).

| Problem | Comparison | Correct, control → full | Gain in points [95% CI] | Adjusted p |
|---|---|---:|---:|---:|
| 8 vertices | depth 3 → full traversal | 388 → 400 | 3.00 [1.50, 4.75] | .00146 |
| 20 vertices | depth 5 → full traversal | 363 → 400 | 9.25 [6.50, 12.00] | <.0001 |
| 9 reports | majority → weighted | 341 → 360 | 4.75 [1.50, 8.00] | .0132 |
| 27 reports | majority → weighted | 389 → 396 | 1.75 [0, 3.50] | .0923 |

**Reachability.** Each vertex has two outgoing edges. Positives require at least 2 or 4 steps respectively. Floyd–Warshall supplies the reference. Breadth-first traversal with a visited set reaches every vertex reachable from A by induction on distance, with linear work in vertices plus edges. It uses no learned decisions. The gain over bounded search is exactly the mass of positives beyond its horizon. Removing the depth limit can increase work. Perfect recovery here is an implementation check of a theorem. The more informative empirical question is the cost of obtaining a witness. A still shallower comparison misses every positive by design and carries no evidential weight.

**Uncertain evidence.** One third of reports have symmetric correctness .8 and the rest .6, independently conditional on a fair hidden bit. If H and L denote the two signed vote margins, posterior log odds are H log 4 + L log 1.5. Both majority and this rule require one pass and two counters suffice. The measured outcome is the hidden bit. A correct computation can still choose the wrong bit. The 27-report sample gave ten wins and three losses against majority, insufficient to reject at .05.

**How much capability?** Under this specified law we can compute the population result without sampling error. Sum the product of two binomial masses over tallies where the rule chooses the truth. Weighted accuracy is 90.267% and 98.597%, versus 86.034% and 96.717% for majority. As a secondary calibration, increase both report reliabilities by the same amount until majority equals the original weighted accuracy. Majority success is strictly increasing here by coupling each report to a uniform draw. Bisection gives **+3.023 and +2.942 percentage points per report type** respectively. This is a task-level equivalence along one declared path through the reliability parameters. It depends on knowing the reliabilities. It cannot be converted into a model size. [Exact calculation](v5/bayes.json) · [Calibration](v5/controls.py)

**Failure boundary.** Copy the first high-quality observation across all high slots. Counting copies as independent reduces expected accuracy to 80% in both sizes. Counting the shared source once yields 81.39% and 86.66%. On the same corrupted inputs this changed 324/400 to 331/400 and 324/400 to 342/400 (exploratory unadjusted p=.230 and .0247). Correcting dependence assumes access to provenance. Identical values alone do not identify a shared source.

## Fixed observation budgets

At each budget the prediction rule is held fixed. One observation buys one indexed outgoing list or one report. A graph search reads the reachable frontier in FIFO order. Sensor acquisition takes higher reliability first, assuming free reliability metadata. Both controls use a uniform random order without replacement. Scores are trapezoidal mean accuracy from zero to full budget, expressed as percentages. Each case contributes one paired area difference. All four adjusted p=.00014 under the sign-exchangeability null.

| Problem | Random | Directed acquisition | Gain in points [95% CI] |
|---|---:|---:|---:|
| 8 vertices | 66.88 | 82.03 | 15.16 [13.53, 16.75] |
| 20 vertices | 62.16 | 73.81 | 11.65 [10.36, 12.93] |
| 9 reports | 77.74 | 84.82 | 7.08 [4.94, 9.25] |
| 27 reports | 90.83 | 95.05 | 4.22 [2.93, 5.51] |

The 27-report population reaches 90% expected accuracy after **5 selected versus 10 random reports**, by hypergeometric mixing over the types observed. At size 9 both need all 9. Earlier gains need not reduce a particular threshold budget. Reliability ordering uses metadata alone, whereas graph exploration adapts to observed edges.

Graph accuracy defaults to No until a path appears, so every negative scores immediately. Mean resolved fractions over budgets instead rise from 21.88% to 47.00% and 14.30% to 36.61%. Positive witnesses take 3.38 versus 5.80 lists and 10.98 versus 15.64 (FIFO versus random). For a negative with r reachable vertices, exploring that set exhausts it in r reads. The expected last of those r lists in a uniform permutation is r(n+1)/(r+1). The observed mean costs are 6.11 versus 7.70 and 15.38 versus 19.65. This certificate definition excludes alternative proofs based on incoming edges. [Certificate data](v5/certificates.json)

Two exploratory controls qualify this comparison. Give both arms A and both its neighbours first, then randomize the remaining control order. The area advantages shrink to 2.69 [1.81, 3.63] and 8.59 [7.31, 9.89] points. Starting at the source explains much of the small-graph gain. Also, predicting Yes whenever B has any incoming edge scores 351/400 and 342/400. This shortcut exploits the conditional generator. [Stronger control](v5/controls.json)

To block the shortcut, 100 matched pairs of 20-vertex graphs hold all in- and out-degrees at two and leave the outgoing lists of A and B unchanged. Swapping the destinations of two edges joins otherwise disjoint halves. Any deterministic classifier using only these fixed features must score exactly 50%. Full traversal gets 200/200 and depth five gets 140/200. FIFO gains 10.03 points [8.23, 11.80] in mean accuracy and saves **6.59 lists [6.22, 6.96]** per certificate (11.50 versus 18.09). These exploratory intervals resample whole pairs. The graph distribution changed as well, so the change in effect size cannot be attributed solely to balancing degrees. [Construction and paired results](v5/degree/summary.json)

## What happens if we simply ask a local 4B model?

Each method sees the same first 40 instances per row, 20 per class. Qwen3-4B Q4_K_M receives all observations, the graph search procedure or the correct relative weight rounded to 3.419, and a request for Yes or No. The rounded weight gives identical decisions for every possible full tally at these sizes. No examples, retries, JSON, or model selection. Core receives typed observations and executes a supplied algorithm. This contrast includes representation and prior engineering. The model was never asked to discover the law.

| Cases | Core correct | One-shot correct | Missing | Binary grammar correct | Core gain over grammar, points [95% CI] |
|---|---:|---:|---:|---:|---:|
| 8 vertices | 40 | 20 | 0 | 20 | 50 [50, 50] |
| 20 vertices | 40 | 20 | 0 | 20 | 50 [50, 50] |
| 9 reports | 35 | 0 | 40 | 20 | 37.5 [27.5, 47.5] |
| 27 reports | 40 | 0 | 40 | 16 | 60 [52.5, 70] |

The primary channel estimates delivery within 16 generated tokens, stopping at a newline. **All 80 sensor requests reached the token limit without an initial answer.** Their zeros are delivery failures. Decision accuracy conditional on a valid response is undefined. All graph replies were Yes. The four primary contrasts each have adjusted p<.0001, with missing answers scored incorrect. The grammar sensitivity comparison is more informative for decision quality. It changed only the output constraint on the same 160 prompts, yielded 160 valid decisions and still produced 156 Yes responses. The four Core comparisons against that channel have separate Holm-adjusted p≤.0015. The graph interval collapses because each stratum has constant outcomes. It conveys no certainty about other tasks or model settings. The Wilson interval for 20/40 is 35.2–64.8%. On the small sensor subset majority actually got 36/40 versus weighted 35/40. [Raw ordinary requests](v5/direct.jsonl) · [Constrained results](v5/forced_summary.json)

The offline llama.cpp server used build 10964 (b29c606e2), embedded Jinja chat template, reasoning disabled, 4096 context, one slot, six CPU threads, greedy decoding and seed 6301. The server rendered the same closed thinking block with and without explicit enable_thinking=false on a neutral probe. No response reported a separate reasoning field or approached the context limit. These checks address template selection and truncation in context. They cannot rule out effects of quantization, wording, decoding, or disabling deliberation. [Runtime and model SHA-256s](v5/llama.json) · [Template probe](v5/extended_server.json)

Three supplementary checks narrow the interpretation.

* On four elementary number-equality questions with two answers of each polarity, both ordinary and constrained decoding returned all four labels correctly. This rules out a channel that can only emit Yes. It does not validate the adequacy of the decoding strategy for reasoning. [Polarity control](v5/polarity.json)
* With 256 tokens and the newline stop removed, all four graph probes began with Yes. Two continued to the limit. All four sensor probes reached the limit without a parsed decision. This eight-case check changes more than one setting and gives no general recovery estimate. [Longer responses](v5/extended.jsonl)
* Giving the same constrained model the four sufficient counts instead of the report list yielded **Yes on all 80 cases**. Accuracy stayed at 20/40 for nine reports and moved from 16 to 20/40 for 27 reports (adjusted p=1 and .25 respectively). Even though four decisions improved, the resulting constant answer gives no evidence that the model applied the supplied weights. The input reduction alone did not recover the computation. [Paired diagnostics](v5/diagnostics.json)

## Measurements and scope

Warmed request milliseconds, shown as median / IQR width / p95 on the same 40 cases per row.

| Problem | Core via MCP | Direct HTTP | Binary grammar HTTP |
|---|---:|---:|---:|
| 8 vertices | 1.67 / 0.51 / 26.76 | 1484 / 222 / 1841 | 1585 / 281 / 2050 |
| 20 vertices | 1.86 / 1.47 / 28.21 | 3347 / 477 / 4068 | 3338 / 530 / 5092 |
| 9 reports | 1.84 / 1.08 / 27.78 | 3102 / 157 / 3496 | 1646 / 396 / 2205 |
| 27 reports | 2.06 / 8.14 / 28.70 | 5174 / 432 / 7132 | 3901 / 759 / 5776 |

Core wall time includes both budget curves and controls, excluding the separate SQLite audit. Model time includes prompt processing and generation with default prompt caching. Ignore internal nanosecond versus HTTP differences in primary.json for speed comparisons. Neither clock includes development or translation from arbitrary natural language. Overlapping host work, unequal services, cache state and separate measurement periods prevent causal speedup estimates.

Windows 10 Pro 19045, i7-8750H, 12 logical processors, about 24 GiB RAM, Temurin 25.0.5.1. Application base 471f0d1ddb33ccf43537d8b5033397e1b541d458. Prebuilt class hashes recorded separately. Two isolated resident Core runs reconciled all 1,890 SQLite UUIDs and payloads, including 80 and 10 excluded warmups. An earlier preflight timed out during shutdown. Its outputs agree apart from timing and are excluded. [Host](v5/host.json) · [Core](v5/environment.json) · [Matched study](v5/degree/verification.json) · [Reproduction and analysis history](v5/REPLICATION.md)

**Transfer verdict.** Across correspondence, reachability and uncertain inference, a specified dependency or reliability law can replace part of the evidence or computation otherwise demanded of a component. The transferable result is conditional. The amount depends on the law, acquisition cost, comparator and desired accuracy. A known solver can take over the entire graph decision. Sensor uncertainty remains even with optimal use of all reports. The experiments assume valid machine-readable inputs, accessible metadata and known task structure. They do not estimate the cost of discovering that structure, accuracy on open-ended requests, or the maximum capability of any checkpoint.
