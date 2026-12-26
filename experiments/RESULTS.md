# escorIA — Controlled Experimental Results & Technical Analysis (v2 — Post-Audit Revision)

**Date:** 2026-12-26  
**Branch / Worktree:** `stage2-mcp-experiments` (`V:\AI\escoria-mcp-experiments`)  
**Protocol:** [PROTOCOL.md](PROTOCOL.md)  
**Revision Note:** This v2 report incorporates all methodological corrections from the independent Computational Science audit (eliminating Exp 2B template leakage and unequal denominators via real AG News, adding real SQuAD v2.0 with standard EM/token-F1 and score-gating ablation, separating warm `sharedOperations` from cold TCP ONNX reload via MCP-compiled Routines, fixing Exp 1A's augmenting-path trap and scaling up to $n=100$, replacing Exp 3A with barrier-synchronized sustained concurrency, and adding Wilson/bootstrap 95% CIs, exact paired McNemar's tests, confusion matrices, and Risk–Coverage AURC).

---

## 1. Environment, Benchmarks & Pinned Provenance

- **Host:** Intel Core i7-8750H (12 logical processors), 25,605,689,344 B (~23.85 GiB) RAM, NVIDIA GeForce GTX 1050 Ti (4 GiB VRAM), Windows 10.
- **Runtime:** OpenJDK 25.0.5.1 (Eclipse Adoptium), ONNX Runtime CPU (`onnx.provider=CPU`, `onnx.threads=4`).
- **Execution Surface:** All trials executed against the real resident `escorIA Core` JVM (`-Descoria.root=V:\AI\escoria-exp-root`) exclusively through `escoria.mcp.McpServer` over stdio JSON-RPC 2.0.
- **MCP Routine Authoring Verified:** Two warm `sharedOperations` Routines (`escoria.routines.custom.WarmVectorBatchRank`, `escoria.routines.custom.WarmCentroidBatchClassify`) were compiled via `escoria-mcp`'s `compile_routine` (`successful: true`, 0 diagnostics) and discovered on Core restart (`52 → 54` Operations).
- **Pinned ONNX weights (`V:\AI\escoria-exp-models`):**
  - `Xenova/multilingual-e5-small` quantized ONNX — SHA-256 `F80102D3F2A1229F387D3C81909990D8945513E347B0EAB049F7DE3C6F98C193`
  - `Xenova/nli-deberta-v3-xsmall` quantized ONNX — SHA-256 `3FAC2500C45C75AF42C7711DE0D1B93D59577456100208BE0DC1F9E8811946B6`
  - `Xenova/distilbert-base-cased-distilled-squad` quantized ONNX — SHA-256 `FB134F63A53C22CE070CCAEDD3A299B57ED546E71AB391579E418E8D0BD69EE6`
- **Pinned public benchmark slices (`experiments/datasets/`):**
  - **AG News (`ag_news_320.json`):** 320 unique test articles (80/class × 4 classes: `World`, `Sports`, `Business`, `SciTech`) — SHA-256 `EF888F92BCB1552174B497B9DAEDFAB569999501A838810F766FA52DE3A04C95`
  - **SQuAD v2.0 (`squad_v2_80.json`):** 80 validation items (40 answerable + 40 unanswerable) — SHA-256 `064293F5ACD8097470E1A8DB02A441A8F212DE832B302AB0BE319D9720BD678D`

---

## 2. Study 1 — Composition, Specialization & Ablation

### 2.1. Exp 1A-v2 — Joint Optimal Assignment vs. Greedy (`PairAssignment`, $n = 4 \dots 100$)
- **Setup:** 10 discarded JVM warmup runs, then 309 seeded graphs × 2 methods = **618 Core Runs** ([exp1a_v2_assignment.csv](results_v2/exp1a_v2_assignment.csv)). `greedy_trap` constructs true $2 \times 2$ augmenting-path blocks.

