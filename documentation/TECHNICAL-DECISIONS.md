# escorIA — Technical decisions

This document records engineer-approved technical refinements of the [architecture](ARCHITECTURE.md). Keep the current decision under its relevant topic, rather than accumulating successive proposals. Ordinary implementation choices remain part of development.

## Operation execution

```java
import java.util.function.Consumer;

public abstract class Operation<I, O> {
    public abstract O execute(I input, Consumer<O> output);
}
```

The caller supplies the Operation instance and input to the Core and receives the Run UUID immediately, without waiting for execution. Alternatively, `core.run(OperationName.class, input)` constructs a fresh instance using the constructor accepting the resident Core and invokes it through the same execution path. Core delegates collective Run and thread management to RunExecutor. Run constructs its own output consumer and supplies it to `execute`. The executor removes the Run from the active collection when its execution ends, independently of database recording. The caller does not construct or pass a consumer.

An Operation instance can be reused sequentially, retaining its computational attributes. Its input and output attributes describe the current execution. Concurrent Runs use distinct instances; no reservation or release mechanism is imposed.

Calling `output.accept(value)` adds an intermediate output to the Operation instance, making it available through the Run and for recording in SQLite under its ID. The returned value is the final output. Both use the declared type `O`. An Operation that produces no intermediate outputs simply does not use the consumer. Recording remains independent of execution and live output access.

Operations and Routines use the same contract. The generated Routine class makes the supplied consumer available in the raw Java body. Constituent Operations have their own Runs; a Routine publishes its own intermediate outputs explicitly through the consumer.

Operations receive the resident Core instance through construction. For class-based invocation, RunExecutor invokes the concrete Operation's public Core constructor by its known signature. RoutineCompiler generates this constructor for Routines. The same constructor serves fresh construction and recovery; it does not accept a checkpoint. The owner provides the form and Java body, never the constructor. Ordinary Java construction remains available.

## Run information

An Operation instance holds its typed input, intermediate outputs, final output and its computational attributes. A Run associates that instance with its UUID, thread, consumer and execution information. Live inputs and outputs are obtained from the Operation instance rather than duplicated in the Run. Publishing intermediate outputs does not require the Operation to locate its own Run.

The Operation's type parameters describe its computation and its inputs and outputs. Run is non-generic. Internal and external invocation both return the Run UUID. Active Run lookup and enumeration are internal to RunExecutor. CoreEndpoints exposes execution information to external consumers without exposing live Run objects to Operation or Routine authors. When a Run leaves the active collection, its computation has ended; recording may still be pending. The UUID is an ordinary persistable value, including in checkpoints, and identifies the same computation across sessions. The live Run object is not retained as a checkpoint value. Inputs and outputs are ordinary Java values, without `Input<T>` or `Output<T>` wrappers.

Execution through the Core creates a Run regardless of execution duration. Ordinary Java methods remain available for composition and supporting computation.

## Continuation and inspection

SQLite records every Run's input, intermediate and final outputs, execution information and any explicitly retained checkpoint data. Historical inspection uses the stored values directly, without constructing an Operation instance. A shared `RunDTO` in `local-protocol` represents Run information for inspection, communication and continuation. It contains the UUID, Operation class name, input, ordered intermediate outputs, final output, execution timestamps, exception text and retained checkpoint information. Computational values use Jackson `JsonNode`; IDs and times use UUID and Instant. Database maps recorded values to the DTO through Jdbi and Jackson. CoreEndpoints constructs the same DTO from an active Run when requested, or reads it from Database when no active Run exists. Live inspection does not wait for persistence; checkpoint information is supplied by the recorded representation. Run itself remains independent of JSON conversion and owns its latest checkpoint.

Only interrupted Runs with a recorded checkpoint are candidates for continuation. An interrupted Run without a checkpoint is not restarted, and its historical information remains available. A checkpoint is the entry position and an ordered array of explicitly retained Java values. Database restores that payload using Jackson's built-in polymorphic typing for checkpoint data. RunExecutor constructs the ordinary Operation using its Core constructor and starts the recovered Run under its original UUID, with its input, previous outputs and checkpoint. If the class no longer extends ResumableOperation, it cannot be continued.

