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

Operations receive the resident Core instance through construction. We provide the common constructor accepting Core in concrete Operation classes; RoutineCompiler generates it for Routines. The owner provides the form and Java body, never the constructor. Continuation constructors receive the same reference.

## Run information

An Operation instance holds its typed input, intermediate outputs, final output and its computational attributes. A Run associates that instance with its UUID, thread, consumer and execution information. Live inputs and outputs are obtained from the Operation instance rather than duplicated in the Run. Publishing intermediate outputs does not require the Operation to locate its own Run.

The Operation's type parameters describe its computation and its inputs and outputs. Run is non-generic. Internal and external invocation both return the Run UUID. An internal caller can obtain an active Run with `core.getRun(id)` and use its associated Operation. `Run.await()` joins its execution thread and can throw `InterruptedException`; it does not wait for asynchronous database recording. If a newly submitted Run is no longer active, its computation has finished. The UUID is an ordinary persistable value, including in checkpoints, and identifies the same computation across sessions. The live Run object is not retained as a checkpoint value. Inputs and outputs are ordinary Java values, without `Input<T>` or `Output<T>` wrappers.

Execution through the Core creates a Run regardless of execution duration. Ordinary Java methods remain available for composition and supporting computation.

## Continuation and inspection

SQLite records every Run's input, intermediate and final outputs, execution information and any explicitly retained checkpoint data. Historical inspection uses the stored values directly, without constructing an Operation instance. A shared `RunDTO` in `local-protocol` represents Run information for inspection, communication and continuation. It contains the UUID, Operation class name, input, ordered intermediate outputs, final output, execution timestamps, exception text and retained checkpoint information. Computational values use Jackson `JsonNode`; IDs and times use UUID and Instant. Database maps recorded values to the DTO through Jdbi and Jackson. CoreEndpoints constructs the same DTO from an active Run when requested, or reads it from Database when no active Run exists. Live inspection does not wait for persistence; checkpoint information is supplied by the recorded representation. Run itself remains independent of JSON conversion.

Only interrupted Runs with a recorded checkpoint are candidates for continuation. An interrupted Run without a checkpoint is not restarted, and its historical information remains available. For continuation, a new Operation instance is constructed from the information needed from the stored Run, using a constructor that receives the retained values. The Core wakes the execution under its original UUID and supplies a new consumer. Previously recorded outputs remain available. The Routine handles its own checkpoints and generated continuation entry. The consumer and computational object itself are not serialized or reconstructed from an object snapshot.

Run inputs, outputs and explicitly retained checkpoint values are encoded as JSON at submission for recording, using the existing JSON library. SQL writes proceed asynchronously with the captured values. Recording failures are handled by Database, not by the Run lifecycle. Intermediate outputs preserve their publication order, independently of checkpoints.

Database uses SQLite JDBC (`SQLiteDataSource` and `SQLiteConfig`) with Jdbi Core for managed connections, SQL binding, transactions and row mapping. Jackson handles the JSON values. Keep the table definitions in `core/src/main/resources/schema.sql`, initialized through Jdbi. A single Java writer executes recording tasks in submission order; reads use separate managed handles. No ORM or custom JDBC infrastructure is needed. Internal callers can access Database through `core.getDatabase()` and retrieve recorded final and intermediate outputs by UUID and their Java type (including parameterized types). These reads concern persisted values, not live Operation state. A read immediately after an execution finishes may precede its pending writes.

## Class discovery and invocation

Obtain the available Operation classes and their declared types during startup discovery. An external invocation uses that information to obtain the instance and interpret the supplied input. Internal calls supply an Operation instance or its class and ordinary Java input; neither requires repeated discovery or reflection on the Operation's declared input and output types. The class overload uses ordinary reflection only to construct the instance.

## Routine generation

The author selects a family or explicitly specifies the input and output types. When a family is selected, the types are obtained from its contract.