| Regime | $n$ | Inst. | Greedy Subopt. (%) [95% Wilson CI] | Mean Rel. Gap (%) [95% Boot CI] | Pair Disagree (%) | `WeightedMatch` Med / p95 (ms) | `Greedy` Med / p95 (ms) |
|---|---:|---:|---:|---:|---:|---:|---:|
| `distinct` | 20 | 20 | 0.0% [0.0, 16.1] | 0.000% [0.0, 0.0] | 0.0% | 0.26 / 1.12 | 0.00 / 1.00 |
| `distinct` | 50 | 15 | 0.0% [0.0, 20.4] | 0.000% [0.0, 0.0] | 0.0% | 6.97 / 21.59 | 1.01 / 2.30 |
| `distinct` | 100 | 8 | 0.0% [0.0, 32.4] | 0.000% [0.0, 0.0] | 0.0% | 15.17 / 17.64 | 4.00 / 4.69 |
| `greedy_trap` | 4 | 20 | **100.0%** [83.9, 100.0] | **38.06%** [37.57, 38.50] | **100.0%** | 0.00 / 1.00 | 0.00 / 1.00 |
| `greedy_trap` | 20 | 20 | **100.0%** [83.9, 100.0] | **35.92%** [35.73, 36.13] | **100.0%** | 0.97 / 1.01 | 0.00 / 1.02 |
| `greedy_trap` | 50 | 15 | **100.0%** [79.6, 100.0] | **34.69%** [34.50, 34.89] | **100.0%** | 3.97 / 4.98 | 0.97 / 1.02 |
| `greedy_trap` | 100 | 8 | **100.0%** [67.6, 100.0] | **34.57%** [34.43, 34.71] | **100.0%** | 19.48 / 28.13 | 3.99 / 5.36 |
| `dense_noisy` | 4 | 20 | **50.0%** [29.9, 70.1] | 2.16% [0.75, 3.79] | 30.0% | 0.00 / 1.00 | 0.00 / 0.05 |
| `dense_noisy` | 12 | 20 | **100.0%** [83.9, 100.0] | 3.95% [3.47, 4.50] | 47.1% | 0.00 / 1.01 | 0.00 / 1.01 |
| `dense_noisy` | 50 | 15 | **100.0%** [79.6, 100.0] | 2.47% [2.16, 2.81] | 52.1% | 5.96 / 6.32 | 0.97 / 5.31 |
| `dense_noisy` | 100 | 8 | **100.0%** [67.6, 100.0] | 1.65% [1.49, 1.80] | **54.4%** | **35.00** / 49.16 | **4.00** / 5.64 |

**Findings:** Empirical scaling matches theoretical complexity: from $n=50$ to $n=100$ on `dense_noisy`, `WeightedMatch` ($O(n^3)$) scales **5.87×** (5.96 → 35.00 ms) while `GreedyWeightedMatch` ($O(n^2 \log n)$) scales **4.13×** (0.97 → 4.00 ms). Yet under both adversarial competition (`greedy_trap`, 34.6–38.1% weight loss) and uniform noisy scores (`dense_noisy`, 100% suboptimal for $n \ge 12$, >50% wrong pairings), exact global optimization remains under 35 ms even at $n=100$.

---

### 2.2. Exp 1B-v2 — Stratified Retrieval, Abstention (AURC) & Hybrid Error Diagnosis
Raw data: [exp1b_retrieval.csv](results/exp1b_retrieval.csv), v2 stratified analysis in [summary_v2.json](results_v2/summary_v2.json).