Run inputs, outputs and checkpoints are submitted as Java values. The existing single writer performs JSON encoding and SQL writes in submission order. Execution does not wait for either. Recording failures are handled by Database, not by the Run lifecycle. Intermediate outputs preserve their publication order, independently of checkpoints.

Database uses SQLite JDBC (`SQLiteDataSource` and `SQLiteConfig`) with Jdbi Core for managed connections, SQL binding, transactions and row mapping. Jackson handles the JSON values. Keep the table definitions in `core/src/main/resources/schema.sql`, initialized through Jdbi. A single Java writer executes recording tasks in submission order; reads use separate managed handles. No ORM or custom JDBC infrastructure is needed. Internal callers can access Database through `core.getDatabase()` and retrieve recorded final and intermediate outputs by UUID and their Java type (including parameterized types). These reads concern persisted values, not live Operation state. A read immediately after an execution finishes may precede its pending writes.

## Class discovery and invocation

Obtain the available Operation classes and their declared types during startup discovery. ClassGraph discovers concrete Operation subclasses without instantiating them; Core retains their classes and resolved `Operation<I, O>` types as Jackson `JavaType` values. An external invocation uses that information to obtain the instance and interpret the supplied input. Internal calls supply an Operation instance or its class and ordinary Java input; neither requires repeated discovery or reflection on the Operation's declared input and output types. The class overload invokes the known public Core constructor directly using Java reflection. Instance-based invocation needs no constructor invocation or lookup. Discovery also supplies names, declared types and family memberships through `OperationDTO` and `FamilyDTO`; neither discovery nor documentation needs a registration mechanism.

## Local communication

`CoreServer` handles loopback TCP connections independently, using the port defined in `LocalProtocol`. `CoreEndpoints` dispatches external requests and adapts arguments and results to the appropriate application components; it does not add transport-specific methods to Core. `CoreClient` exposes Java methods to the frontends. `LocalProtocol`, `CoreClient`, `Request`, `Response`, `RunRequest` and the shared DTOs belong to `local-protocol`; `CoreServer` and `CoreEndpoints` belong to `core`.

Messages consist of a four-byte length followed by that many JSON bytes. A request carries a method name and arguments; a response carries a result or error. Requests and responses are sequential on one connection; different connections are independent. Jackson handles JSON encoding and decoding at the process boundary, without an application-specific conversion framework. For invocation by class name, CoreEndpoints selects the discovered class, converts the input to its declared Java type and invokes the class overload of `Core.run`. It returns the Run UUID. CoreClient exposes discovery, Run inspection and Routine source and compilation requests. Closing a connection does not terminate Runs.

## Routine generation

The author selects a family or explicitly specifies the input and output types. When a family is selected, the types are obtained from its contract.

Developers define and ship concrete family interfaces by directly extending `Family<I, O>`. The Core discovers these contracts during its existing startup classpath scan. RoutineCompiler obtains the input and output types from the selected family contract and imports the packages containing available Operations and families. The owner authors Routines, not family definitions.

The Routine creation form provides a resumable option. When enabled, source generation recognizes top-level `checkpoint(...)` statements, automatically assigns their continuation positions and generates the corresponding switch and restoration declarations.

### Editable source

Keep the original declaration and body together as ordinary typed Java data when manipulating a Routine in the application. `RoutineSource` belongs to `local-protocol` so the editor, compiler, database and communication code can use the same record:

```java
public record RoutineSource(
    String className,
    String family,
    String inputType,
    String outputType,
    boolean resumable,
    String body
) {}
```

The type names are text here because they are form contents, not runtime input and output values. Preserve the body as entered, including comments and formatting. Saving and reopening do not depend on resolving the type names or successfully compiling the body. Persist this original source separately from the generated class. SQLite stores the original form attributes in ordinary columns in the routines table, including the body as text. Database maps these columns directly to the `RoutineSource` record; no JSON encoding is needed for storage. Saving and compiling through the Core endpoints wait for the source write to complete on the requesting connection. A compile request saves the supplied source before attempting compilation. `RoutineCompiler` generates the Java source in memory and passes it directly to the JDK compiler, returning a `CompilationResult` containing success and diagnostics. Compilation requests are serialized relative to each other; execution does not wait for them.

