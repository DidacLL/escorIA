# Capability under bounded evidence and computation

Before reading any v4 scores, fix these comparisons. The unit is a reconstruction problem. PAC0 asks how far structuring the computation compensates for bounded components. PAC1 OE2/3/6/7 concern specialization, composition, resource use and failure boundaries. OE4 motivates allocating more work to unresolved links. The estimands here are the required fidelity of local evidence, problem size and number of query representations needed to recover an externally known correspondence. No parameter-count equivalence is assumed.

## A. Controlled score channel

Use independent planted permutations, varying problem size and separation between true and false edge scores. Estimate the recovery frontier of the row-local choice, feasible greedy assignment and maximum-weight matching on the same scores. A separate frozen protocol specifies the channel and inference. The generator is a computational probe. Its separation parameter is not a measured property of any checkpoint.

## B. Correspondence recovery from natural fragments

Use the repository's entire AG News slice in file order. Retain every text of at least 23 whitespace words. Hide words 11–13. Each left record contains the first four or first ten words. Each right record contains words 14 onward. Truth is original record identity. The information available to the solvers excludes identifiers, labels and positions in the source file. Sorting each class alphabetically by class name, shuffle within each class using Python Random(85473) and partition into disjoint blocks of eight, dropping incomplete tails before any score inspection. Shuffle right records independently using the same stream. Report exact denominators and excluded IDs. Multiple plausible matches and shared news events remain a real source of error.

H1. With four-word query evidence held fixed, joint optimization improves mean fraction of identities recovered over greedy one-to-one assignment. Independent nearest neighbor is a second, unconstrained reference. Repeat with ten words. A no-model Jaccard score matrix supplies a deterministic baseline. For each block center each score row and divide by population standard deviation (constant row becomes zero), quantize to 0.0001 and translate by a constant to positive weights. This prevents a change of units between channels. Evaluate all three algorithms on the same transformed inputs. Report perfect blocks, correct identities and paired wins/losses. The primary metric is identity accuracy even when the optimum-weight assignment is semantically wrong.

H2. With ten words available and fixed candidate encodings, a joint solver given four neural query encodings per block can retain full-budget greedy accuracy within five percentage points. Require the paired lower 95% bound to exceed −0.05. Also compare against full-budget joint matching. The margin is an explicit engineering tolerance for this experiment, with raw differences available for other tolerances. The initial solution uses only lexical scores. At each step replace one lexical row by a ten-word neural row and recompute the full assignment. Target the unqueried row with the smallest assigned-score advantage over its best alternative under the current joint solution, ties by row position. Compare with seeded random ordering (Random(91764)) at equal budgets 0 through 8. H3. Targeting improves the area under identity accuracy versus query count (trapezoid, normalized to 0–1) over random order. Record gains, regressions and changes to other rows at every step. Counterfactual replay meters access to precomputed scores. It does not measure live inference savings. Validate the four-query treatment separately with actual restricted encoder inputs before claiming physical query savings.

H4. A wrong structural assumption can reverse the benefit. Replace the last two short queries by copies of the first two, with their corresponding true labels. The right set stays fixed. Independent choices can now reuse targets. A bijection can recover at most six of eight identities. Report this deliberate violation separately.

For the natural study bootstrap whole paired blocks 10,000 times and test two-sided sign flips of block differences with 49,999 seeded Monte Carlo draws and a plus-one correction. Use Holm adjustment across H1, H3 and H4, and report H2 against the predeclared margin. Report percentiles and dispersion of warmed solution times. All secondary comparisons are exploratory. Dependence between related news stories may survive blocking. This is a fixed slice from one source. No fitting, score-driven exclusions, repeated test splits or prompt selection.

## Execution record and reproduction

The natural experiment implemented live restricted acquisition directly. The independent all-record score run was used for reconciliation, with no precomputed score input to Recover. The same 8 passage vectors were reused within each block. Each trajectory requested a single query representation per step and published the four-query result before requesting the fifth representation. Five complete warmup blocks precede measurement in the same resident model session. Target precedes random in each block. Compare accuracy at equal query counts, with timings treated as descriptive.

Reproduce in a fresh dedicated experiment checkout with the v3 prerequisites and the encoder files listed in encoded/provenance.json. Use an empty results location by preserving the original archived directories separately in that reproduction checkout. The following commands assume the archived output directories encoded, controlled and natural are absent. The offline commands can also be run directly on archived data. Run one private Core at a time.

~~~powershell
py -3.13 -B experiments/v4/encode.py
py -3.13 -B experiments/v4/run_frontier.py controlled
py -3.13 -B experiments/v4/natural.py natural
py -3.13 -B experiments/v4/report_stats.py
py -3.13 -B experiments/v4/theory.py
py -3.13 -B experiments/v4/subsets.py
py -3.13 -B experiments/v4/verify.py
~~~

The natural block IDs index the items in encoded/data.json. The original source is experiments/datasets/ag_news_320.json, a fixed AG News test slice assembled by fetch_benchmarks.py. The acquisition ledger preserves child UUIDs, timestamps, operation classes and SHA-256 of serialized values. The parent records standardized matrices, successive predictions, elapsed nanoseconds and links to the score and query Runs. Raw vectors and unstandardized scores are preserved in encoded/sqlite_runs.jsonl. Controlled instances regenerate from frontier.py and the recorded seeds. The controlled design was specified locally before running, without external preregistration.

Analysis chronology matters. The first H2 calculation used the lower endpoint of the two-sided interval. The final analyzer also computes a one-sided 95% bound. Both are retained in the summary and lead to the same decision. The decision-theoretic inversion, posterior comparison and exhaustive uniform-subset sensitivity analysis are secondary analyses added after observation. All numeric equivalences refer to the specified score distribution.
