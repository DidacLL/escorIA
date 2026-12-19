# escorIA — Technical decisions

This document records engineer-approved technical refinements of the [architecture](ARCHITECTURE.md) and the reasons behind them. Keep the current decision under its relevant topic, rather than accumulating successive proposals or mirroring ordinary implementation details.

## Operation execution

```java
import java.util.function.Consumer;

public abstract class Operation<I, O> {
    public abstract O execute(I input, Consumer<O> output);
}
```

The caller supplies an Operation instance (or its class) and input to `Core.run(...)` and receives the `Run` immediately, without waiting for execution. For class-based invocation, `RunExecutor` constructs a fresh instance through its public `(Core)` constructor; `RoutineCompiler` generates that constructor for Routines.

An `Operation` holds only its computation and any computational resources it retains (such as a loaded model). It does **not** hold Run inputs, intermediate outputs or final output. Keeping execution values on `Run` avoids mutating shared Operation instances and eliminates reservation or locking machinery.

Calling `output.accept(value)` adds an intermediate output to the `Run` and submits it for asynchronous recording under the Run ID. The returned value is the final output. Both use the declared type `O`. An Operation that produces no intermediate outputs simply ignores the consumer.

Operations and Routines use the same contract. `Operation` does not inherit execution-management or waiting helpers; execution orchestration belongs to `RunExecutor` and `Run` (any future Routine authoring shortcuts belong in optional static helpers in the Developer Toolkit).

## Run ownership, waiting and non-generic `Run`

`Run` owns the data of a single execution: its UUID, optional `callerId`, Operation instance, input, intermediate outputs, final output, thread, timestamps, exception and latest checkpoint.

`Run` is intentionally **non-generic** (`public class Run`, not `Run<I, O>` or `Run<O>`), and `Core.run(...)` returns `Run` directly:

