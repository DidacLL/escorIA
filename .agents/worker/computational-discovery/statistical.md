# Computational Discovery: Statistical Learning and Signal Processing

**Plan:** #33 (`plan/stage1-computational-discovery`) · **Issue:** #35
**Target host:** Java 25 on Windows, commodity CPU-only hardware, owner-controlled local state, no mandatory LLM.

## 1. Epistemic Legend

- **Documented:** Directly stated in upstream documentation, JEP specifications, or library release metadata.
- **Estimate:** Engineering inference from algorithm complexity or runtime architecture, not benchmarked in escorIA.
- **Untested:** Behavior, accuracy, or resource cost on escorIA workloads and target Windows hardware has not yet been executed.

---

## 2. How This Area Contributes to Local Owner-Controlled Computation

Statistical learning and signal processing turn raw observations, prior examples, temporal sequences, and system signals into compact, inspectable, reusable computational artifacts—without requiring an LLM or remote service:

| Input / Problem | Computational Contribution | Incremental / Deferred Preparation (DRE) |
|---|---|---|
| **Continuous observations** (latencies, file sizes, usage counts, sensor/telemetry values) | Compact streaming estimates of quantiles, heavy hitters and distributions | Continuously update mergeable sketches in background; interactive calls query the prepared sketch |
| **Prior owner examples** (labeled notes, routing/triage decisions, tabular records) | Fast CPU classification/regression with feature weights and provenance | Fit or incrementally update small local models during idle windows; serialize compact model artifacts |
| **Unlabeled collections** (embeddings, feature vectors, event logs) | Clustering, dimensionality reduction (SVD/PCA), and density/novelty scoring | Precompute cluster centroids, projection matrices, or cut-forest state before interaction |
| **Ambiguity & risk** (routing confidence, noisy predictions, exploration) | Calibrated probabilities, distribution-free conformal intervals/sets, abstention thresholds | Calibrate non-conformity quantiles offline on held-out owner examples; expose interval width to callers |
| **Temporal & signal data** (time series, audio/PCM, periodic metrics, sequences) | Noise filtering, spectral/peak features, Kalman state estimation, drift/changepoint alerts | Maintain rolling filter/Kalman/RCF state; emit compact event summaries or anomaly grades on demand |

---

## 3. Concrete Implementations & Java 25 Platform Primitives

### A. Permissive Libraries (Apache-2.0 / MIT / BSD-2-Clause)