The Routine creation form provides a resumable option. When enabled, source generation recognizes `checkpoint(...)` calls, automatically assigns their continuation positions and generates the corresponding persistence statements, execution switch and continuation constructor.

### Editable source

Keep the original declaration and body together as ordinary typed Java data when manipulating a Routine in the application. For example, the form contents can be represented by a record:

```java
public record Source(
    String className,
    String family,
    String inputType,
    String outputType,
    boolean resumable,
    String body
) {}
```

The type names are text here because they are form contents, not runtime input and output values. Preserve the body as entered, including comments and formatting. Saving and reopening do not depend on resolving the type names or successfully compiling the body. Persist this original source separately from the generated class. SQLite stores the original form attributes in ordinary columns in the routines table, including the body as text. Database maps these columns directly to the Source record; no JSON encoding is needed. A saved source can be read after the asynchronous write completes.

### Checkpoint generation

For a resumable Routine, the author writes ordinary statements and inserts top-level checkpoint calls with the variables to retain. The compiler recognizes those calls, assigns successive entry positions and obtains the retained variables' types from Java syntax and type analysis. It generates scoped fall-through switch cases, a continuation constructor and calls to record checkpoints. Nested control flow between checkpoints is ordinary Java; jumping into a nested control structure is not part of this flat switch transformation.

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

The generated class uses an array of Java values to carry the explicitly retained variables between case scopes. It has one continuation constructor and one method describing the declared types, irrespective of how many checkpoints or retained variables the body contains.

```java
public class Example extends Operation<String, Integer> {

    private int position;
    private Object[] retainedValues;

    public Example(Core core) {
        super(core);
    }

    public Example(Core core, int position, Object[] retainedValues) {
        this(core);
        this.position = position;
        this.retainedValues = retainedValues;
    }

    @Override
    public Integer execute(String input, Consumer<Integer> output) {
        int entry = position;
        Object[] values = retainedValues;
        position = 0;
        retainedValues = null;

        switch (entry) {
            case 0: {
                String text = input.strip();
                int length = text.length();
                boolean valid = !text.isEmpty();

                values = new Object[]{text, length, valid};
                core.saveCheckpoint(1, values);
            }

            case 1: {
                String text = (String) values[0];
                int length = (Integer) values[1];
                boolean valid = (Boolean) values[2];

                int result = valid ? length * 2 : 0;
                output.accept(result);

                values = new Object[]{result, text};
                core.saveCheckpoint(2, values);
            }

            case 2: {
                int result = (Integer) values[0];
                String text = (String) values[1];

                return result + text.length();
            }

            default:
                throw new IllegalStateException(
                    "Unknown checkpoint: " + entry
                );
        }
    }

    public static Type[] checkpointTypes(int position) {
        return switch (position) {
            case 1 -> new Type[]{String.class, int.class, boolean.class};
            case 2 -> new Type[]{int.class, String.class};
            default -> throw new IllegalArgumentException(
                "Unknown checkpoint: " + position
            );
        };
    }
}
```

A fresh execution begins at case zero and falls through; a resumed execution starts at the saved case. The continuation entry is consumed when execution begins, allowing later ordinary reuse of the instance to start at zero. Checkpoint calls can retain zero or more variables of different persistable types. The order of values and declared types is the argument order. Use full generic type information when needed, for example `new TypeReference<List<String>>() {}.getType()` from the existing Jackson library. No additional generated checkpoint classes are needed.

Earlier local variables not retained are not reintroduced. The original execution input is recovered separately from the Run record and passed to execute as usual. Normal execution uses ordinary Java references and casts without reading SQLite or decoding JSON. The Database uses the declared checkpoint types to decode each persisted value when resuming; it does not deserialize an untyped array and assume the original types have survived.

Core.saveCheckpoint delegates to RunExecutor, which identifies the Run by matching the calling thread against the threads of its existing active Runs, then submits the position and retained values to the Database writer under that Run's UUID. No separate current-Run state is maintained.

Once compiled, a Routine is an ordinary Operation class.
