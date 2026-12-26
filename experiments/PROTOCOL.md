# escorIA — Formal TFG Experimental Protocol

**Date:** 2026-12-26  
**Branch:** `stage2-mcp-experiments` (isolated worktree, zero modifications to `core`, `dashboard`, `companion`, or `local-protocol`)  
**Alignment:** [PAC0](../documentation/tex/PAC0/DidacLlorens_TFG_PAC0.tex) & [PAC1 §Avaluació experimental](../documentation/tex/PAC1/DidacLlorens_TFG_PAC1.tex) — investigating how far system engineering (decomposition, specialization, deterministic verification, structural optimization, and retained state over time) displaces capability from large models to the local system under owner sovereignty.

---

## 1. Methodological Principles & Scope Discipline

1. **Zero prompt-engineering confounders:** No arbitrary LLM prompt comparisons or structured-JSON coercion on small generative models. Every evaluated component is tested strictly within its native mathematical contract and trained language.
2. **Objective ground truth:** Every accuracy, optimality, and abstention metric is computed against deterministic or pre-specified ground truth—never subjective judgments.
3. **Single-variable controlled comparisons:** Hardware, JVM, model weights, and input sets are held constant within each study; strata of different difficulty are reported separately (never merged into a single misleading average).
4. **Full provenance:** Every trial executes through the real resident `escorIA Core` via `local-protocol` / `escoria-mcp` and records its persisted SQLite `Run` UUID, Core-side timestamps (`startedAt`, `finishedAt`), `SystemResources` snapshot, raw output, and any exception.

---

## 2. Execution Environment & Pinned Model Provenance

- **Host hardware:** Intel Core i7-8750H (12 logical processors), 24 GiB RAM, NVIDIA GeForce GTX 1050 Ti (4 GiB VRAM), Windows 10.
- **Runtime:** OpenJDK 25.0.5.1 (Eclipse Adoptium), ONNX Runtime CPU provider (`onnx.provider=CPU`, `onnx.threads=4`).
- **Pinned ONNX model assets (`v:\AI\escoria-exp-models`):**
  - **Embedding encoder (`Xenova/multilingual-e5-small`, quantized ONNX, 384-dim):**
    - `model_quantized.onnx` (118,308,185 B) — SHA-256 `F80102D3F2A1229F387D3C81909990D8945513E347B0EAB049F7DE3C6F98C193`
    - `tokenizer.json` (17,082,730 B) — SHA-256 `0B44A9D7B51C3C62626640CDA0E2C2F70FDACDC25BBBD68038369D14EBDF4C39`
  - **NLI (`Xenova/nli-deberta-v3-xsmall`, quantized ONNX, English):**
    - `model_quantized.onnx` (87,246,587 B) — SHA-256 `3FAC2500C45C75AF42C7711DE0D1B93D59577456100208BE0DC1F9E8811946B6`
    - `tokenizer.json` (8,656,551 B) — SHA-256 `A86F883318AFA11C8C10466F1BF4EFAEB6DED28A52CBE57217A8FA0D0A2A87DF`
    - `config.json` (1,038 B) — SHA-256 `EC0BD14CC28640326474399CD61D38CCD52B64900228799D0F81DEBDA8C4BC53`
  - **Extractive QA (`Xenova/distilbert-base-cased-distilled-squad`, quantized ONNX, English):**
    - `model_quantized.onnx` (65,811,627 B) — SHA-256 `FB134F63A53C22CE070CCAEDD3A299B57ED546E71AB391579E418E8D0BD69EE6`
    - `tokenizer.json` (668,923 B) — SHA-256 `343989712A36CD8B253EFEAF8BAF6A08B9D2583F78E395E83832E8EE9F8D8EE1`

---

## 3. Experimental Axes & Hypotheses

### Study 1 — Composition, Specialization & Ablation (OE2, OE3, OE6, OE7)
- **Exp 1A (Structural Assignment):** `WeightedMatch` (exact optimal) vs. `GreedyWeightedMatch` across $n \in \{4, 8, 12, 20\}$ and competition regimes (`distinct`, `competing`, `dense-noisy`), 25 seeded instances/cell (300 instances, 600 Runs).  
  *Metrics:* optimality gap $(W^* - W_{\text{greedy}})/W^*$, suboptimal-instance rate, pair disagreement rate, Core duration.
- **Exp 1B (Retrieval & Abstention):** `LexicalRank` (BM25) vs. `VectorRankRoutine` (E5) vs. `HybridRankRoutine` on a 100-passage English corpus across 3 matched query strata (20 lexical-overlap, 20 paraphrase/synonym, 20 out-of-domain negatives = 60 queries, 180 Runs).  
  *Metrics:* Recall@1, Recall@3, MRR per stratum; positive vs. negative top-1 score separation (AUROC) and risk–coverage abstention curve.
- **Exp 1C (Evidence Evaluation & Extraction Ablation — strictly English):**
  - *Evidence (`EvidenceEvaluate`):* 40 paired cases (20 structured numeric/date/unit/negation constraints + 20 unstructured English linguistic entailment/contradiction/neutral cases) comparing `ExtractAndEvaluateRoutine`, `OnnxNliJudge`, and `StructuredThenNliRoutine` (120 Runs).  
    *Metrics:* accuracy, false-support rate, abstention (`UNRESOLVED`) rate, Core duration per stratum.
  - *Extraction (`Extract`):* 30 English documents (15 structured key-value + 10 unstructured prose + 5 unanswerable negatives) comparing `PatternExtract`, `LocateAndExtractRoutine`, and `OnnxQaExtract` (90 Runs).  
    *Metrics:* UTF-16 span validity, exact/containment accuracy, false-extraction rate on unanswerables, Core duration.

### Study 2 — Temporal Dimension: Amortization & Retained-State Learning (OE4)
- **Exp 2A (Preparation Amortization):** Cold vs. prepared retrieval (`LexicalRank` vs. `PreparedLexicalRank`; `VectorRankRoutine` vs. `PreparedVectorRankRoutine`) across corpus sizes $D \in \{25, 100, 400\}$, measuring $T_{\text{prep}}(D)$, persisted `.bin` size, mean/std query latency over 20 queries, and exact break-even reuse count $N^*(D)$.
- **Exp 2B (Learning Curves from Retained Examples):** 5-class English classification corpus (250 items; 5 stratified splits × 100 held-out test items) varying retained training examples per class $k \in \{1, 2, 5, 10, 20\}$ for `FittedNaiveBayesClassify`, `CentroidClassifyRoutine` (E5), and `NearestExampleClassifyRoutine`.  
  *Metrics:* mean ± std accuracy, macro-F1, abstention rate, fit latency vs. inference latency.

### Study 3 — Resident Systems Engineering & Concurrency (OE1, OE5, OE6)
- **Exp 3A (Concurrent Multi-Run Isolation):** Concurrent batches of $C \in \{1, 4, 8\}$ mixed Runs through `CoreServer` via `escoria-mcp`, measuring throughput, per-Run latency, zero interference/failures, and `SystemResources` snapshots.

---

## 4. Threats to Validity (Explicitly Bounded)
- All results characterize the tested hardware (i7-8750H, 24 GiB RAM, CPU ONNX Runtime), pinned quantized ONNX exports, and controlled English corpora; they do not generalize to untested hardware, GPU execution, or languages outside each model's training scope.
- Controlled datasets isolate algorithmic and architectural trade-offs cleanly, at the cost of lower messiness than arbitrary real-world user files; negative results and failure modes are reported verbatim alongside positive results.
