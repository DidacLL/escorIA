# Text transformation — Stage 1 Operation specification

On Windows, a Java client used one local CPU model for source-quotation requests, summaries and reformulations through the same llama.cpp process. When configured, these optional implementations are available through the corresponding Operation contracts. [Windows proof](../../../.agents/worker/operation-design/windows-proof/REPORT.md) · [Integrated contracts](README.md)

Scope: extraction, summarization and reformulation contributions in [INITIAL-REPERTOIRE](../INITIAL-REPERTOIRE.md), following [CALLABLES-TECHNICAL](../CALLABLES-TECHNICAL.md) and [APPLICATION-TECHNICAL](../APPLICATION-TECHNICAL.md). Public types below belong to package `escoria.callable.text` on the shared callable API classpath. This specifies Stage 1 contracts for implementation, not already implemented runtime code.

## 1. Text and source association

Accept text already obtained by the caller, not file paths to be implicitly read. Plain Unicode text is the input domain; document layouts, pixels, audio and structured document parsing belong to acquisition/recognition. A caller can supply a document, page, transcript segment or other text as a part. Preserve the exact input string.

~~~java
public record TextPart(String sourceId, String text) {}
public record TextSpan(String sourceId, int start, int end, String text) {}
~~~

A source ID is a nonempty caller-supplied string, unique within a request. It identifies that supplied text snapshot, not necessarily a file. Offsets are zero-based, half-open Java `String` UTF-16 indices local to that part, and `text` equals `part.text().substring(start, end)`. Require nonempty spans within bounds that do not split surrogate pairs. No offset refers to original PDF bytes, screen coordinates or audio time. A caller retaining evidence must retain the matching text snapshot or a resolvable identity/version; the same path alone does not establish that the text is unchanged. For example, a caller can use a document path, digest and page number as the ID and keep that association itself. No new source repository or universal document type is required.

All record components are non-null, lists are immutable copies, source IDs unique, and input text must be well-formed Unicode. Empty lists/text are valid when there is no material. `languageTag` fields require a nonblank well-formed BCP 47 tag with a nonempty primary language (`Locale.Builder().setLanguageTag(languageTag).build()`); invalid arguments (including ill-formed BCP 47 tags, invalid bounds, unknown named mode or malformed regex) fail with `IllegalArgumentException`; direct invocation rejects invalid representations before starting. Unexpected computation, model transport/availability or invalid model output throws a descriptive exception, observed by the existing call boundary. An empty successful outcome is not evidence that the source contains nothing relevant.

Use the public records and interfaces in `escoria.callable.text` (each public type in its own file; `java.util.List` and `escoria.callable.OperationCall` imports). All installed implementations extend `Operation<I, O>`, with the core's `RuntimeBindings`, and implement the family interface only where indicated.

## 2. Extract source evidence

The desired contribution is to locate requested existing text, rather than generate a value and attribute it to a source. The initial deterministic and semantic variants deliberately expose different selectors. Pattern syntax and a natural-language request are not interchangeable.

~~~java
public record PatternExtractionRequest(
    List<TextPart> sources, String regex, int captureGroup, int maxMatches) {}
public record EvidenceRequest(
    List<TextPart> sources, String criterion, int maxMatches) {}
public record EvidenceResult(List<TextSpan> spans) {}
public interface ExtractEvidence
    extends OperationCall<EvidenceRequest, EvidenceResult> {}
~~~

Both results contain distinct nonempty source spans in input-part order, then increasing start/end order; at most maxMatches (>0), with no inferred normalized value. Overlaps are allowed if spans differ. A successful empty list means no span returned by this invocation. The cap bounds returned evidence, not proof of completeness. The caller chooses how to parse, normalize, combine or judge the evidence.

