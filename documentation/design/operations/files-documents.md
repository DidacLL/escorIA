# Files and documents — initial Operation design

The Windows proof confirmed PDFBox raster handoff to OCR and showed why the Windows discovery adapter needs a reparse-point check. [Windows proof](../../../.agents/worker/operation-design/windows-proof/REPORT.md) · [Integrated contracts](README.md)

Scope: [initial repertoire](../INITIAL-REPERTOIRE.md), issue [#39](https://github.com/DidacLL/escorIA/issues/39), Plan #38. This is a proposed implementation design for integration, not implemented functionality. It follows [CALLABLES-TECHNICAL](../CALLABLES-TECHNICAL.md) and [APPLICATION-TECHNICAL](../APPLICATION-TECHNICAL.md).

## Shared values and identity

Use the default filesystem's java.nio.file.Path for actual local file identities. Inputs must be absolute paths on the core's OS (including supported UNC paths on Windows); reject relative paths and invalid syntax. Do not silently resolve relative to the process directory, case-fold, normalize away '..' across links, infer paths from display names, or require toRealPath for a destination that does not exist. Paths designate locations, not persistent file IDs or immutable content: aliases, renames, replacement and concurrent edits are possible. Files.isSameFile is useful when comparing existing locations; it is not a permanent identity. Discovery returns actual Paths, including the names found, not candidate strings requiring another search.

Proposed Java value declarations (imports from java.nio.file, java.time, java.util and java.awt.image; each public type in its own file):

~~~java
enum EntryKind { REGULAR_FILE, DIRECTORY, SYMBOLIC_LINK, OTHER }
enum Collision { FAIL_IF_EXISTS, REPLACE }
record FileInfo(Path path, EntryKind kind, Long sizeBytes,
                Instant lastModified, Instant lastAccess,
                Instant creationTime) {}
record FileProblem(Path path, String message) {}
record DiscoverFilesInput(Path root, int maxDepth, int maxEntries) {}
record DiscoverFilesResult(List<FileInfo> entries,
                           List<FileProblem> problems, boolean limitReached) {}
record ReadTextInput(Path path, String charset, int maxBytes) {}
record ReadBytesInput(Path path, int maxBytes) {}
record WriteTextInput(Path path, String text, String charset,
                      Collision collision) {}
record WriteBytesInput(Path path, byte[] bytes, Collision collision) {}
record TransferFileInput(Path source, Path destination,
                         Collision collision) {}
record SourceRef(Path path, Integer pageNumber) {}
record DocumentPart(SourceRef source, String text) {}
enum DocumentFormat { PLAIN_TEXT, PDF, DOCX }
record DocumentTextInput(Path path, DocumentFormat format,
                         String charset, int maxChars) {}
record DocumentTextResult(List<DocumentPart> parts) {}
record RenderPdfPageInput(Path path, int pageNumber, int dpi,
                          long maxPixels) {}
record PageImage(SourceRef source, int dpi, BufferedImage image) {}
record TextVersions(List<String> before, List<String> after) {}
record LineRange(int startInclusive, int endExclusive) {}
record LineEdit(LineRange before, LineRange after) {}
record TextEdits(List<LineEdit> edits) {}
~~~

Use non-null values except where explicitly stated: sizeBytes is null for non-regular entries; pageNumber is null for unpaginated sources; charset is null for PDF/DOCX. Lists are immutable snapshots; copy mutable byte arrays on entry/return where needed for value observation. A BufferedImage is the actual raster returned to the caller, treated as read-only by consumers unless deliberately copied. Timestamps are provider-reported basic attributes, including provider fallback values where unsupported; not guaranteed historical facts. The path is not a content version. A retained text part should retain its actual text together with the reference; if validating against later file contents matters, the producing Routine can retain a digest of those contents or of the exact extracted text. File size and timestamp alone do not prove equality.

SourceRef and PageImage are proposals for integration with semantic, transform and recognition workers, not new global requirements. A semantic item may refer to a DocumentPart or use a caller-chosen stable candidate ID mapped to that part. Offsets into extracted text refer to that exact Java String, not to bytes, PDF coordinates or a subsequently read file. For text spans prefer zero-based half-open UTF-16 indices (String.substring semantics); line edits below have their own distinct unit. No universal source hierarchy or automatic retained-data association.

## Registration and concrete callable contracts

Each row registers one initial built-in, extending Operation<I,O> with its specified types and ordinary final call boundary. IDs are proposed stable IDs. Standalone contracts are sufficient for file actions with distinct effects. Document text and page rendering each have one format-aware or format-specific implementation; introduce a family only when another implementation can satisfy the same supported-input and outcome semantics. Text edits has a concrete family interface to support interchangeable line-diff implementations, including a future Routine. Do not register a library helper or each file extension as a separate Operation.

| ID | Input | Output | Implementation |
|---|---|---|---|
| files.discover | DiscoverFilesInput | DiscoverFilesResult | NIO walkFileTree |
| files.properties | Path | FileInfo | NIO readAttributes |
| files.read-text | ReadTextInput | String | NIO + CharsetDecoder |
| files.read-bytes | ReadBytesInput | byte[] | NIO bounded stream |
| files.write-text | WriteTextInput | Path | NIO + CharsetEncoder |
| files.write-bytes | WriteBytesInput | Path | NIO write |
| files.copy | TransferFileInput | Path | Files.copy |
| files.move | TransferFileInput | Path | Files.move |
| documents.text | DocumentTextInput | DocumentTextResult | JDK, PDFBox, POI |
| documents.render-pdf-page | RenderPdfPageInput | PageImage | PDFBox PDFRenderer |
| text.line-edits.myers | TextVersions | TextEdits | java-diff-utils Myers |

~~~java
interface IdentifyLineEdits extends OperationCall<TextVersions, TextEdits> {}
~~~

Read/write text and bytes are separate so arbitrary retained bytes are not silently decoded, while a text Routine can use an ordinary String directly. Copy and move share an input shape, not semantics. No family for them. The lookup overload for standalone Operations uses the actual reifiable input/output classes (including Path.class and byte[].class). The diff implementation implements IdentifyLineEdits and extends Operation<TextVersions,TextEdits>. There is no generic outcome envelope. Invalid inputs fail with IllegalArgumentException; inaccessible, missing, malformed, unsupported or unsuccessful file/parse work throws an informative exception (normally IOException or a library exception with context). A successfully read empty file, empty page or identical text pair is a valid result, not a failure. No implicit alternative implementation, owner prompt or retry.

## File discovery and properties

DiscoverFilesInput.root must be an existing directory. maxDepth >= 1 counts edges from the root (root depth 0, immediate children depth 1); maxEntries >= 1 bounds the returned entries. Return directories and regular files as well as links/other entries, excluding the root; include hidden entries if accessible. Do not descend symbolic links. Use Files.walkFileTree without FOLLOW_LINKS, using the supplied BasicFileAttributes and recording preVisitDirectory, visitFile and visitFileFailed; postVisitDirectory with an exception also records a problem. The root must be openable or the call fails. Inaccessible descendants are reported and other branches continue. Stop when the entry cap is reached and set limitReached=true (it means enumeration stopped at the cap, not proof that additional entries existed). No order is promised, and the walk is not a transactional snapshot. Callers filter and sort with ordinary Java; e.g. select REGULAR_FILE and test extensions without losing the underlying Path.

Use NOFOLLOW_LINKS for standalone properties and for checking the root. Reject symbolic-link roots. On Windows the default NIO walk descended a junction. Query GetFileAttributesW on the root and before descending a directory, using the Windows adapter and validated absolute Path. Reject a reparse-point root. Return a descendant reparse directory as an observed entry and skip its subtree. If the attribute query fails, fail at the root or record a descendant problem and skip descent. Apply this rule also when NIO reports a directory at the depth limit. Depth and entry limits are not security boundaries. The properties Operation throws for an inaccessible/missing path and never converts that to zero bytes. Determine kind from BasicFileAttributes; use size only for a regular file. Creation/access/modified times use Instant from FileTime; the provider may synthesize a default as described by BasicFileAttributes. No MIME sniffing or registry of file types is needed. A file extension is ordinary path-derived information, not a guarantee of document format.

## Ordinary reads, writes and transfers

Read bytes from a regular file through Files.newInputStream and a bounded read (read at most maxBytes + 1, using safe integer arithmetic; reject invalid bounds, fail if the additional byte exists). Do not rely solely on an initial Files.size check: the file may grow. Read text through the same ordinary helper and Charset.forName(charset). A decoder with REPORT for malformed/unmappable input must reject invalid bytes rather than substitute characters. UTF-8 is the initial direct-invocation example, not imposed on every file. Do not remove a BOM or normalize newlines implicitly. No guarantee of a coherent snapshot during concurrent modification. Reads have no intended file mutation, though filesystem access timestamps may change.

For writes, encode the full text first with a strict CharsetEncoder and reuse the ordinary byte-writing helper. The caller supplies the complete destination and collision policy. The parent must already exist; do not make directory trees implicitly. For FAIL_IF_EXISTS use CREATE_NEW; for REPLACE create or truncate a regular file (CREATE, TRUNCATE_EXISTING, WRITE). A successful return is the destination Path; the caller can read it again. No append, automatic format conversion, deletion or universal datastore. A failed write may have partially changed a destination; never claim rollback. Application-owned definitions/settings needing atomic replacement follow the existing application design (temporary sibling and atomic move if supported); this ordinary owner-selected write is not a transactional storage API.

Copy/move operate on single regular files, not recursive directory trees, with explicit destination and existing parent. Use Files.copy or Files.move, with REPLACE_EXISTING only when requested. A move is also rename; cross-volume moves are subject to provider behavior and are not promised atomic. Do not promise ACL, timestamp or filesystem-specific metadata preservation; initial copy transfers content. Before an effectful operation reject a known final-component symbolic link as source or destination (or non-regular existing destination); reject known same-file source and destination even through aliases. Treat an absent destination as normal, not as permission denial; don't use Files.exists to turn unknown access into absence. Parent symlinks are ordinary paths, and these checks are not race-free security controls. Open regular file inputs for reads/document operations with the same final-component link policy. Ordinary owner OS permissions apply.

After a successful write/copy/move call reportEffect with the actual operation and path(s), byte count for writes, and collision policy; do not infer downstream effects or claim that a replacement occurred merely because REPLACE was allowed. For an exception after starting mutation, explicitly report possible partial destination/source effects when applicable and propagate the failure. JDK copy/move failures can leave uncertain file state. Routines wanting stronger behavior choose staging/verification themselves with ordinary Java. No extra persistent state is introduced.

## Document text

documents.text explicitly selects the format. No autodetection claim. Plain text supports any file actually encoded using the requested charset (e.g. .txt, .md, .csv, .json, .log, .xml as literal text, not structured extraction); require charset. Use a strict streaming decoder, limiting decoded output to maxChars (positive UTF-16 code units); fail when exceeded rather than silently truncate. PDF and DOCX require charset=null. Return one unpaginated DocumentPart for plain text and DOCX, including empty text if appropriate. Close all streams/documents with try-with-resources.

- **PDF:** use org.apache.pdfbox.Loader.loadPDF(File) with PDFBox 3.x, PDFTextStripper and its one-based start/end page selection. Return one DocumentPart per actual page in document order, including blank/image-only pages. Configure sortByPosition=true and LF line/page separators consistently; extraction is approximate reading order, not an exact reproduction of columns, tables, coordinates, styles or glyphs. Set page start/end to the same page, reset the stripper or instantiate a fresh one per page; enforce the total output cap via a counting Writer to writeText, not by building an unlimited string first. No OCR automatically. Password-required PDFs are unsupported initially; if document permissions prohibit extraction, fail explicitly. Invalid/corrupt or unsupported encryption/encoding errors propagate. Text may be absent or imperfect even if parsing succeeds; blank text is only a useful OCR candidate, not proof of no embedded text.
- **DOCX:** use org.apache.poi.xwpf.usermodel.XWPFDocument and XWPFWordExtractor from poi-ooxml for the extractor's logical text, not Word layout. No page numbers are invented; pages depend on a layout engine. Support ordinary body paragraphs and tables as exposed by the extractor; headers/footers/notes and other special material are only as actually extracted. Do not claim tracked-change semantics or image recognition. Apply maxChars to the extracted String (POI constructs the document/extracted text before this check; see resource limits below). Reject encrypted, invalid or unsupported packages. Keep POI ZIP expansion protections enabled. Do not execute macros or launch Office.

No initial parsing for legacy .doc, .xlsx, .pptx, .odt, HTML as structured markup, or email/container formats. No automatic conversion through a locally installed office suite. Additional formats can be added when concrete use warrants them. The dispatcher is ordinary Java inside the Operation, not an extension framework.

## Document page images

documents.render-pdf-page supports PDF only. pageNumber is one-based (1..PDDocument.getNumberOfPages), dpi is a positive integer; a practical explicit starting value is 150 or 200, with 300 for small text when resources permit. maxPixels is a positive caller limit. Use PDFBox PDFRenderer.renderImageWithDPI(pageNumber - 1, dpi, ImageType.RGB); honor effective crop box and rotation. Estimate dimensions using the renderer's points-to-pixels conversion, conservatively round up, account for rotation, check dimension and pixel-product overflow and reject above maxPixels before rendering. Check actual raster dimensions too. The cap bounds requested raster size, not all PDFBox internals. Respect applicable document permissions, reject password-required input, propagate rendering failures (including unsupported image codecs). Return the actual BufferedImage and the source path/page/dpi, not merely a filename or the original embedded image. A whole page raster includes vector text, drawn objects and rendered image content. Only one page at a time; no requirement to keep all pages in memory or write temporary PNGs for in-process calls. Do not render DOCX pages using POI; it is not a layout engine.

Recognition integration: propose accepting BufferedImage (or a small request record carrying it and recognition settings) for the in-process OCR callable. Source association can be preserved by the calling Routine via PageImage.source; if OCR returns spans, distinguish their coordinates from textual UTF-16 offsets. For an OCR implementation requiring a file or encoded bytes, use ImageIO PNG in its adapter (a private temporary file when required by an external executable, cleaned up after use). No new conversion Operation is necessary. Computer acquisition can return the same raster type if it fits that group's contract. If a recognizer instead accepts an image path only, coordinate the explicit conversion using ordinary Java; do not force a global image store.

## Text version edits

IdentifyLineEdits receives the two ordered lists of text lines. Lines are non-null Strings without CR/LF terminators; other characters, whitespace, empty lines and repeated lines are significant. This is a line-level sequence comparison, not a character-level diff, move detector or semantic comparison. A caller starting with Strings can use String.lines().toList(); this deliberately treats CR, LF and CRLF as line boundaries and does not distinguish a final terminator from its absence. If exact newline bytes matter, compare the original bytes separately. No automatic path association.

Use java-diff-utils DiffUtils.diff(before, after, new MyersDiff<>()) with exact String equality. For each non-equal delta use source chunk position and size for before, target chunk position and size for after. Convert to zero-based half-open ranges in the **original complete lists**, not incrementally edited positions. Canonicalize consecutive deltas with no unchanged lines between them into a single edit; order by before position then after position. A non-empty before and empty after range is removal; empty before and non-empty after is insertion; both non-empty is replacement. Both empty is invalid. Endpoints may equal list size, including a zero-length range at EOF. Ranges are monotonic and non-overlapping in each version. Unchanged gaps must have equal lengths and identical corresponding lines. Applying the edits using slices of after and unchanged slices of before reproduces after exactly. Return an empty list when the sequences are equal. No extra copy of changed text needed; the caller already has both inputs. Multiple valid minimal alignments may exist for repeated lines; callers must not depend on tie-breaking or semantic equivalence. Alternative implementations must satisfy these range and reconstruction semantics and produce minimal insertion/deletion edit distance, allowing replacement to represent adjacent deletions/insertions.

Example: before=["A","B","C","D"], after=["A","X","C","D","E"] yields before[1,2)/after[1,2) and before[4,4)/after[4,5). An insertion at start is before[0,0)/after[0,1). A retained per-line result for unchanged C may be reused at its corresponding new index only if its computation did not depend on changed context; this Operation supplies alignment, not an invalidation policy. Store the old input alongside prior computation, and compute a fresh result for changed or context-dependent material.

## Direct invocation and inspection

The application already converts arguments.input for a registered Operation. Use JSON field names matching the records, with the following explicit conversions; no arbitrary class selection by frontend. Use absolute local path strings as the Path representation and ISO-8601 Instant strings. A standalone Path input is a JSON string, not an object. Enums use exact names. Lists are arrays, ranges are objects, null has the limited meanings above. Examples of arguments.input (Windows JSON escaping):

| Operation | Input | Result representation |
|---|---|---|
| files.discover | {"root":"C:\\Notes","maxDepth":2,"maxEntries":1000} | entries with path, kind, size and timestamps; problems and limitReached |
| files.properties | "C:\\Notes\\index.txt" | FileInfo object |
| files.read-text | {"path":"C:\\Notes\\index.txt","charset":"UTF-8","maxBytes":1048576} | JSON string |
| files.read-bytes | {"path":"C:\\Notes\\index.txt","maxBytes":1048576} | RFC 4648 standard Base64 string |
| files.write-text | {"path":"C:\\Notes\\index.txt","text":"Hello","charset":"UTF-8","collision":"FAIL_IF_EXISTS"} | path string |
| files.write-bytes | {"path":"C:\\Notes\\sample.bin","bytes":"AAEC","collision":"FAIL_IF_EXISTS"} | path string |
| files.copy / files.move | {"source":"C:\\Notes\\index.txt","destination":"C:\\Notes\\saved.txt","collision":"FAIL_IF_EXISTS"} | destination path string |
| documents.text | {"path":"C:\\Notes\\sample.pdf","format":"PDF","charset":null,"maxChars":1000000} | {"parts":[{"source":{"path":"C:\\Notes\\sample.pdf","pageNumber":1},"text":"..."}]} |
| documents.render-pdf-page | {"path":"C:\\Notes\\sample.pdf","pageNumber":1,"dpi":200,"maxPixels":10000000} | source, dpi, width/height and PNG Base64 raster when within representation limits |
| text.line-edits.myers | {"before":["a","b"],"after":["a","c"]} | {"edits":[{"before":{"startInclusive":1,"endExclusive":2},"after":{"startInclusive":1,"endExclusive":2}}]} |

Result display is inspection through the application protocol, not a second invocation mechanism. For a raster too large for IPC/log representation, show the actual dimensions/source/dpi plus a bounded PNG preview labelled downscaled/partial; do not claim the preview is the returned raster. For oversized text, bytes or result collections, use an explicitly labelled partial representation with actual length/count and available prefix if transport/observation limits require it. Never silently truncate the Java outcome. Reject unsupported/oversized incoming JSON before invocation according to the existing IPC checks. A direct invocation needing a complete image or long output retained for a later call can use a Routine to save it explicitly; no automatic object handle, artifact registry or binary IPC protocol. Snapshot observed representations before later mutation. Report file effects separately from outcomes.

## Implementation resources and evidence

| Choice | Reason and evidence | Boundaries |
|---|---|---|
| Java 25 NIO, Charset, ImageIO, java.desktop | [Files API](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/nio/file/Files.html), [BasicFileAttributes](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/nio/file/attribute/BasicFileAttributes.html) provide traversal, attributes, copy/move, and explicit options; no third-party filesystem abstraction. | Default provider behavior, permissions, locks, network shares, junctions and cross-volume moves need Windows checks. |
| org.apache.pdfbox:pdfbox, 3.0.x (3.0.8 documented release) | [Maven setup](https://pdfbox.apache.org/3.0/getting-started.html), [3.x migration](https://pdfbox.apache.org/3.0/migration.html), [memory/rendering FAQ](https://pdfbox.apache.org/3.0/faq.html) establish the loader, extraction/rendering and scratch-file options. Same dependency for two contributions. | Apache-2.0; CPU-only Java, no Office install. Some image codecs require optional dependencies; [dependency notes](https://pdfbox.apache.org/3.0/dependencies.html). Do not add all codecs by default. |
| org.apache.poi:poi-ooxml, 5.5.1 as initial candidate | [Text extraction](https://poi.apache.org/text-extraction.html), [XWPF guide](https://poi.apache.org/components/document/quick-guide-xwpf.html), [release artifacts](https://poi.apache.org/download.cgi) support logical DOCX extraction with the focused OOXML dependency. | Apache-2.0; use default lite schema dependency; no full Office parser stack or layout engine. Retain ZIP limits. |
| io.github.java-diff-utils:java-diff-utils, 4.12 documented usage | [Library and Maven usage](https://github.com/java-diff-utils/java-diff-utils), [DiffUtils source](https://github.com/java-diff-utils/java-diff-utils/blob/master/java-diff-utils/src/main/java/com/github/difflib/DiffUtils.java) expose Myers diff and structured deltas. | Apache-2.0, pure Java, no model. Verify the selected release's behavior, especially end-of-list and repeated-line cases. |

Version references are concrete implementation candidates, not a dependency lock or a claim of latest secure versions. At implementation pin supported patched releases, check the resolved transitive dependencies, their licenses/notices and packaging with Java 25 and the compiler classpath; the libraries must run offline after installation. No GPU or model required. Common functionality is OS-independent; the initial verification target is Windows. Network-mounted paths require their actual OS availability and permissions. PDF rendering also depends on font/codec availability; missing fonts can change appearance. Do not promise identical raster output across OSs.

All settings needed by the initial Operations are ordinary request fields (depth, entry count, charset, collision, output limits, page, DPI), editable in a Routine or direct input. No additional settings system. For resource-constrained machines, use per-call bounds and process pages sequentially; disk-backed PDFBox stream caching (see FAQ) is appropriate for larger documents when needed. A 200 dpi A4 raster is roughly 1654 x 2339 = 3.9 million pixels, about 15 MiB for a four-byte-per-pixel backing buffer alone; decoded images, parser data, copies and PNG encoding add memory. A 300 dpi raster is roughly 8.7 million pixels / 33 MiB backing buffer. These are arithmetic estimates, not measured process memory. DOCX may expand substantially in memory before output checking; measure ordinary and adversarially large packages and retain ZIP protections. Myers diff can require substantial CPU and memory for highly dissimilar large inputs; its cost is input dependent, not guaranteed linear. At implementation test representative sizes and choose practical input/resource limits where measured need warrants them; the existing execution model handles concurrent calls, not unlimited concurrent large parses. No performance guarantee or minimum machine specification.

## Representative compositions and retained information

1. Discover files under a chosen root, filter regular PDF candidates, obtain their DocumentParts and retain selected text/paths as ordinary JSON or UTF-8 files. Later load those records with files.read-text and parse them in Java; construct semantic retrieval candidates with their original Path/page identities. Selection must preserve the identity rather than return an invented filename. The later call can inspect the chosen file or pass the Path to the application-opening Operation (coordinate its input). Retained text is an earlier observation, not an assertion that the current file is unchanged.
2. Extract PDF text; for a page with empty/insufficient text, render its one-based page number and pass the actual image to the selected OCR implementation. Associate the returned text with PageImage.source in ordinary Java; feed the resulting text into retrieval, extraction or summarization according to their contracts. Do not equate recognized text with embedded text or silently mix versions if the file changed during separate calls.
3. Read a text file and a saved earlier copy using files.read-text; use String.lines().toList() for each, call IdentifyLineEdits, then compute which retained results are safe to reuse according to their own context. Write revised retained information through files.write-text, or use ordinary application-managed atomic replacement if appropriate.
4. Choose a discovered FileInfo from actual alternatives, create a destination with directory.resolve(info.path().getFileName()), and invoke files.copy or files.move with an explicit collision policy. Report the returned Path and actual effect; do not assert that a later document open or downstream action succeeded.

Example Routine body fragment (input.path() is an absolute PDF Path; usual imports or fully qualified names supplied by the Routine generator):

~~~java
var text = operations().require("documents.text",
        DocumentTextInput.class, DocumentTextResult.class)
        .call(new DocumentTextInput(input.path(), DocumentFormat.PDF,
                null, 1_000_000));
for (var part : text.parts()) {
    if (part.text().isBlank()) {
        var page = operations().require("documents.render-pdf-page",
                RenderPdfPageInput.class, PageImage.class)
                .call(new RenderPdfPageInput(part.source().path(),
                        part.source().pageNumber(), 200, 10_000_000L));
        // page.image() is the actual BufferedImage for a recognition call;
        // the recognition interface and ID are subject to integration.
    }
}
~~~

No separate resource, source or execution-management service is needed. Adding a parser implementation, a compatible line-diff implementation or a standalone file Operation uses ordinary Java and explicit registration.

## Verification to execute during implementation

Use disposable fixture directories and files, actual Windows Java 25, and the packaged application where direct invocation and observation are involved. These are proposed checks, not results.

| Area | Concrete cases and expected evidence |
|---|---|
| Discovery/properties | Directory tree with spaces, Unicode and hidden files, empty file, depth 1 vs 2, entry cap, missing root, inaccessible child, symlink and Windows junction (where creation permitted), actual timestamps and file size. Compare returned Paths against fixture; verify no symlink descent and record junction behavior. Verify successful empty listing versus access failure. |
| Read/write | UTF-8 accented and non-Latin text, explicit alternate charset, malformed byte sequence and unmappable character; exact round trip including CRLF/BOM; zero bytes; over-limit and exact-limit read; binary 00/FF; collision refusal leaves existing file intact; replacement, absent parent, locked/read-only target; check effect records and propagation. |
| Copy/move | Exact content after copy, original remains; rename/move source disappears on success; destination collision and replacement, same-file aliases, final symlink rejection, unavailable destination and cross-volume fixture if available; check observed effects and uncertain failure rather than assume rollback. |
| Documents | Generated two-page PDF with known text on page 1 and image-only page 2; retain both page identities and empty second text; rotated page and columns as extraction-quality fixtures; malformed/password-required PDF; DOCX with Unicode paragraphs and table text, unpaginated source; unsupported format and output cap; no external Office install. |
| Rendering and OCR | Render PDF page 2 at 150 and 300 dpi, check expected dimensions within renderer rounding, crop/rotation and recognizable pixels; invalid page/over-budget request fails; pass image directly to OCR and verify same source association after recognition. Include scanned PDF with common compression codecs and record any unsupported decoding. |
| Line edits | Identical, empty-to-nonempty, nonempty-to-empty, start/end insertion/deletion, replacement, repeated lines, blank and Unicode lines, alternating/disjoint edits. Assert range bounds, unchanged gap equality, exact reconstruction, and minimal edit cost on small cases using an independent dynamic-programming oracle. Compare String.lines behavior with CR/LF/CRLF and terminal newline. Measure larger near-identical and dissimilar inputs. |
| Integration | Invoke every ID from dashboard-compatible JSON, reject malformed path/charset/enum/Base64, inspect real result and errors; invoke from a Routine and inspect nested calls and effects. Persist chosen result, restart and read it again. Package with dependencies and invoke on CPU-only Windows without Office/model downloads. Measure wall time and heap/working set for representative PDF/DOCX/raster/diff inputs, including concurrent ordinary work. |

The Windows proof covers junction traversal and PDF-to-OCR raster compatibility. File effects under locks or concurrent changes, document format coverage and installed resource limits remain implementation checks.

## Integration decisions to reconcile

- Path, nullable one-based page and exact extracted text as the provisional source association; semantic/retrieval and transformation contracts must preserve actual source identity or caller-owned mapping, not adopt a universal storage scheme.
- BufferedImage as in-process raster proposal for recognition and computer acquisition; explicit conversion if their selected implementation needs encoded bytes or a file. Agree direct input and inspection representations across groups; no mandatory shared file-backed image handle.
- Half-open UTF-16 text spans versus half-open line-index edit ranges and pixel coordinates: do not conflate.
- File transfer Path results and application-open Path input, and JSON conversions for Path/Instant/byte[]/raster. Integrate with existing callable descriptors and observation; no changes to common architecture assumed.
- Dependency versions, supported formats, Windows junction behavior and resource limits need implementation verification. No other group or Plan acceptance is implied by this proposal.
