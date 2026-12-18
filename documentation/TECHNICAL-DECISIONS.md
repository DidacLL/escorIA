# escorIA — Technical decisions

This document records engineer-approved technical refinements of the [architecture](ARCHITECTURE.md). Keep the current decision under its relevant topic, rather than accumulating successive proposals. Ordinary implementation choices remain part of development.

## Operation execution

```java
import java.util.function.Consumer;

public abstract class Operation<I, O> {
    public abstract O execute(I input, Consumer<O> output);
}
```

The caller supplies the Operation instance and input to the Core and receives the Run UUID immediately, without waiting for execution. Alternatively, `core.run(OperationName.class, input)` constructs a fresh instance using the constructor accepting the resident Core and invokes it through the same execution path. The caller can obtain that instance from the active Run by ID. Core delegates collective Run and thread management to RunExecutor. Run constructs its own output consumer and supplies it to `execute`. The executor removes the Run from the active collection when its execution ends, independently of database recording. The caller does not construct or pass a consumer.

An Operation instance can be reused sequentially, retaining its computational attributes. Its input and output attributes describe the current execution. Concurrent Runs use distinct instances; no reservation or release mechanism is imposed.

Calling `output.accept(value)` adds an intermediate output to the Operation instance, making it available through the Run and for recording in SQLite under its ID. The returned value is the final output. Both use the declared type `O`. An Operation that produces no intermediate outputs simply does not use the consumer. Recording remains independent of execution and live output access.

Operations and Routines use the same contract. The generated Routine class makes the supplied consumer available in the raw Java body. Constituent Operations have their own Runs; a Routine publishes its own intermediate outputs explicitly through the consumer.

Operations receive the resident Core instance through construction. For dynamic construction by known class, concrete Operations expose their Core constructor to Jackson using `@JsonCreator` and `@JacksonInject`. RoutineCompiler generates this constructor for Routines. The same constructor serves fresh construction and continuation. The owner provides the form and Java body, never the constructor. Ordinary Java construction remains available.

## Run information

An Operation instance holds its typed input, intermediate outputs, final output and its computational attributes. A Run associates that instance with its UUID, thread, consumer and execution information. Live inputs and outputs are obtained from the Operation instance rather than duplicated in the Run. Publishing intermediate outputs does not require the Operation to locate its own Run.

The Operation's type parameters describe its computation and its inputs and outputs. Run is non-generic. Internal and external invocation both return the Run UUID. An internal caller can obtain an active Run with `core.getRun(id)` and use its associated Operation. `Run.await()` joins its execution thread and can throw `InterruptedException`; it does not wait for asynchronous database recording. If a newly submitted Run is no longer active, its computation has finished. The UUID is an ordinary persistable value, including in checkpoints, and identifies the same computation across sessions. The live Run object is not retained as a checkpoint value. Inputs and outputs are ordinary Java values, without `Input<T>` or `Output<T>` wrappers.

Execution through the Core creates a Run regardless of execution duration. Ordinary Java methods remain available for composition and supporting computation.

## Continuation and inspection

SQLite records every Run's input, intermediate and final outputs, execution information and any explicitly retained checkpoint data. Historical inspection uses the stored values directly, without constructing an Operation instance. A shared `RunDTO` in `local-protocol` represents Run information for inspection, communication and continuation. It contains the UUID, Operation class name, input, ordered intermediate outputs, final output, execution timestamps, exception text and retained checkpoint information. Computational values use Jackson `JsonNode`; IDs and times use UUID and Instant. Database maps recorded values to the DTO through Jdbi and Jackson. CoreEndpoints constructs the same DTO from an active Run when requested, or reads it from Database when no active Run exists. Live inspection does not wait for persistence; checkpoint information is supplied by the recorded representation. Run itself remains independent of JSON conversion.

Only interrupted Runs with a recorded checkpoint are candidates for continuation. An interrupted Run without a checkpoint is not restarted, and its historical information remains available. For continuation, Jackson constructs a new instance of the known Operation subclass from its recorded checkpoint properties and injects the resident Core. The Core wakes the execution under its original UUID and supplies a new consumer. Previously recorded outputs remain available. Only explicitly annotated checkpoint properties are persisted: the Core, ordinary computational resources, execution input and outputs, thread and consumer are not part of this checkpoint object. The input and outputs remain recorded separately as Run information.

Run inputs, outputs and explicitly retained checkpoint values are encoded as JSON at submission for recording, using the existing JSON library. SQL writes proceed asynchronously with the captured values. Recording failures are handled by Database, not by the Run lifecycle. Intermediate outputs preserve their publication order, independently of checkpoints.

Database uses SQLite JDBC (`SQLiteDataSource` and `SQLiteConfig`) with Jdbi Core for managed connections, SQL binding, transactions and row mapping. Jackson handles the JSON values. Keep the table definitions in `core/src/main/resources/schema.sql`, initialized through Jdbi. A single Java writer executes recording tasks in submission order; reads use separate managed handles. No ORM or custom JDBC infrastructure is needed. Internal callers can access Database through `core.getDatabase()` and retrieve recorded final and intermediate outputs by UUID and their Java type (including parameterized types). These reads concern persisted values, not live Operation state. A read immediately after an execution finishes may precede its pending writes.