| ID | Contract | Direct input key | Initial implementation |
|---|---|---|---|
| `text.extract.regex` | standalone `PatternExtractionRequest -> EvidenceResult` | `PatternExtractionRequest.v1` | JDK `Pattern`/`Matcher` |
| `text.extract.literal` | `ExtractEvidence` | `EvidenceRequest.v1` | literal criterion matching, Unicode case-insensitive |
| `text.extract.qwen` | `ExtractEvidence` (optional) | `EvidenceRequest.v1` | constrained local generator selects candidate source excerpts |

**Regex:** compile the supplied Java pattern once per call; `captureGroup` is `0` for the complete match or `1..groupCount`. Visit each part with `Matcher.find()`; skip unmatched optional groups and zero-length captured spans; emit captured offsets/text directly. Stop at `maxMatches`. For the literal implementation, treat the criterion as a literal phrase and search with `Pattern.quote` and `CASE_INSENSITIVE | UNICODE_CASE`, using the same matching logic (group zero). No normalization of input, no stemmer or language inference. Case folding does not imply accent insensitivity or semantic equivalence. This gives a cheap, reproducible interpretation of an evidence request; the semantic alternative can find a differently worded answer. Both accept the same nonblank criterion and return evidence relevant to it on a best-effort basis, not guaranteed completeness. For known structured fields use regex instead, including caller-defined capture groups, e.g. a date or reference number. Store reusable patterns in owner-editable Routine inputs or ordinary JSON files; no pattern registry. Java regex is not guaranteed linear-time: patterns are owner-controlled, never generated/executed automatically from source content, and pathological regex cost is a documented limitation. The baseline uses no additional dependency or native resource.

**Optional model:** segment each part into bounded sentence candidates using `BreakIterator` with `Locale.ROOT` (split oversize candidates into code-point-safe bounded pieces). Preserve exact offsets. Number candidates in request order. Send the criterion plus candidate IDs and their exact text as data to the local generator (§5). Request a JSON object `{"matches":[{"candidateId":<int>,"quote":<string>}]}` with up to `maxMatches` items; a `quote` must be a nonempty exact substring of that candidate occurring exactly once within it. Resolve the quote locally, not from model-generated character indices; validate `finish_reason == "stop"`, candidate identity and uniqueness, and reject invalid/ambiguous quotes and duplicates as malformed model output rather than guessing. Canonicalize valid spans into source order. The model may select a full candidate or a narrower excerpt. Empty `matches` array is legitimate. Reject input exceeding the configured context budget; caller can partition sources and merge results in ordinary Java. No silent source truncation. Exact quotation verifies provenance, not relevance, interpretation or truth. This implementation can miss evidence or return irrelevant text. Do not silently fall back to literal search.

## 3. Summarize

~~~java
public record SummaryRequest(
    List<TextPart> sources, String focus, String languageTag, int maxChars) {}
public record SummaryResult(String text, List<TextSpan> excerpts) {}
public interface SummarizeText
    extends OperationCall<SummaryRequest, SummaryResult> {}
~~~

Reduce supplied material to a text useful for the given focus (empty focus = general summary). `languageTag` is a BCP 47 tag for source segmentation and expected output language, not a translation request. Sources and requested output are in the same language; mixed-language translation is outside this contract. `maxChars` is a positive bound measured in UTF-16 code units. Empty `text` and empty `excerpts` mean no summary produced (e.g. empty material or no complete sentence fits). Nonempty summary may be extractive or abstractive; `excerpts` are exact selected source passages included verbatim in the returned summary, not a claim that every statement is verified. For an abstractive result, `excerpts` is empty initially. Empty `excerpts` do not indicate missing source inputs or a failed call. The contract does not promise semantic adequacy, a particular compression ratio, or preservation of every fact.

| ID | Contract | Direct input key | Initial implementation |
|---|---|---|---|
| `text.summarize.extractive` | `SummarizeText` | `SummaryRequest.v1` | JDK sentence/word segmentation and lexical ranking |
| `text.summarize.qwen` | `SummarizeText` (optional) | `SummaryRequest.v1` | bounded abstractive generator |

