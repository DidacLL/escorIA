# How much evidence can structure and selective computation replace?

The experiments isolate two resources that can substitute for stronger individual inferences. One is information about how local decisions depend on each other. The other is the ability to spend a bounded inference budget where it changes the solution. Both have measurable value in correspondence recovery. A stronger claim, that half the query encodings preserve full-budget accuracy within five percentage points, missed its prespecified confidence requirement.

## Research design

PAC0 asks how far engineering compensates for bounded inference. PAC1 OE2, OE3, OE6 and OE7 motivate measuring division of computation, attainable complexity, costs and limits. OE4 motivates the sequential acquisition study. The estimands are the quality of elementary evidence required for a given result and the accuracy obtainable after each additional inference. They apply to one class of structured problems. No participant ratings, prompt comparisons or checkpoint rankings enter the estimands. [PAC0](../documentation/tex/PAC0/DidacLlorens_TFG_PAC0.tex) · [PAC1](../documentation/tex/PAC1/DidacLlorens_TFG_PAC1.tex) · [Fixed comparisons](v4/PROTOCOL.md)

A hidden correspondence pairs each of $n$ objects with one of $n$ candidates. The evaluator knows the original identity. The solvers see only pairwise scores. Independent choice takes each row maximum. Greedy matching repeatedly accepts the strongest available compatible edge. Global matching maximizes the sum over all bijections. Both constrained solvers know the same one-to-one rule. Comparing them isolates the optimization method. Comparing either to independent choice adds structural information. All methods are scored on identities recovered, including complete reconstruction as a stricter outcome. Optimizing the score sum alone cannot establish recovery.

## 1. How much local evidence is a valid constraint worth?

### Controlled observation model

Draw a uniform hidden permutation $\pi$. Each score $X_{ij}=\delta\,1[j=\pi(i)]+\epsilon_{ij}$ has an independent standard Gaussian error. The separation $\delta$ measures discriminatory strength in units of within-class standard deviation. The model generates scores directly, which removes natural-language and checkpoint effects. Sixty independent worlds per size were observed at four signal settings. Gold permutations repeat across settings, with independent perturbations. There are 240 distinct size/world draws and 960 measured instances. The zero-signal control has expected accuracy $1/n$ for any decision independent of the hidden truth. Every method recovered every identity in the noiseless control. [Protocol](v4/frontier_protocol.md) · [Worlds and predictions](v4/controlled/frontier_rows.jsonl) · [Statistics](v4/controlled/frontier_summary.json)

| Objects | Separation | Independent | Greedy | Global | Global 95% interval |
|---:|---:|---:|---:|---:|---:|
| 4 | 2 | 86.67% | 90.42% | 100% | 100–100% |
| 8 | 2 | 68.13% | 71.88% | 82.92% | 77.08–88.54% |
| 16 | 2 | 57.40% | 60.73% | 65.10% | 60.83–69.48% |
| 32 | 2 | 47.92% | 50.16% | 51.04% | 48.02–53.96% |
| 4 | 3.5 | 97.08% | 99.17% | 100% | 100–100% |
| 8 | 3.5 | 96.46% | 99.17% | 100% | 100–100% |
| 16 | 3.5 | 94.27% | 98.65% | 99.79% | 99.38–100% |
| 32 | 3.5 | 88.75% | 94.38% | 98.65% | 97.71–99.43% |

Intervals resample worlds 5,000 times within each cell. At a sample ceiling the empirical bootstrap cannot estimate an unseen failure probability. At size 32 and separation 3.5 the global method recovered the **entire permutation in 51/60 worlds**, greedy in 24 and independent choice in one. The global gain over greedy was 4.27 percentage points of identity accuracy [3.02, 5.63], Holm-adjusted paired sign-flip p = 8.38 × 10⁻⁸ across 48 comparisons. At separation 2 the same contrast was +0.89 points [−1.56, 3.39], adjusted p = 1. The advantage depends on the information regime.

### A decision-theoretic scale for displacement

The following analysis was added after the runs. It derives a comparator from the generating law and evaluates the archived predictions. Conditioning on the noise $z$ of the true edge, each incorrect edge is smaller with probability $\Phi(z+\delta)$. The best rule restricted to one row is the maximum, since equal prior probabilities and the Gaussian likelihood make its posterior odds monotone in score. Its expected accuracy is therefore

$$
A_{\rm row}(n,\delta)=\int_{-\infty}^{\infty}\phi(z)\Phi(z+\delta)^{n-1}\,dz.
$$

