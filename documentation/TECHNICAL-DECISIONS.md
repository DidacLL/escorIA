# escorIA — Technical decisions

This document records engineer-approved technical refinements of the [architecture](ARCHITECTURE.md). Keep the current decision under its relevant topic, rather than accumulating successive proposals. Ordinary implementation choices remain part of development.

## Operation execution

```java
import java.util.function.Consumer;

public abstract class Operation<I, O> {
    public abstract O execute(I input, Consumer<O> output);
}
```

The caller supplies the Operation instance and input to the Core and receives the Run ID. Alternatively, `core.run(OperationName.class, input)` constructs a fresh instance using the constructor accepting the resident Core and invokes it through the same execution path. The caller does not need to retain that instance. The Core delegates execution to its RunExecutor, which binds the consumer when creating the Run and supplies it to `execute`. The caller does not construct or pass a consumer.

An Operation instance can be reused sequentially, but cannot hold the inputs and outputs of overlapping Runs. The instance is reserved until its previous Run is released after recording. Different instances execute independently.

Calling `output.accept(value)` adds an intermediate output to the Operation instance, making it available through the Run and for recording in SQLite under its ID. The returned value is the final output. Both use the declared type `O`. An Operation that produces no intermediate outputs simply does not use the consumer. Recording remains independent of execution and live output access.

Operations and Routines use the same contract. The generated Routine class makes the supplied consumer available in the raw Java body. Constituent Operations have their own Runs; a Routine publishes its own intermediate outputs explicitly through the consumer.

Operations receive the resident Core instance through construction. Generated Routine constructors, including continuation constructors, receive the same reference.

## Run information

An Operation instance holds its typed input, intermediate outputs, final output and its computational attributes. A Run associates that instance with its UUID, thread and execution information. Live inputs and outputs are obtained from the Operation instance rather than duplicated in the Run. Publishing intermediate outputs does not require the Operation to locate its own Run.

The Operation's type parameters describe its computation and its inputs and outputs. Run is non-generic; Run information is accessed by UUID. Inputs and outputs are ordinary Java values, without `Input<T>` or `Output<T>` wrappers.

Execution through the Core creates a Run regardless of execution duration. Ordinary Java methods remain available for composition and supporting computation.

## Continuation and inspection

SQLite records every Run's input, intermediate and final outputs, execution information and any explicitly retained checkpoint data. Historical inspection uses the stored values directly, without constructing an Operation instance.

For continuation, a new Operation instance is constructed from the information needed from the stored Run, using a constructor that receives the retained values. The Core wakes the execution under its original UUID and supplies a new consumer. Previously recorded outputs remain available. The Routine handles its own checkpoints and generated continuation entry. The consumer and computational object itself are not serialized or reconstructed from an object snapshot.

Run inputs, outputs and explicitly retained checkpoint values are stored as JSON using the existing JSON library. Intermediate outputs preserve their publication order, independently of checkpoints.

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

The type names are text here because they are form contents, not runtime input and output values. Preserve the body as entered, including comments and formatting. Saving and reopening do not depend on resolving the type names or successfully compiling the body. Persist this original source separately from the generated class. Its on-disk encoding is not fixed by this record.

### Checkpoint generation

For a resumable Routine, the author writes ordinary statements and inserts top-level checkpoint calls with the variables to retain. The compiler recognizes those calls, assigns successive entry positions and obtains the retained variables' types from Java syntax and type analysis. It generates scoped fall-through switch cases, a continuation constructor and calls to record checkpoints. Nested control flow between checkpoints is ordinary Java; jumping into a nested control structure is not part of this flat switch transformation.

For example, the original body for an Operation with input type `String` and output type `Integer` is:

```java
String text = input.strip();

checkpoint(text);

int length = text.length();
output.accept(length);

checkpoint(length);

return length * 2;
```

The following illustrates the generated structure using Java references in an array to carry values between case scopes:

```java
public class Example extends Operation<String, Integer> {

    private int position = 0;
    private Object[] retainedValues;

    public Example(Core core) {
        super(core);
    }

    public Example(
        Core core,
        int position,
        Object[] retainedValues
    ) {
        super(core);
        this.position = position;
        this.retainedValues = retainedValues;
    }

    @Override
    public Integer execute(
        String input,
        Consumer<Integer> output
    ) {
        Object[] values = retainedValues;

        switch (position) {
            case 0: {
                String text = input.strip();

                values = new Object[]{text};
                core.saveCheckpoint(1, values);
            }

            case 1: {
                String text = (String) values[0];

                int length = text.length();
                output.accept(length);

                values = new Object[]{length};
                core.saveCheckpoint(2, values);
            }

            case 2: {
                int length = (Integer) values[0];

                return length * 2;
            }

            default:
                throw new IllegalStateException(
                    "Unknown checkpoint: " + position
                );
        }
    }
}
```

There are deliberately no breaks between cases. A fresh execution computes each segment in order and carries its Java values into the next scope. A resumed execution uses the saved position and values and starts in the corresponding case. Values that were not explicitly retained are not reintroduced as local variables. The original execution input is recovered separately from the Run record and passed to `execute` as usual.

The compiler's knowledge of the retained variable types must also be available for reconstructing the Java values on resumption. For example, deserializing a JSON array to an untyped `Object[]` does not in general restore its original Java classes or generic types. The array in the example illustrates the switch structure, not an untyped persistence contract. Normal fall-through must not depend on JSON conversion or reading from the database.

Once compiled, a Routine is an ordinary Operation class.
