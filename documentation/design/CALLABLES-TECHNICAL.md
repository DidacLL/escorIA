# Stage 1 callable technical architecture

This document implements [CALLABLES.md](CALLABLES.md) with **Java 25 / OpenJDK HotSpot** and the compiler/class-loading choices accepted in [TECHNOLOGY.md](TECHNOLOGY.md). It owns the Java callable contracts, Routine generation and installation, reference selection, and nested-call observation. [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md) owns IPC, processes, owner-reply delivery, and the inspection transport and storage. The examples below define an implementation direction, not existing code or an obligatory family catalogue.

## Java callable model

An Operation has typed input and output and one public invocation boundary. A Routine specializes an Operation. An optional family is an interface extending that callable contract: two implementations are interchangeable only if their **functional semantics** as well as Java signatures agree.

~~~java
public interface OperationCall<I, O> {
    O call(I input) throws Exception;
}

@FunctionalInterface
public interface CheckedWork<O> {
    O run() throws Exception;
}

public interface OperationLookup {
    <F extends OperationCall<?, ?>> F require(String id, Class<F> contract);
    <I, O> OperationCall<I, O> require(
            String id, Class<I> inputType, Class<O> outputType);
    <F extends OperationCall<?, ?>> F preferred(Class<F> contract);
}

public interface RuntimeBindings {
    OperationLookup operations();
    <I, O> O observe(
            Operation<I, O> operation, I input, CheckedWork<O> body)
            throws Exception;
    void reportEffect(String description);
    <A> A requestOwner(String prompt, Class<A> answerType) throws Exception;
}

public abstract class Operation<I, O> implements OperationCall<I, O> {
    private final RuntimeBindings bindings;

    protected Operation(RuntimeBindings bindings) {
        this.bindings = bindings;
    }

    @Override
    public final O call(I input) throws Exception {
        return bindings.observe(this, input, () -> execute(input));
    }

    protected abstract O execute(I input) throws Exception;

    protected final OperationLookup operations() {
        return bindings.operations();
    }

    protected final void reportEffect(String description) {
        bindings.reportEffect(description);
    }

    protected final <A> A requestOwner(String prompt, Class<A> answerType)
            throws Exception {
        return bindings.requestOwner(prompt, answerType);
    }
}

public abstract class Routine<I, O> extends Operation<I, O> {
    protected Routine(RuntimeBindings bindings) { super(bindings); }
}
~~~

The core supplies `RuntimeBindings` when constructing Operations. `requestOwner` is the minimal Java-to-core path used by a built-in owner-input Operation: it presents a text question, expects a response of the declared reifiable Java type (Stage 1 can use `String`), and returns that answer to the same call. The core owns pending interaction and IPC correlation; Routines request input by calling the owner-input Operation. Richer presentations or non-reifiable answer types require their own explicit conversion contract. Its observer records completion or failure and propagates the original returned value or thrown exception/error. `execute` uses normal Java control flow, types, exceptions, collections, libraries and methods. It may retain information explicitly or report an effect; these are not automatically part of its return value. `RuntimeBindings` is a narrow dependency for existing callable needs, not a workflow engine or sandbox. All installed Operation implementations use the base class, so the `final call` method cannot be bypassed by an alternative implementation of an installed family.

For illustration only:

~~~java
public record TextChoiceRequest(
        java.util.List<String> candidates, String criterion) {}

public interface ChooseText
        extends OperationCall<TextChoiceRequest, java.util.Optional<String>> {}
~~~

A built-in chooser or a chooser Routine extends the appropriate `Operation<...>` / `Routine<...>` and implements `ChooseText`. A standalone Operation implements no family. A family chooses its own failure/no-answer semantics (here `Optional.empty()` can mean no selection); no universal outcome object is imposed. Generic family types such as `Compare<T>` are ordinary Java generics. Because `Class<Compare>` erases `T`, dynamic selection of a specific specialization needs a concrete typed subinterface or checked full generic-type metadata—not an unchecked cast or mere signature match.

## Registration, references and selection

The resident core holds a straightforward collection of available implementations with stable IDs, their declared input/output types, optional family interfaces, and an instance or constructor reference. Built-ins register explicitly; a compiled Routine registers under its stable Routine ID, **not** its generated class name or revision. This is enough for discovery and lookup; it does not require classpath scanning or a separate plugin/provider framework.

The `OperationLookup` contract has two use cases:

- `require("regex-text", ChooseText.class)` returns that specific implementation only when it satisfies the named family. `preferred(ChooseText.class)` resolves the owner's saved preference/choice among compatible available implementations; if just one fits it can be used. Several eligible implementations without an applicable preference remain a selection question, not an invented "best" ranking.
- `require("saved-routine", Input.class, Result.class)` exposes a standalone Routine or Operation through its declared Java input/output types. This overload is for reifiable classes, typically Java request/result records. If a signature needs runtime discrimination of parameterized types, use an appropriate typed interface or explicitly checked `java.lang.reflect.Type` metadata.

A removed or incompatible reference fails at lookup; an implementation that becomes resource-unavailable while executing reports its failure according to its contract. Neither case silently triggers a different algorithm. Returned references expose an ordinary Java `call(input)`; their invocation does not go through IPC or a generic JSON argument format. Internal helpers and Java library calls are not automatically Operations.

## Routine authoring and saved source

A Routine's editable body is the Java body of `execute`, not a whole class. The supplied class declaration uses the Routine's stable ID, declared input/output Java types, optional family, and a generated constructor accepting `RuntimeBindings`. The dashboard presents the body and declarations; its editing UI is owned by the application worker. For example:

