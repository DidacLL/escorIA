# v3 Assignment Experiment — Frozen Protocol

## Question and scope

Compare the exact maximum-weight one-to-one assignment Operation with the greedy assignment Operation on ordinary, unstructured positive weighted bipartite instances. The target claim is limited to this tested distribution and input size: how often the greedy method loses optimal total weight, by how much, and at what measured client wall latency around the resident MCP call. This experiment does not estimate application usefulness or a general workload distribution.

## Arms and independent reference

- Exact arm: `escoria.operations.matching.WeightedMatch`.
- Greedy arm: `escoria.operations.matching.GreedyWeightedMatch`.
- Each input is a complete 6×6 bipartite matrix. Each of its 36 integer weights is sampled independently from discrete Uniform{1,…,100}; all weights are positive. There are 80 independently generated matrices and no hand-built traps, score constraints, rejected samples, or tuning.
- Seed: `2026122701`, fixed before execution. A single seeded PRNG stream generates matrix entries and then independently shuffles the two arm calls within each case. Each pair is issued adjacently in that randomized order.
- A separate fixed 6×6 warmup matrix is run five times through each arm before observed cases; warmup calls are excluded from the analysis and stored separately.
- The oracle independently enumerates all 6! = 720 permutations for each matrix and selects the maximum integer total.

## Validation and recorded evidence

Before a case can enter the analysis, validate both returned assignments: exactly six pairs; every left and right endpoint belongs to the input; no endpoint appears twice; every pair’s returned weight equals its matrix cell; the output total equals the independently summed selected weights; and no endpoints are reported unmatched. Compare each arm’s valid total against the exhaustive oracle. Any validation failure aborts execution rather than being silently dropped.

`cases.json` retains every matrix, full input, oracle optimum/permutation, randomized arm order, raw output, Run UUID, elapsed milliseconds, and validation result. `units.csv` contains one row per case and arm. `warmups.json` keeps excluded warmups. `summary.json` reports the seed, checks, per-arm optimality and Wilson interval, mean relative gap with a case bootstrap interval, client wall latency median/IQR/p95 and bootstrap interval for median, plus paired exact McNemar and paired-bootstrap gap difference. Confidence intervals resample the 80 independent matrix units with replacement. Exact McNemar is two-sided, conditional on discordant pairs.

## Analysis and decision limits

The primary failure measure is greedy relative gap `(oracle − greedy total)/oracle`; the paired binary outcome is exact optimality. The exact arm must match the exhaustive oracle for all cases. Report raw unit outcomes together with summaries. The generated matrices are one explicitly declared synthetic distribution; small n, discrete weights, one machine, one resident Core, and one fixed seed limit generalization. Wall-time differences characterize these MCP calls in this run and are not proof of asymptotic complexity. No post-hoc subgroup search is planned.

## Runner contract

The parent runner supplies `execute(resident, outdir)`. `resident.run(operation_class, input_value)` must return a dictionary with `output`, `run_id`, and `ms`. `execute` writes only to the supplied output directory and returns the summary dictionary. The parent owns resident lifecycle, environment attestation, execution, and integration into the overall results record.