### Checkpoint generation

`ResumableOperation<I, O>` extends Operation for hand-written and generated computations supporting continuation. It defines an execution method receiving the entry position, ordered Java values and a `BiConsumer<Integer, Object[]>` recording callback alongside the ordinary input and output consumer. Its ordinary execute method delegates to entry zero. Run invokes the extended method only for a ResumableOperation. The callback records directly through the Run and Database.

The owner writes the execution body, for example:

```java
var text = input.strip();
int length = text.length();
checkpoint(text, length);
return text.repeat(length);
```

The generated resumable class extends ResumableOperation. Its inherited ordinary execute method starts at position zero without recording when called outside a Run. Run supplies the recording callback and, on recovery, the saved entry arguments.

```java
public class Example extends ResumableOperation<String, String> {

    public Example(Core core) {
        super(core);
    }

    @Override
    public String execute(
        String input, Consumer<String> output,
        int position, Object[] values,
        BiConsumer<Integer, Object[]> checkpointRecorder
    ) {
        switch (position) {
            case 0: {
                String text = input.strip();
                int length = text.length();
                values = new Object[]{text, length};
                checkpointRecorder.accept(1, values);
            }
            case 1: {
                String text = (String) values[0];
                int length = (int) values[1];
                return text.repeat(length);
            }
            default:
                throw new IllegalStateException("Unknown checkpoint: " + position);
        }
    }
}
```

RoutineCompiler uses javac's syntax and type analysis in the original class context to find top-level checkpoint calls and resolve the retained variables' types, including inferred local types. This work occurs only when generating or recompiling a Routine. The analysis source exists only in memory and is not emitted as a class; only the final transformed source is compiled to disk. The original statements between checkpoints are preserved. Ordinary fall-through uses Java references; only a recovered Run uses values reconstructed from storage. There is no generated persistence metadata, continuation constructor, checkpoint state stored in Operation, or runtime class discovery for individual retained values. The initial execution input is recovered separately from the Run record.

RoutineCompiler generates the subclass corresponding to the Routine authored by the owner. The generated template supplies the imports, superclass, Core constructor, optional family interface and execution method signature. Compiled classes are discovered at the next Core startup.

## Local logging and distribution documentation

Core installs an ordinary Java `FileHandler` at startup, appending text logs in the writable application logs directory. The Dashboard can read the files directly, independently of the local protocol.

Generate static Javadoc for shipped Operations, family contracts and Developer Toolkit classes during distribution assembly using `mvn -pl core javadoc:javadoc` after its dependencies have been built and installed in the local Maven repository. Copy the complete generated HTML tree to the installation's `documentation/` directory alongside `runtime/` and `app/`, preserving the index, class pages and assets. The Dashboard opens the appropriate local pages directly using Java class names. Core startup and Routine compilation do not generate or serve documentation; no HTTP server or documentation endpoint is needed. Owner-written Routine source remains accessible through the editor.

## Installed application paths

escorIA is installed as an ordinary application, not a portable distribution. The installation establishes the application directory and launchers. Windows is the initial implementation; use a per-user installation so the application can write its compiled classes and data without elevation. There is no requirement to separate writable data from installed files or resolve the owner's home directory.

The native launchers supply the installation root through the JVM property `escoria.root` using jpackage's `$ROOTDIR` macro. ApplicationPaths provides ordinary paths shared by Core and Dashboard. Compiled Routines are ordinary Java classes available at the next Core startup. The Core launcher includes the installation's classes directory alongside the shipped JARs on the standard application classpath; RoutineCompiler uses that same classpath. No additional class loader or changes to discovery or persistence are needed.

The [installed feasibility witness](https://github.com/DidacLL/escorIA/blob/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/worker/stage1-recovery-sdd/installed-feasibility/REPORT.md) demonstrated linked runtimes, independent native launchers and per-user MSI installation. It did not verify this writable installation layout or startup classpath extension. Verify these during application integration, including preservation of owner data during upgrades and removal. The Core-only assembly precedes Dashboard integration.