- **Why `core.run(...)` returns `Run` instead of only `UUID`:** returning only a `UUID` after dropping finished Runs forced Routines on computational threads to read results back through SQLite and JSON. That introduced races with the asynchronous writer, slowed sub-millisecond operations, and drove reflection and type-lookup machinery in `Database`. Returning `Run` keeps results in memory as ordinary Java values: `run.await()` joins the thread, rethrows any failure and returns the output directly in RAM (inferring `<O>` from the call site with no cast), with zero JSON, zero database reads and zero reflection on the execution path.
- **Why `Run` is non-generic:** keeping `Run` without type parameters keeps `Run`, `RunExecutor` (`Map<UUID, Run>`) and Routine authoring in plain, basic Java — the author does not need to navigate parameterized Run types to compose Operations.
- **Cross-session references:** a `Run` object is in-memory only and is not saved in a checkpoint. When a Routine wants to refer to an earlier execution across sessions, it saves `run.getId()` (a plain `UUID`).
- **Session Run retention:** `RunExecutor` retains session `Run` objects in `Map<UUID, Run> runs` after completion so same-session reuse and frontend inspection read directly from memory without SQLite or JSON round-trips. Defining a memory cleanup rule for completed, persisted Runs is deferred to `TECHDEBT.md` until real workloads inform it.
- **Caller identity (`callerId`):** each `Run` carries a nullable `String callerId` recording who initiated it (`"dashboard"`, `"companion"`, `"shortcut"`, or a calling Run's UUID; `null` when unspecified — Core never initiates Runs on its own). External surfaces pass `callerId` in `RunRequest`. For internal `core.run(...)` calls, `RunExecutor` binds the executing Run's UUID using Java 25 `ScopedValue<UUID>` so `Operation` stays completely agnostic to `Run` and `Core.run(...)` stays free of `callerId` parameters.

## Concrete input and output types

Every Operation's `I` and `O` (and every `Family<I, O>` contract) must be a **concrete Java `Class<?>`**: primitive wrappers, `String`, arrays (e.g. `String[]`), `Void`, or a plain Java `record` grouping simple values. Top-level parameterized types such as `List<String>` or `Map<String, Foo>` are not used directly as `I` or `O` (wrap them in a 1-line `record` or use an array).

- **Why:** Operation inputs and outputs in escorIA are simple values or small wrappers around simple values. Allowing arbitrary nested generic types as `I`/`O` drags Jackson `JavaType`, `TypeReference`, custom reflection walkers and canonical-name hacks across the entire application. Restricting `I`/`O` to concrete `Class<?>` keeps discovery, JSON boundary conversion, historical reads and Routine source generation (`Class.getCanonicalName()`) dead simple across the whole app, and makes a future Dashboard input/output record generator trivial to add.
- No `Input<T>` or `Output<T>` wrapper hierarchy, custom serialization framework or schema generator is needed.
- `Family<I, O>` declares `O execute(I input, Consumer<O> output);` so `javac` enforces at compile time that every Operation implementing a family matches its `<I, O>` types, with zero extra code in families or implementations.

## Class discovery and invocation

`Core` discovers concrete `Operation` subclasses and `Family` interfaces once at startup with ClassGraph (no registration mechanism), resolving each class's concrete `(Class<?> inputType, Class<?> outputType)` with ordinary Java reflection into name-keyed maps (`OperationInfo`, `FamilyInfo`).

`Core`, `RunExecutor` and `RoutineCompiler` do not depend on Jackson `JavaType`. JSON conversion exists strictly at the process boundary (`CoreEndpoints`) and in `Database` (background writer, startup recovery and explicit historical reads) — never on computational threads.

## Persistence, continuation and transparency

SQLite stores application data (Runs, Routine sources, and other persisted application data alongside ordinary owner files) through SQLite JDBC and Jdbi Core, with schema definitions in `core/src/main/resources/schema.sql`. A single background writer thread performs JSON encoding and SQL writes in submission order; execution threads never wait for JSON encoding or disk writes. Recording failures are logged independently of execution.

`Database` does **not** depend on `Core` and does not guess output types from discovery. Historical reads by Run ID (`getOutput(UUID, Class<O>)`, `getIntermediateOutputs(UUID, Class<O>)`) take the concrete `Class<O>` explicitly and return `null` if no output is recorded yet.

- **Transparency from memory and storage:** escorIA exposes what is known through ordinary Java log files (read directly by the Dashboard) and `RunDTO` snapshots. For Runs currently in memory for the session, `CoreEndpoints` builds `RunDTO` directly on the socket thread so frontend queries see immediate state without racing the async SQLite writer; historical Runs are read from SQLite. JSON conversion stays strictly off computational threads.
- **Continuation without parent-run machinery:** only interrupted Runs of a `ResumableOperation` with a recorded checkpoint are resumed at startup under their original UUID. A checkpoint holds the entry position and an ordered array of retained values; `RunExecutor` restores the Run's input, intermediate outputs and checkpoint from SQLite and resumes it. No parent-child Run graph or invocation-order replay exists — when a Routine wants to avoid recomputing an expensive sub-Operation across a restart, it saves that sub-Operation's `UUID` and checks `getOutput(id, OutputClass.class)` before running it again. Protecting the hot path of fast operations matters more than avoiding rerunning a cheap operation after a crash.

## Local communication

`CoreServer` handles loopback TCP connections on `LocalProtocol.PORT` using **platform threads** (virtual-thread socket workers stalled on Windows Java 25 with large payloads in [RESEARCH](RESEARCH.md)). Messages use a four-byte length prefix followed by UTF-8 JSON (`Request`/`Response` and shared DTOs in `local-protocol`).

`CoreEndpoints` dispatches requests, converts `RunRequest.input` using the discovered concrete `inputType`, invokes `RunExecutor`, and returns the Run UUID to external callers. Closing a connection does not terminate Runs.

## Routine generation

The author fills a simple form (class name, family or explicit concrete input/output type names, explicit class `imports`, optional resumable flag) and edits the raw Java body of `execute`. `RoutineSource` (in `local-protocol`) is stored as ordinary columns in SQLite, preserving the entered source independently of compilation success. `RoutineCompiler` emits only the author's explicit imports (never wildcard-importing every Operation package).

When a family is selected, `RoutineCompiler` obtains the concrete `inputType` and `outputType` from the discovered `FamilyInfo` and emits valid Java source names via `Class.getCanonicalName()`. Generated Routine classes also include two 1-line `private` `run(...)` forwarders to `core.run(...)` so Routine bodies can invoke sub-Operations cleanly (`var a = run(Op.class, input); return a.await();`). It compiles the generated class in memory with the JDK compiler into the writable classes directory and returns `CompilationResult` diagnostics; compiled Routines are discovered at the next Core start.

When `resumable` is enabled, `RoutineCompiler` recognizes top-level `checkpoint(...)` statements in the `execute` body using `javac`'s Trees API (`com.sun.source.*`), resolves retained variable types at compile time, and emits a fall-through `switch` in a `ResumableOperation` subclass. Top-level-only placement is an explicit, simple rule for Routine authors. Ordinary fall-through stays in memory with Java references; JSON reconstruction runs only on startup recovery.

## Local logging, documentation and installed paths

Core installs an ordinary Java `FileHandler` appending text logs in the writable logs directory; the Dashboard reads log files directly.

Static Javadoc for shipped Operations, families and Developer Toolkit classes is generated at distribution assembly (`mvn -pl core javadoc:javadoc`) and copied to the installation's `documentation/` directory.

escorIA installs per-user on Windows with native launchers passing `escoria.root` (`$ROOTDIR`). `ApplicationPaths` exposes shared writable paths; the Core launcher includes the writable compiled Routine classes directory on the standard classpath so no custom class loader is needed.
