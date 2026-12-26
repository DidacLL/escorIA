# Controlled matching capability frontier

The task is recovery of a hidden bijective correspondence from a complete noisy matrix of edge scores. A local component that produces pairwise scores can have substantial error while the surrounding application knows that each item has exactly one counterpart. The study tests what the application can recover by using that structural knowledge.

The experiment compares independent row maxima (ordinary Java), greedy one-to-one assignment (`GreedyWeightedMatch`) and maximum-total-score assignment (`WeightedMatch`). It is a synthetic sensitivity study. Score noise is a controlled capability proxy, with no measured relation to the parameter count or empirical quality of a particular model.

## Design

For each size 4, 8, 16 and 32, generate 60 independently seeded, uniformly shuffled hidden permutations. For each permutation generate a score matrix at each of four preregistered signal separations. Independent standard-normal perturbations enter every edge, including the correct edges. The gold permutation is reused across settings but noise draws are independent.

| Setting | Standardized separation |
|---|---:|
| blind | 0 |
| delta2 | 2 |
| delta3_5 | 3.5 |
| no_noise | Deterministic true edge 1, every other edge 0 |

For a finite separation, raw score is separation times the true-edge indicator plus independent standard-normal noise. Integer quantization uses round(10,000 × score), followed by an equal additive integer offset so the minimum weight is exactly 1. This preserves order except quantization ties and leaves perfect-assignment objective order invariant. All three methods receive identical complete matrices, with opaque left/right identifiers. Only the evaluation driver sees the gold permutation. Ties in row maximum select the first column. The Operations retain their existing tie semantics.

The primary response is the mean fraction of hidden true edges recovered per world. Row maxima may select a column more than once. We report collisions and complete recovery as secondary descriptive measures. A returned assignment may be optimal by its score and still recover the wrong truth. Exact objective consistency is checked against greedy and exhaustive permutations at size 4 solely as an implementation check.

Within each size and separation, all six method orders occur ten times and measured worlds are shuffled together across separations. Six disjoint warmup worlds per size (one for each method order) precede measurements. A compiled ordinary Java Routine runs the Operations with `core.run(...).await()` and executes row maximization directly. Every computation is timed with `System.nanoTime` after matrix/graph preparation. Row-max latency excludes Run overhead, since the code executes inline. The assignment timings include their child Run creation and join, and no transport/SQLite verification wall time. Timings are descriptive; method overhead and interleaving remain relevant.

## Analysis

The capability frontier is the weakest tested score setting at which the mean edge accuracy is at least 90%, separately for each size and method. The tested settings are discrete. A separate stringent diagnostic reports the weakest tested setting whose lower 95% bootstrap bound also reaches 90%. No interpolation or assumption of observed monotonicity is required. Mean accuracy, paired differences and 95% percentile bootstrap intervals resample complete independent worlds within each cell (5,000 replicates). Exact two-sided sign-flip tests operate on paired integer correct-edge differences. Holm adjustment covers all 48 method comparisons across the 16 cells. Test interpretation is conditional on paired exchangeability. The design has correlations across settings, which the Holm procedure accommodates.

The scores are synthetic, quantized, independent Gaussian perturbations around a uniformly random true permutation. The complete square bijective structure is known and every edge is eligible. The results characterize this distribution and these algorithms. Applicability to real scores or irregular assignments requires additional evidence.

## Reproduction and evidence

Use an active private v3 Resident and call `execute(rt,out)` from frontier.py. It compiles the embedded Java Routine through the resident MCP, restarts the private Core, and executes warmup and measured batches. The driver records the embedded body, driver and compiled class digests, seeds, true permutations, input digests, predictions, per-method durations, child UUIDs and timestamps. Separate manifests and batch records allow reconstruction without duplicating all edge data. Every child Run is reconciled to its SQLite input, output, parent UUID and expected assignment before recording the compact evidence. At size 4 the exact result is checked against an independent exhaustive objective. All 960 measured instances and 24 excluded warmup instances retain paired outcomes.
