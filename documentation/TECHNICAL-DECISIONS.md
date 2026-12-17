# escorIA — Technical decisions

This document records engineer-approved technical refinements of the [architecture](ARCHITECTURE.md). Keep the current decision under its relevant topic, rather than accumulating successive proposals. Ordinary implementation choices remain part of development.

## Operation execution

```java
import java.util.function.Consumer;

public abstract class Operation<I, O> {
    public abstract O execute(I input, Consumer<O> output);
}
```

The Core supplies a consumer associated with the Run. Calling `output.accept(value)` makes an intermediate output available through that Run. The returned value is the final output. Both use the declared type `O`. An Operation that produces no intermediate outputs simply does not use the consumer.

Operations and Routines use the same contract. Constituent Operations have their own Runs; a Routine publishes its own intermediate outputs explicitly through the supplied consumer.

The values are recorded in SQLite, not the consumer. On continuation, the Core supplies a new consumer for the original Run ID, preserving previously recorded outputs. The Routine handles its own checkpoints and retained variables.

## Run information

An Operation is reusable functionality; its thread and execution information belong to the Run. Publishing intermediate outputs does not require the Operation to locate its own Run.

The Operation's type parameters describe its computation. Run information is heterogeneous and accessed by UUID, independently of those type parameters. Inputs and outputs are ordinary Java values, without `Input<T>` or `Output<T>` wrappers.

Execution through the Core creates a Run regardless of execution duration. Ordinary Java methods remain available for composition and supporting computation.

## Class discovery and invocation

Obtain the available Operation classes and their declared types during startup discovery. An external invocation uses that information to obtain the instance and interpret the supplied input. Internal calls already supply an Operation instance and ordinary Java input; they do not need repeated discovery or reflection on the Operation's declared types.