#### 1. Tribuo (`org.tribuo:tribuo-all` / modular artifacts, v4.3.2)
- **Source & License:** [github.com/oracle/tribuo](https://github.com/oracle/tribuo) · [tribuo.org](https://tribuo.org) · **Apache-2.0** (Documented).
- **Capabilities:** Strongly typed classification (linear/SGD, CART, Random Forest, GBDT, SVM, factorization machines), regression, clustering (K-Means, HDBSCAN), anomaly detection (One-Class SVM), multi-label classification, feature pipelines, and evaluation (Documented).
- **Inputs / Outputs:** Typed `Example<T>` feature maps -> `Prediction<T>` with class scores/probabilities (for probabilistic trainers) and full `Provenance` audit metadata; Protobuf/Java serialization (Documented).
- **Constraints & Resources:** Java 8+ baseline (newer work targets Java 17+; compatible with Java 25). Core trainers are pure Java CPU; optional `tribuo-interop-onnx` and `tribuo-interop-xgboost` pull native binaries (Documented).
- **Compositional Leverage:** High. Provenance tracking fits owner-inspectable automation; ONNX interop lets offline-trained scikit-learn/LightGBM models run under the same `Model<T>` contract.

#### 2. Amazon Random Cut Forest (`randomcutforest-core`)
- **Source & License:** [github.com/aws/random-cut-forest-by-aws](https://github.com/aws/random-cut-forest-by-aws) · **Apache-2.0** (Documented).
- **Capabilities:** Streaming unsupervised anomaly detection, density estimation, missing-value imputation, and time-series forecasting via shingling (Documented).
- **Inputs / Outputs:** `float[]` or `double[]` vectors (or shingled sliding windows) -> scalar anomaly score/grade, imputed vector, or forecast horizon values; online `.update(point)` (Documented).
- **Constraints & Resources:** Pure Java (`randomcutforest-core`), CPU-only, bounded tree/sample memory configured at build time (`sampleSize`, `numberOfTrees`) (Documented).
- **Compositional Leverage:** High for background monitoring and temporal baselines: a single retained forest state supports anomaly gating, imputation, and short-horizon forecasting incrementally.

#### 3. Apache DataSketches (`org.apache.datasketches:datasketches-java`)
- **Source & License:** [datasketches.apache.org](https://datasketches.apache.org) · **Apache-2.0** (Documented).
- **Capabilities:** Streaming quantile sketches (KLL, REQ, `TDigestDouble`), distinct-count sketches (HLL, Theta), and frequent-items sketches (Documented).
- **Inputs / Outputs:** Streaming primitive values (`double`, `long`, `String`) -> quantile/rank queries, heavy-hitter lists, mergeable `byte[]` serialized sketches (Documented).
- **Constraints & Resources:** Java implementations support compact state. Space and query costs depend on the sketch, its configuration and input. Apache documents [KLL size and accuracy](https://datasketches.apache.org/docs/KLL/KLLSketch.html) separately. KLL/REQ provide mathematical error bounds; t-digest is empirical with high tail accuracy (Documented).
- **Compositional Leverage:** High for deferred preparation: sketches computed over local logs, latencies, or feature distributions can be persisted, merged across time windows, and queried to normalize features or detect tail anomalies.

#### 4. Hipparchus (`org.hipparchus:*`)
- **Source & License:** [hipparchus.org](https://hipparchus.org) · **Apache-2.0** (Documented).
- **Capabilities:** Actively maintained successor to Apache Commons Math; modular artifacts for statistics/hypothesis tests (`hipparchus-stat`), OLS/GLS regression & curve fitting (`hipparchus-fitting`), optimization (`hipparchus-optim`), 1D/ND FFT (`hipparchus-fft`), and Linear/Extended/Unscented Kalman Filters (`hipparchus-filtering`) (Documented).
- **Inputs / Outputs:** `double[]` / `RealVector` / `RealMatrix` -> summary statistics, p-values, fitted parameters, complex spectra, filtered state + covariance matrices (Documented).
- **Constraints & Resources:** Pure Java, zero native dependencies, deterministic CPU execution (Documented).
- **Compositional Leverage:** Strong foundational math layer for state estimation (Kalman tracking of noisy signals), linear regression baselines, and statistical tests.

#### 5. EJML (Efficient Java Matrix Library)
- **Source & License:** [ejml.org](https://ejml.org) · **Apache-2.0** (Documented).
- **Capabilities:** Dense and sparse real/complex linear algebra, LU/QR/Cholesky/Eigen decompositions, SVD, pseudo-inverse, and linear solvers (Documented).
- **Inputs / Outputs:** `DMatrixRMaj` (procedural, zero-allocation reuse) or `SimpleMatrix` -> decomposed factors, singular values, least-squares solutions (Documented).
- **Constraints & Resources:** Pure Java, single-threaded by design, tuned to minimize GC pressure via procedural buffer reuse (Documented).
- **Compositional Leverage:** Ideal building block for PCA/SVD projection, ridge regression, Mahalanobis distance, and linear contextual bandits (LinUCB) without native BLAS setup.

#### 6. ONNX Runtime Java (`com.microsoft.onnxruntime:onnxruntime`)
- **Source & License:** [onnxruntime.ai](https://onnxruntime.ai) · **MIT** (Documented).
- **Capabilities:** CPU inference for neural and classical ML models exported from Python (`scikit-learn`, `LightGBM`, `XGBoost` via `skl2onnx` / `onnxmltools`) (Documented).
- **Inputs / Outputs:** Named `OnnxTensor` (typically `float[][]` for classical tabular pipelines) -> predicted label tensors and probability maps/tensors (Documented).
- **Constraints & Resources:** Bundles native Windows x64 CPU binaries in the JAR; **requires Visual C++ 2019 (or newer) Redistributable** on Windows (`UnsatisfiedLinkError` if missing) (Documented).
- **Compositional Leverage:** High when an owner or developer trains a tabular GBDT/pipeline offline and runs fast native CPU inference locally inside Java.

#### 7. JDSP (`com.github.psambit9791:jdsp:3.1.1`) & JTransforms (`com.github.wendykierp:JTransforms:3.2`)
- **Sources & Licenses:** [jdsp.dev](https://jdsp.dev) / [github.com/psambit9791/jdsp](https://github.com/psambit9791/jdsp) (**MIT**); [github.com/wendykierp/JTransforms](https://github.com/wendykierp/JTransforms) (**BSD-2-Clause**) (Documented).
- **Capabilities:** JDSP provides `Butterworth` IIR filters, `Savgol` (Savitzky-Golay smoothing/derivatives), STFT, DCT, and `FindPeaks` (prominence/height/distance) (Documented). JTransforms provides multithreaded pure-Java FFT/DCT/DST/DHT on `float[]`/`double[]` (Documented).
- **Constraints & Resources:** Pure Java, zero native dependencies (Documented). JTransforms scales across CPU cores for larger transforms (Documented).
- **Compositional Leverage:** Clean signal-feature extraction pipeline: filter/smooth (`JDSP`) -> spectral/peak summary (`JTransforms` / `FindPeaks`) -> feed features into `Tribuo`, `RCF`, or `DataSketches`.

---

### B. Java 25 Platform Primitives (Zero External Dependencies)

- **Foreign Function & Memory (FFM) API (JEP 454, finalized):** Off-heap `MemorySegment` buffers (>2 GB, zero-GC) and safe native downcalls without JNI boilerplate (Documented). Enables direct use of local C libraries (e.g., OpenBLAS, KissFFT) when pure Java is insufficient.
- **Vector API (JEP 508, 10th Incubator in Java 25):** Explicit SIMD (`AVX2`, `AVX-512`, ARM NEON) over `float[]`/`double[]` and `Float16` arithmetic (Documented). Requires `--add-modules jdk.incubator.vector` JVM flag (Documented). Useful for custom inner-loop kernels (cosine similarity, dot products, Euclidean distances, window convolutions) at near-native speed (Estimate).

---

### C. Copyleft (GPLv3) Libraries (Flagged for License Review)

These offer broad capabilities in Java/Java 25, but carry **GPLv3** copyleft obligations unless licensed commercially:
- **Smile (`haifengl/smile`):** [github.com/haifengl/smile](https://github.com/haifengl/smile) · **GPLv3 / Commercial** (v3.x–v7.x; v5–v7 target Java 25 and use FFM for `libopenblas.dll` on Windows with pure-Java fallback) (Documented). Covers UMAP, t-SNE, Isolation Forest, GMM, Spectral clustering, GBDT, and `smile.timeseries` (AR, ARMA, ARIMA, SARIMA, ETS, VAR) (Documented).
- **MOA (`nz.ac.waikato.cms.moa:moa`):** [mvnrepository.com/artifact/nz.ac.waikato.cms.moa/moa](https://mvnrepository.com/artifact/nz.ac.waikato.cms.moa/moa) · **GPLv3** (Documented). Streaming Hoeffding Trees, Hoeffding Adaptive Trees, and **ADWIN** concept-drift detection (Documented).
- **TarsosDSP (`JorenSix/TarsosDSP`):** [github.com/JorenSix/TarsosDSP](https://github.com/JorenSix/TarsosDSP) · **GPLv3** (Documented). Pure-Java real-time audio pipelines, YIN/MPM pitch, onset detection, MFCC, WSOLA (Documented).

---

## 4. Prioritized Candidates by Usefulness & Feasibility

| Priority | Technique / Artifact | Primary Role | Feasibility & Why |
|---|---|---|---|
| **1 (Immediate)** | **Apache DataSketches** (`KLL`, `TDigestDouble`, `FrequentItems`) | Streaming baselines, quantiles, heavy hitters, tail normalization | Pure Java, Apache-2.0, compact summaries with sketch-specific size and accuracy, mergeable across runs (Documented) |
| **1 (Immediate)** | **Amazon Random Cut Forest** (`randomcutforest-core`) | Streaming anomaly detection, imputation, shingled forecasting | Pure Java, Apache-2.0, single incremental state handles 4 tasks (Documented) |
| **1 (Immediate)** | **Tribuo** (`tribuo-*`) | Local tabular classification, regression, K-Means/HDBSCAN, One-Class SVM | Pure Java core, Apache-2.0, strong typing + provenance + ONNX/XGBoost bridge (Documented) |
| **1 (Immediate)** | **Hipparchus + EJML** | Kalman/EKF/UKF tracking, OLS/curve fitting, SVD/PCA, linear solvers | Pure Java, Apache-2.0, deterministic, zero-GC procedural option (Documented) |
| **2 (High-Value)** | **JDSP + JTransforms** | Butterworth/Savitzky-Golay filtering, STFT/FFT, peak detection | Pure Java, MIT/BSD-2-Clause; turns raw temporal signals into compact features (Documented) |
| **2 (High-Value)** | **ONNX Runtime Java** | Fast CPU inference for externally trained `skl2onnx`/GBDT pipelines | MIT, bundled Windows x64 CPU native lib; requires VC++ 2019+ Redistributable (Documented) |
| **2 (High-Value)** | **Java 25 Vector API + FFM** | SIMD distance/dot-product kernels & off-heap numeric buffers | Built into Java 25; Vector API needs incubator flag (Documented); speedup is an Estimate |
| **3 (Conditional)** | **Smile / MOA / TarsosDSP** | ARIMA/ETS/UMAP, Hoeffding/ADWIN drift, audio MFCC/pitch | Rich capabilities, but **GPLv3** conflicts with permissive-only distribution (Documented) |

---

## 5. Material Gaps, Uncertainties & Next Verification Steps

1. **Conformal Prediction & Post-Hoc Probability Calibration:** Tribuo does not ship standalone Platt scaling, isotonic regression, or inductive conformal prediction wrappers (Documented). *Mitigation:* Split conformal prediction (computing non-conformity quantiles on a held-out calibration split using `DataSketches` or sorted residuals) is a small, model-agnostic wrapper over Tribuo or ONNX outputs, but its calibration behavior on small owner datasets is **Untested**.
2. **Permissive Pure-Java Time-Series & Drift Primitives:** Without GPLv3 libraries (`Smile` for ARIMA/ETS, `MOA` for ADWIN), pure-Java permissive coverage lacks out-of-the-box seasonal decomposition (STL), Matrix Profile, and ADWIN. *Mitigation:* Combine `RCF` shingling, `Hipparchus` Kalman/OLS, and simple Page-Hinkley / EWMA / KS-test changepoint checks (implemented over `DataSketches`), or run exported models via ONNX.
3. **Windows Runtime Dependencies:** `onnxruntime` requires VC++ 2019+ Redistributable on Windows; `Smile` with OpenBLAS requires `libopenblas.dll` on `PATH` (Documented). Pure-Java libraries (`Tribuo`, `RCF`, `DataSketches`, `Hipparchus`, `EJML`, `JDSP`, `JTransforms`) avoid native deployment issues entirely.
4. **Untested Resource & Latency Baselines:** Memory footprint, cold-start latency, and SIMD throughput on target Windows commodity CPUs are **Untested** and should be benchmarked in a bounded verification task if selected for Stage 1.
