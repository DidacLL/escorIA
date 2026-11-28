# Computational Discovery: Generative and Sequence Computation

**Scope:** Evidence-led discovery of deployable generative and sequence models, non-chat architectures, specialized decoding techniques, and inference interfaces viable on a **Java 25 host** running on **ordinary, CPU-only Windows hardware** under owner control.

**Evidence labels used throughout:**
- **[Documented]** — directly reported in upstream documentation, model cards, or peer-reviewed/technical literature.
- **[Estimate]** — hardware/throughput projection derived from documented parameter counts, quantization ratios, or comparable CPU profiles.
- **[Untested]** — suitability or exact behavior not yet verified on the target Java 25 / Windows CPU environment.

---

## 1. Prioritized Landscape of Techniques and Artifacts

### Priority 1: Grammar- and Schema-Constrained Small Language Models (SLMs)

Rather than relying on unconstrained chat generation, small open-weight causal LMs (0.5B–4B parameters) paired with **grammar-constrained decoding** act as bounded, typed semantic transformers.

- **Concrete artifacts:**
  - **Engine:** [`ggml-org/llama.cpp`](https://github.com/ggml-org/llama.cpp) (`llama-server` / `llama-cli`), supporting GBNF (GGML BNF) grammars and automatic JSON Schema compilation (`--json` / `response_format: {type: "json_schema"}`), plus `n_probs` for token-level log-probabilities **[Documented]**.
  - **Constrained decoding engines:** [XGrammar](https://arxiv.org/abs/2411.15100) (Dong et al., 2024; splits vocabulary into context-independent pre-checked tokens and pushdown-automaton context-dependent tokens) and [llguidance](https://github.com/guidance-ai/llguidance) (Microsoft/Guidance AI; derivative-based lazy lexer + Earley parser, microsecond-scale per-token masking overhead) **[Documented]**.
  - **Models (GGUF `Q4_K_M`):**
    - `Qwen3` (`0.6B`, `1.7B`, `4B`): ~0.40–0.45 GB file (~1.0–1.5 GB RAM) for 0.6B; ~1.1–1.2 GB file (~2.0–2.5 GB RAM) for 1.7B; ~2.4–2.6 GB file (~3.5–4.5 GB RAM) for 4B **[Estimate]**. Note: `Qwen3` "Thinking Mode" emits hidden reasoning tokens before final output, increasing time-to-first-visible-token **[Documented]**.
    - `SmolLM2-1.7B`: ~1.1–1.2 GB `Q4_K_M`, ~2.0–2.5 GB total RAM **[Estimate]**.
    - `Gemma 3` (`1B` text-only, `4B` multimodal, 128K context) **[Documented]**.
    - `Phi-4-mini-instruct` (`3.8B`, MIT license, 128K context, ~2.5 GB `Q4_K_M`) **[Documented]**.
- **Actual I/O:** `(prompt/context + GBNF/JSON schema + sampling params)` → `(schema-valid text/JSON + optional top-k token logprobs + timing/token counts)`.
- **Execution & resource constraints:**
  - CPU decode is **memory-bandwidth bound**: every generated token streams quantized weights from system RAM to CPU cache **[Documented]**.
  - Typical multi-core DDR4/DDR5 CPU decode estimates (`Q4_K_M`): 40–80+ tok/s (`0.6B`), 20–40 tok/s (`1.7B`), 10–22 tok/s (`4B`) **[Estimate]**.
  - Complex GBNF grammars add per-step logit-masking overhead on CPU; keeping schemas concise avoids sampling bottlenecks **[Documented]**.
- **Compositional leverage:** Eliminates downstream parse failures in Java; enables deterministic schema validation, confidence gating via `n_probs`, and safe composition with deterministic Operations.
- **Why Priority 1:** Highest generality-to-footprint ratio; directly turns unreliable small models into typed software components.

---

### Priority 2: Input-Grounded Acceleration and KV-Cache Persistence

CPU-only viability changes substantially when computation is **reused across calls** or **grounded in existing text** rather than regenerated from scratch.

- **Concrete techniques & artifacts:**
  - **Prompt Lookup Decoding (n-gram speculation):** Introduced by [Saxena (2023)](https://github.com/apoorvumang/prompt-lookup-decoding) and implemented in `llama.cpp` (`--lookup`, `ngram-simple`, `ngram-map-k`, `ngram-mod`) **[Documented]**. Matches n-grams in the prompt buffer to propose candidate token sequences verified in a single target forward pass.
  - **KV-Cache / Prompt Prefix Reuse:** `llama-server` `cache_prompt` and slot management (`/slots`) skip redundant prefill computation when sharing system prompts, few-shot examples, or retained document prefixes **[Documented]**.
- **Actual I/O:**
  - Prompt Lookup: `(prompt buffer + current suffix)` → `(draft token span)` → `(single-pass verified tokens)`.
  - Prefix caching: `(prompt prefix + cached slot state)` → `(incremental decode without full re-prefill)`.
- **Execution & resource constraints:**
  - Prompt Lookup requires **zero auxiliary draft model RAM** (unlike standard two-model speculative decoding, [Leviathan et al., 2023](https://arxiv.org/abs/2211.17192)) **[Documented]**.
  - When combined with GBNF/JSON schemas, drafted n-grams are filtered against grammar rules; tasks mirroring input keys or text spans retain higher acceptance **[Documented]**.
  - Slot/KV caching trades RAM (proportional to context length and concurrent slots) for prefill latency savings **[Documented]**.
- **Compositional leverage:** Directly enables **Delayed Reasoning Effort (DRE)** — pre-processing retained owner documents into cached KV states before interactive use, and accelerating local RAG/editing/extraction pipelines on CPU.
- **Why Priority 2:** Zero-weight-overhead speedup for the exact workload (local files, retained context, structured extraction) most common in a personal assistant.

---

### Priority 3: Non-Chat Encoder-Decoder Seq2Seq Models

Dedicated encoder-decoder architectures avoid chat-template overhead, multi-turn framing, and verbose conversational drift for bounded sequence transformations.

- **Concrete artifacts:**
  - **Instruction seq2seq:** `Flan-T5` (`Base` ~250M, `Large` ~780M) **[Documented]**.
  - **Neural Machine Translation (NMT):** `OPUS-MT / MarianMT` (~70M–300M, mostly CC-BY 4.0) and `NLLB-200-distilled-600M` (200 languages, CC-BY-NC 4.0) **[Documented]**.
- **Actual I/O:** `(task-prefixed source text or language pair + source text)` → `(target sequence)`.
- **Execution & resource constraints:**
  - Under **CTranslate2** (`INT8` quantization, greedy decoding `beam_size=1`):
    - `OPUS-MT / MarianMT`: ~200–500 MB RAM, ~10–30 ms per sentence on CPU **[Documented/Estimate]**.
    - `NLLB-200-distilled-600M`: ~1.2–1.5 GB RAM, ~50–200 ms per sentence on AVX-512 CPU **[Documented]**.
    - `Flan-T5-Base / Large`: ~0.5 GB / ~1.5 GB RAM (`INT8` CTranslate2), >2x faster than Hugging Face PyTorch on CPU **[Documented]**.
  - **Critical Java 25 integration constraint:** CTranslate2 is C++/Python with **no official Java bindings or Maven artifacts** **[Documented]**. Using it from Java 25 requires either a local CLI/HTTP sidecar, custom JNI/FFM bindings, or exporting models to **ONNX Runtime** (`com.microsoft.onnxruntime:onnxruntime`), where encoder-decoder autoregressive loops require separate encoder/decoder session management **[Documented]**.
- **Compositional leverage:** Fast, deterministic-leaning (`beam_size=1`) primitives for translation, normalization, short-text rewriting, and classification-by-generation without loading a multi-GB chat LLM.
- **Why Priority 3:** Extremely fast and low-RAM on CPU, but integration friction with Java 25 is higher than `llama.cpp` or ONNX.

---

### Priority 4: Local Speech Sequence Generation (STT and TTS)

Audio-to-text and text-to-audio sequence models run comfortably on commodity CPUs and expand assistant I/O without cloud APIs.

- **Concrete artifacts:**
  - **Speech-to-Text (STT):** [`ggml-org/whisper.cpp`](https://github.com/ggml-org/whisper.cpp) (`tiny` 39M, `base` 74M, `small` 244M in GGML/GGUF `q5_0`/`q8_0`) **[Documented]**.
  - **Text-to-Speech (TTS):** **Piper** (VITS-based ONNX, 20–60 MB models) and **Kokoro-82M** (StyleTTS2-based ONNX, ~169 MB quantized / ~330 MB full) **[Documented]**.
- **Actual I/O:**
  - STT: `(16 kHz PCM audio)` → `(timestamped text segments + language)`.
  - TTS: `(text + voice ID)` → `(PCM/WAV audio)`.
- **Execution & resource constraints:**
  - `whisper.cpp` on desktop/laptop CPU: `tiny` ~200–300 MB RAM (>15–20x real-time); `base` ~400–500 MB RAM (~8–12x real-time); `small` ~1.0–1.2 GB RAM (~0.15–0.3 RTF, i.e., 3–6x real-time) **[Documented/Estimate]**.
  - Piper can run locally with a selected voice. Runtime memory and synthesis time on the target CPU are unmeasured.
  - `Kokoro-82M` ONNX: ~400–600 MB RAM, ~3–5x real-time on desktop CPU (near 1x on constrained dual-core ARM) **[Documented]**.
- **Compositional leverage:** Asynchronous transcription of voice notes/recordings (DRE) into retained text for downstream indexing or extraction; offline spoken notifications/briefings.
- **Why Priority 4:** Mature C++/ONNX artifacts with low RAM; high practical value if audio I/O is desired, though secondary to core text/structured operations.

---

### Priority 5: Fill-in-the-Middle (FIM) Code and Template Completion

- **Concrete artifacts:** `Qwen2.5-Coder` (`0.5B`, `1.5B` GGUF) with native FIM tokens (`<|fim_prefix|>`, `<|fim_middle|>`, `<|fim_suffix|>`) **[Documented]**.
- **Actual I/O:** `(prefix + suffix)` → `(interpolated middle sequence)`.
- **Execution & resource constraints:** Same GGUF CPU profile as `0.6B`–`1.7B` SLMs (~1–2.5 GB RAM).
- **Compositional leverage:** Non-chat insertion into structured files, Java Routine snippets, or owner templates without full-file regeneration.

---

### Priority 6: Verification-Guided and Multi-Sample Decoding (System-Level Compensation)

- **Techniques:** Best-of-N sampling, self-consistency ([Wang et al., 2023](https://arxiv.org/abs/2203.11171)), and generate-then-verify loops using deterministic checkers (JSON schema, regex, Java compiler, unit assertions) or `n_probs` confidence thresholds.
- **Execution & resource constraints:** Multiplies CPU compute linearly with *N*, making it **unsuitable for synchronous interactive latency** on CPU for >1.7B models, but **well-suited for background/deferred execution (DRE)** **[Estimate]**.
- **Compositional leverage:** Directly tests the core thesis of trading background system engineering (multiple cheap samples + deterministic verification) for larger model scale.

---

## 2. Java 25 Integration Interfaces on Windows CPU

| Interface Path | Concrete Implementations | Mechanism | Windows / Java 25 Constraints |
|---|---|---|---|
| **Local HTTP / Process Sidecar** | `llama-server` (`llama.cpp`), `whisper-server`, Piper CLI | Out-of-process native binary over `localhost` HTTP/JSON or stdin/stdout | Zero JVM GC/off-heap interference; native AVX2/AVX-512; clean process lifecycle & crash isolation **[Documented]**. |
| **ONNX Runtime Java + GenAI** | `com.microsoft.onnxruntime:onnxruntime`, `onnxruntime-genai` (`ai.onnxruntime.genai.*`) | Official/community Maven JARs + native `.dll` (`onnxruntime.dll`, `onnxruntime-genai.dll`) | Native DLL path management on Windows; requires `genai_config.json` exports for autoregressive LLMs **[Documented]**. |
| **JNI Native Bindings** | `de.kherud/java-llama.cpp` | JNI wrapper around `llama.cpp` with prebuilt Windows x64 `jllama.dll` | In-process speed without HTTP overhead, but native crash can bring down the JVM host **[Documented]**. |
| **Java 25 FFM (`java.lang.foreign`)** | Custom `jextract` bindings to `llama.cpp` / ONNX C API | Finalized off-heap `MemorySegment` + direct C downcalls | No JNI boilerplate; requires maintaining native `.dll` builds and C ABI bindings **[Documented]**. |
| **Pure-JVM Vector API** | [`tjake/Jlama`](https://github.com/tjake/Jlama), [`mukel/Llama3.java`](https://github.com/mukel/Llama3.java) | Pure Java GGUF/safetensors + `jdk.incubator.vector` SIMD | Zero native C++ dependencies; **requires `--add-modules jdk.incubator.vector` (and `--enable-preview` where applicable)** in Java 25, plus JVM heap/off-heap tuning; slower than `llama.cpp` C++ kernels **[Documented/Untested]**. |

---

## 3. Plausible Compositional Patterns

1. **Constrained Extract → Deterministic Validate → Persist:** `llama-server` (`Qwen3-1.7B` + `json_schema` + `n_probs`) extracts typed fields from local text; Java validates invariants and stores retained state.
2. **DRE Prefix Pre-Warming → Fast Interactive Query:** Background task feeds owner context into `llama-server` with `cache_prompt: true`; later interactive calls reuse the KV state without paying prefill cost.
3. **Transcribe → Segment → Summarize/Extract:** `whisper.cpp` (`small`) converts audio to timestamped text; `Qwen3-1.7B` with `--lookup` (Prompt Lookup Decoding) summarizes or extracts action items grounded in the transcript.
4. **Cheap Generate-and-Test Loop (DRE):** `N` parallel/sequential samples from a `0.6B`–`1.7B` model + Java deterministic verifier (compiler, schema, rule check) replace a single brittle call to a larger model.

---

## 4. Material Gaps and Uncertainties

- **Java 25 + Vector API vs. `llama-server` on Windows CPU:** Exact tokens/sec and memory overhead of `Jlama` vs `llama-server` vs `onnxruntime-genai` on the target Windows CPU (AVX2 vs no AVX-512) are **[Untested]**.
- **GBNF + Prompt Lookup Decoding interaction:** Whether `--lookup` yields net CPU speedups when paired with strict JSON schemas on `0.6B`–`1.7B` models depends on schema verbosity and n-gram hit rate **[Untested]**.
- **Qwen3 Thinking Mode vs. GBNF:** How `Qwen3` reasoning tokens interact with strict `json_schema` / GBNF grammars (e.g., whether thinking blocks must be explicitly accommodated in the grammar or disabled) needs empirical verification **[Untested]**.
- **CTranslate2 on Windows Java:** No native Java binding exists; adopting `Flan-T5` or `NLLB-200` cleanly in Java 25 requires verifying ONNX Runtime export parity or accepting a Python/C++ sidecar **[Documented gap]**.
- **ONNX Runtime GenAI Maven currency:** Community Maven mirrors (`io.github.inference4j`) vs building Microsoft's `onnxruntime-genai` Java JARs from source on Windows need build verification **[Untested]**.
