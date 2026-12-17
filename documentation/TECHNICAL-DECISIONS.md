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

Once compiled, a Routine is an ordinary Operation class.
