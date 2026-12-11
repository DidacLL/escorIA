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

Use the following public records and interfaces (each public type in its own file; ordinary java.util.List and Map imports). All installed implementations extend Operation<I,O>, with the core's RuntimeBindings, and implement the family interface only where indicated. Use the stable registration IDs below.

## 2. Extract source evidence

The desired contribution is to locate requested existing text, rather than generate a value and attribute it to a source. The initial methods expose distinct selectors. Finding occurrences of expressions, extracting a named structured field value and obtaining information requested by a criterion are distinct computations, even though all return actual source spans.

~~~java
public record PatternExtractionRequest(
    List<TextPart> sources, String regex, int captureGroup, int maxMatches) {}
public record LiteralExtractionRequest(
    List<TextPart> sources, String expression, int maxMatches) {}
public record DictionaryExtractionRequest(
    List<TextPart> sources, String key, int maxMatches) {}
public record FieldExtractionRequest(
    List<TextPart> sources, String field, int maxMatches) {}
public record EvidenceRequest(
    List<TextPart> sources, String criterion, int maxMatches) {}
public record EvidenceResult(List<TextSpan> spans) {}
public interface ExtractEvidence
    extends OperationCall<EvidenceRequest, EvidenceResult> {}
~~~

All extraction results contain distinct nonempty source spans in input-part order, then increasing start/end order; at most maxMatches (>0), with no inferred normalized value. Overlaps are allowed if spans differ. A successful empty list means no span returned by this invocation. The cap bounds returned evidence, not proof of completeness. The caller chooses how to parse, normalize, combine or judge the evidence. Each textual selector is nonblank (except the regex, whose validity follows Java Pattern). `ExtractEvidence` requests the information described by criterion, not merely occurrences of its wording. Return original spans that contain the requested information at a useful granularity; absence or incorrect extraction remains possible. For example, with `Deadline: Tuesday. The deadline reminder was sent yesterday.`, a request for the deadline may return `Tuesday` or `Deadline: Tuesday.`, but returning the bare word `Deadline` has not supplied the requested information. Literal, dictionary and field Operations preserve their narrower useful meanings with separate input contracts. An ordinary owner Routine can implement ExtractEvidence by looking up retained criteria and invoking the regex or field Operation that locates the requested information; no model, pattern registry or new framework is required. There is no requirement that every family ship alternatives of every technique.

| ID | Contract | Initial implementation |
|---|---|---|
| text.extract.regex | standalone PatternExtractionRequest -> EvidenceResult | JDK Pattern/Matcher |
| text.extract.literal | standalone LiteralExtractionRequest -> EvidenceResult | literal expression matching, Unicode case-insensitive |
| text.extract.dictionary | standalone DictionaryExtractionRequest -> EvidenceResult | Named vocabulary of retained alternative expressions, exact source spans |
| text.extract.fields | standalone FieldExtractionRequest -> EvidenceResult | Parse labelled text fields and extract values |
| text.extract.qa | ExtractEvidence | Compatible extractive QA model with start/end logits |
| text.extract.quote | ExtractEvidence | Criterion-directed verbatim quotation using a configurable compatible local model |

**Regex:** compile the supplied Java pattern once per call; captureGroup is 0 for the complete match or 1..groupCount. Visit each part with Matcher.find(); skip unmatched optional groups and zero-length captured spans; emit captured offsets/text directly. Stop at maxMatches. For the literal implementation, search for the supplied expression with Pattern.quote and CASE_INSENSITIVE / UNICODE_CASE, using the same matching logic (group zero). No normalization of input, no stemmer or language inference. Case folding does not imply accent insensitivity or semantic equivalence. The result contains occurrences of the requested expression, not inferred information about it. The regex Operation instead accepts the caller's explicit pattern and capture group. For known structured fields, the caller can use the regex or labelled-field Operation, among other suitable computations; regex permits caller-defined capture groups. Store reusable patterns in owner-editable Routine inputs or ordinary JSON files; no pattern registry. Java regex is not guaranteed linear-time; pathological regex cost is a documented limitation. The caller supplies the pattern. The baseline uses no additional dependency or native resource.

