# Stage 1 application — skeleton handoff

Active assignment: [PR #118](https://github.com/DidacLL/escorIA/pull/118), branch `plan/stage1-application`, targeting Stage 1 integration PR #117. This revision connects Routine editing, saving and compilation on top of the typed checkpoint correction [4e0044f](https://github.com/DidacLL/escorIA/commit/4e0044f027135092d35604ef3ca2f5dc1b76b748). The Plan remains open.

Read [AGENTS](../../AGENTS.md), [NORTHSTAR](../../NORTHSTAR.md), [STAGE-1](../../STAGE-1.md), [PRODUCT](../../documentation/PRODUCT.md), [PRODUCT-MAP](../../documentation/PRODUCT-MAP.md), [ARCHITECTURE](../../documentation/ARCHITECTURE.md) and [TECHNICAL-DECISIONS](../../documentation/TECHNICAL-DECISIONS.md). Inspect the current PR head and actual Java sources. This handoff is a temporary continuity record, not another specification. Earlier implementations are historical engineering evidence only.

## Development mode

Continue engineer-led, concrete class-by-class discussion during the explicitly authorized skeleton phase. Propose coherent increments of Java attributes, constructors, methods and relationships, with implementation where clear and precise comments for unresolved work. Discuss and refine the increment before publishing it. The engineer has not closed the skeleton phase; no build or runtime acceptance has been established. Do not write tests, change CI or fill placeholders solely to make the sources compile. The objective remains the working Core and Dashboard of Stage 1 Part 1, independent of the later computational repertoire. The Companion is Stage 2.

## Evidence at the baseline

| Commit | Contribution |
|---|---|
| [b765d0a](https://github.com/DidacLL/escorIA/commit/b765d0a) | Ordinary Operation construction and composition. |
| [69670ba](https://github.com/DidacLL/escorIA/commit/69670ba) | Operation and Run relationships. |
| [5cf092b](https://github.com/DidacLL/escorIA/commit/5cf092b27fdc7ae93c25da25b2e66715dea2d9a6) | Discovery, endpoint separation and local TCP/JSON communication. |
| [47befc4](https://github.com/DidacLL/escorIA/commit/47befc432e3e5d31c1b6ec79230db04244e2909a) | Asynchronous SQLite recording. |
| [3414f4c](https://github.com/DidacLL/escorIA/commit/3414f4c42c70ef82238e6cbf9dc044e3d22ac0eb) | RunExecutor separates execution from Core; typed class-based invocation constructs a fresh instance; Operation owns its state. |
| [ad29709](https://github.com/DidacLL/escorIA/commit/ad297097eb761f42559d1301029e7ccb1b80e9ba) | Ordinary Routine class template and JDK compilation. |
| [2aa5898](https://github.com/DidacLL/escorIA/commit/2aa5898bea7b73b09e29ebc51c2411f3614b009d) | Editable source and continuation cascade design, including diagrams. |
| [e3104a8](https://github.com/DidacLL/escorIA/commit/e3104a837d7f073caf392b299542df76794a7301) | Source record and SQL persistence, shared class template and cascade emission, checkpoint type metadata and typed decoding, thread-local Run identification. |
| [4e0044f](https://github.com/DidacLL/escorIA/commit/4e0044f027135092d35604ef3ca2f5dc1b76b748) | Jackson reconstructs known Operation subclasses using annotated typed checkpoint fields. |

The branch has core, local-protocol and dashboard Maven modules. The Java sources mix concrete method bodies with declarations and comments. The typed checkpoint correction replaces runtime checkpoint type metadata and the special continuation constructor with annotated fields and Jackson construction. No compilation, independent review or runtime test was performed. Local checkout was unavailable during this session, so GitHub's repository tools were used. No milestone was marked complete.

## Programming experience and cohesion

Use the current accepted architecture rather than designing another framework. Keep the owner-facing and developer-facing usage visible when reviewing internals:

```java
var id = core.run(OperationName.class, input);
var other = core.run(existingOperation, anotherInput);
var run = core.getRun(id);
if (run != null) run.await();
// Retain the UUID directly across sessions.
```

All concrete Operations are developed by us; generated Routines receive their constructor automatically. The owner writes only the form and Java execution body. Java already provides composition and types. Discovery is once at startup, not a prerequisite search for every internal invocation. Use distinct Operation instances for concurrent Runs and constant-time active Run lookup by UUID. Ordinary sequential reuse does not require reservation or release. Separate responsibilities rather than concentrating execution, persistence, networking and generation in Core. Keep errors ordinary and proportionate; avoid adding a framework to repair an unnecessary mechanism.

The continuation design is a scoped fall-through switch with Jackson-annotated typed retained fields and an entry position. The generated constructor accepts the injected resident Core for both fresh construction and continuation. The generator produces the Java restoration declarations; ordinary fall-through uses Java references, and Jackson reconstructs the known subclass from the checkpoint object only on recovery. JSON is a boundary encoding, not an internal programming model. The editable Routine source is the `RoutineSource` Java record in `local-protocol`, mapped to SQLite columns and shared by the compiler and editor. The Core's compile endpoint saves the supplied source before generation and compilation; the JDK compiler receives the generated source in memory and returns `CompilationResult`. The owner does not reconstruct the generated class to reopen an edit. Do not add a class per checkpoint, a new serializer, a workflow scheduler, a special owner-interaction domain or a general recovery policy.

These points are guidance derived from the accepted changes, not requirements beyond the owning specifications. Challenge any existing implementation, including this session's, when its necessity, cohesion or correctness is questionable. In particular, do not defend a mechanism just because a prior agent authored it. Explain concrete consequences and present a simpler replacement where justified. Avoid successive patches that repair a problem introduced by the previous patch; review the complete proposed increment and its dependent classes first.

## Actual outstanding work

- **RoutineCompiler:** the shared `RoutineSource` record, SQL mapping, common class template, in-memory JDK compile call and switch and typed field emission from analyzed segments are present. `resolveFamily`, the family-based generator, `generateImports` and `analyzeBody` remain skeletal. The compiler does not yet produce a usable generated class end to end. Complete syntax-tree/type analysis using the JDK in the generated class context, including full generic types, source positions and correct preservation of ordinary Java statements. Review generated identifiers for collisions with owner code (the emitter currently uses fixed names), restoration of variables and parameter scope, and compiler diagnostics. The two private records Variable and Segment are temporary compiler data, not generated runtime types; their form is open to review. Top-level checkpoint statements are the agreed scope of this transformation. The generated checkpoint fields are cleared after restoration and reset on exit so later sequential reuse starts afresh. This was an ordinary implementation choice, not a new product requirement.
- **Core lifecycle and local communication:** Core.start still has no actual database construction/opening, compiler initialization, compiled-class startup classpath, server start; the resumption call is present but startup is not yet runnable; Core.stop/main and CoreServer lifecycle remain skeletal. The endpoint and client implement invocation, individual Run inspection and Routine listing, saving and compilation. Remaining discovery, historical listing and interaction actions are unfinished. Use the actual dependencies and installation directories; do not make a new runtime architecture.
- **Run access and continuation:** RunExecutor manages threads and the flat active collection; Run executes the Operation with its own consumer and submits execution information for recording. RunExecutor removes completed Runs independently of recording and resolves checkpoint ownership by matching the calling thread to an active Run. Database uses SQLite JDBC and Jdbi, initializes the schema from the SQL resource, and exposes recorded output queries. A shared RunDTO in local-protocol carries live and recorded Run information. Database retrieves individual Runs and interrupted Runs with a recorded checkpoint, and CoreClient/CoreEndpoints exchange the DTO. Historical listing is unfinished. The skeleton now reconstructs the known Operation subclass via Jackson and starts it under the original UUID, input, starting time and previous outputs; interrupted Runs without a recorded checkpoint are not restarted. This path has not been compiled or run. Check continuation compatibility when a Routine's code changes; no elaborate versioning mechanism has been authorized.
- **Persistence correctness:** the single writer submits asynchronous writes via Jdbi-managed handles; connection lifecycle and SQL binding are delegated to Jdbi. Run inputs, intermediate and final outputs and checkpoint values are serialized on submission, before asynchronous SQL writes. Recording failures are logged independently of execution; history may be incomplete on a failed write, and an immediate historical query may precede pending writes. Verify these paths and shutdown coordination without adding execution lifecycle machinery. Source reads use separate connections and must follow completion of the save when immediate read-after-write is needed. The single checkpoint object replaces the earlier position/values columns and decoder; the Jackson construction and recording path is not yet verified.
- **Dashboard:** `RoutineEditor` is embedded in `ConfigurationView` and lists saved sources, edits the form and Java body, and saves or compiles using `CoreClient` on JavaFX Tasks. Construct it after the client connects. Family selection currently permits a typed name until family discovery is exposed, and diagnostics refer to generated Java. The Dashboard lifecycle and other views remain declarations; settings, retained information, available Operation and toolkit documentation, and owner interaction remain unfinished.

A useful next discussion is completing the generator's imports, family contract and body analysis against the established authoring path, or completing other skeleton capabilities. Keep proposals grounded in the actual Java code and accepted design.

## Closeout

The session is closed; PR #118 is not. Keep this handoff only while useful for the next contributor; remove it when consumed or superseded by owning documentation and source. No private conversation transcript is stored here.
