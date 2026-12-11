# Stage 1 Operations — text transformation

The [Windows proof](https://github.com/DidacLL/escorIA/blob/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/worker/operation-design/windows-proof/REPORT.md) exercised source quotation, summarization and reformulation with Qwen and llama.cpp on a CPU. The [integrated contracts](README.md) apply to the concrete Operations and Routines that owners can select.

Design contribution for #42 / PR #38. Implements the extraction, summarization and reformulation contributions in [INITIAL-REPERTOIRE](../INITIAL-REPERTOIRE.md), using [CALLABLES-TECHNICAL](../CALLABLES-TECHNICAL.md) and [APPLICATION-TECHNICAL](../APPLICATION-TECHNICAL.md). The public contracts below belong to the text transformation package.

## 1. Text and source association

Accept text already obtained by the caller, not file paths to be implicitly read. Plain Unicode text is the input domain; document layouts, pixels, audio and structured document parsing belong to acquisition/recognition. A caller can supply a document, page, transcript segment or other text as a part. Preserve the exact input string.

~~~java
public record TextPart(String sourceId, String text) {}
public record TextSpan(String sourceId, int start, int end, String text) {}
~~~

A source ID is a nonempty caller-supplied string, unique within a request. It identifies the supplied text, not necessarily a file. Offsets are zero-based, half-open Java String UTF-16 indices local to that part, and text equals part.text().substring(start, end). Require nonempty spans within bounds that do not split surrogate pairs. No offset refers to original PDF bytes, screen coordinates or audio time. A caller retaining evidence can keep the supplied text and useful source association, such as a document path and page number. Offsets refer to that supplied text, not necessarily a later reading of the same file.

All record components are non-null, lists are immutable copies, source IDs unique, and input text must be well-formed Unicode. Empty lists/text are valid when there is no material. Invalid arguments (including invalid bounds, unknown named mode or malformed regex) fail with IllegalArgumentException; direct invocation rejects invalid representation before starting where possible. Unexpected computation, model transport/availability or invalid model output throws a descriptive exception, observed by the existing call boundary. An empty successful outcome is not evidence that the source contains nothing relevant.

Use the following public records and interfaces (each public type in its own file; ordinary java.util.List imports). All installed implementations extend Operation<I,O>, with the core's RuntimeBindings, and implement the family interface only where indicated. Use the stable registration IDs below.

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

| ID | Contract | Initial implementation |
|---|---|---|
| text.extract.regex | standalone PatternExtractionRequest -> EvidenceResult | JDK Pattern/Matcher |
| text.extract.literal | ExtractEvidence | literal criterion matching, Unicode case-insensitive |

**Regex:** compile the supplied Java pattern once per call; captureGroup is 0 for the complete match or 1..groupCount. Visit each part with Matcher.find(); skip unmatched optional groups and zero-length captured spans; emit captured offsets/text directly. Stop at maxMatches. For the literal implementation, treat the criterion as a literal phrase and search with Pattern.quote and CASE_INSENSITIVE / UNICODE_CASE, using the same matching logic (group zero). No normalization of input, no stemmer or language inference. Case folding does not imply accent insensitivity or semantic equivalence. This gives a cheap, reproducible interpretation of an evidence request; the semantic alternative can find a differently worded answer. Both accept the same nonblank criterion and return evidence relevant to it on a best-effort basis, not guaranteed completeness. For known structured fields use regex instead, including caller-defined capture groups, e.g. a date or reference number. Store reusable patterns in owner-editable Routine inputs or ordinary JSON files; no pattern registry. Java regex is not guaranteed linear-time: patterns are owner-controlled, never generated/executed automatically from source content, and pathological regex cost is a documented limitation. The baseline uses no additional dependency or native resource.

**Semantic passage extraction — proposed initial implementation:** use the already selected E5 encoder and the relevance computation in [semantic selection](semantic-selection.md#retrieve-and-rank), not a new text-generation dependency. Segment each part using JDK sentence boundaries (Locale.ROOT for this contract, which has no language parameter); trim surrounding whitespace while preserving exact UTF-16 offsets, discard blank spans, and assign local IDs to the remaining spans. Encode the criterion as QUERY and sentence candidates as PASSAGE, compute the existing E5 query/passage cosine, and retain the highest-scoring eligible candidates up to maxMatches. Use a finite, explicitly evaluated minimum relevance score specific to passage extraction, not a chooser threshold or a probability of correctness; do not invent a default or force a hit. Equal scores use source/offset order. Return the selected original substrings in source order using Java. Empty material returns an empty result. If a candidate or criterion cannot fit the encoder's actual context, report the limitation rather than silently omit or truncate material. This method supplies relevant source passages, not guaranteed exact answer phrases or entailment; the caller can extract a value from a returned passage using other functionality. A candidate registration name is `text.extract.e5-passages`, implementing ExtractEvidence, with its own evaluated policy and existing optional E5 resource. E5 loading and vector parity are established, but extraction quality and its policy are not yet measured.

**Other evidence methods:** where more precise span extraction is useful, compare a specialized span/QA computation or selection over software-constructed spans. An entity-type extractor is not automatically suitable for a general criterion, nor is a question-answering model guaranteed to support unanswerable inputs. An LLM can discriminate over candidate span IDs using probabilities, a finite grammar or native structured outputs, if its actual capability warrants it. Java maps IDs to actual spans and enforces the result contract; do not generate quotations and guess offsets. These methods remain candidates rather than mandatory dependencies. The previous prompt/JSON implementation is not selected.

## 3. Summarize

~~~java
public record SummaryRequest(
    List<TextPart> sources, String focus, String languageTag, int maxChars) {}
public record SummaryResult(String text, List<TextSpan> excerpts) {}
public interface SummarizeText
    extends OperationCall<SummaryRequest, SummaryResult> {}
~~~

Reduce supplied material to a text useful for the given focus (empty focus = general summary). languageTag is a BCP 47 tag for source segmentation and expected output language, not a translation request. Sources and requested output are in the same language; mixed-language translation is outside this contract. maxChars is a positive bound measured in UTF-16 code units. Empty text and empty excerpts mean no summary produced (e.g. empty material or no complete sentence fits). Nonempty summary may be extractive or abstractive; excerpts are exact selected source passages included verbatim in the returned summary, not a claim that every statement is verified. For an abstractive result, excerpts is empty initially. Empty excerpts do not indicate missing source inputs or a failed call. The contract does not promise semantic adequacy, a particular compression ratio, or preservation of every fact.

| ID | Contract | Initial implementation |
|---|---|---|
| text.summarize.extractive | SummarizeText | JDK sentence/word segmentation and lexical ranking |

**Extractive algorithm:** use BreakIterator.getSentenceInstance(Locale.forLanguageTag(languageTag)) per part. Remove surrounding Unicode whitespace from each candidate while adjusting the original offsets, and skip blank candidates. Split words with the corresponding word iterator, retain tokens containing letters/digits, lower-case with Locale.ROOT. Optional owner-editable stopword lists by language (absent list = none). Deduplicate candidates by their normalized token sequence (if no tokens, exact text); retain the first source occurrence. For a nonblank focus with remaining tokens, score each sentence by count of distinct focus tokens present divided by number of distinct focus tokens; only positive scores are eligible. If focus tokenization yields no tokens after stopword removal, use unfiltered focus tokens; if still empty, use the general score. For general focus, count document-wide occurrences of tokens in the distinct candidate sentences and score a sentence by mean of those corpus counts over its distinct tokens (zero for no tokens). Tie-break by earlier source/offset. Greedily select ranked sentences whose entire text plus one newline separator (if needed) fits maxChars; skip a sentence that does not fit, continue until exhausted. Emit selected sentences in original order joined by newline, and corresponding excerpts in exactly that order. No partial sentence or synthetic ellipsis. Exact repeated sentences are suppressed under the stated normalization; no semantic deduplication claimed. A focus that has no lexical match produces no summary, not a fallback to unrelated content. Complexity is linear in text/tokenization and token counts plus O(S log S) for S candidate sentences; retain original strings, spans and token counts, no quadratic pairwise similarity matrix. The lexical score is deliberately simple; use a compatible semantic ranker later if its measured value warrants it.

**Semantic focused extractive summary — proposed initial implementation:** retain the existing extractive sentence segmentation, exact-span construction, deduplication, source-order output and character-budget algorithm. For a nonblank focus use E5 QUERY/PASSAGE cosine between the supplied focus and each candidate sentence instead of lexical focus overlap. Apply an explicitly evaluated implementation-specific relevance minimum (not the extraction or chooser policy); do not force unrelated sentences into a result. For empty focus use the existing general corpus-frequency score, explicitly part of this hybrid method. The method is a compatible SummarizeText implementation, not a changed contract; candidate registration name `text.summarize.e5-focused`. It reuses the already selected optional encoder, not a new model. Report actual context limitations without silent truncation. Semantic redundancy reduction is a separate possible improvement, not assumed from exact deduplication.

**Abstractive alternatives:** generation can provide a genuinely different result where selecting existing sentences is insufficient. Compare plain-text generation and, when supported, reasoning-enabled generation under the same SummaryRequest, with an explicit same-language focus and length bound. A specialized sequence-to-sequence summarizer is another candidate if its input domain matches. Consume the actual final text and construct SummaryResult in Java (empty excerpts for abstractive output); a JSON schema is not necessary for a String result. Do not return incomplete output or fabricate source excerpts. Evaluate factual preservation and useful compression on representative inputs, not merely syntax or length. No particular model or interface is selected by this proposal.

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

| ID | Contract | Initial implementation |
|---|---|---|
| text.reformulate.lines | standalone LineFormatRequest -> ReformulationResult | deterministic line-to-list / paragraph formatting |

**Line formatter:** split with String.lines(), strip surrounding whitespace, omit blank lines, preserve item content/order. BULLETS prefixes each item with "- "; NUMBERED prefixes with decimal sequence starting at 1 and ". "; both join with newline. PARAGRAPH joins items with a single space. No removal of already existing list prefixes, reordering, translation, summarization or semantic correction. This is callable as a useful visible transformation of ordinary lists, notes and extracted excerpts; specific templates and single replacements can remain ordinary Java in Routines. No extra dependency or configuration needed: format choice is in the request.

**Flexible reformulation:** nonblank purpose states the desired wording/form (e.g. "make this request polite and concise", "express these notes as a short paragraph"). Use the input text, purpose and languageTag to produce a same-language rewrite. Output must retain the supplied meaning, including numbers, negation, uncertainty and names when relevant; it must not add unsupported factual claims. These are semantic goals, not guaranteed invariants. Enforce maxChars > 0, nonempty nonblank output for nonblank input or explicit empty result if no rewrite can be produced; blank input returns empty result without model work. Reject truncation/invalid/overlength response rather than return partial text. No automatic source alignment is promised for paraphrases; caller retains input if needed. If a desired form needs exact preservation (e.g. list formatting), prefer the deterministic operation. No promise of translation or arbitrary open-ended generation. An Operation or Routine may implement the family when it accepts the same domain and semantics. The existing purpose field identifies the intended wording, not a prescribed inference technique. Direct text generation is a reasonable trial method for this actual linguistic contribution. Compare a compatible model's plain output with its supported reasoning mode where that adds useful fidelity; a dedicated sequence transformation or a composition of deterministic transforms and generation can also realize the contract where suitable. Require the selected interface to provide identifiable final text; do not return reasoning as the rewrite. Java constructs ReformulationResult and enforces the existing bound. Use native structured output only if it provides an actual benefit to the chosen method. Do not treat inability of one small model to perform a given transformation as a reason to redesign the contract. Any consequential contract correction requires engineer acceptance.

## 5. Implementation selection and resource boundaries

The existing functional contracts and deterministic implementations remain selected. The proposed E5 passage extraction and focused-summary designs above reuse an established computational method; their semantic quality and settings still need validation. Flexible transformation and additional evidence methods remain genuine computation alternatives, not all mandatory registrations. Select a concrete method, model/interface where relevant, and configuration after comparing actual outcomes and costs; retain model-independent Java contracts. No common generator, fixed model, prompt/JSON protocol or shared generator settings are required. A particular implementation may use raw prompting, reasoning, constrained decoding, structured output, specialized neural computation or several techniques together as appropriate. Do not make a single candidate model the definition of a technique. See [computational recovery](../../../.agents/pm-peer/stage1/COMPUTATIONAL-RECOVERY.md) for the selection proposals and outstanding evidence.

The [historical Windows CPU trial](https://github.com/DidacLL/escorIA/blob/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/worker/operation-design/windows-proof/REPORT.md) used Qwen3-0.6B-Q8_0 and llama.cpp b12835, returned irrelevant quotations and changed meaning in Catalan. This demonstrates technical integration, not suitability. Original code, fixtures and artifact digests remain in Git history.

### Selected Stage 1 alternatives

**text.extract.e5-passages** and **text.summarize.e5-focused** use the shared optional E5 encoder. The owner supplies a separate minimum in each startup group of the same name (e5-passages.json and e5-focused-summary.json). Exact source selection, sentence length and output order remain Java computations. A source sentence can be relevant without answering the criterion. The observed queries and thresholds are recorded with their false-positive example. [Plan K measurements](../../../.agents/orchestrator/stage1-computational-functionality/VERIFICATION.md)

**text.reformulate.local** implements ReformulateText with CPU plain-text decoding through the optional local llama.cpp model setting. The operation reads the identifiable final text, rejects truncation and output beyond the caller's character limit, and observes the actual rewrite. It shares the local process and resource selection with criterion token scoring while using a different computation. No generated summary is registered initially. [Semantic settings](semantic-selection.md#selected-stage-1-methods-and-settings), [Plan K measurements](../../../.agents/orchestrator/stage1-computational-functionality/VERIFICATION.md)

## 6. Direct invocation and observations

Use the concrete record classes and family interfaces above with [ordinary registration and direct-input conversion](../CALLABLES-TECHNICAL.md). All records have JSON-object representations with component names as keys, lists as arrays, strings and integers native, LineForm as its exact enum name (explicit conversion); no arbitrary Java type names. Empty successful results are {"spans":[]} or {"text":"","excerpts":[]} or {"text":""} as appropriate. The common call log records actual inputs and results or failures, with execution measurements. No file is written or effect reported by these pure transformations. Model process startup is implementation behavior, not an external effect claimed by the transformation. Describe the model or algorithm in the callable description and useful diagnostic logs; no generated confidence score.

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

Example Routine body using the Java contracts below (sources is a List<TextPart>, bindings supplied by the existing generated class):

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

A source-preserving alternative uses the same evidence result to build a narrower list of parts for summarization; preserve association explicitly, e.g. each new part ID identifies the original source span (and keep mapping). A retrieval result pointing to text passages can supply TextPart values with its original identity/offset mapping retained by the caller. A summary is ordinary String material for ranking or comparison, not a semantic embedding. For a different summarizer, select its actual implementation ID or use operations().preferred(SummarizeText.class) with the owner's applicable preference. The Routine uses the same Java family contract. The caller can retain EvidenceResult and the supplied text together in ordinary JSON and read them during later executions. For changed documents, a Routine can use the text-edit result to decide which passages to recompute; use offsets with their original supplied text or compute new spans for changed text. No automatic persistence, cache or inter-execution linkage.

## 8. Verification

These are concrete acceptance cases for implementation, not executed tests.

| Area | Cases and checks |
|---|---|
| Regex/literal | Example §6 returns exact date range; "A😀B" with regex "😀" -> start 1, end 3; optional capture absent skipped; empty match skipped; repeated matches across two sources preserve identity/order/cap; invalid group/pattern throws; literal "a.b" does not match "axb", Unicode case-folded comparison; no result yields empty list. |
| Source integrity | Duplicate IDs/null/malformed Unicode rejected; source excerpt equality and non-splitting surrogate boundaries for every returned span. Retain a span with the original text; verify its offsets against that text, and extract again from edited text. |
| Extractive summary | Focus Cost example §6; no matching term returns empty; general focus selects higher corpus-frequency sentence, ties by position; repeated normalized sentence appears once; verify ordering and exact maxChars accounting including separator; cap smaller than any candidate yields empty. Exercise English, Spanish and Catalan segmentation/accents and multiline whitespace; inspect offsets against original. |
| Line formatter | Empty/blank input -> empty; CRLF and blank lines stripped; "a\n\nb" -> "- a\n- b", "1. a\n2. b" or "a b" by mode; preserve numbers, names and accents; unknown enum fails conversion. |
| Semantic evidence | Use passages from study notes, messages, file descriptions and structured-looking prose, including paraphrases, multiple sources, distractors, absent answers and multilingual cases. For passage selection assess relevant complete passages; for a precise-span method assess the actual answer span (e.g. Tuesday in a postponed-delivery message). Compare against literal/regex where applicable. Always verify original source membership, offsets, order and cap; correctly grounded but irrelevant passages count as quality errors, not validator successes. |
| Semantic summary/rewrite | Use short and longer notes, document descriptions, correspondence and instructions in English, Spanish and Catalan, with general and focused summaries and different legitimate rewrite purposes. Include dates, quantities, names, negation, uncertainty and competing facts. E.g. "Do not ship 12 units before Tuesday; Anna may confirm." must not assert shipment, change quantity or drop uncertainty in an appropriate rewrite. Compare useful retained information, omissions and unsupported additions, length, actual latency/memory and failures; compare same-model modes when relevant. Exercise empty input, actual context and output limits; do not judge quality from output validity. |
| Integration | Direct JSON and nested Java calls yield same contract values; switch summary implementation without changing caller, inspect actual source text/results and separate failures; missing optional model leaves deterministic Operations usable; retain/reload evidence with its source text in separate executions. |

The historical CPU proof is negative semantic evidence. Verify the replacement technique on representative source material and original expected meaning. Do not require generated JSON or tests of an abandoned adapter for a technique that does not use it.

## 9. Technical references

Evidence: [Java 25 Pattern](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/util/regex/Pattern.html), [Matcher](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/util/regex/Matcher.html), [BreakIterator](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/text/BreakIterator.html), [String](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/lang/String.html); [accepted comparative synthesis](https://github.com/DidacLL/escorIA/blob/aad7a1e701ccc1f42c1330af17c302e7f6d1e92e/.agents/orchestrator/computational-discovery/SYNTHESIS.md), [generative discovery](https://github.com/DidacLL/escorIA/blob/aad7a1e701ccc1f42c1330af17c302e7f6d1e92e/.agents/worker/computational-discovery/generative.md), [technical context](https://github.com/DidacLL/escorIA/blob/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/orchestrator/computational-discovery/TECHNICAL-CONTEXT.md). Upstream API and artifact documentation establishes availability, not installed behavior or quality.
