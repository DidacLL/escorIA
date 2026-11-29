# Computer and owner interaction — Stage 1 Operation specification

Shell activation and device-relative captures passed on the reference desktop. A physical mixed-DPI pair and clipboard mutation on a disposable interactive desktop remain open. [Windows proof](../../../.agents/worker/operation-design/windows-proof/REPORT.md) · [Integrated contracts](README.md)

Scope: [accepted repertoire](../INITIAL-REPERTOIRE.md), [callable technical design](../CALLABLES-TECHNICAL.md), [application technical design](../APPLICATION-TECHNICAL.md) and [accepted technology](../TECHNOLOGY.md#11-final-technology-selection--accepted). `NoInput` lives in the base callable API package `escoria.callable`; the remaining public types below belong to `escoria.callable.computer`. This specifies Stage 1 contracts for implementation, not already implemented runtime code.

## Callable surface

Register the following built-ins explicitly using `Operation` (or `Routine` for `owner.choose`), `RuntimeBindings`, declared input/output classes and the advertised direct-input keys. All thirteen registrations are standalone Operations and are available on an interactive Windows desktop session without startup model configuration. A later platform implementation may share the same functional contract. Shell adapters, stream readers, codecs and validation remain ordinary Java helpers.

| ID | Input | Output | Direct input key | Initial implementation |
|---|---|---|---|---|
| `computer.apps.discover` | `NoInput` | `ApplicationCatalog` | `NoInput.v1` | Windows Shell `AppsFolder` and configured executables |
| `computer.apps.launch` | `ApplicationRef` | `LaunchReceipt` | `ApplicationRef.v1` | Shell default verb or `ProcessBuilder` |
| `computer.file.open` | `Path` | `DispatchReceipt` | `Path.v1` | AWT `Desktop.open` |
| `computer.uri.open` | `URI` | `DispatchReceipt` | `URI.v1` | AWT `Desktop.browse` |
| `computer.program.run` | `ProgramRequest` | `ProgramResult` | `ProgramRequest.v1` | `ProcessBuilder` |
| `computer.clipboard.read` | `NoInput` | `ClipboardText` | `NoInput.v1` | AWT clipboard |
| `computer.clipboard.write` | `String` | `ClipboardWriteReceipt` | `String.v1` | AWT `StringSelection` |
| `computer.image.read` | `ImageRequest` | `BufferedImage` | `ImageRequest.v1` | `ImageIO` |
| `computer.screen.capture` | `ScreenRegion` | `BufferedImage` | `ScreenRegion.v1` | AWT `Robot` |
| `computer.processes.list` | `NoInput` | `ProcessSnapshot` | `NoInput.v1` | `ProcessHandle` |
| `computer.system.observe` | `SystemRequest` | `SystemObservation` | `SystemRequest.v1` | JDK management/NIO/AWT |
| `owner.ask` | `OwnerQuestion` | `String` | `OwnerQuestion.v1` | Core `requestOwner` bridge |
| `owner.choose` | `OwnerChoiceRequest` | `OwnerChoice` | `OwnerChoiceRequest.v1` | Built-in Routine calling `owner.ask` |

Use the shared `NoInput` empty record (`escoria.callable.NoInput`) for no-argument calls. Copy collection inputs/outputs at record construction. Optional fields are never null in Java. Preserve empty strings. Record direct decoders reject unknown JSON properties; complete non-raster observations emit all record fields explicitly (`Optional*` absence as JSON `null`) and carry their designated `<Type>.v1` key (`NoInput.v1`, `Path.v1`, `URI.v1`, `String.v1` or `<Record>.v1`), while `BufferedImage` observations use the shared `RasterSnapshot` envelope without a `directInputKey` ([README.md](README.md)). Invalid input fails before side effects; invalid JSON is rejected before invocation at conversion. `IOException`, unsupported platform/action, security/permission and interruption failures propagate. An ordinary absence or observed exit status is returned where defined below. No automatic fallback/retry after effects or universal result envelope.

## Application discovery and launch

~~~java
public record NoInput() {}
public record ApplicationRef(String kind, String identity) {}
public record ApplicationEntry(ApplicationRef ref, String displayName) {}
public record ApplicationCatalog(List<ApplicationEntry> entries,
                                 List<String> incompleteSources) {}
public record LaunchReceipt(ApplicationRef ref, OptionalLong startedPid) {}
~~~

ApplicationRef is an opaque launch reference, not a label, command line or necessarily a filesystem path. kind identifies its source: initially "windows-shell" or "configured-executable". identity is the exact identifier from that source. Duplicate labels are distinct candidates; deduplicate identical references and sort by name/reference for stable display. Discovery is a snapshot of known launch candidates, neither an exhaustive installation inventory nor a running-process list. No fuzzy matching here.

**Discovery.** Use the current interactive Windows user's AppsFolder shell namespace. A fixed Windows PowerShell 5.1 helper runs in an STA process with -NoProfile and -NonInteractive. Resolve the system-installed executable rather than assume PowerShell 7 or a PATH entry. Create Shell.Application, resolve NameSpace('shell:AppsFolder'), enumerate Items() and collect each nonempty Name and Path. Treat Path as opaque Shell identity to resolve again in the same folder; not all desktop identities are packaged AUMIDs or executable paths. Microsoft documents AppsFolder and AUMID lookup through Shell.Application; Get-StartApps provides names and AppIDs, not a universal executable path ([1], [2]). Enumerating and activating the same Shell items avoids guessing executable paths. Exclude items with absent identity/name or known non-launchable items. The catalogue consists of candidates for invoking a default verb, not a certification of successful launch.

The helper returns a JSON array, including zero and singleton rows (ConvertTo-Json -InputObject on an explicitly collected array, -Compress, appropriate depth). Set UTF-8 console output explicitly and decode UTF-8 in Java; set ErrorActionPreference to Stop, validate folder/returned shapes and process exit, bound execution and output; reject truncated JSON. Identify item enumeration failures as incomplete source information. If one source fails, retain valid entries from the other and name the incomplete source/reason; if all available sources fail, throw. Empty successful source is not failure.

Supplement the catalogue with the owner-editable application-data file `%LOCALAPPDATA%\escorIA\computer-applications.json`, owned here and exposed as settings page `computer-applications` (`requiresRestart: false`, [APPLICATION-TECHNICAL](../APPLICATION-TECHNICAL.md#settings-and-preferences)):

~~~json
[{"id":"my-editor","name":"My editor","executable":"C:/Tools/Editor/editor.exe","arguments":["--new-window"],"workingDirectory":"C:/Tools/Editor"}]
~~~

Each entry requires unique nonempty `id`/`name`, absolute existing regular `executable` candidate, literal `arguments` strings (default `[]`) and optional existing absolute `workingDirectory` (`null` when absent). Re-read per discovery/launch (no catalogue database); invalid external entries are reported individually in `settings.get` `problems` and `ApplicationCatalog.incompleteSources` without discarding valid entries. Missing config is an empty source (`[]`). Ref kind `configured-executable` uses the `id`, not a reconstructed command line; changing config can change what that reference addresses. No arbitrary disk or registry scan. The configured implementation can work on other supported/tested OSs; Windows Shell source is not available there.

**Launch.** For windows-shell resolve exact identity against current AppsFolder items in a new helper call. Pass identity as data through an environment variable or stdin to a fixed script, not by concatenating it into PowerShell source. Missing/ambiguous identity fails before dispatch. Invoke the matching item's default verb via FolderItem.InvokeVerb(), whose return does not certify target startup ([3]). Return LaunchReceipt with absent PID only after the helper reports invocation without reported error; reportEffect describes Shell dispatch, not a new running process or opened window. No automatic retry if the helper times out after possible dispatch. IApplicationActivationManager is a documented alternative specifically for Store apps ([4]); not selected initially if the Shell path proves adequate for both desktop and packaged apps.

For configured-executable, resolve current entry, validate it, use ProcessBuilder with executable and literal argument list, optional directory, redirect stdout/stderr to DISCARD and close stdin. Return the observed started PID immediately and report it; no waiting for application exit or holding pipe readers. It may exit or forward a request to an existing instance. PID identifies the started process, not necessarily the final application window. Program execution with captured output is a different contribution.

Direct input discovery {}, launch {"kind":"windows-shell","identity":"<actual returned identity>"}. Outputs use record fields; optional PID is JSON number/null. Preserve exact identity and display text. A stale selection fails rather than selecting another app.

## Open file and URI

~~~java
public record DispatchReceipt(String target) {}
~~~

For `computer.file.open` accept `Path` (`Path.v1` JSON string), require an absolute path on the core's default filesystem (reject relative paths and invalid syntax; never resolve relative to the core's working directory) and require an existing file or directory. Check `Desktop.isDesktopSupported()` and `isSupported(Desktop.Action.OPEN)`, then `Desktop.open(path.toFile())`. For `computer.uri.open` accept a syntactically valid absolute `URI` with a scheme (`URI.v1` JSON string), check `BROWSE` support and use `Desktop.browse(uri)`. Do not reinterpret a plain path as URI or fetch the URI in the core. OS selects the registered handler. Unsupported action/handler, missing file or permission error are failures as exposed by the API ([5]); returned dispatch is not confirmation of successful document loading or remote content. Return `DispatchReceipt` (`DispatchReceipt.v1` when complete) with the dispatched path string or `URI.toString()` and `reportEffect` accordingly. A platform implementation may later support additional protocols. No additional application data or dependency.

## Run specified program

~~~java
public record ProgramRequest(Path executable, List<String> arguments,
    Optional<Path> workingDirectory, Optional<String> stdin,
    String charset, long timeoutMillis, int maxBytesPerStream) {}
public record CapturedText(String text, boolean truncated,
    boolean complete, boolean decodingReplacement) {}
public enum ProgramCompletion { EXITED, TIMED_OUT }
public record ProgramResult(long pid, ProgramCompletion completion,
    OptionalInt exitCode, boolean processAliveAtReturn,
    CapturedText stdout, CapturedText stderr) {}
~~~

Require an absolute existing regular executable path, not a shell expression. Pass each argument separately to ProcessBuilder; preserve spaces, empty arguments, quotes and Unicode subject to target executable's Windows command-line parsing (not all programs share an argv parser). A caller can explicitly invoke a shell with its own script semantics; do not implicitly construct shell strings or treat .bat as an ordinary portable executable. Inherit core owner environment. Optional workingDirectory is an existing absolute directory; absent uses the core's working directory. Optional stdin is text encoded with requested Charset; absent closes stdin immediately. Charset.forName resolves the charset for input and both output streams. Reject malformed/unmappable input before starting. Direct-input defaults: UTF-8, 60000 ms, 1048576 bytes per stream, empty arguments, no workingDirectory/stdin. Timeout and byte limit must be positive; allocations must remain proportionate to available heap. Routines construct the record explicitly.

Call ProcessBuilder.start() and report observed PID. Concurrently drain stdout/stderr, write and close stdin, and wait for exit. Keep first maxBytesPerStream bytes of each stream while continuing to drain/discard excess, avoiding pipe deadlock. Monotonic deadline covers waiting, input and drains; avoid indefinite wait for a descendant retaining a pipe after child exit. If started process exits before deadline, return EXITED and actual exit code including nonzero; read remaining streams until EOF or deadline. If still running at deadline, return TIMED_OUT, request termination of that specific child, allow bounded grace (initial 1 s), then destroyForcibly if still alive and wait at most another 1 s. Close streams/cancel I/O tasks and return whether process remains alive plus exit code if actually observed. No process-tree kill or promise about descendants. Report termination requests separately from observed exit. On interruption or genuine I/O failure perform bounded best-effort cleanup then propagate original failure; a broken stdin pipe after child exit is not proof input was consumed. Closing streams/cancelling tasks is best effort; do not join indefinitely if a descendant holds a pipe. Synchronize buffer snapshots with reader tasks. Complete means EOF actually observed; truncated means additional bytes actually discarded, independent of complete. Decode with CharsetDecoder, flag replacement for malformed/unmappable sequences including truncated multibyte tails. No total ordering between streams, exact binary output or default output files. Exit zero is the program's status, not proof requested work succeeded. JDK documents pipe backpressure, waiting and destroy semantics ([6], [7]).

Direct input:

~~~json
{"executable":"C:/Tools/example.exe","arguments":["a b",""],"workingDirectory":null,"stdin":"hello","charset":"UTF-8","timeoutMillis":10000,"maxBytesPerStream":65536}
~~~

Output uses record fields, optional exitCode as number/null, completion as enum name; stdout/stderr and flags separately inspectable. Binary data/file arguments and command-specific wrappers remain ordinary Java or purpose-specific Operations. No persistent process registry or job system.

## Clipboard and explicit image acquisition

~~~java
public record ClipboardText(Optional<String> text) {}
public record ClipboardWriteReceipt(int utf16Length) {}
public record ImageRequest(Path path, long maxPixels) {}
public record ScreenRegion(int screenIndex, int x, int y, int width,
                           int height, long maxPixels) {}
~~~

**Clipboard.** In the core's interactive owner session, access Toolkit.getDefaultToolkit().getSystemClipboard(). Read one Transferable and request DataFlavor.stringFlavor. Empty clipboard or unsupported text flavor returns Optional.empty(); present empty text returns Optional.of(""). Clipboard unavailability, contention and failed transfers are exceptions; a flavor disappearing mid-transfer is not silently treated as a successful read. Write with setContents(new StringSelection(input), null); return submitted UTF-16 code-unit count and report clipboard accepted the write. Replaces content; does not paste, preserve other formats, or guarantee another app has not replaced it. Do not monitor, retain history or retry writes automatically. Serialize core's own accesses if necessary; external apps remain concurrent. Do not block JavaFX/IPC reader threads on clipboard access, which may wait for an external owner to supply data ([8]). Read input {} and output {"text":null} or {"text":"..."}, write input string, output {"utf16Length":n}. No extra dependency.

**Supplied image.** `computer.image.read` takes an explicit absolute regular-file `Path` in `ImageRequest` (applying the [files/documents](files-documents.md) final-component symlink rejection policy) and returns the decoded `BufferedImage` (first image/frame). Use `ImageIO` `ImageInputStream` and `ImageReader`; initially PNG/JPEG, based on installed readers and recognized format, not extension alone. Inspect dimensions before decode, reject invalid, unsupported, corrupt, inaccessible or over-budget image. `maxPixels` positive; `ImageRequest.v1` defaults an omitted `maxPixels` field to `20000000` (about 80 MB four-byte raster before decoder/encoder overhead) and emits `maxPixels` explicitly in observed snapshots; use checked long arithmetic and release reader/stream. The same helper serves `OcrImagePath.v1` in [recognition.md](recognition.md). No promise about metadata, original byte identity, animation or arbitrary formats. No automatic copy or retention. Direct input `{"path":"C:/Images/page.png","maxPixels":20000000}`.

**Screen region.** Use `GraphicsEnvironment.getScreenDevices()` at invocation; `screenIndex` is zero-based current enumeration index. Device's default `GraphicsConfiguration` bounds define `x`/`y` relative to its top-left in Java screen coordinate units, positive `width`/`height` within that one screen. Reject invalid index/rectangle crossing edge; no automatic clipping or guessing. Add bounds origin with checked arithmetic; use `new Robot(device).createMultiResolutionScreenCapture(rect)`. Choose native-resolution variant (largest pixel dimensions), not a downscaled preview; if only one variant use it. Check expected native pixel area from default transform before capture and actual area afterwards against positive `maxPixels` (`ScreenRegion.v1` defaults an omitted `maxPixels` to `20000000`). Return `BufferedImage` pixels, converting non-`BufferedImage` variant into a new raster only if drawing reports complete image availability. Screen index/order/geometry can change, not durable identity. `computer.system.observe` exposes current geometry. Capture only explicit calls; no continuous capture or hidden screen session. Locked/disconnected desktop, headless environment, permissions, display changes and protected surfaces may prevent capture or yield undefined/blank pixels. Report detectable failure; cannot verify every returned pixel represents accessible content. `Robot` documents these limitations ([9]). Target unlocked interactive Windows desktop.

Direct capture input `{"screenIndex":0,"x":10,"y":20,"width":400,"height":200,"maxPixels":20000000}`. Both image outputs are live `BufferedImage` values, no required PNG round trip between calls. Treat as read-only by convention when passing to another Operation; snapshot inspection before caller mutation. Observed `BufferedImage` exits use the shared `RasterSnapshot` envelope (`{"width", "height", "imageType", "pngBase64"}` when `fidelity: "complete"`, or adding `"previewWidth"`, `"previewHeight"` when `"partial"`, [README.md](README.md)) and never carry a `directInputKey`; `BufferedImage` itself has `directInput: null` if declared as a standalone Routine input. A Routine needing full persistence chooses a path and calls `ImageIO.write(image, "png", path.toFile())` (checking the boolean) or `files.write-bytes`. Pixel limit is editable per call, not a core-wide data policy. Decode/capture and encoding allocate image buffers; no resident model or capture service.

## Process and system observations

~~~java
public record ProcessInfo(long pid, Optional<String> command,
    Optional<Instant> startTime, Optional<Duration> totalCpuTime) {}
public record ProcessSnapshot(Instant observedAt, List<ProcessInfo> processes) {}
public record SystemRequest(List<Path> volumes, boolean includeScreens) {}
public record VolumeObservation(Path path, OptionalLong totalBytes,
    OptionalLong usableBytes, Optional<String> problem) {}
public record ScreenInfo(int index, int originX, int originY,
    int width, int height, double scaleX, double scaleY) {}
public record SystemObservation(Instant observedAt, String osName,
    String osVersion, String architecture, int availableProcessors,
    OptionalLong totalMemoryBytes, OptionalLong freeMemoryBytes,
    List<VolumeObservation> volumes, List<ScreenInfo> screens,
    Optional<String> screenProblem) {}
~~~

computer.processes.list takes a snapshot from ProcessHandle.allProcesses() in a closed Stream, mapping pid and accessible ProcessHandle.Info fields. Optional fields absent when OS cannot provide them; a PID without metadata remains an observation. Sort by PID. No inferred executable display name, owner, full command line, per-process memory or instantaneous CPU percentage. Info is partial and process lifetime is racy ([10]); disappearing process not proof it remains running, PID reuse prevents treating PID as durable identity. observedAt is start of enumeration, not atomic global snapshot. Failure to enumerate throws. JSON input {}; output timestamps/durations ISO-8601, absent fields null.

`computer.system.observe` accepts zero or more absolute `Path`s on volumes of interest (rejecting null or relative paths with `IllegalArgumentException`) and a flag for current screen geometry. Use `System.getProperty` for `os.name`, `os.version` and `os.arch` (JVM-reported architecture, not necessarily physical CPU type), `Runtime.availableProcessors()` for processor availability to JVM, not total physical cores. Use `ManagementFactory.getPlatformMXBean(com.sun.management.OperatingSystemMXBean.class)` (requiring module `jdk.management` in the linked runtime) for `getTotalMemorySize`/`getFreeMemorySize`; absent if unsupported or negative. OS/environment memory counters, not JVM heap or reclaimability estimate ([11]). For each path use `Files.getFileStore` and `getTotalSpace`/`getUsableSpace` (bytes available to JVM/user, not promise of future writes); preserve requested-path association, report individual problems and actually obtained counts. No whole-disk enumeration or native sensor suite. Include screens only on request, same enumeration as capture with default bounds and transform scales. If screen enumeration unavailable, empty list and explicit `screenProblem` rather than fail unrelated observations. When `includeScreens=false`, empty screens/no problem means not requested. No cross-call consistency of monitor index. Values sampled sequentially, not atomic. Direct input `SystemRequest.v1` `{"volumes":["C:/"],"includeScreens":true}`; omitting fields (`{}`) defaults `volumes` to `[]` and `includeScreens` to `false`, while observed entries serialize both fields explicitly. Output paths strings, bytes nonnegative integers, absent fields null, timestamps ISO-8601. JDK `java.management`, `jdk.management`, `java.base` and `java.desktop` suffice; no OSHI/native binding unless an actual contribution requires one.

## Owner answer and choice

~~~java
public record OwnerQuestion(String prompt) {}
public record OwnerChoiceRequest(String prompt, List<String> alternatives) {}
public record OwnerChoice(OptionalInt selectedIndex) {}
~~~

`owner.ask` is the one built-in Operation receiving the core's `requestOwner(prompt, String.class)` bridge as a separate constructor dependency ([CALLABLES-TECHNICAL](../CALLABLES-TECHNICAL.md), [APPLICATION-TECHNICAL](../APPLICATION-TECHNICAL.md#replies-to-the-originating-call)). Require a non-null, nonblank `prompt`; if the pending interaction record cannot fit a single `interaction.pending` IPC frame, `requestOwner` fails the call immediately without registering an unreachable wait. Return the exact delivered `String`, including `""` (`String.v1` when complete). No new interaction mechanism, frontend dependency, answer store, timeout or universal approval. Without an attached frontend, wait using the core's pending interaction facility while unrelated work continues. Core termination ends the pending call without fabricating an answer. Invalid non-string IPC replies remain rejected at the core bridge (`INVALID_ANSWER`).

`owner.choose` is a built-in `Routine<OwnerChoiceRequest, OwnerChoice>` with no direct bridge injection. Require nonblank `prompt` and nonempty ordered list of non-null `alternatives`; retain duplicates as distinct positions. Generate a prompt with numbered alternatives `1..n` in original order and instruct the owner to answer `1..n` or `0` for no selection; call `operations().require("owner.ask", OwnerQuestion.class, String.class)` (failing before waiting if the formatted prompt exceeds `owner.ask`'s frame limit). Trim the reply only for parsing; a valid decimal integer `1..n` yields zero-based `selectedIndex`; `0`, empty, malformed or out-of-range replies yield `OptionalInt.empty()`. This is a deliberate single-answer contract, not repeated prompting or computational choice; the caller decides how to proceed. The zero-based index preserves identity even when labels are identical, relative to the original list. Direct input `OwnerChoiceRequest.v1` `{"prompt":"Which application?","alternatives":["Editor","Editor"]}`, output `OwnerChoice.v1` `{"selectedIndex":1}` or `{"selectedIndex":null}`. `owner.ask` input `OwnerQuestion.v1` `{"prompt":"Which directory?"}`, output `String.v1` string.

PR #19's [Windows resource/interaction proof](https://github.com/DidacLL/escorIA/blob/b738fce1694b11fe6cc8fb2de9c38585d88ac2e7/.agents/worker/technical-feasibility/resources/REPORT.md) exercised a detached pending owner question, 164 independent calls and later correlated response in two runs. Supports using existing bridge; does not establish these new Operations or packaged desktop integration.

## Representative compositions

Illustrative Routine method bodies using existing typed lookup, imports omitted. Public record types are reifiable. No new dispatch or binding mechanism.

~~~java
var catalog = operations().require("computer.apps.discover",
        NoInput.class, ApplicationCatalog.class).call(new NoInput());
var entries = catalog.entries();
if (entries.isEmpty()) return Optional.empty();
var labels = entries.stream()
        .map(e -> e.displayName() + " [" + e.ref().identity() + "]")
        .toList();
var choice = operations().require("owner.choose",
        OwnerChoiceRequest.class, OwnerChoice.class)
        .call(new OwnerChoiceRequest("Open which application?", labels));
if (choice.selectedIndex().isEmpty()) return Optional.empty();
return Optional.of(operations().require("computer.apps.launch",
        ApplicationRef.class, LaunchReceipt.class)
        .call(entries.get(choice.selectedIndex().getAsInt()).ref()));
~~~

A computational chooser can replace owner-choice step when integrated contract yields selection corresponding to original alternatives. Map position to original ApplicationRef; never construct Shell identity from generated text. Illustrative outer result Optional<LaunchReceipt>; if dynamically registered, use accepted reifiable result-record or full-type-metadata approach.

~~~java
var image = operations().require("computer.screen.capture",
        ScreenRegion.class, BufferedImage.class)
        .call(new ScreenRegion(0, 10, 20, 400, 200, 20000000));
if (!ImageIO.write(image, "png", destination.toFile()))
    throw new IOException("No PNG writer");
// A subsequent invocation can obtain the same pixel type:
var savedImage = operations().require("computer.image.read",
        ImageRequest.class, BufferedImage.class)
        .call(new ImageRequest(destination, 20000000));
~~~

A later Routine can decode the explicitly saved image for recognition; same in-process pixel type as the files/documents group's proposed page-image output. A CLI Routine can pass ProgramResult.stdout().text() to text processing if completion, exit and capture flags satisfy its purpose. A Routine can retain system observations explicitly and compare memory/volume bytes later; no auto-retention or implicit scheduling.

## Packaging, availability and verification

Windows x64 interactive owner desktop, not service/elevated process. Java 25 modules java.base, java.desktop (java.datatransfer), java.management and jdk.management; existing application JSON implementation for Shell responses/configuration. Windows PowerShell 5.1 and Windows Shell are OS facilities, not bundled third-party runtimes. No external redistributed dependency, PowerShell 7, native library, OSHI, model or GPU required. Windows helper remains inside app discovery/launch; common contracts contain no Win32 objects. Expose platform-supported implementations and documented availability limitations; transient failures at call time remain failures. Do not launch apps to determine availability. No permanent enumeration process, polls, caches or model residency. PowerShell process startup/COM enumeration costs unmeasured; on-demand use and measure instead of introducing resident helper. CLI capture bounded buffers; image memory proportional to pixel area; process/apps snapshots proportional to observed entries. PR #19 measurements are baseline fixtures, not a budget for this work.

The following are verification cases, not test results. Unit-test parsing/validation/conversion and use controlled fixtures; verify integration on packaged Java 25 Windows build with actual desktop facilities.

| Contribution | Cases and evidence |
|---|---|
| App discovery/launch | Discover actual desktop app and installed packaged app; re-resolve same namespace identities and invoke. Unicode names, duplicate labels, zero/one/many rows. Configured executable with spaces in path/args; confirm observed argv and PID. Missing/stale reference and invalid config report failure/partial result. No launch on discovery. Observe actual target separately, not from receipt alone. |
| File/URI | Open temporary text file, directory, explicit URI with known handler (local HTTP fixture). Check dispatch plus actual handler observation separately. Missing path/unsupported action, malformed URI or unregistered scheme does not fabricate success. |
| Program | Fixture emits both streams beyond maxBytesPerStream while accepting stdin, includes empty/spaced/Unicode args and exits nonzero; verify exact prefix, flags, status/PID. Bad executable, unsupported charset, malformed output, timeout, interruption, inherited-pipe descendant and immediate exit. Bound return after deadline/cleanup; no claim descendant termination without observation. |
| Clipboard | Write/read Unicode, multiline and empty string in core; verify from another app. Replace with non-text and observe absence. Contention/access failure distinct from absence. Verify after dashboard detach while interactive desktop remains available. |
| Images/screen | Known PNG/JPEG dimensions and pixels (JPEG lossy), unsupported/corrupt/oversized image fails. Capture known visible colored/text test target, compare dimensions/pixels, test secondary monitor offsets and mixed DPI, invalid bounds and headless/locked conditions. Test PNG direct representation and labeled partial representation over limit; confirm later file decode and OCR consumer compatibility. |
| Processes/system | Start controlled process, observe PID while running and exit race; compare optional start/CPU fields when available. Compare memory and selected test volume with native observations allowing changing values; unavailable paths and units. Verify screen indices/bounds agree with capture. |
| Owner | Invoke from Routine, detach/reconnect dashboard, finish unrelated call, reply to same interaction and inspect nested answer. Empty text, duplicate labels (select second), explicit 0, malformed/out-of-range input, rejected stale/wrong-type IPC reply; no automatic retry or incorrect selection. |

The Windows proof exercised actual Win32 and packaged Shell activation, absent identity lookup and AWT capture on two 100% displays, with a supplemental 150% JVM-scale run. Physical mixed DPI and an authorized test clipboard round trip remain implementation checks. Program capture and installed application behavior retain the fixtures above.

## Cross-contract boundaries

- **Shared callable types and codecs:** `NoInput` (`NoInput.v1`) belongs to `escoria.callable`; `Path.v1`, `URI.v1` and `String.v1` provide unambiguous direct-input and complete-observation keys alongside each public `<Record>.v1` codec in `escoria.callable.computer`. `ProgramRequest.v1`, `ImageRequest.v1`, `ScreenRegion.v1` and `SystemRequest.v1` apply their documented defaults only when optional fields are omitted at decoding and always emit complete fields in observations.
- **Rasters (`A3`):** `computer.image.read` and `computer.screen.capture` return live `BufferedImage` values compatible with `OcrInput` ([recognition.md](recognition.md)) and share the regular-file `ImageIO` reader helper and `RasterSnapshot` observation format (`directInputKey` omitted) with [files-documents.md](files-documents.md) and [recognition.md](recognition.md).
- **Choice identity:** `owner.choose` returns a zero-based index into the caller's original `alternatives` list (`OwnerChoice`), whereas [semantic-selection.md](semantic-selection.md) choosers return an opaque caller-supplied `TextCandidate.id` (`ChoiceResult`); both preserve duplicate display labels without reconstructing launch identities from text.
- **Packaging and proof boundaries:** the linked core runtime must include `java.desktop`, `java.datatransfer`, `java.management` and `jdk.management`. The `#38` proof verified Win32 and packaged Shell activation and 100%/150%-scaled screen capture; physical mixed-DPI displays, interactive clipboard write/read round trips and `computer.program.run` timeout/pipe fixtures remain implementation checks.

## Technical evidence

Primary API documentation consulted (not empirical verification):

1. [Microsoft: Find the AUMID of an installed app](https://learn.microsoft.com/en-us/windows/configuration/store/find-aumid) — AppsFolder enumeration and Shell identity lookup.
2. [Get-StartApps](https://learn.microsoft.com/en-us/powershell/module/startlayout/get-startapps?view=windowsserver2022-ps); [PowerShell 5.1 ConvertTo-Json](https://learn.microsoft.com/en-us/powershell/module/microsoft.powershell.utility/convertto-json?view=powershell-5.1), [encoding](https://learn.microsoft.com/en-us/powershell/module/microsoft.powershell.core/about/about_character_encoding?view=powershell-5.1).
3. [FolderItem.InvokeVerb](https://learn.microsoft.com/en-us/windows/win32/shell/folderitem-invokeverb) — default verb, no target-success receipt.
4. [IApplicationActivationManager::ActivateApplication](https://learn.microsoft.com/en-us/windows/win32/api/shobjidl_core/nf-shobjidl_core-iapplicationactivationmanager-activateapplication) — packaged activation alternative.
5. [JDK 25 Desktop](https://docs.oracle.com/en/java/javase/25/docs/api/java.desktop/java/awt/Desktop.html).
6. [JDK 25 ProcessBuilder](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/lang/ProcessBuilder.html).
7. [JDK 25 Process](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/lang/Process.html).
8. [JDK 25 Clipboard](https://docs.oracle.com/en/java/javase/25/docs/api/java.datatransfer/java/awt/datatransfer/Clipboard.html), [Toolkit](https://docs.oracle.com/en/java/javase/25/docs/api/java.desktop/java/awt/Toolkit.html), [AWT troubleshooting](https://docs.oracle.com/en/java/javase/25/troubleshoot/awt.html).
9. [JDK 25 Robot](https://docs.oracle.com/en/java/javase/25/docs/api/java.desktop/java/awt/Robot.html), [GraphicsConfiguration](https://docs.oracle.com/en/java/javase/25/docs/api/java.desktop/java/awt/GraphicsConfiguration.html), [ImageReader](https://docs.oracle.com/en/java/javase/25/docs/api/java.desktop/javax/imageio/ImageReader.html).
10. [JDK 25 ProcessHandle](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/lang/ProcessHandle.html), [ProcessHandle.Info](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/lang/ProcessHandle.Info.html).
11. [JDK 25 OperatingSystemMXBean](https://docs.oracle.com/en/java/javase/25/docs/api/jdk.management/com/sun/management/OperatingSystemMXBean.html), [FileStore](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/nio/file/FileStore.html).