| Method | Stratum ($n=20$) | Recall@1 [95% Wilson CI] | MRR [95% Boot CI] | Stratified AUROC vs. Neg [95% CI] | AURC |
|---|---|---:|---:|---:|---:|
| `PreparedLexicalRank` (BM25) | `lexical` | **1.000** [0.839, 1.000] | **1.000** [1.000, 1.000] | **1.000** [1.000, 1.000] | 0.000 |
| `PreparedLexicalRank` (BM25) | `paraphrase` | **0.000** [0.000, 0.161] | **0.047** [0.010, 0.093] | 0.936 [0.841, 0.995] | 1.000 |
| `PreparedVectorRankRoutine` (E5) | `lexical` | **1.000** [0.839, 1.000] | **1.000** [1.000, 1.000] | **1.000** [1.000, 1.000] | 0.000 |
| `PreparedVectorRankRoutine` (E5) | `paraphrase` | **0.300** [0.146, 0.519] | **0.442** [0.279, 0.638] | 0.898 [0.773, 0.970] | 0.684 |
| `PreparedHybridRankRoutine` | `lexical` | **1.000** [0.839, 1.000] | **1.000** [1.000, 1.000] | **1.000** [1.000, 1.000] | 0.000 |
| `PreparedHybridRankRoutine` | `paraphrase` | 0.200 [0.081, 0.416] | 0.325 [0.150, 0.500] | 0.915 [0.803, 0.978] | 0.673 |

- **Paired McNemar (`E5` vs. `Hybrid` on `paraphrase` R@1):** 3 E5-only vs. 1 Hybrid-only ($p = 0.625$, not statistically significant at $n=20$).
- **Root-cause error diagnosis:** On all 3 degraded queries (`para_networking_1`, `para_ml_inference_2`, `para_algorithms_2`), BM25 assigned a high score (`8.04`, `9.48`, `4.28`) to a *wrong* distractor sharing incidental keywords, which pulled the blended hybrid rank above E5's correct top-1 passage (`0.865`, `0.852`, `0.813`).

---

### 2.3. Exp 1C-v2 — Real SQuAD v2.0 (EM/F1 + Score-Gating Ablation) & Corrected Evidence Evaluation

#### Real SQuAD v2.0 Extractive QA (`OnnxQaExtract`, 80 items = 40 answerable + 40 unanswerable; [exp1c_v2_squad2.csv](results_v2/exp1c_v2_squad2.csv))
- **Answerable ($n=40$):** **EM = 77.5%** [62.5%, 87.7%], **Token-F1 = 86.2%**, **100.0% valid UTF-16 spans**, median latency **215.1 ms** (IQR 35.0 ms, p95 314.5 ms).
- **Unanswerable ($n=40$):** **100.0% false-extraction rate** [91.2%, 100.0%] (40/40 hallucinated spans).
- **Negative finding — Span-logit gating ablation:** `qa_score` separates answerable from unanswerable with **AUROC = 0.6175** (near chance). Sweeping threshold $\tau \in [0, 15]$ yields **0.0% unanswerable rejection** across the entire range while reducing answerable F1 from 0.803 to 0.778 at $\tau = 15$. **Conclusion:** A SQuAD v1.1-trained model's span logit is structurally unusable as an abstention signal; preventing unanswerable hallucinations requires either SQuAD v2.0 no-answer training or an independent upstream verifier.

#### Evidence Evaluation (`EvidenceEvaluate`, corrected `s10` ground truth = `CONTRADICTED`)

| Method | Stratum ($n=20$) | Accuracy [95% Wilson CI] | False-Support | Unresolved | Median / p95 (ms) |
|---|---|---:|---:|---:|---:|
| `ExtractAndEvaluateRoutine` (det.) | `structured` | **95.0%** [76.4%, 99.1%] | **0.0%** | 20.0% | **2.50** / 5.72 |
| `OnnxNliJudge` (DeBERTa-v3-xsmall) | `structured` | 60.0% [38.7%, 78.1%] | **5.0%** | 0.0% | 1,192.68 / 1,455.11 |
| `StructuredThenNliRoutine` (composed) | `structured` | **95.0%** [76.4%, 99.1%] | **0.0%** | 20.0% | **3.97** / 7.22 |
| `ExtractAndEvaluateRoutine` (det.) | `prose_nli` | 0.0% [0.0%, 16.1%] | 0.0% | 100.0% | 0.00 / 0.00 |
| `OnnxNliJudge` / `StructuredThenNliRoutine` | `prose_nli` | **70.0%** [48.1%, 85.5%] | 0.0% | 0.0% | 1,164.37 / 1,764.92 |