For a target empirical joint accuracy $a$, invert this function in $\delta$. At size 32 the global method achieved 98.65% with separation 3.5. **A row-only decision would require separation 4.56 [4.31, 4.93] to reach that accuracy in expectation.** The estimated substitution is 1.06 within-class standard deviations [0.81, 1.43] under this observation model. At separation 2 the equivalent value is 2.08 [1.99, 2.16], compatible with no substitution. Intervals transform the pointwise world-bootstrap bounds. A sample accuracy of 100% has no finite inverse. The scale cannot be translated into model parameters or transferred directly to cosine scores. [Derivation implemented numerically](v4/theory.py) · [All inversions](v4/decision_analysis.json)

The empirical 90% threshold at separation 3.5 was reached up to size 16 for independent choice and 32 for both constrained methods. The analytical row expectation at 32 is **90.16%**. Thus a claim that structure doubled the maximum solvable size would depend on sampling variation. Comparing the complete performance curves is more informative.

The likelihood also identifies what the global solver optimizes. Expanding the Gaussian square gives $P(\pi\mid X)\propto\exp(\delta\sum_i X_{i,\pi(i)})$. For positive separation, maximizing the raw sum gives a maximum-posterior permutation for the continuous channel. This minimizes whole-permutation error. Maximizing expected correct links instead requires maximizing the sum of posterior **edge probabilities**. The latter can differ from raw scores.

For sizes 4 and 8, forward and backward subset sums give all edge marginals under the continuous law. The decision analysis reconstructs pre-rounding scores from seeds and verifies their quantization against the generator. At size 8 and separation 2, the conditional expected accuracies averaged over the observed matrices were 71.42% for independent decisions, 74.93% for greedy, 82.63% for global score matching and 82.78% for the best bijective decision under link accuracy. Allowing repeated outputs raised the latter ceiling to 82.99%. Here the residual opportunity from changing the global decision rule alone is about **0.15 points**. A preprocessing operation with access only to the same observations is subject to the same posterior bound. Further independent evidence or a different observation law changes the bound.

## 2. Does the effect survive actual local inference?

The second experiment used English AG News records from the existing frozen slice. Each task recovers the originating record of a fragment among eight same-category candidates. Inputs are the first four or ten words and an independently shuffled suffix starting at word 14. They are positional fragments, with no inferred headline boundary. Of 320 records, 17 were too short and 15 remained in incomplete class blocks. All arms scored the same **36 disjoint blocks, 288 identities**. A fixed E5 encoder produced query and passage vectors. A model-free alternative used token-set Jaccard on ten words. Each row was standardized and quantized identically across solvers. [Fragments and raw cosines](v4/encoded/data.json) · [Blocks, interventions and predictions](v4/natural/blocks.json) · [Inference and error counts](v4/natural/summary.json)

| Evidence | Independent | Greedy | Global | Perfect blocks, global |
|---|---:|---:|---:|---:|
| Ten-word lexical | 201/288 | 226/288 | 230/288 | 18/36 |
| Four-word neural | 226/288 | 250/288 | 255/288 | 22/36 |
| Ten-word neural | 260/288 | 275/288 | 281/288 | 33/36 |
| Four-word neural, duplicated sources | 224/288 | 180/288 | 178/288 | 0/36 |

**H1.** With four words, the global solver gained 10.07 points over independent choices [6.25, 13.89], an exploratory contrast. Its primary advantage over the already constrained greedy solver was only 1.74 points [−2.43, 5.90], Holm p = .5334. The data support the value of the structural information more clearly than the incremental value of exact optimization.

**H4.** Replacing the final two queries by copies of the first two makes two targets reusable while keeping the candidate set fixed. A forced bijection can recover at most six of eight identities. Global matching fell 15.97 points behind independent choices [−20.49, −11.46], Holm p = .00006. This deliberately constructed violation bounds applicability. Its magnitude cannot estimate the prevalence or cost of invalid assumptions in other datasets.

## 3. Where should the next inference go?

Start from lexical matching. At each step select one unresolved row, obtain one new neural representation of its ten-word fragment, replace that row's scores and resolve the entire problem. The targeted strategy selects the smallest advantage of the current assignment over its best alternative. The comparator samples without replacement. Both follow the same procedure after selecting a row. At four queries the Routine published its current answer before continuing. This measures the value of allocating successive computations. The earlier v3 release experiment separately measured interaction latency.

