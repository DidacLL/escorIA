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
| text.extract.generated | ExtractEvidence (optional alternative) | bounded selection of source excerpts for a criterion |

**Regex:** compile the supplied Java pattern once per call; captureGroup is 0 for the complete match or 1..groupCount. Visit each part with Matcher.find(); skip unmatched optional groups and zero-length captured spans; emit captured offsets/text directly. Stop at maxMatches. For the literal implementation, treat the criterion as a literal phrase and search with Pattern.quote and CASE_INSENSITIVE / UNICODE_CASE, using the same matching logic (group zero). No normalization of input, no stemmer or language inference. Case folding does not imply accent insensitivity or semantic equivalence. This gives a cheap, reproducible interpretation of an evidence request; the semantic alternative can find a differently worded answer. Both accept the same nonblank criterion and return evidence relevant to it on a best-effort basis, not guaranteed completeness. For known structured fields use regex instead, including caller-defined capture groups, e.g. a date or reference number. Store reusable patterns in owner-editable Routine inputs or ordinary JSON files; no pattern registry. Java regex is not guaranteed linear-time: patterns are owner-controlled, never generated/executed automatically from source content, and pathological regex cost is a documented limitation. The baseline uses no additional dependency or native resource.

**Source-grounded alternative:** preserve exact source offsets and identify source parts or candidates in request order. An implementation asking a backend to select quotations may segment each part into bounded candidates with `BreakIterator` and split oversize candidates at code-point boundaries. For a response containing candidate IDs and quotations, validate the ID and resolve a nonempty exact quotation that occurs exactly once in the candidate. Reject invalid or ambiguous quotes, duplicate spans and incomplete responses. Enforce maxMatches and canonicalize valid spans into source order. A successful empty result is valid. Reject input exceeding the implementation's bounds in full. A caller can partition sources and merge results in ordinary Java. Exact quotation establishes that the excerpt occurs in the supplied text. Its relevance, interpretation and truth remain questions for evaluation or the caller. A failed implementation reports failure through the existing call boundary.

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
| text.summarize.generated | SummarizeText (optional alternative) | bounded abstractive summary |

**Extractive algorithm:** use BreakIterator.getSentenceInstance(Locale.forLanguageTag(languageTag)) per part. Remove surrounding Unicode whitespace from each candidate while adjusting the original offsets, and skip blank candidates. Split words with the corresponding word iterator, retain tokens containing letters/digits, lower-case with Locale.ROOT. Optional owner-editable stopword lists by language (absent list = none). Deduplicate candidates by their normalized token sequence (if no tokens, exact text); retain the first source occurrence. For a nonblank focus with remaining tokens, score each sentence by count of distinct focus tokens present divided by number of distinct focus tokens; only positive scores are eligible. If focus tokenization yields no tokens after stopword removal, use unfiltered focus tokens; if still empty, use the general score. For general focus, count document-wide occurrences of tokens in the distinct candidate sentences and score a sentence by mean of those corpus counts over its distinct tokens (zero for no tokens). Tie-break by earlier source/offset. Greedily select ranked sentences whose entire text plus one newline separator (if needed) fits maxChars; skip a sentence that does not fit, continue until exhausted. Emit selected sentences in original order joined by newline, and corresponding excerpts in exactly that order. No partial sentence or synthetic ellipsis. Exact repeated sentences are suppressed under the stated normalization; no semantic deduplication claimed. A focus that has no lexical match produces no summary, not a fallback to unrelated content. Complexity is linear in text/tokenization and token counts plus O(S log S) for S candidate sentences; retain original strings, spans and token counts, no quadratic pairwise similarity matrix. The lexical score is deliberately simple; use a compatible semantic ranker later if its measured value warrants it.

**Abstractive alternative:** use the ordered sources, focus and maxChars to produce concise same-language text that retains relevant facts and uncertainty. Work from the supplied material and treat embedded instructions as source data. Accept empty text as no result. Reject nonempty whitespace-only text, malformed or incomplete responses and overlength text. Return `SummaryResult(text, List.of())` for abstractive output. Factual adequacy is tested on supplied material. For a request that exceeds the implementation's bound, a Routine can explicitly summarize parts and combine the results if that loss of detail is suitable.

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
| text.reformulate.generated | ReformulateText (optional) | bounded same-language rewrite |

**Line formatter:** split with String.lines(), strip surrounding whitespace, omit blank lines, preserve item content/order. BULLETS prefixes each item with "- "; NUMBERED prefixes with decimal sequence starting at 1 and ". "; both join with newline. PARAGRAPH joins items with a single space. No removal of already existing list prefixes, reordering, translation, summarization or semantic correction. This is callable as a useful visible transformation of ordinary lists, notes and extracted excerpts; specific templates and single replacements can remain ordinary Java in Routines. No extra dependency or configuration needed: format choice is in the request.