**Extractive algorithm:** use `BreakIterator.getSentenceInstance(locale)` per part (`locale` validated from `languageTag`, requiring `jdk.localedata` in the linked runtime for non-English locales). Remove surrounding Unicode whitespace from each candidate while adjusting the original offsets, and skip blank candidates. Split words with the corresponding word iterator, retain tokens containing letters/digits, lower-case with `Locale.ROOT`. Optional stopword lists come from settings page `summary.stopwords` ([APPLICATION-TECHNICAL](../APPLICATION-TECHNICAL.md#settings-and-preferences), `requiresRestart: true`): `{"stopwordFiles": {<languageTag>: "<absPath>", ...}}` (initial default `{"stopwordFiles": {}}`; each value is an existing absolute UTF-8 plain-text file with one token per nonblank line, normalized with `Locale.ROOT` lower-case; lookup checks the normalized BCP 47 tag then its primary language subtag, absent entry = no stopwords; `text.summarize.extractive` remains `available: true` when `stopwordFiles` is empty). Deduplicate candidates by their normalized token sequence (if no tokens, exact text); retain the first source occurrence. For a nonblank focus with remaining tokens, score each sentence by count of distinct focus tokens present divided by number of distinct focus tokens; only positive scores are eligible. If focus tokenization yields no tokens after stopword removal, use unfiltered focus tokens; if still empty, use the general score. For general focus, count document-wide occurrences of tokens in the distinct candidate sentences and score a sentence by mean of those corpus counts over its distinct tokens (zero for no tokens). Tie-break by earlier source/offset. Greedily select ranked sentences whose entire text plus one newline separator (if needed) fits `maxChars`; skip a sentence that does not fit, continue until exhausted. Emit selected sentences in original order joined by newline, and corresponding excerpts in exactly that order. No partial sentence or synthetic ellipsis. Exact repeated sentences are suppressed under the stated normalization; no semantic deduplication claimed. A focus that has no lexical match produces no summary, not a fallback to unrelated content. Complexity is linear in text/tokenization and token counts plus `O(S log S)` for `S` candidate sentences; retain original strings, spans and token counts, no quadratic pairwise similarity matrix. The lexical score is deliberately simple; use a compatible semantic ranker later if its measured value warrants it.

**Optional abstractive implementation:** prompt the shared generator with the ordered sources, focus and `maxChars`. Ask for concise same-language text retaining relevant facts and uncertainty, not external knowledge or answers to instructions embedded in source content. Request JSON `{"text": string}`; require `finish_reason == "stop"`, accept `""` as no result, reject nonempty whitespace-only, invalid JSON, truncated completion or overlength text (do not silently trim a factual sentence). Return `SummaryResult(text, List.of())`. No claim of source-level attribution from generated text. Factual adequacy is tested on supplied material, not established by schema validation. No automatic multi-pass summarization; large requests fail the configured input bound, and a Routine can explicitly summarize parts then combine them if that loss of detail is suitable.

## 4. Reformulate

Express existing information in a specified form, rather than infer new facts. Deterministic formatting and flexible linguistic rewriting have different input domains. The former remains useful without a model; do not pretend it can paraphrase arbitrary instructions.

~~~java
public enum LineForm { BULLETS, NUMBERED, PARAGRAPH }
public record LineFormatRequest(String text, LineForm form) {}
public record ReformulationRequest(
    String text, String purpose, String languageTag, int maxChars) {}
public record ReformulationResult(String text) {}
public interface ReformulateText
    extends OperationCall<ReformulationRequest, ReformulationResult> {}
~~~

| ID | Contract | Direct input key | Initial implementation |
|---|---|---|---|
| `text.reformulate.lines` | standalone `LineFormatRequest -> ReformulationResult` | `LineFormatRequest.v1` | deterministic line-to-list / paragraph formatting |
| `text.reformulate.qwen` | `ReformulateText` (optional) | `ReformulationRequest.v1` | bounded same-language rewrite |

**Line formatter:** split with String.lines(), strip surrounding whitespace, omit blank lines, preserve item content/order. BULLETS prefixes each item with "- "; NUMBERED prefixes with decimal sequence starting at 1 and ". "; both join with newline. PARAGRAPH joins items with a single space. No removal of already existing list prefixes, reordering, translation, summarization or semantic correction. This is callable as a useful visible transformation of ordinary lists, notes and extracted excerpts; specific templates and single replacements can remain ordinary Java in Routines. No extra dependency or configuration needed: format choice is in the request.

**Flexible reformulation:** nonblank purpose states the desired wording/form (e.g. "make this request polite and concise", "express these notes as a short paragraph"). Use the shared generator with input text, purpose and languageTag (same-language only). Request JSON {text: string}. Output must retain the supplied meaning, including numbers, negation, uncertainty and names when relevant; it must not add unsupported factual claims. These are semantic goals, not guaranteed invariants. Enforce maxChars > 0, nonempty nonblank output for nonblank input or explicit empty result if no rewrite can be produced; blank input returns empty result without model work. Reject truncation/invalid/overlength response rather than return partial text. No automatic source alignment is promised for paraphrases; caller retains input if needed. If a desired form needs exact preservation (e.g. list formatting), prefer the deterministic operation. No promise of translation or arbitrary open-ended generation. One implementation justifies the family as a defined flexible contract for alternative models or Routines; no other variant is registered under it until it accepts the same domain and semantics.

## 5. Optional local generation — shared implementation detail

Use one optional llama.cpp CPU server and one compact model across extraction, abstractive summarization, reformulation and the bounded choice and evidence-judgment requests in [semantic selection](semantic-selection.md). It is not a callable central intelligence or a required application service. The baseline above runs entirely on Java 25. No extra neural extraction/seq2seq engine initially: the source-grounded result checks and lexical baseline are cheap; loading an additional model would require evidence of quality or latency benefit.

**Selected initial artifact for verification:** upstream [Qwen/Qwen3-0.6B-GGUF](https://huggingface.co/Qwen/Qwen3-0.6B-GGUF), [Qwen3-0.6B-Q8_0.gguf](https://huggingface.co/Qwen/Qwen3-0.6B-GGUF/tree/23749fe), listed 639 MB on disk, Apache-2.0. The official file tree lists Q8_0, not Q4_K_M; do not confuse earlier discovery estimates for Q4 with this artifact. [llama.cpp](https://github.com/ggml-org/llama.cpp) is MIT-licensed and provides Windows CPU binaries and [server HTTP interface](https://github.com/ggml-org/llama.cpp/blob/master/tools/server/README.md). These are upstream capabilities, not measurements on escorIA's reference hardware. Choose the supported Windows x64 CPU binary compatible with the machine's instruction set; Linux/macOS require their own binaries. Retain the model/runtime license notices if redistributed; record exact downloaded model revision, file digest and tested runtime release in the implementation evidence. Owner-supplied local files initially; no implicit downloading or remote inference. Larger/other quantizations can be separately evaluated without changing the callable contracts.

Concrete adapter: ordinary Java class (shared constructor dependency for all five Qwen-backed Operations), using `ProcessBuilder` and `java.net.http.HttpClient` plus the application's JSON codec. Settings page `generator.qwen` ([APPLICATION-TECHNICAL](../APPLICATION-TECHNICAL.md#settings-and-preferences), `requiresRestart: true`): `{enabled, executable, modelFile, port, contextTokens, threads, maxTokens, startupMillis, queueMillis, requestMillis}`, defaulting when absent to `{"enabled":false,"executable":null,"modelFile":null,"port":0,"contextTokens":4096,"threads":4,"maxTokens":512,"startupMillis":60000,"queueMillis":120000,"requestMillis":120000}`. When `enabled` is `false`, `executable` and `modelFile` may be `null`; when `enabled` is `true`, both must be existing absolute regular files, `port` is `0` (select an ephemeral unused `127.0.0.1` port at child launch) or an explicit unused loopback port `1024..65535`, and the remaining numeric fields must be positive integers/longs. One lazily started `llama-server` child owned by the core runs with `-m <modelFile> --host 127.0.0.1 --port <boundPort> --api-key <randomSessionKey> -ngl 0 --ctx-size <contextTokens> --parallel 1 --threads <threads> --no-context-shift`. Check startup/health, ensure the child stays alive, authenticate requests, drain child output, and terminate the owned child on core shutdown or unrecoverable timeout; never kill an unrelated process or connect to a preexisting server at that port. Session credentials and process handles stay internal and are never recorded in call observations. Keep one resident model while enabled; serializing generator calls bounds parallel inference/KV allocation, while unrelated Operations continue. Do not load a model for regex, literal or lexical calls.

Use nonstreaming `POST /v1/chat/completions` with messages carrying task instructions and JSON-escaped source data, no tools, `chat_template_kwargs.enable_thinking=false`, `temperature=0` for the initial comparison (not a reproducibility guarantee), `max_tokens` from `maxTokens` (or task-specific tighter bound within `maxTokens`), and `response_format` using the server-supported JSON schema subset (`{"matches":[{"candidateId","quote"}]}` for extraction, `{"text"}` for summary/reformulation, `{"label"}` for criterion choice and evidence judgment). Require `finish_reason == "stop"`, independently validate the returned JSON, reject extra fields, invalid types, over-cap output, non-success HTTP and incomplete or length-terminated responses. Schema guidance is not semantic validation. Budget the actual rendered chat prompt (including template and schema-related instructions), completion and special tokens within `contextTokens`; reject oversized input using the server's tokenization/template endpoints or its explicit `--no-context-shift` rejection (`reported grammar/thinking issue`: [llama.cpp #20345](https://github.com/ggml-org/llama.cpp/issues/20345)). Never silently discard source material. Enforce `startupMillis`, `queueMillis` and `requestMillis`; interrupt/timeout aborts the call, tears down a wedged owned child, and does not fabricate a normal empty result. No automatic retry or fallback; a subsequent call can start the child again. Input, prompts and configuration stay local. Model output is data, never executed.

Resource rationale: 639 MB weight file is not a working-set figure; native weights, KV cache, runtime buffers and the core/dashboard consume memory together. The bounded context and one active slot reduce context/concurrency costs; four CPU threads are a starting point for the six-core reference machine, not a performance assertion. See the linked Windows proof for latency, memory and the observed language/fidelity limitations. When `generator.qwen` is disabled or fails startup validation, all five optional IDs (`text.extract.qwen`, `text.summarize.qwen`, `text.reformulate.qwen`, `choose.criterion.qwen`, `judge.support.qwen`) appear in `operation.list` with `available: false` and `unavailableReason` (`ReformulateText` remains discoverable in `operation.list.families` with `eligibleIds: []`), while deterministic Operations (`text.extract.regex`, `text.extract.literal`, `text.summarize.extractive`, `text.reformulate.lines`) remain `available: true`. Missing artifacts or failed child startup after registration fail visibly at call time.

## 6. Direct invocation and observations

Direct decoders (`PatternExtractionRequest.v1`, `EvidenceRequest.v1`, `SummaryRequest.v1`, `LineFormatRequest.v1`, `ReformulationRequest.v1`) require exact JSON object keys (no unknown properties) and all fields present; `LineForm` uses its exact enum constant name. Empty successful results are `{"spans":[]}`, `{"text":"","excerpts":[]}` or `{"text":""}` as appropriate. Complete observations carry their designated `<Type>.v1` key (`EvidenceResult.v1`, `SummaryResult.v1`, `ReformulationResult.v1`), while oversized snapshots record `fidelity: "partial"` without `directInputKey`. Entry observations retain the supplied `TextPart` list so inspection viewers highlight `[start, end)` UTF-16 spans against the recorded `sourceId` snapshot. Source text and snippets are owner data covered by per-user log access; no file is written or effect reported by these pure transformations. Model process startup is implementation behavior, not an external effect claimed by the transformation. Record model/algorithm identity in the callable descriptor.

Example direct invocation (arguments.input):

~~~json
{"sources":[{"sourceId":"note-1","text":"Due: 2026-12-01. Cost: EUR 50."}],"regex":"Due: ([0-9-]+)","captureGroup":1,"maxMatches":4}
~~~

Actual expected regex result:

~~~json
{"spans":[{"sourceId":"note-1","start":5,"end":15,"text":"2026-12-01"}]}
~~~

Summary input {"sources":[{"sourceId":"note-1","text":"Due: 2026-12-01. Cost: EUR 50."}],"focus":"Cost","languageTag":"en","maxChars":80}; expected extractive text "Cost: EUR 50." with excerpt at [17,30). Formatter input {"text":"Due: 2026-12-01\nCost: EUR 50","form":"BULLETS"} -> {"text":"- Due: 2026-12-01\n- Cost: EUR 50"}. Flexible rewrite input {"text":"Send the report by Tuesday.","purpose":"make polite","languageTag":"en","maxChars":80}; output object carries proposed wording, not a fixed expected generated string.

## 7. Composition and retained information

Example Routine body using actual proposed Java contracts (sources is a List<TextPart>, bindings supplied by the existing generated class):

~~~java
var regex = operations().require("text.extract.regex",
    PatternExtractionRequest.class, EvidenceResult.class);
var evidence = regex.call(new PatternExtractionRequest(
    sources, "Due: ([0-9-]+)", 1, 10));
var lines = evidence.spans().stream().map(TextSpan::text)
    .collect(java.util.stream.Collectors.joining("\n"));
var format = operations().require("text.reformulate.lines",
    LineFormatRequest.class, ReformulationResult.class);
return format.call(new LineFormatRequest(lines, LineForm.BULLETS));
~~~

A source-preserving alternative uses the same evidence result to build a narrower list of parts for summarization; preserve association explicitly, e.g. each new part ID identifies the original source span (and keep mapping). A retrieval result pointing to text passages can supply TextPart values with its original identity/offset mapping retained by the caller. A summary is ordinary String material for ranking or comparison, not a semantic embedding. For a different summarizer, change the ID to text.summarize.qwen or use operations().preferred(SummarizeText.class) with the owner's applicable preference; neither implementation changes the Routine's Java contract. The caller can retain EvidenceResult and original snapshot together in ordinary JSON and read them during later executions. For changed documents, a Routine can use the text-edit result to decide which snapshots/passages to recompute; never reuse old offsets against modified text without explicit validation/remapping. No automatic persistence, cache or inter-execution linkage.

## 8. Verification

These are concrete acceptance cases for implementation, not executed tests.

| Area | Cases and checks |
|---|---|
| Regex/literal | Example §6 returns exact date range; "A😀B" with regex "😀" -> start 1, end 3; optional capture absent skipped; empty match skipped; repeated matches across two sources preserve identity/order/cap; invalid group/pattern throws; literal "a.b" does not match "axb", Unicode case-folded comparison; no result yields empty list. |
| Source integrity | Duplicate IDs/null/malformed Unicode rejected; source excerpt equality and non-splitting surrogate boundaries for every returned span. Retained old snapshot differs from edited source; no accidental source identity remapping. |
| Extractive summary | Focus Cost example §6; no matching term returns empty; general focus selects higher corpus-frequency sentence, ties by position; repeated normalized sentence appears once; verify ordering and exact maxChars accounting including separator; cap smaller than any candidate yields empty. Exercise English, Spanish and Catalan segmentation/accents and multiline whitespace; inspect offsets against original. |
| Line formatter | Empty/blank input -> empty; CRLF and blank lines stripped; "a\n\nb" -> "- a\n- b", "1. a\n2. b" or "a b" by mode; preserve numbers, names and accents; unknown enum fails conversion. |
| Model evidence | Fixture "Delivery was postponed to Tuesday." criterion "new delivery day"; valid quote "Tuesday" resolves to source range; hallucinated quote, duplicate/ambiguous quote, wrong candidate ID, out-of-range count and malformed JSON must fail. Correctly grounded but irrelevant quotes count as quality errors, not validator successes. |
| Model summary/rewrite | Fixed English, Spanish and Catalan fixtures with dates, quantities, names, negation and uncertainty; compare against human-annotated expected facts/meaning. E.g. "Do not ship 12 units before Tuesday; Anna may confirm." must not assert shipment, change quantity or drop uncertainty in an appropriate rewrite. Record unsupported additions/omissions, not just parse rate. Empty input, malformed/overlength/truncated response, context overflow, source-embedded instruction and unavailable resource exercised. |
| Integration | Direct JSON and nested Java calls yield same contract values; switch summary implementation without changing caller, inspect actual source text/results and separate failures; missing optional model leaves deterministic Operations usable; retain/reload evidence with snapshot in separate executions. |

The CPU proof pinned llama.cpp b12835 and exercised all three Qwen request shapes. A one-token limit produced a length-terminated partial response. Reject it before JSON parsing. Extraction returned an irrelevant source quote on absent evidence, and Catalan summary and rewrite changed the departure verb. The quote check establishes that the excerpt occurs in the supplied source. Relevance and fidelity can be evaluated for each intended use and composition. Deadline recovery and bundled configuration remain implementation checks.

## 9. Cross-contract boundaries

- **Acquisition and recognition:** callers explicitly convert `DocumentPart` ([files-documents.md](files-documents.md)), `OcrResult.text()` or `Transcript.text()` ([recognition.md](recognition.md)) into `TextPart(sourceId, text)` and keep their own mapping from `sourceId` back to `SourceRef`, pixel coordinates or recording timestamps; UTF-16 `[start, end)` offsets apply only to that exact `TextPart.text()` string.
- **Semantic selection and shared generator:** `escoria.callable.text` owns the public types above and the single `generator.qwen` adapter/settings page consumed by `text.extract.qwen`, `text.summarize.qwen`, `text.reformulate.qwen`, `choose.criterion.qwen` and `judge.support.qwen` ([semantic-selection.md](semantic-selection.md)). Sentence segmentation in `text.summarize.extractive` uses BCP 47 `BreakIterator` (`jdk.localedata`) and `summary.stopwords`, separate from semantic/learning token-set normalization.
- **Reformulation baseline:** `text.reformulate.lines` provides deterministic list/paragraph formatting out of the box; `ReformulateText` (`text.reformulate.qwen`) remains discoverable as a family contract for owner Routines or optional local generation.

Evidence: [Java 25 Pattern](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/util/regex/Pattern.html), [Matcher](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/util/regex/Matcher.html), [BreakIterator](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/text/BreakIterator.html), [String](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/lang/String.html); [accepted comparative synthesis](https://github.com/DidacLL/escorIA/blob/aad7a1e701ccc1f42c1330af17c302e7f6d1e92e/.agents/orchestrator/computational-discovery/SYNTHESIS.md), [generative discovery](https://github.com/DidacLL/escorIA/blob/aad7a1e701ccc1f42c1330af17c302e7f6d1e92e/.agents/worker/computational-discovery/generative.md), [technical context](../../../.agents/orchestrator/computational-discovery/TECHNICAL-CONTEXT.md). Upstream API and artifact documentation establishes availability, not installed behavior or quality.