- **Exact paired McNemar (`Composed` vs. `NLI-only` on `structured`):** **7 vs. 0** discordant pairs (**$p = 0.0156$**, statistically significant at $\alpha = 0.05$) with a **300× median speedup** (3.97 ms vs. 1,192.68 ms).
- **Confusion-matrix error diagnosis:** The single deterministic error on `structured` is `s10` (`512 MB` vs. `10 GB` → returned `UNRESOLVED` because `StructuredPredicateEvaluate` does not perform SI/binary unit conversion). On `structured`, `OnnxNliJudge` misclassified 3 `SUPPORTED` cases as `CONTRADICTED`, 1 `SUPPORTED` as `NEUTRAL`, 1 `CONTRADICTED` as `SUPPORTED` (false support), and failed to abstain on all 3 truly `UNRESOLVED` cases. On `prose_nli`, `OnnxNliJudge` achieved 7/7 on `SUPPORTED`, 5/7 on `CONTRADICTED`, and only 2/6 on `NEUTRAL` (misclassifying 4/6 neutral statements as `CONTRADICTED`).

---

## 3. Study 2 — Temporal Dimension: Warm vs. Cold Amortization & Real-Data Learning Curves

### 3.1. Exp 2A-v2 — Warm `sharedOperations` vs. Cold TCP Amortization ($D \in \{25, 100, 400, 1600\}$, 20 queries/cell)

| Family | $D$ | $T_{\text{prep}}$ (ms) | `.bin` Size (KB) | Cold Median / p95 (ms) | Prepared Median / p95 (ms) | Speedup | Break-Even $N^*$ |
|---|---:|---:|---:|---:|---:|---:|---:|
| `lexical` (BM25) | 25 | 19.0 | 25.0 | 1.00 / 1.09 | 1.00 / 1.09 | 1.0× | — *(noise floor)* |
| `lexical` (BM25) | 100 | 18.0 | 88.8 | 2.00 / 4.03 | 0.50 / 1.00 | 4.0× | **12 queries** |
| `lexical` (BM25) | 400 | 24.0 | 332.7 | 7.00 / 8.05 | <0.10 / 1.00 | >70× | **4 queries** |
| `lexical` (BM25) | 1,600 | 58.0 | 1,262.5 | 26.00 / 33.10 | **1.00** / 2.00 | **26.0×** | **3 queries** |
| `vector_e5_warm`* | 25 | 1,897.1 | 45.0 | 1,244.4 / 1,336.8 | **7.25** / 8.39 | **172×** | **2 queries** |
| `vector_e5_warm`* | 100 | 2,497.5 | 176.6 | 2,231.9 / 2,278.5 | **7.04** / 8.20 | **317×** | **2 queries** |
| `vector_e5_warm`* | 400 | 6,493.7 | 705.8 | 6,160.4 / 6,227.7 | **7.51** / 8.86 | **821×** | **2 queries** |
| `vector_e5_warm`* | 1,600 | 23,813.5 | 2,835.8 | 23,595.3 / 23,977.2 | **10.90** / 12.96 | **2,164×** | **2 queries** |

*\*Measured via MCP-compiled `WarmVectorBatchRank` (`sharedOperations`): one-time ONNX session load = 900.6–929.1 ms (paid once per resident Routine lifetime), followed by 20 warm queries scaling cleanly from **7.04 ms ($D=100$) → 10.90 ms ($D=1,600$)**.*

---

### 3.2. Exp 2B-v2 — Real AG News Learning Curves (Zero Leakage, Exact Paired $n=200$/$k$)
- **Setup:** 320 unique AG News articles (4 classes), 5 stratified seeds × **exact same 40 held-out test articles/seed** (**200 paired test evaluations per $k$** for all 3 methods; [exp2b_v2_agnews.csv](results_v2/exp2b_v2_agnews.csv)).

