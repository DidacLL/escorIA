# Stage 1 application — skeleton handoff

Active assignment: [PR #118](https://github.com/DidacLL/escorIA/pull/118), branch `plan/stage1-application`, targeting Stage 1 integration PR #117. This revision replaces Operation-based checkpoint serialization and synchronous encoding on top of Routine authoring [3ce3cdb](https://github.com/DidacLL/escorIA/commit/3ce3cdbaf1be38def0c5bb6e501cbdfd9caee6fb). The Plan remains open.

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
| [3414f4c](https://github.com/DidacLL/escorIA/commit/3414f4c42c70ef82238e6cbf9dc044e3d22ac0eb) | Typed class-based invocation and Operation state; the reservation and execution ownership introduced here were superseded by `5bbdd91`. |
| [ad29709](https://github.com/DidacLL/escorIA/commit/ad297097eb761f42559d1301029e7ccb1b80e9ba) | Ordinary Routine class template and JDK compilation. |
| [2aa5898](https://github.com/DidacLL/escorIA/commit/2aa5898bea7b73b09e29ebc51c2411f3614b009d) | Editable source and continuation cascade design, including diagrams. |
| [e3104a8](https://github.com/DidacLL/escorIA/commit/e3104a837d7f073caf392b299542df76794a7301) | Source record and SQL persistence, class template and cascade emission; checkpoint type metadata and thread-local identification were superseded. |
| [4e0044f](https://github.com/DidacLL/escorIA/commit/4e0044f027135092d35604ef3ca2f5dc1b76b748) | Superseded Jackson-based Operation reconstruction, replaced by Run-owned checkpoints in `5bb5b3e`. |

The branch has core, local-protocol and dashboard Maven modules. The Java sources mix concrete method bodies with declarations and comments. The current continuation uses Run-owned checkpoint values and a direct optional execution callback instead of annotated Operation fields. JSON encoding is performed by the Database writer. No compilation, independent review or runtime test was performed. Local checkout was unavailable during this session, so GitHub's repository tools were used. No milestone was marked complete.

## Programming experience and cohesion

Use the current accepted architecture rather than designing another framework. Keep the owner-facing and developer-facing usage visible when reviewing internals:

```java
Run run = core.run(OperationName.class, input);
String result = (String) run.await(); // in memory, zero JSON or DB
// Save run.getId() (UUID) when a cross-session reference is needed.
```

`Operation` holds only its computation and resources; non-generic `Run` owns execution values (`input`, `output`, `intermediateOutputs`). Operation and Family `I`/`O` types are concrete `Class<?>` (simple types, arrays, `Void`, or plain `record`s), removing Jackson `JavaType` and `TypeReference` from `Core`, `RunExecutor`, `RoutineCompiler` and `Database`. For owner-authored Routines, `RoutineCompiler` supplies the constructor automatically; the owner writes only the form and Java `execute` body. Discovery runs once at startup into name-keyed `OperationInfo`/`FamilyInfo` maps. Keep `Database` independent of `Core` and keep JSON strictly off computational threads. Separate responsibilities rather than concentrating execution, persistence, networking and generation in Core. Keep errors ordinary and proportionate; avoid adding a framework to repair an unnecessary mechanism.

The continuation design is a scoped fall-through switch in a ResumableOperation subclass. The Run supplies the entry position, retained values and recording callback to resumable Operations. RunExecutor invokes ordinary Core constructors independently of Database decoding checkpoint values. The generator resolves retained types (including inferred local types) through javac attribution in the original class context, only at Routine generation; normal fall-through uses Java references. JSON is a boundary encoding, not an internal programming model. The editable Routine source is the `RoutineSource` Java record in `local-protocol`, mapped to SQLite columns and shared by the compiler and editor. The Core's compile endpoint saves the supplied source before generation and compilation; the JDK compiler receives the generated source in memory and returns `CompilationResult`. The owner does not reconstruct the generated class to reopen an edit. Do not add a class per checkpoint, a new serializer, a workflow scheduler, a special owner-interaction domain or a general recovery policy.

These points are guidance derived from the accepted changes, not requirements beyond the owning specifications. Challenge any existing implementation, including this session's, when its necessity, cohesion or correctness is questionable. In particular, do not defend a mechanism just because a prior agent authored it. Explain concrete consequences and present a simpler replacement where justified. Avoid successive patches that repair a problem introduced by the previous patch; review the complete proposed increment and its dependent classes first.

## Actual outstanding work

- **RoutineCompiler:** the shared RoutineSource record, SQL mapping, common class template, in-memory JDK compile call, checkpoint segmentation using javac syntax and type analysis and switch emission are present. Family discovery, family-based generation and automatic package imports are present; their behaviour remains unverified. Review source diagnostics, generated identifiers and retained declaration handling during integrated verification. No generated runtime type table is used for checkpoint persistence. Verify generated source for retained types whose inferred forms cannot be named in the later case, and diagnostic mapping; do not impose an explicit-type requirement.
- **Core lifecycle and local communication:** Core startup, recovery, shutdown hook and loopback TCP server are implemented. The Windows Core launcher expects installed runtime/ and lib/ directories and includes the writable compiled Routine directory in the JVM classpath. Distribution assembly remains unfinished. Database shutdown drains accepted writes and rejects subsequent submissions. Operation and family discovery endpoints expose names, types and memberships. Active and recorded Run listing endpoints are present. Ordinary Java logging appends to files in the writable logs directory, accessible directly to the Dashboard. Static Javadoc generation is configured as an explicit Maven goal; copying its output into the installed documentation directory and opening it from the Dashboard remain part of distribution and Dashboard assembly. Structured input presentation remains unfinished.
- **Run access and continuation:** `RunExecutor` manages threads and the flat active `Map<UUID, Run>`. `Run` (non-generic) owns its input, outputs and execution; `core.run(...)` returns `Run` so callers can `await()` results directly in memory with zero DB/JSON overhead. `Database` has no dependency on `Core` and takes explicit concrete `Class<O>` for historical reads (returning `null` if no output is recorded yet). Transparency uses ordinary log files and recorded SQLite values — no live-inspection machinery. `RunExecutor` resumes interrupted `ResumableOperation` runs with a recorded checkpoint under their original UUID; no parent-run tracking exists. Check continuation compatibility when Routine code changes during verification; no elaborate versioning mechanism is authorized.
- **Persistence correctness:** the single writer performs JSON encoding and asynchronous SQL writes via Jdbi-managed handles. The Run submits Java values. Recording failures are logged independently of execution; history may be incomplete on a failed write, and an immediate historical query may precede pending writes. Verify reconstruction with actual heterogeneous checkpoint values and the shutdown recording cutoff. Source reads use separate connections and must follow completion of the save when immediate read-after-write is needed.
- **Dashboard:** `RoutineEditor` is embedded in `ConfigurationView` and lists saved sources, edits the form and Java body, and saves or compiles using `CoreClient` on JavaFX Tasks. Construct it after the client connects. Family selection currently permits a typed name until family discovery is exposed, and diagnostics refer to generated Java. The Dashboard lifecycle and other views remain declarations; settings, retained information, available Operation and toolkit documentation, remain unfinished.

Next discussion: actual input/output presentation. Do not introduce an owner-interaction subsystem. Dashboard development is separate in PR #119; its createClient placeholder can now be replaced with ordinary CoreClient construction.

## Closeout

The session is closed; PR #118 is not. Keep this handoff only while useful for the next contributor; remove it when consumed or superseded by owning documentation and source. No private conversation transcript is stored here.
