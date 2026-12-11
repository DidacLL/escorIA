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

**Regex:** compile the supplied Java pattern once per call; captureGroup is 0 for the complete match or 1..groupCount. Visit each part with Matcher.find(); skip unmatched optional groups and zero-length captured spans; emit captured offsets/text directly. Stop at maxMatches. For the literal implementation, treat the criterion as a literal phrase and search with Pattern.quote and CASE_INSENSITIVE / UNICODE_CASE, using the same matching logic (group zero). No normalization of input, no stemmer or language inference. Case folding does not imply accent insensitivity or semantic equivalence. This gives a cheap, reproducible interpretation of an evidence request. The literal implementation accepts a nonblank phrase as its criterion and returns its exact source matches on a best-effort basis. For known structured fields use regex instead, including caller-defined capture groups, e.g. a date or reference number. Store reusable patterns in owner-editable Routine inputs or ordinary JSON files; no pattern registry. Java regex is not guaranteed linear-time: the caller supplies the pattern and determines how to obtain it; pathological regex cost is a documented limitation. The baseline uses no additional dependency or native resource.

**Candidate source passages:** retrieve relevant source passages as inputs to extraction or independent judgment. Maintain their original text and source association. Selecting a passage by relevance supplies a candidate containing possible evidence. The chosen extractor must still establish the requested span or return no result. See the [retired K experiments](https://github.com/DidacLL/escorIA/blob/4177e6a9ee3dc7c57e3387435792d21028f3e26d/.agents/orchestrator/stage1-computational-functionality/VERIFICATION.md) for the observed distractor and its score.

**Evidence requested by meaning:** the accepted design also allows an `ExtractEvidence` implementation that locates the requested information when the source uses different wording. Its result is a relevant original span or no result with the same source identity and offset semantics. An implementation can use known source structure, evaluate candidate spans or locate the answer directly. Verify both the relevance of the span and its exact grounding, including material without an answer. The current draft supplies regex and literal extraction. The semantic alternative has no current implementation; the retired generator and relevance trials remain evidence rather than a selected technique.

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

**Semantic focus:** an alternative may select passages that satisfy a focus despite differences in wording. A Routine can use ranked passages to select the material and can call the extractive summarizer with that material and an appropriate focus. The selected built-in summarizes complete source sentences. Evaluate the usefulness of the entire composition against the requested focus.

**Abstractive summaries:** some tasks benefit from a new expression of the source meaning. The contribution remains reduction to a useful same-language text under the supplied focus and length. Compose known structure when it suffices. Evaluate other techniques by factual preservation and useful compression on representative inputs. A result without original excerpts has an empty excerpts list.

## 4. Reformulate

Express supplied information in the form or wording requested by the caller. The line formatter applies an explicit structural operation. Flexible reformulation derives revised wording from supplied text and a stated purpose. The caller supplies the intended effect on the wording. The implementation determines which changes express the source for that purpose.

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

**Flexible reformulation:** a nonblank purpose states the desired wording or form. Produce a same-language change from the supplied text. Retaining meaning, including names, quantities, negation and uncertainty, is a semantic goal. maxChars is a positive UTF-16 bound on the final text. Blank input, unchanged wording and an invocation that produces no rewrite yield an empty result. A completed result stays within the bound and contains the actual wording. Callers can retain the original alongside the result. An implementation may derive targeted edits, construct new wording directly, or compose supplied structure, rules, retained information and linguistic computation. A caller can use the flexible contract without supplying the replacement text, the edit ranges or a previously authored rewrite for that request.

## 5. Implementation selection and resource boundaries

The draft supplies structural formatting and explicit edit application. These Operations also let a Routine express a purpose it already knows how to realize. An author may choose a template, reuse retained wording or calculate changes from known fields and conventions. A Routine that actually determines suitable changes from supplied text and purpose can provide the flexible contract. The ability to author a Routine supplies an extension path. The current retained-wording witness supplies a previously authored substitution for a known purpose.

`text.reformulate.edits` takes the original text and a list of replacements with zero-based half-open UTF-16 ranges in that text. Each replacement supplies the exact text to substitute. All ranges refer to the unmodified input. Apply edits in range order, retain every unedited part exactly and return the resulting wording. Permit insertion, removal and replacement. Validate well-formed Unicode, range boundaries, nonoverlap and unique starts. Distinct edits at the same position require the caller to compose them into one replacement. Empty edits return the original unchanged. The edit Operation applies known work and need not infer its purpose. A Routine that implements `ReformulateText` decides relevance, preserves meaning for the selected purpose, and observes its caller-supplied output bound.

~~~java
record WordingEdit(int startInclusive, int endExclusive, String replacement) {}
record WordingEditsRequest(String text, List<WordingEdit> edits) {}
~~~

**Delivery status:** flexible reformulation remains in the accepted repertoire. The current draft has no implementation that determines revised wording from the supplied source and stated purpose across its supported purposes. Deliver a callable implementation of `ReformulateText` for that work. An implementation may use specialized linguistic computation or an appropriate composition. Declare its supported inputs and resources. Keep line formatting, explicit edits and owner-authored Routines usable independently. If the selected flexible implementation needs a resource and that resource is absent, use the existing unavailable-call behavior. A supported call that finds no suitable rewrite may return the ordinary empty result. This capability calls for source-grounded same-language transformation for a specified purpose; unrestricted generation and translation remain outside it.

Compare candidate methods on whether they achieve the requested purpose and preserve the relevant meaning, including qualifications and constraints. A compatible owner-selected model is one option. The delivery decision depends on observed language behavior and resource costs for the work, including where ordinary transformation and reuse can carry part of it.
The [historical Windows CPU trial](https://github.com/DidacLL/escorIA/blob/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/worker/operation-design/windows-proof/REPORT.md) and [subsequent stdio and rule trials](https://github.com/DidacLL/escorIA/blob/62571f5d8176cf8916ac10b002956d8cc57ab497/.agents/orchestrator/stage1-computational-functionality/VERIFICATION.md) describe their actual computations, results and limits. Their reported outputs and shortcomings belong to those experiments.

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

Summary input {"sources":[{"sourceId":"note-1","text":"Due: 2026-12-01. Cost: EUR 50."}],"focus":"Cost","languageTag":"en","maxChars":80}; expected extractive text "Cost: EUR 50." with excerpt at [17,30). Formatter input {"text":"Due: 2026-12-01\nCost: EUR 50","form":"BULLETS"} -> {"text":"- Due: 2026-12-01\n- Cost: EUR 50"}. A Routine or a future built-in that implements ReformulateText uses the publicly declared request and result above.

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

Verify selected implementation contracts through their actual callable paths. Evaluate any research method against the purpose and usefulness of the resulting material.

| Area | Cases and checks |
|---|---|
| Regex/literal | Example §6 returns exact date range; "A😀B" with regex "😀" -> start 1, end 3; optional capture absent skipped; empty match skipped; repeated matches across two sources preserve identity/order/cap; invalid group/pattern throws; literal "a.b" does not match "axb", Unicode case-folded comparison; no result yields empty list. |
| Source integrity | Duplicate IDs/null/malformed Unicode rejected; source excerpt equality and non-splitting surrogate boundaries for every returned span. Retain a span with the original text; verify its offsets against that text, and extract again from edited text. |
| Extractive summary | Focus Cost example §6; no matching term returns empty; general focus selects higher corpus-frequency sentence, ties by position; repeated normalized sentence appears once; verify ordering and exact maxChars accounting including separator; cap smaller than any candidate yields empty. Exercise English, Spanish and Catalan segmentation/accents and multiline whitespace; inspect offsets against original. |
| Line formatter | Empty/blank input -> empty; CRLF and blank lines stripped; "a\n\nb" -> "- a\n- b", "1. a\n2. b" or "a b" by mode; preserve numbers, names and accents; unknown enum fails conversion. |
| Wording edits | Exercise out-of-order disjoint edits, insertion, deletion and replacements beside supplementary Unicode characters. Check the original untouched text and report invalid boundaries and overlap. |
| Owner reformulation | Use an authored Routine to apply retained wording to supplied material. Preserve untouched details, reflect later changes to the retained file and return absence when the Routine has no applicable wording. |
| Flexible reformulation | Invoke the actual implementation directly and from a Routine with source text, purpose, language and length bound. Use varied supported purposes, including changes in wording and organization, and vary the purpose for the same source. Check whether each result serves its purpose while retaining quantities, names, negation, uncertainty and other relevant facts. Assess novel source wording as well as material suitable for reuse. Separate missed rewrites, semantic errors and unavailable resources from valid useful results. |
| Integration | Direct JSON and nested Java calls yield same contract values; switch summary implementation without changing caller, inspect actual source text/results and separate failures; missing optional model leaves deterministic Operations usable; retain/reload evidence with its source text in separate executions. |

The historical CPU proof is negative semantic evidence. Verify the replacement technique on representative source material and original expected meaning. Do not require generated JSON or tests of an abandoned adapter for a technique that does not use it.

## 9. Technical references

Evidence: [Java 25 Pattern](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/util/regex/Pattern.html), [Matcher](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/util/regex/Matcher.html), [BreakIterator](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/text/BreakIterator.html), [String](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/lang/String.html); [accepted comparative synthesis](https://github.com/DidacLL/escorIA/blob/aad7a1e701ccc1f42c1330af17c302e7f6d1e92e/.agents/orchestrator/computational-discovery/SYNTHESIS.md), [generative discovery](https://github.com/DidacLL/escorIA/blob/aad7a1e701ccc1f42c1330af17c302e7f6d1e92e/.agents/worker/computational-discovery/generative.md), [technical context](https://github.com/DidacLL/escorIA/blob/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/orchestrator/computational-discovery/TECHNICAL-CONTEXT.md). Upstream API and artifact documentation establishes availability, not installed behavior or quality.
