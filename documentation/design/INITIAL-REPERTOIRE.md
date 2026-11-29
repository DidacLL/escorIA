# Initial Stage 1 repertoire

Accepted by the engineer on 28 November 2026: the [PR #18 recommendation](https://github.com/DidacLL/escorIA/blob/2110d072575d85daed57531bc27b882cac9443e8/.agents/orchestrator/functional-repertoire/SYNTHESIS.md) with the two additions and alternative implementations from [PR #33's comparative synthesis](https://github.com/DidacLL/escorIA/blob/aad7a1e701ccc1f42c1330af17c302e7f6d1e92e/.agents/orchestrator/computational-discovery/SYNTHESIS.md). This is the accepted functional selection and its original implementation options. The [integrated Operation specifications](operations/README.md) select the actual Stage 1 Java contracts, algorithms and implementations; use those when implementing, rather than reopening the options below.

### Ordinary Operations

| Contribution | Useful outcome and rationale | Initial implementation options |
|---|---|---|
| Discover files; inspect selected properties | Actual paths, size, type and timestamps; candidates and observations for later work. | JDK NIO traversal and attributes; define scope and partial failure. |
| Obtain document text and page images | Usable text from specified documents, preserving source association where meaningful; render image-only pages for recognition. | JDK readers, PDFBox; focused Office parsing (POI or selected Tika parsers) for useful formats. Do not promise universal format/layout recovery. |
| Read/write ordinary retained information; copy/move files | Retrieve or retain explicitly chosen data and apply actual file effects. | JDK NIO; caller chooses representation, destination and collision behavior. Rename is a move. |
| Discover launchable applications | Real launch identities and display descriptions, enabling selection among actual alternatives. | Windows Start app catalogue and configured executables; discovery is not exhaustive. |
| Launch selected application; open file or URI | Dispatch the selected identity or registered-handler action; report known outcome. | ProcessBuilder, AWT Desktop and focused Windows activation for packaged apps. Distinguish launch from application-level success. |
| Run specified program | Obtain output and exit outcome from existing CLI functionality. | ProcessBuilder with applicable arguments, output handling and time bounds. Purpose-specific wrappers may be useful. |
| Exchange clipboard text; obtain supplied image or requested screen region | Explicit acquisition or delivery of material across applications and pixels for OCR. | AWT Clipboard/Robot, ImageIO; verify owner desktop availability. |
| Observe processes and selected system properties | Actual process identities, memory/disk observations useful for quantitative or contextual composition. | ProcessHandle, JDK management/NIO APIs; focused OSHI/native queries only when needed. |
| Obtain owner answer or choice | Return requested information or selected original alternative to the originating work. | Existing Stage 1 interaction mechanism; retain useful answers explicitly if appropriate. |

### Computational Operations

| Contribution | Meaning and compositional rationale | Initial implementation options |
|---|---|---|
| Compare | Evaluate two items on a specified basis; evidence for decisions or correspondence. | Exact/normalized comparison, edit distance, token overlap; compatible semantic comparison using a multilingual encoder. Similarity measures need meaningful interpretation. |
| Represent text | Produce a reusable representation for subsequent computations. | Sparse lexical vectors or selected encoder output; keep representation method and compatible consumers identifiable. |
| Retrieve | Find relevant existing references/passages from a specified collection. | Lexical scan; scan prepared compatible vectors; Lucene/BM25 only if repeated-search benefit justifies index cost. |
| Rank | Order supplied alternatives for a criterion while preserving identity. | Lexical or weighted scoring; encoder similarity where it fits. |
| Choose | Resolve one of the supplied alternatives or no resolution. | Exact aliases, lexical/semantic ranking-based selection, Routine combining evidence; optional constrained label choice. |
| Judge evidence against a criterion | Evaluate specified condition using supplied material; useful independently or in a choice. | Rules and thresholds; bounded textual judgment with an appropriate model when necessary. Textual support is not truth; relevance and entailment differ. |
| Extract source evidence | Locate requested information present in supplied material, retaining source association where useful. | Regex/dictionaries/parsers; optional model selecting supplied spans or validated source evidence; consider specialized extraction if actual benefit warrants it. Normalization is ordinary code. |
| Classify using retained examples | Assign new material to established labels using examples collected or supplied earlier. | Nearest labeled examples, lexical or encoder similarity; sparse fitted classifiers (e.g. naive Bayes or linear classification) as alternatives. Not identical to choosing among arbitrary alternatives. |
| Summarize | Reduce supplied material for a specified focus. | Extractive sentence ranking/deduplication; optional bounded abstractive generation. Evaluate retained facts. |
| Reformulate | Express supplied information for a different specified form or purpose. | Templates/dictionaries for supported transforms; optional compact instruction model for flexible wording. |
| Estimate quantity | Derive a useful numeric estimate from supplied observations. | Simple baselines, robust statistics or regression in Java; exact or incrementally prepared numerical baselines (e.g. quantile sketches where justified). Deviation against a defined baseline can be composed. |
| Match corresponding items | Find correspondences between collections, including unmatched items; handle competing pairings jointly. | Exact keys; weighted pair evidence and bounded assignment (focused algorithm or JGraphT). Compare against greedy matching on conflicting pairings. |
| Recognize image text | Recover text from supplied images/pages for use by the textual repertoire. | Tesseract with relevant fast language packs and focused adapter; use native document text instead where available. |
| Transcribe supplied speech | Recover spoken text from a recording for subsequent retrieval/extraction. | Vosk small models via Java API or whisper.cpp tiny/base; supported audio decoding, FFmpeg only if justified. Select one initial recognizer. |
| Identify edits between text versions | Return inserted, removed and replaced ranges between ordered text lines; useful for reprocessing changed material and reusing earlier results elsewhere when valid. | Myers diff via java-diff-utils or a focused algorithm; repeated lines may admit different valid alignments. |
| Construct a feasible allocation | Allocate items with demands to eligible destinations under shared capacities; distinguish proven infeasibility from search stopped without an answer. | Bounded direct Java search or Choco where justified. Check capacity and eligibility; search cost can grow exponentially. |

## Selection rationale and boundaries

Use real computer inputs and effects, complementary computational outcomes, alternative implementations where meaningful, and reuse of earlier computation. Prefer straightforward Java techniques and focused dependencies. A multilingual encoder can support several compatible semantic contributions and reusable representations; text recognition and one recorded-speech path add distinct input modalities. A compact local generator is optional and may supply several bounded contributions, but the application remains useful without an LLM. A template is not an arbitrary paraphraser; representation compatibility and semantic contract compatibility matter. Choose useful initial implementations, not every research alternative.

Fitted classification and incrementally prepared numerical baselines are alternatives within the selected contributions, not extra application subsystems. Allocation is bounded to the stated shared-capacity problem. Separate general clustering, forecasting/anomaly detection, generic constraint languages/solvers, open-ended candidate generation, translation, additional vision models, speech synthesis, continuous capture and general desktop automation remain outside this initial selection. Ordinary Java code and libraries remain available to Routines. The repertoire is extensible.

CPU-only usefulness, resource suitability, open-source distribution, Java 25 integration and Windows-first verification with OS-independent common semantics govern detailed design. The selected specifications and [readiness checks](READINESS.md) record concrete decisions, existing feasibility evidence and the remaining tests of actual implementation. No performance guarantee or minimum machine specification is established by selection. See [technology](TECHNOLOGY.md), [callable design](CALLABLES-TECHNICAL.md), and the [technical feasibility Plan](https://github.com/DidacLL/escorIA/pull/19).