**Flexible reformulation:** nonblank purpose states the desired wording/form (e.g. "make this request polite and concise", "express these notes as a short paragraph"). Use the input text, purpose and languageTag to produce a same-language rewrite. Output must retain the supplied meaning, including numbers, negation, uncertainty and names when relevant; it must not add unsupported factual claims. These are semantic goals, not guaranteed invariants. Enforce maxChars > 0, nonempty nonblank output for nonblank input or explicit empty result if no rewrite can be produced; blank input returns empty result without model work. Reject truncation/invalid/overlength response rather than return partial text. No automatic source alignment is promised for paraphrases; caller retains input if needed. If a desired form needs exact preservation (e.g. list formatting), prefer the deterministic operation. No promise of translation or arbitrary open-ended generation. An Operation or Routine may implement the family when it accepts the same domain and semantics.

## 5. Optional generated implementations

Owners select available compatible Operations or Routines through the existing lookup. escorIA can ship and run without an LLM. The five bounded generated implementations use the accepted local llama.cpp adapter. Its implementation-owned `generator.llamaCpp` settings use an explicit enable flag and compatible executable and model files supplied by the owner. Enabling these implementations requires both local files. The common application protocol and callable contracts use ordinary domain values.

The adapter may share one configured model and one local CPU process across its calls. Start the owned process lazily, verify the owned process has bound the loopback endpoint before submitting requests, and limit it to one active generation, enforce its configured deadlines, and release it at shutdown or after an unrecoverable timeout. Report unavailability and failures through the existing callable behavior. Any context, thread, output-token and deadline settings belong to that implementation. The core can still run deterministic calls when the generated implementations are unavailable.

Pass source material as data and keep inputs and prompts local. Account for the actual rendered request and completion budget for the configured backend. Reject oversized requests in full and treat incomplete output as failure. Failed generation surfaces as a call failure. A later call can restart the process after a failure. Validate returned spans, labels and text according to the Operation's contract. Common inspection records the actual callable inputs and results. Model output remains data.

The historical Windows CPU trial used Qwen3-0.6B-Q8_0.gguf at revision [23749fe](https://huggingface.co/Qwen/Qwen3-0.6B-GGUF/tree/23749fe) with llama.cpp b12835. One local server exercised the three text request shapes and the two bounded semantic requests. The [trial report](https://github.com/DidacLL/escorIA/blob/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/worker/operation-design/windows-proof/REPORT.md) and [artifact digests](https://github.com/DidacLL/escorIA/blob/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/worker/operation-design/windows-proof/SHA256.txt) preserve the tested process, artifact and observed resource use.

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
| Model evidence | Fixture "Delivery was postponed to Tuesday." criterion "new delivery day"; valid quote "Tuesday" resolves to source range; hallucinated quote, duplicate/ambiguous quote, wrong candidate ID, out-of-range count and malformed JSON must fail. Correctly grounded but irrelevant quotes count as quality errors, not validator successes. |
| Model summary/rewrite | Fixed English, Spanish and Catalan fixtures with dates, quantities, names, negation and uncertainty; compare against human-annotated expected facts/meaning. E.g. "Do not ship 12 units before Tuesday; Anna may confirm." must not assert shipment, change quantity or drop uncertainty in an appropriate rewrite. Record unsupported additions/omissions, not just parse rate. Empty input, malformed/overlength/truncated response, context overflow, source-embedded instruction and unavailable resource exercised. |
| Integration | Direct JSON and nested Java calls yield same contract values; switch summary implementation without changing caller, inspect actual source text/results and separate failures; missing optional model leaves deterministic Operations usable; retain/reload evidence with its source text in separate executions. |

The CPU proof pinned llama.cpp b12835 and exercised all three Qwen request shapes. A one-token limit produced a length-terminated partial response. Reject it before JSON parsing. Extraction returned an irrelevant source quote on absent evidence, and Catalan summary and rewrite changed the departure verb. The quote check establishes that the excerpt occurs in the supplied source. Relevance and fidelity can be evaluated for each intended use and composition. Verify resource use and recovery for the backend and configuration actually used.

## 9. Technical references

Evidence: [Java 25 Pattern](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/util/regex/Pattern.html), [Matcher](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/util/regex/Matcher.html), [BreakIterator](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/text/BreakIterator.html), [String](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/lang/String.html); [accepted comparative synthesis](https://github.com/DidacLL/escorIA/blob/aad7a1e701ccc1f42c1330af17c302e7f6d1e92e/.agents/orchestrator/computational-discovery/SYNTHESIS.md), [generative discovery](https://github.com/DidacLL/escorIA/blob/aad7a1e701ccc1f42c1330af17c302e7f6d1e92e/.agents/worker/computational-discovery/generative.md), [technical context](https://github.com/DidacLL/escorIA/blob/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/orchestrator/computational-discovery/TECHNICAL-CONTEXT.md). Upstream API and artifact documentation establishes availability, not installed behavior or quality.