**Dictionary extraction:** use an owner-editable UTF-8 JSON object mapping a key to a nonempty list of literal expressions (aliases, abbreviations, domain vocabulary, retained corrections). Look up the supplied key exactly, then find case-insensitive Unicode literal matches for each expression in each original source using Pattern.quote. Collect exact original spans, deduplicate identical spans, sort by source and offsets, and cap at maxMatches. Unknown key returns no spans. Configure the dictionary file path through ordinary settings, effective on the next invocation. Read and validate that file for each call; retained corrections written by another Routine can affect a later execution without restart. Without a configured path the Operation is unavailable; an inaccessible or malformed configured dictionary fails descriptively rather than returning an empty evidence result.

**Labelled field extraction:** use the supplied field as a literal field name; scan original lines for the first ':' or '=' delimiter, compare the trimmed left field name case-insensitively, and return the nonblank right-hand value trimmed of surrounding whitespace with actual original offsets. Preserve repeated fields as distinct spans. Recognize actual line endings. This method is useful for labelled notes, copied configuration/output and retained records; other parsers may use different contracts. No configuration or model. A Routine can use these actual spans as candidates for later assessment or transformation.

**Extractive QA:** use a configured compatible ONNX extractive QA graph with a matching tokenizer and null-answer convention based on the configured model's designated classification token, as used by the reference SQuAD2 model. A different null-answer computation can be a different implementation. Initial reference resource: [deepset/xlm-roberta-base-squad2-distilled](https://huggingface.co/deepset/xlm-roberta-base-squad2-distilled) via the [onnx-community quantized export](https://huggingface.co/onnx-community/xlm-roberta-base-squad2-distilled-ONNX/tree/main/onnx), `model_quantized.onnx`, matching tokenizer/config. Reuse the local ORT/DJL setup in [semantic selection](semantic-selection.md#local-computational-resources-for-these-implementations). Feed the criterion as the question and original source text as context using the tokenizer's pair encoding. For long sources, use overlapping context-token windows that fit the actual model maximum together with the criterion and special tokens (initial overlap one quarter of context window). Map only context tokens back to original source UTF-16 offsets; use the tokenizer's actual offset convention and verify supplementary characters, accents and pair/window boundaries. For each window, compare its best valid nonempty start/end span (start <= end, context tokens only) with the model's null-answer score from the actual classification-token position in the encoded sequence. Score spans by start+end logits relative to that window's null score; retain spans whose finite margin strictly exceeds the configured nonnegative null-answer margin (initial 0). For duplicate source offsets across windows keep the greatest margin, select up to maxMatches by descending margin with source-order tie break and return in source order. The score is a heuristic for ranking, not calibrated cross-source confidence. Do not manufacture a normalized answer or translate. This specialist is intended for answer-like criteria and precise spans, can miss complex or non-question criteria, and has no established Catalan quality.

