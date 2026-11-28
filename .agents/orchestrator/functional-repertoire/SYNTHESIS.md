# Initial functional repertoire — comparative synthesis

Plan [#18](https://github.com/DidacLL/escorIA/pull/18). Proposal for engineer acceptance, not an accepted specification. Basis: `234451b16b431530630b7f1b09e038c4575a83fd`; [brief](BRIEF.md); the independent [composition](../../worker/functional-repertoire/proposal-composition.md), [cost](../../worker/functional-repertoire/proposal-cost.md) and [heterogeneity](../../worker/functional-repertoire/proposal-heterogeneity.md) proposals and their four linked research reports. NORTHSTAR, STAGE-1 and CALLABLES govern the selection.

## Comparative decisions

All three proposals connect real computer inputs/effects to reusable computational contributions, including retained information, semantic retrieval/selection, extraction, transformation, example-based learning, OCR and recorded speech. Their common dependency strategy is a substantial Java baseline, one multilingual encoder, focused recognition tools and an optional shared compact generator. The distinct perspectives help resolve the following choices; agreement alone is not the reason for inclusion.

| Question | Comparison | Recommendation and trade-off |
|---|---|---|
| Expose representations? | Composition selects it; heterogeneity supports it for retained experiments; cost uses vectors mainly inside retrieval/comparison. | Expose generation of a reusable text representation when the owner can retain and inspect it. Keep internal encoding/tokenization private where not useful. Different vector spaces are not interchangeable. This enables independent preparation and reuse at modest marginal implementation cost. |
| Numeric computation | Composition emphasizes deviation; heterogeneity estimation; cost both. | Select estimation from observations, with simple deviation checks initially composed from estimates and ordinary Java criteria. Do not select general anomaly detection/forecasting families. This preserves quantitative experiments without duplicating simple arithmetic as Operations. |
| Structural computation | Composition and heterogeneity select joint matching; cost favors simple grouping and defers assignment. | Select bounded correspondence between two collections, allowing unmatched items. Exact keys provide a baseline; joint assignment adds something independent choosing cannot do when alternatives compete. Defer separate grouping/clustering; basic grouping remains ordinary Java. |
| Recognition | All include OCR and transcription; speech adds another native/model integration. | Include both as distinct material sources; select one recorded-audio recognizer initially, not a live voice stack. OCR first if sequencing is needed; transcription is not contingent on generative inference. |
| Semantic discrimination | Composition and heterogeneity discuss cross-encoders/NLI/span models; cost defers extra runtimes/artifacts. | Compare cheap lexical methods, one suitable multilingual encoder and, where useful, a bounded optional generator first. Additional specialized text models remain candidates for concrete deficiencies, not separate mandatory integrations. |
| Generative breadth | All include bounded choice/extraction and text transformation, with optional generation. | Keep summary and reformulation distinct and offer non-generative implementations where their actual meanings fit. Optional local generation adds flexible wording and judgment. Do not claim arbitrary paraphrase from templates or semantic correctness from constrained decoding. |
| Ordinary functionality | Strong convergence, including desktop acquisition and actual effects; all avoid broad UI automation. | Include targeted file/document, application, program, clipboard/screen, observation and owner interaction contributions. Use existing tools, not a generalized integration framework. |

## Recommended initial repertoire

Rows express functional contributions, not a mandatory number of families or Java interfaces. Related calls grouped in a row remain distinct where their outcomes differ. Initial options are plausible implementation paths for detailed design, not selected dependency versions or claims of tested suitability.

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
| Classify using retained examples | Assign new material to established labels using examples collected or supplied earlier. | Nearest labeled examples, lexical or encoder similarity; sparse naive Bayes if worthwhile. Not identical to choosing among arbitrary alternatives. |
| Summarize | Reduce supplied material for a specified focus. | Extractive sentence ranking/deduplication; optional bounded abstractive generation. Evaluate retained facts. |
| Reformulate | Express supplied information for a different specified form or purpose. | Templates/dictionaries for supported transforms; optional compact instruction model for flexible wording. |
| Estimate quantity | Derive a useful numeric estimate from supplied observations. | Simple baselines, robust statistics or regression in Java; Commons Math if warranted. Deviation against a defined baseline can be composed. |
| Match corresponding items | Find correspondences between collections, including unmatched items; handle competing pairings jointly. | Exact keys; weighted pair evidence and bounded assignment (focused algorithm or JGraphT). Compare against greedy matching on conflicting pairings. |
| Recognize image text | Recover text from supplied images/pages for use by the textual repertoire. | Tesseract with relevant fast language packs and focused adapter; use native document text instead where available. |
| Transcribe supplied speech | Recover spoken text from a recording for subsequent retrieval/extraction. | Vosk small models via Java API or whisper.cpp tiny/base; supported audio decoding, FFmpeg only if justified. Select one initial recognizer. |

### Implementation economy

- Reuse ordinary lexical/numeric code across contributions; do not expose every helper as an Operation. For semantic comparison and retrieval, evaluate one multilingual MiniLM or E5-small encoder via CPU ONNX Runtime Java with matching preprocessing; the model objective determines which tasks it actually supports. Quantized artifacts around 118 MB reported in research are download sizes, not RAM or latency measurements.
- Focus document parsing and Windows activation on useful supported formats/identities. Keep common callable meanings independent of platform-specific implementations. Desktop capture and clipboard require the appropriate session.
- Use one OCR adapter and one recorded-speech recognition path. Vosk small English/Spanish/Catalan downloads are roughly 39–42 MB according to the research; reported runtime RAM is separate. No universal model loading or media service is implied.
- Optional generation: a compact local instruction model (e.g. Qwen3-0.6B GGUF via llama.cpp) can support several bounded contributions without multiple inference stacks. The reported 639 MB Q8_0 artifact is not a resource or quality guarantee. Keep the application and non-generative contributions usable without it. Do not require all alternatives or all resources to be simultaneously resident.
- Defer separate general grouping/clustering, generic solvers, broad forecasting/anomaly detection, open-ended candidate generation, translation/vision classification, continuous capture and general desktop automation. Revisit when their distinct experimental value warrants the additional cost. No generalized scheduler, vector store, or agent framework is implied.

## Compositional value

These are illustrative experiments, not Stage 2 feature decisions.

- Discover actual file/application identities; compare or rank descriptions; choose an original alternative using lexical, learned or optional generative methods; launch or open it. Compare alternative techniques and a Routine at the same decision boundary.
- Earlier, acquire native document text, OCR or transcripts; extract or summarize material and retain text/representations and source references. Later, retrieve, rank, extract supporting evidence and open the original. Compare preparation costs and later usefulness against scanning raw material.
- Retain owner-supplied aliases or labeled examples where useful; classify later observations and apply an ordinary effect. Learning from use is explicit data reuse, not recurring approval.
- Read a document/clipboard; extract source evidence; normalize values in Java; reformulate for a requested purpose; write or copy the result. Compare fidelity, not just syntax.
- Obtain real file/process observations, retain successive records, match corresponding items, estimate a quantity and compare with a stated criterion. On competing matches, compare independent greedy choices against joint correspondence. This gives non-language computation a useful place alongside textual contributions.

## Material uncertainties and acceptance

Research and proposals establish plausible implementations, not target-machine measurements. Verify actual CPU-only Windows cold/warm latency, total JVM/native memory, installed footprint, language accuracy and resource contention. Compare lexical and semantic selection with absent answers and ambiguous alternatives, extraction/summary fidelity, recognition errors and downstream evidence recovery. Validate actual application activation and desktop/session behavior; verify selected artifact versions, compatibility and redistribution licenses. These inform detailed design and implementation choice; they are not new acceptance criteria or a demand to benchmark every candidate now.

Engineer acceptance requested for the repertoire and rationale, particularly inclusion of recorded speech and bounded joint matching, independent reusable representation, estimation rather than separate deviation/grouping Operations, and an optional shared generator rather than mandatory extra text models. On acceptance, publish the selected contributions in documentation/design/ for Operation detailed design. Exact contracts, model/dependency selection and application implementation remain outside this Plan.