| $k$/class | `FittedNaiveBayes` Acc ± Std [95% CI] | `NearestExample` Acc ± Std [95% CI] | `Centroid (E5 warm)` Acc ± Std [95% CI] | McNemar `Centroid` vs. `NB` ($b/c$, $p$) | `Centroid` AURC |
|---:|---:|---:|---:|---:|---:|
| 1 | 35.0% ± 15.2% [28.7, 41.8] | 32.0% ± 12.8% [25.9, 38.8] | **45.0%** ± 13.8% [38.3, 51.9] | 44 / 24 (**$p = 0.0205$**) | 0.478 |
| 3 | 38.5% ± 8.6% [32.0, 45.4] | 35.5% ± 4.8% [29.2, 42.4] | **62.5%** ± 8.3% [55.6, 68.9] | 64 / 16 (**$p < 0.0001$**) | 0.261 |
| 10 | 53.0% ± 8.6% [46.1, 59.8] | 46.5% ± 9.1% [39.7, 53.4] | **75.0%** ± 3.1% [68.6, 80.5] | 55 / 11 (**$p < 0.0001$**) | 0.185 |
| 25 | 66.5% ± 3.8% [59.7, 72.7] | 51.0% ± 9.8% [44.1, 57.8] | **77.5%** ± 5.0% [71.2, 82.7] | 37 / 15 (**$p = 0.0032$**) | 0.186 |

- **Median inference latency:** `FittedNaiveBayes` **< 0.1 ms** (constant $O(1)$), `NearestExample` **0.0 → 2.01 ms** (linear in $k$), `CentroidClassifyRoutine (warm E5)` **15.5–15.9 ms** (constant in $k$, zero neural retraining).
- **Selective prediction (Risk–Coverage on `Centroid E5` at $k=25$):** Although `CentroidClassifyRoutine` has 0% built-in abstention (22.5% full-coverage error), thresholding on its returned cosine score at $\tau = 0.8789$ (60% coverage) reduces classification error from **22.5% → 13.3%** (AURC = **0.186**).

---

## 4. Study 3 — Barrier-Synchronized Sustained Mixed Concurrency (Exp 3A-v2)

Pre-spawned persistent `escoria-mcp` clients synchronized on `threading.Barrier(C)`, executing 20 mixed Runs/client (`LexicalRank` + `WeightedMatch`; [exp3a_v2_concurrency.csv](results_v2/exp3a_v2_concurrency.csv)).

| Clients ($C$) | Total Runs | Failures | Elapsed (s) | Throughput (Runs/s) | Core Median / p95 (ms) | Peak CPU Load | Peak Free RAM (GiB) |
|---:|---:|---:|---:|---:|---:|---:|---:|
| 1 | 20 | **0** | 1.626 | 12.30 | 1.01 / 2.14 | 25.7% | 14.18 |
| 4 | 80 | **0** | 0.739 | **108.28** | 1.00 / 3.05 | 30.3% | 13.98 |
| 8 | 160 | **0** | 2.129 | **75.16** | 1.99 / 5.00 | 37.8% | 13.65 |

Zero execution or SQLite lock failures across all 260 synchronized concurrent Runs; throughput scales **8.8×** from $C=1$ to $C=4$ (108.3 Runs/s) before saturating client/loopback contention at $C=8$ (75.2 Runs/s, Core p95 still 5.0 ms).

---

## 5. Remaining Boundaries & Threats to Validity
1. **CPU-only ONNX execution:** All neural measurements used ONNX Runtime CPU (`threads=4`); GPU/DirectML/CUDA execution on the GTX 1050 Ti was not exercised in this pass.
2. **English-only neural scope:** SQuAD v2.0, AG News, and `nli-deberta-v3-xsmall` are strictly English; multilingual generalization (Catalan/Spanish) is only valid for `multilingual-e5-small` and deterministic Operations, not the English-trained QA/NLI exports.
3. **Structured predicate routing:** In Exp 1C, structured predicates were supplied explicitly in the claim contract (matching `EvidenceEvaluate.Claim`'s design); automatic extraction of arbitrary structured predicates from unstructured prose remains outside deterministic scope.