| Query encodings per block | 0 | 1 | 2 | 3 | 4 | 5 | 6 | 7 | 8 |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| Targeted correct / 288 | 230 | 238 | 260 | 261 | 270 | 272 | 279 | 283 | 281 |
| Random correct / 288 | 230 | 241 | 239 | 242 | 244 | 247 | 264 | 274 | 281 |

**H2.** Four targeted query encodings reached 93.75% versus 95.49% for eight with greedy matching. The difference was −1.74 points [−5.90, +2.08]. The one-sided 95% bootstrap lower bound was −5.21 points. Both conventions miss the −5 point requirement. Against full global matching, the deficit was 3.82 points [0.35, 7.64]. Halving query encodings reduces the number of encoded sequences from 16 to 12 with the eight shared candidate sequences included. This excludes repeated optimization and lexical work. It establishes no corresponding reduction in elapsed time or energy.

**H3.** Mean normalized area under accuracy versus query count was .9195 targeted and .8709 random. The paired gain was 4.86 points [1.82, 7.94], Holm p = .00808. In the first four steps, 29 corrections and 9 regressions occurred on rows other than the row just encoded. A new measurement can alter several dependent decisions. The last targeted step gained one correct link and lost three. Stopping at seven was not specified in advance.

A post-hoc check enumerated all 256 subsets per block. Every uniformly random order induces a uniform subset at each fixed budget. Across 9,216 subsets, 96 admitted equal-score optima with different identity accuracy. Crediting random allocation with the most favorable tied outcome in every case still left a targeted area advantage of 3.92 points [2.13, 5.83]. At four queries the expected uniform result lay between 87.30% and 87.40%. This sensitivity analysis removes dependence on the single sampled random path conditional on these observed scores. [Subset analysis](v4/subset_analysis.json) · [Dynamic program](v4/subsets.py)

The natural study uses 10,000 paired block-bootstrap samples and 49,999 Monte Carlo sign flips with a plus-one correction. Holm adjustment covers H1, H3 and H4. H2 uses its prespecified margin. Inference assumes sufficient independence between blocks and sign exchangeability under the paired null. Related news events may cross blocks. One dataset and one encoder cannot establish external generality. Row standardization, lexical overlap and category grouping define the tested problem.

## Execution and reproducibility

The underlying application was at eb333c675b1253f0ea6e3565a46de83ec847d8e3. Three fresh private installations ran the prebuilt Java 25 Core through the local MCP adapter on Windows 10, i7-8750H, 12 logical processors and about 24 GiB RAM. The local quantized multilingual-e5-small encoder used ONNX Runtime CPU with four threads and 384-dimensional mean-pooled vectors. Full model, tokenizer, native library, source and class digests are recorded. [Encoder provenance](v4/encoded/provenance.json) · [Controlled JVM](v4/controlled/environment.json) · [Natural JVM](v4/natural/environment.json)

The controlled study contains 52 parent and 1,968 child Runs including 24 excluded warmup worlds. Encoding produced 34 Runs. Live acquisition used one parent and 2,542 children, including five excluded repeated blocks. One earlier attempt completed all 2,543 Runs but exceeded the initial SQLite verification wait. The reported repetition extended only the post-execution wait. The online Routine independently recomputed the evidence as it was acquired and reconciled it against the fixed matrices. The two paths shared candidate vectors. Both reached identical final matrices. The independent dynamic program checked 792 natural assignment optima. These checks establish measurement integrity. [Verification](v4/verification.json) · [Acquisition ledger](v4/natural/children.jsonl) · [Reproduction](v4/PROTOCOL.md)

For scale, at 32 objects and separation 3.5, median / IQR width / p95 in milliseconds were 0.91 / 0.17 / 1.21 global and 0.51 / 0.08 / 0.61 greedy. In the natural four-word condition they were 0.53 / 0.09 / 0.67 and 0.44 / 0.07 / 0.52 respectively. These warmed solver timings include Core invocation and waiting. Natural solver order was fixed, and the independent row loop has no child invocation. Timing comparisons are descriptive. No direct comparison with a frontier service was performed.

The defensible result is conditional substitution. Valid structure reduced the elementary evidence quality needed for a specified recovery rate in a known channel. Selective acquisition improved the use of a fixed query budget on natural inputs. The measured effects weaken when evidence becomes insufficient, and incorrect structural constraints can reverse them.