**Criterion-directed quotation:** use a configured compatible instruction model via [semantic selection](semantic-selection.md#local-computational-resources-for-these-implementations). Supply the criterion and all source text with private source labels and request up to maxMatches verbatim quotations containing the requested information, not merely related material. Include sufficient surrounding context to distinguish a relevant occurrence when the same phrase occurs in different contexts. Use a simple JSON array of objects with string fields `source` (private source label) and `quote` (verbatim text) for this particular multi-source output; JSON is useful here to preserve distinct strings and source association, not a general inference contract. Map each returned label to the supplied source, locate the exact quotation with String.indexOf, collect actual nonempty matching occurrences (including repetitions, up to the cap), deduplicate and return in source order. Never guess offsets or attribute invented text to the source; an invalid label or absent quotation is a computation failure, while a valid empty array is no evidence returned. This uses flexible criterion interpretation and can supply longer or multiple passages. It may fail semantically even when all quotations are exact; a repeated occurrence returned from an irrelevant context is a quality error, not a correct extraction because the string is present. The initial QA method can miss multiple answers within one window, since it selects one candidate per window; this is a method limitation, not a family requirement. Unlike QA, it is not restricted to predicting token spans from an answer head. Context limitations belong to this implementation. The prior tiny model returned irrelevant quotations; this method with replaceable resources is a design selection, not evidence that the problem is solved.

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
| text.summarize.e5 | SummarizeText | E5 semantic focus ranking and extractive selection |
| text.summarize.abstractive | SummarizeText | Abstractive same-language summarization using a compatible local model |

**Extractive algorithm:** use BreakIterator.getSentenceInstance(Locale.forLanguageTag(languageTag)) per part. Remove surrounding Unicode whitespace from each candidate while adjusting the original offsets, and skip blank candidates. Split words with the corresponding word iterator, retain tokens containing letters/digits, lower-case with Locale.ROOT. Optional owner-editable stopword lists by language (no configured list = none). Read the configured list for each call; actual inaccessible or malformed configured data is a failure, not silently ignored. Deduplicate candidates by their normalized token sequence (if no tokens, exact text); retain the first source occurrence. For a nonblank focus with remaining tokens, score each sentence by count of distinct focus tokens present divided by number of distinct focus tokens; only positive scores are eligible. If focus tokenization yields no tokens after stopword removal, use unfiltered focus tokens; if still empty, use the general score. For general focus, count document-wide occurrences of tokens in the distinct candidate sentences and score a sentence by mean of those corpus counts over its distinct tokens (zero for no tokens). Tie-break by earlier source/offset. Greedily select ranked sentences whose entire text plus one newline separator (if needed) fits maxChars; skip a sentence that does not fit, continue until exhausted. Emit selected sentences in original order joined by newline, and corresponding excerpts in exactly that order. No partial sentence or synthetic ellipsis. Exact repeated sentences are suppressed under the stated normalization; no semantic deduplication claimed. A focus that has no lexical match produces no summary, not a fallback to unrelated content. Complexity is linear in text/tokenization and token counts plus O(S log S) for S candidate sentences; retain original strings, spans and token counts, no quadratic pairwise similarity matrix. The lexical score is deliberately simple; the separate E5 implementation below offers semantic focus ranking without changing this algorithm.

**Semantic focused summary:** reuse sentence boundaries, exact offsets, deduplication, source-order output and whole-sentence character-budget selection of the lexical algorithm. For nonblank focus compute E5 query/passage cosine for each sentence; select highest eligible sentences using an independent owner-editable minimum (initial 0.75, an uncalibrated starting value, not a quality guarantee). For empty focus use the existing general corpus-frequency score as an explicit part of this hybrid algorithm. The configured encoder's real context limit applies; its dimension and capacity are not assumptions of the summary algorithm. Unlike evidence extraction, a focus-related sentence is itself a legitimate summary candidate, subject to quality evaluation. No new model or independent sentence-ranking service.

**Abstractive summary:** use a configured compatible local instruction model with supplied material, focus (or general summary), language and maxChars. Ask for the reduced text itself; consume plain final text without JSON, construct SummaryResult(text, List.of()). Use the configured finite context and request the character bound in the task text; check the actual returned Java length; no silent truncation or fabricated excerpts. A generated answer can paraphrase and synthesize across passages, where extraction cannot compress sufficiently; it can also omit or alter facts. Empty source material returns an empty result without inference. Evaluate substantive preservation, compression, and resource cost alongside lexical and semantic extractive alternatives.

## 4. Reformulate

Express existing information in a specified form, rather than infer new facts. Deterministic formatting and flexible linguistic rewriting have different input domains. The former remains useful without a model; do not pretend it can paraphrase arbitrary instructions.

~~~java
public enum LineForm { BULLETS, NUMBERED, PARAGRAPH }
public record LineFormatRequest(String text, LineForm form) {}
public record DictionaryRewriteRequest(String text, Map<String, String> replacements) {}
public record TemplateRequest(String template, Map<String, String> values) {}
public record ReformulationRequest(
    String text, String purpose, String languageTag, int maxChars) {}
public record ReformulationResult(String text) {}
public interface ReformulateText
    extends OperationCall<ReformulationRequest, ReformulationResult> {}
~~~

| ID | Contract | Initial implementation |
|---|---|---|
| text.reformulate.lines | standalone LineFormatRequest -> ReformulationResult | deterministic line-to-list / paragraph formatting |
| text.reformulate.dictionary | standalone DictionaryRewriteRequest → ReformulationResult | Literal dictionary substitution, single pass |
| text.reformulate.template | standalone TemplateRequest → ReformulationResult | Fill named placeholders with supplied text |
| text.reformulate.generate | ReformulateText | Direct same-language transformation with a configurable compatible local model |
| text.reformulate.edits | ReformulateText | Model proposes localized replacements; Java preserves other source text |

**Line formatter:** split with String.lines(), strip surrounding whitespace, omit blank lines, preserve item content/order. BULLETS prefixes each item with "- "; NUMBERED prefixes with decimal sequence starting at 1 and ". "; both join with newline. PARAGRAPH joins items with a single space. No removal of already existing list prefixes, reordering, translation, summarization or semantic correction. This is callable as a useful visible transformation of ordinary lists, notes and extracted excerpts; specific templates and single replacements can remain ordinary Java in Routines. No extra dependency or configuration needed: format choice is in the request.

**Dictionary transformation:** accept a map of nonempty literal source strings to replacement strings (empty replacement means deletion). Scan input left to right, at each position choose the longest matching key, append the replacement and advance by the original key length; otherwise copy the next code point. Never reprocess replacement text. Exact case-sensitive matching, no regex or automatic paraphrasing; the caller can retain ordinary replacement maps for terminology, abbreviations or preferred phrasing. Reject null/malformed Unicode and invalid keys. No inference.

**Template transformation:** replace each literal `{{name}}` placeholder in the supplied template with the corresponding value, without reinterpreting substituted text. Names are nonblank literal keys with no braces; an opening double-brace delimiter must terminate in a matching double-brace delimiter. Unknown or malformed placeholders fail explicitly; ordinary single braces are literal text and unused values are permitted. A template with no placeholders returns unchanged text. This realizes retained forms and recurring wording using actual caller-provided information, not flexible interpretation. No expression language, execution or new resource type. The caller may load templates and values from ordinary files.

**Flexible reformulation:** nonblank purpose states the desired wording/form; use text, purpose and languageTag to produce a same-language rewrite, retaining relevant meaning, numbers, negation, uncertainty and names. Do not add unsupported factual claims. These are semantic goals, not mechanically guaranteed invariants. Enforce maxChars > 0 and return empty text for blank input or when no rewrite is produced. Reject invalid or overlength/incomplete output rather than silently truncate. An already suitable text may legitimately remain unchanged; unchanged output in a case requiring a material transformation is a quality failure, not successful evidence of rewriting. The line formatter is a distinct contribution, not a substitute for flexible reformulation. No translation or arbitrary open-ended generation is implied.

**Direct linguistic generation:** use a configured compatible instruction model via the process invocation in [semantic selection](semantic-selection.md#local-computational-resources-for-these-implementations). Supply text, purpose, same-language instruction and requested character bound. Consume plain final text; no compulsory JSON or model-specific registration. Start with greedy decoding and editable supported decoding settings. Compare reference models under the same Operation, changing its configured resource.

**Localized edit composition:** use the same compatible local invocation or a separately configured resource to propose edits instead of regenerating the entire text. Divide the input into numbered complete sentences (JDK BreakIterator with the supplied languageTag); retain each original UTF-16 sentence range, excluding surrounding whitespace; retain intervening whitespace separately as unchanged source text. Supply the entire original text, numbered sentence ranges and the requested purpose. Ask for a JSON array of replacements with fields `id` (sentence number) and `text` (new sentence text, possibly empty). Java checks actual IDs, rejects duplicate IDs, applies replacements in source order using original ranges, and copies every unchanged segment verbatim. Empty edits leave text unchanged; reject invalid output or a result exceeding maxChars. This is useful for targeted changes while preserving unaffected material; it can also fail on purposes requiring reordering or whole-text transformation. It is an independently selectable method, not a new output contract or a second registration for a different model. Evaluate both for meaningful transformation and preservation; neither guarantees correctness.

## 5. Implementation selection and resource boundaries

All the selected deterministic and semantic computations remain selected under their respective contracts; ExtractEvidence covers the common requested-information contribution. The local QA method has its own enablement, graph/tokenizer/config paths, actual input capacity, supported execution provider, thread count and null-answer margin; the dictionary extractor has an owner-editable file path; the focused summary has its own relevance minimum. Generation and edit Operations use method-specific configuration with compatible replaceable resources. No common generator, fixed model or compulsory prompt/JSON protocol governs these contracts. Optional resources may be installed independently; base functionality remains usable without an LLM. A distinct transformation with different input semantics can have its own standalone contract. These are development selections, not completed quality evaluations.

The [historical Windows CPU trial](https://github.com/DidacLL/escorIA/blob/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/worker/operation-design/windows-proof/REPORT.md) used Qwen3-0.6B-Q8_0 and llama.cpp b12835, returned irrelevant quotations and changed meaning in Catalan. This demonstrates technical integration, not suitability. Original code, fixtures and artifact digests remain in Git history.

## 6. Direct invocation and observations

Use the concrete record classes and family interfaces above with [ordinary registration and direct-input conversion](../CALLABLES-TECHNICAL.md). All records have JSON-object representations with component names as keys, lists as arrays, maps with string keys as objects, strings and integers native, LineForm as its exact enum name (explicit conversion); no arbitrary Java type names. Empty successful results are {"spans":[]} or {"text":"","excerpts":[]} or {"text":""} as appropriate. The common call log records actual inputs and results or failures, with execution measurements. No file is written or effect reported by these pure transformations. Model process startup is implementation behavior, not an external effect claimed by the transformation. Describe the model or algorithm in the callable description and useful diagnostic logs; no generated confidence score.

Example direct invocation (arguments.input):

~~~json
{"text":"dept. and acct.","replacements":{"dept.":"department","acct.":"account"}}
~~~

For `text.extract.literal`, `text.extract.dictionary` and `text.extract.fields`, pass the same sources and maxMatches as the regex example below, with `expression`, `key` or `field` respectively instead of the regex/captureGroup. Only `text.extract.qa`, `text.extract.quote` and other compatible family implementations accept the `EvidenceRequest` criterion. For `text.reformulate.template` use `{"template":"Dear {{name}},","values":{"name":"Alex"}}`. Both inputs are ordinary records; callers can retain the maps and template independently of the Operations. Other direct invocation examples follow.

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
| Dictionary and field extraction | Retained aliases and repeated labelled values; mixed line endings, Unicode offsets, unknown dictionary key and no match; cap and source order. Distinguish literal occurrence, dictionary synonym occurrence, labelled field value and requested-information extraction using a source containing a field and unrelated occurrences of its name. Write a dictionary correction in a separate execution and verify that the next call uses it without restarting the core. Missing or malformed configured data is a failure, not no evidence. |
| Dictionary/template transformation | Overlapping replacement keys, deletion and no recursive substitution; missing placeholders, literal inserted braces, Unicode and retained templates. |
| Semantic evidence | Use passages from study notes, messages, file descriptions and structured-looking prose, including paraphrases, multiple sources, distractors, absent answers and multilingual cases. Assess whether returned source spans contain the requested information at a useful granularity; e.g. a specific answer phrase or a complete supporting passage depending on the request. Compare against conventional Operations or Routines only when the caller has arranged the same requested-information task, not by treating different selectors as interchangeable. Include repeated quotations in conflicting contexts and multiple answers within a QA window; measure missed or irrelevant occurrences. Always verify original source membership, offsets, order and cap; correctly grounded but irrelevant passages count as quality errors, not validator successes. |
| Semantic summary/rewrite | Use short and longer notes, document descriptions, correspondence and instructions in English, Spanish and Catalan, with general and focused summaries and different legitimate rewrite purposes. Include dates, quantities, names, negation, uncertainty and competing facts. E.g. "Do not ship 12 units before Tuesday; Anna may confirm." must not assert shipment, change quantity or drop uncertainty in an appropriate rewrite. Compare useful retained information, omissions and unsupported additions, length, actual latency/memory and failures; compare actual alternatives where relevant. Exercise empty input, actual context and output limits; test direct generation and localized edit composition separately, including preservation of unedited original text by the latter. Do not judge semantic quality from output validity. |
| Integration | Direct JSON and nested Java calls yield same contract values; switch compatible extraction, summary and flexible reformulation implementations without changing the caller, and change a compatible configured resource without changing the Operation; inspect actual source text/results and separate failures; missing optional model leaves deterministic Operations usable; retain/reload evidence with its source text in separate executions. |

The historical CPU proof is negative semantic evidence. Verify the selected implementations on representative source material and original expected meaning. Do not require generated JSON or tests of an abandoned adapter for a technique that does not use it.

## 9. Technical references

Evidence: [Java 25 Pattern](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/util/regex/Pattern.html), [Matcher](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/util/regex/Matcher.html), [BreakIterator](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/text/BreakIterator.html), [String](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/lang/String.html); [accepted comparative synthesis](https://github.com/DidacLL/escorIA/blob/aad7a1e701ccc1f42c1330af17c302e7f6d1e92e/.agents/orchestrator/computational-discovery/SYNTHESIS.md), [generative discovery](https://github.com/DidacLL/escorIA/blob/aad7a1e701ccc1f42c1330af17c302e7f6d1e92e/.agents/worker/computational-discovery/generative.md), [technical context](https://github.com/DidacLL/escorIA/blob/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/orchestrator/computational-discovery/TECHNICAL-CONTEXT.md). Upstream API and artifact documentation establishes availability, not installed behavior or quality.