## Class discovery and invocation

Obtain the available Operation classes and their declared types during startup discovery. An external invocation uses that information to obtain the instance and interpret the supplied input. Internal calls supply an Operation instance or its class and ordinary Java input; neither requires repeated discovery or reflection on the Operation's declared input and output types. The class overload uses Jackson to construct the known class with the resident Core injected; no application-level reflective constructor invocation is needed.

## Routine generation

The author selects a family or explicitly specifies the input and output types. When a family is selected, the types are obtained from its contract.

The Routine creation form provides a resumable option. When enabled, source generation recognizes `checkpoint(...)` calls, automatically assigns their continuation positions and generates the corresponding typed fields, persistence statements and execution switch.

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

For a resumable Routine, the author writes ordinary statements and inserts top-level checkpoint calls with the variables to retain. The compiler recognizes those calls, assigns successive entry positions and obtains the retained variables' types from Java syntax and type analysis. It generates scoped fall-through switch cases and typed fields annotated with Jackson's `@JsonProperty`. Nested control flow between checkpoints is ordinary Java; jumping into a nested control structure is not part of this flat switch transformation.

For example, the original body for an Operation with input type `String` and output type `Integer` is:

```java
String text = input.strip();
int length = text.length();
boolean valid = !text.isEmpty();

checkpoint(text, length, valid);

int result = valid ? length * 2 : 0;
output.accept(result);

checkpoint(result, text);

return result + text.length();
```

The generated class retains the position and the original Java types directly. Fields are distinct for each checkpoint so that locals with different types or scopes can be restored without name conflicts.

```java
public class Example extends Operation<String, Integer> {

    @JsonProperty private int checkpointPosition;
    @JsonProperty private String checkpoint1_0_text;
    @JsonProperty private int checkpoint1_1_length;
    @JsonProperty private boolean checkpoint1_2_valid;
    @JsonProperty private int checkpoint2_0_result;
    @JsonProperty private String checkpoint2_1_text;

    @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
    public Example(@JacksonInject(value = "core", useInput = OptBoolean.FALSE)
                   Core residentCore) {
        super(residentCore);
    }

    @Override
    public Integer execute(String input, Consumer<Integer> output) {
        try {
            switch (this.checkpointPosition) {
                case 0: {
                    String text = input.strip();
                    int length = text.length();
                    boolean valid = !text.isEmpty();

                    this.checkpoint1_0_text = text;
                    this.checkpoint1_1_length = length;
                    this.checkpoint1_2_valid = valid;
                    this.checkpointPosition = 1;
                    this.core.saveCheckpoint();
                }

                case 1: {
                    String text = this.checkpoint1_0_text;
                    int length = this.checkpoint1_1_length;
                    boolean valid = this.checkpoint1_2_valid;
                    this.checkpoint1_0_text = null;
                    this.checkpoint1_1_length = 0;
                    this.checkpoint1_2_valid = false;

                    int result = valid ? length * 2 : 0;
                    output.accept(result);

                    this.checkpoint2_0_result = result;
                    this.checkpoint2_1_text = text;
                    this.checkpointPosition = 2;
                    this.core.saveCheckpoint();
                }

                case 2: {
                    int result = this.checkpoint2_0_result;
                    String text = this.checkpoint2_1_text;
                    this.checkpoint2_0_result = 0;
                    this.checkpoint2_1_text = null;

                    return result + text.length();
                }

                default:
                    throw new IllegalStateException("Unknown checkpoint: " + this.checkpointPosition);
            }
        } finally {
            this.checkpointPosition = 0;
            this.checkpoint1_0_text = null;
            this.checkpoint1_1_length = 0;
            this.checkpoint1_2_valid = false;
            this.checkpoint2_0_result = 0;
            this.checkpoint2_1_text = null;
        }
    }
}
```

A fresh instance starts at case zero. On ordinary fall-through, locals are restored from the typed fields and the fields are cleared when no longer needed. On continuation, Jackson reconstructs the annotated properties of the known subclass before execute begins. Earlier segments are not replayed. A checkpoint may retain zero or more variables of different persistable types, including generic types. There is no separate runtime type table, untyped array, generated checkpoint class or continuation constructor. The original execution input is recovered separately from the Run record. The generated fields are reset on exit so sequential reuse starts afresh.

The base Operation disables automatic property visibility for checkpoint serialization; retained fields are explicitly annotated. The resident Core is injected, not persisted. `Core.saveCheckpoint()` delegates to RunExecutor, which finds the Run by matching the calling thread against its active Runs. Database captures the annotated properties as JSON in the Run's single checkpoint column before the asynchronous write. The entry position is one of those properties and need not be stored separately. Fresh class-based construction reads an empty JSON object; continuation reads the saved checkpoint. Both use the same Jackson reader with Core injection.


Once compiled, a Routine is an ordinary Operation class.