~~~java
public final class Routine_42_v3
        extends Routine<TextChoiceRequest, java.util.Optional<String>>
        implements ChooseText {
    public Routine_42_v3(RuntimeBindings bindings) {
        super(bindings);
    }

    @Override
    protected java.util.Optional<String> execute(TextChoiceRequest input)
            throws Exception {
        return operations()
                .require("regex-text", ChooseText.class)
                .call(input);
    }
}
~~~

Only the statements inside `execute` are owner-authored. They may use loops, branches, variables, available libraries, explicit file access, and other Operations. To call another installed Routine without depending on a generated class name, use `operations().require("other-routine", Input.class, Result.class).call(value)`. Ordinary Java helpers are called normally, without an Operation wrapper. Java imports and the surrounding generated source are supplied by the class generator; fully qualified references remain usable from the method body. No arbitrary code inspection, permission scheme or execution sandbox is added.

Persist the editable body **verbatim** alongside a small declaration record (stable ID, Java signature, optional family, source revision) in the current user's application-data directory. Plain files and `java.nio.file` are sufficient; an example layout is `routines/<id>/definition.json` plus `routines/<id>/execute.body` and revisioned build artifacts. Atomically replace application-managed files when supported. Keep the last successfully activated source revision distinguishable from the latest saved edit: an invalid edit must still reopen while the previous working Routine remains callable. Generated complete `.java` and `.class` files are compiled artifacts, not separately authored or stored Routine definitions.

## Compilation, loading and edits

Compilation runs inside the resident core, not JavaFX:

1. Save the body and declarations; generate a complete Java compilation unit with a unique binary class name per Routine revision. Use the declared method signature and family interface, not types inferred from arbitrary body statements.
2. Use the JDK `JavaCompiler` API (`jdk.compiler`), a `DiagnosticCollector` and standard file manager to compile against the packaged callable API and deliberately available Java dependencies into a revision-specific output directory. `jlink` / `jpackage` must include compiler capability; an owner does not need a separately installed JDK.
3. On compiler errors, return exact Java diagnostics and leave the existing active implementation unchanged. A saved draft is not necessarily an installed class.
4. On successful compilation, load the revision through a fresh child `URLClassLoader` with the application class loader as parent. This ensures generated classes share the **same** `Operation`, `Routine` and family types. Check the declared superclass, interface and signature; instantiate through the generated constructor using the core's `RuntimeBindings`. Reflection is used for loading/construction, not per-call invocation.
5. Activate the new class by replacing the stable-ID registration only after loading succeeds. Future resolutions use the new revision; calls already running keep their existing Java objects. Do not attempt to redefine the same binary class in one loader. Retain old loaders while their code can still run, then release them. Restarting the core to activate edits is also permitted.

At startup, load the last successfully activated revision, rebuilding it from its saved source if its compiled artifact cannot be reused. A newer invalid draft does not replace it. Runtime dependencies must be visible both on the compiler classpath and to the class loader. Routine-to-Routine calls use stable IDs and the shared `OperationCall`/family API, avoiding cross-linking revision-specific classes from sibling loaders. A changed Java signature can invalidate callers; report normal compilation/resolution failures instead of converting types implicitly.

## Invocation, observation and owner interaction

The core assigns an execution ID and binds that execution context to the task before invoking the top-level Operation. Its IPC-facing registration converts the frontend `arguments.input` value to the declared Java input contract; failed conversion does not start execution. The core resolves a top-level Operation, supplies typed input and runs its `call` method in an execution task. Nested calls from `execute` directly invoke other bound `OperationCall` references. The common final method records **every installed Operation call**, not just the top-level IPC request. This does not require bytecode instrumentation or claiming to observe ordinary Java statements.

`RuntimeBindings.observe` captures Operation/implementation identity, input at entry, returned value or thrown failure at exit, elapsed time from `System.nanoTime()`, call ID and parent-call ID. The application side assigns session/execution identifiers and defines retained records and `execution.inspect`. A thread-local call scope relates synchronous nested calls; root calls have no parent and nested calls identify their immediate parent. The core supplies the execution ID to the observer, and any core-managed transfer to another thread must carry that context explicitly. Concurrent top-level work has independent call trees. Code creating its own Java threads does not imply an automatically inferred parent for their calls.

Use `java.util.logging` with the application-side observation records. Preserve actual Java values and types in the live call boundary. For persisted display, preserve JSON-native values with their types; for other Java objects use an explicit contract/Operation-provided representation and label partial/textual views honestly. Capture representations before later mutation changes them. `reportEffect` associates only explicitly reported effects with the current call; owner-authored logging can provide more detail. No arbitrary side-effect inference is promised.

An owner-input Operation is a normal callable implementation: it requests input through the core-owned interaction facility, waits for its own answer and returns it to its Routine caller. The application worker owns pending `CompletableFuture` correlation, IPC requests/replies and detached frontend behavior. Other calls can continue during the wait. Calls do not receive automatic context from earlier executions; retaining and reading information is ordinary explicit data access.

## Stage 1 verification targets

Verify a standalone built-in, a family-conforming built-in and an interchangeable Routine; direct and nested typed calls; explicit implementation choice and missing references. Save/reopen/edit Java bodies, show compiler diagnostics without losing the last working version, and load an updated Routine from the packaged Java 25 image with `jdk.compiler`. Inspect actual inputs, outputs/failures, timing, parent relationships and reported effects for nested calls, including work continuing while the dashboard is closed. Verify an owner-input Operation returns an answer to its originating call while unrelated work proceeds. The application process, IPC and retained-log checks are specified in [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md). None of these checks is asserted as already executed.
