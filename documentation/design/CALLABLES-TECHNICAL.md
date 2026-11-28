# Stage 1 callable technical architecture

This design implements the accepted [CALLABLES.md](CALLABLES.md) with **Java 25 / OpenJDK HotSpot** and the compiler/class-loading choices accepted in [TECHNOLOGY.md](TECHNOLOGY.md). It owns the Java callable contracts, Routine generation and installation, reference selection, and nested-call observation. [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md) owns IPC, processes, owner-reply delivery, and the inspection transport and storage; the [dashboard design](DASHBOARD.md) owns the JavaFX GUI, Routine authoring interface, and user-facing workflows. The examples below define an implementation direction, not existing code or an obligatory family catalogue.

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
}

public abstract class Routine<I, O> extends Operation<I, O> {
    protected Routine(RuntimeBindings bindings) { super(bindings); }
}
~~~

The core supplies `RuntimeBindings` when constructing Operations. The built-in owner-input Operation (`owner.ask`) alone receives the core's `requestOwner(prompt, answerType)` delivery bridge as a separate constructor dependency, outside `RuntimeBindings`. A text prompt and `String` answer suffice for Stage 1. Routines obtain owner input by resolving and calling that Operation (`owner.ask` or `owner.choose`) through its normal observed `call` boundary. The core owns pending interaction and IPC correlation. The observer records completion or failure and propagates the original returned value or thrown exception/error. `execute` uses normal Java control flow, types, exceptions, collections, libraries and methods. It may retain information explicitly or report an effect; these are not automatically part of its return value. `RuntimeBindings` is a narrow dependency for existing callable needs, not a workflow engine or sandbox. All installed Operation implementations use the base class, so the `final call` method cannot be bypassed by an alternative implementation of an installed family.

For illustration only:

~~~java
public record TextChoiceRequest(
        java.util.List<String> candidates, String criterion) {}

public interface ChooseText
        extends OperationCall<TextChoiceRequest, java.util.Optional<String>> {}
~~~

A built-in chooser or a chooser Routine extends the appropriate `Operation<...>` / `Routine<...>` and implements `ChooseText`. A standalone Operation implements no family. A family chooses its own failure/no-answer semantics (here `Optional.empty()` can mean no selection); no universal outcome object is imposed. Generic family types such as `Compare<T>` are ordinary Java generics. Because `Class<Compare>` erases `T`, dynamic selection of a specific specialization needs a concrete typed subinterface or checked full generic-type metadata—not an unchecked cast or mere signature match.

## Registration, references and selection

The resident core holds a straightforward collection of available implementations with stable IDs, their declared input/output types, optional family interfaces, and an instance or constructor reference. Built-ins register explicitly; a compiled Routine registers under its stable Routine ID, **not** its generated class name. This is enough for discovery and lookup; it does not require classpath scanning or a separate plugin/provider framework.

The `OperationLookup` contract has two use cases:

- `require("regex-text", ChooseText.class)` returns that specific implementation only when it satisfies the named family. `preferred(ChooseText.class)` resolves the owner's saved preference/choice among compatible available implementations; if just one fits it can be used. Several eligible implementations without an applicable preference remain a selection question, not an invented "best" ranking.
- `require("saved-routine", Input.class, Result.class)` exposes a standalone Routine or Operation through its declared Java input/output types. This overload is for reifiable classes, typically Java request/result records, enums, `NoInput`, or reifiable JDK value types (`String`, `Path`, `URI`, `byte[]`, `BufferedImage`). If a signature needs runtime discrimination of parameterized types, use an appropriate typed interface or explicitly checked `java.lang.reflect.Type` metadata.

A removed or incompatible reference fails at lookup; an implementation that becomes resource-unavailable while executing reports its failure according to its contract. Neither case silently triggers a different algorithm. Returned references expose an ordinary Java `call(input)`; their invocation does not go through IPC or a generic JSON argument format. Internal helpers and Java library calls are not automatically Operations.

### Type reflection and reifiability

To keep `OperationLookup`, Routine declaration validation (`routine.save`), and dashboard type discovery (`operation.list` and `callable.types` in [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md)) consistent:

- **Raw-generic token rejection on `Class<?>` lookups:** `OperationLookup.require(id, Class<F>)`, `OperationLookup.preferred(Class<F>)`, and `Class<?>`-based `require(id, Class<I>, Class<O>)` reject raw generic class tokens (`getTypeParameters().length > 0`, such as raw `Compare.class`, `List.class`, `Map.class`, `Optional.class`, or `PreparedCandidate.class`), requiring concrete non-generic family interfaces or reifiable boundary types (or explicitly checked `java.lang.reflect.Type` metadata where parameterized discrimination is needed).
- **`TypeDescriptor` generic preservation:** When reflecting over registered Operation signatures and public callable records to emit `TypeDescriptor` trees for `operation.list` and `callable.types`, the core inspects `RecordComponent.getGenericType()` rather than only the erased `RecordComponent.getType()`, so parameterized record components (for example `List<PreparedCandidate<DenseText>>`, `List<TextSpan>`, or `Optional<String>`) retain their full type arguments in `TypeDescriptor.javaType` and nested element/key/value descriptors.

## Routine authoring and saved source

A Routine's editable body is the Java body of `execute`, not a whole class. The supplied class declaration uses the Routine's stable ID, declared input/output Java types, optional family, and a generated constructor accepting `RuntimeBindings`. The [dashboard design](DASHBOARD.md) presents the body, declarations, and diagnostic navigation; the resident core owns generation, persistence, compilation, and loading. For example:

~~~java
public final class Routine_42
        extends Routine<TextChoiceRequest, java.util.Optional<String>>
        implements ChooseText {
    public Routine_42(RuntimeBindings bindings) {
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

Only the statements inside `execute` are owner-authored. They may use loops, branches, variables, available libraries, explicit file access, and other Operations. To call another installed Routine without depending on a generated class name, use `operations().require("other-routine", Input.class, Result.class).call(value)`. Ordinary Java helpers are called normally, without an Operation wrapper. Java imports (including standard `java.util.*`, `java.nio.file.*`, `java.math.*`, `java.time.*`, `java.net.URI`, `java.awt.image.BufferedImage`, and the callable/Operation API types) and the surrounding generated source are supplied by the class generator; fully qualified references remain usable from the method body. No arbitrary code inspection, permission scheme or execution sandbox is added.

To support exact compiler diagnostic remapping in the dashboard editor:

- **Isolated generated package:** Emit generated Routine classes into a dedicated generated package separate from `Operation`'s own package (so callers cannot invoke `protected Operation.execute(...)` directly and HotSpot `VerifyError` across the child `URLClassLoader` runtime-package boundary is avoided).
- **Verbatim body emission and geometry:** Emit `execute.body` lines verbatim between the `execute` method braces with zero added indentation (`bodyIndentWidth = 0`), recording `bodyStartLine`, `bodyEndLine` (1-based lines in the generated `.java` source), and `bodyStartCharOffset` (0-based UTF-16 offset where `execute.body` begins).

Persist the editable body **verbatim** alongside a small declaration record (`routineId`, human metadata `displayName` and `description`, declared `inputType`, `outputType`, optional `familyInterface`) in the current user's application-data directory. Plain files and `java.nio.file` are sufficient: `routines/<id>/definition.json` plus `routines/<id>/execute.body`. Atomically replace application-managed files when supported. Generated complete `.java` and `.class` files are compiled artifacts, not separately authored Routine definitions. Saving source does not itself require changing the callable definition.

## Compilation, loading and edits

The resident core, not JavaFX, compiles and loads saved Routine definitions:

1. Generate a complete Java compilation unit from the saved `execute.body` and `definition.json` with `bodyIndentWidth = 0` and recorded body line/offset geometry. Use the declared method signature and family interface, not types inferred from arbitrary body statements.
2. Use the JDK `JavaCompiler` API (`jdk.compiler`), a `DiagnosticCollector` and standard file manager to compile against the packaged callable API and deliberately available Java dependencies. `jlink` / `jpackage` must include compiler capability; an owner does not need a separately installed JDK.
3. On compiler errors, expose the remapped `RoutineDiagnostic` entries; the saved body remains intact and available to reopen and edit. An unsuccessful compilation or load does not make that definition callable.
4. Load the compiled class through a child `URLClassLoader` with the application class loader as parent. This ensures generated classes share the **same** `Operation`, `Routine` and family types. Check the declared superclass, interface and signature; instantiate through the generated constructor using the core's `RuntimeBindings`. Reflection is used for loading/construction, not per-call invocation.
5. Make the successfully loaded definition available under the stable Routine ID. Stage 1 needs one way to apply a saved edit, such as reloading saved Routines with a fresh child `URLClassLoader` (via `routine.reload`) or restarting the core; neither live replacement nor restart is mandatory. The owner must be able to identify the callable definition, if any (`callableDefinition`), and whether it corresponds to the saved source (`matchesSavedSource`). Retaining a previous working definition after an invalid edit is optional.

Runtime dependencies must be visible both on the compiler classpath and to the class loader. Routine-to-Routine calls use stable IDs and the shared `OperationCall`/family API rather than generated class names. A changed Java signature can invalidate callers; report normal compilation/resolution failures instead of converting types implicitly.

### Canonical `RoutineDiagnostic` mapping

Diagnostics returned by `routine.get`, `routine.save` (when compilation is checked), and `routine.reload` use a 10-field `RoutineDiagnostic` structure:

| Field | Type | Contract |
|---|---|---|
| `severity` | `String` enum | `"ERROR"`, `"WARNING"`, `"MANDATORY_WARNING"`, `"NOTE"`, or `"OTHER"` (`Diagnostic.Kind`). |
| `scope` | `String` enum | `"BODY"`, `"GENERATED_WRAPPER"`, or `"LOAD_VALIDATION"`. |
| `code` | `String` (nullable) | Compiler diagnostic key (`Diagnostic.getCode()`) or load error identifier. |
| `message` | `String` | Human-readable compiler or loader message (`Diagnostic.getMessage(Locale.ENGLISH)`). |
| `bodyLine` | `Integer` (nullable) | 1-based line in `execute.body` when `scope == "BODY"`, else `null`. |
| `bodyColumn` | `Integer` (nullable) | 1-based column in `execute.body` when `scope == "BODY"`, else `null`. |
| `bodyStartOffset` | `Integer` (nullable) | 0-based UTF-16 start offset in `execute.body` when `scope == "BODY"` and valid position exists, else `null`. |
| `bodyEndOffset` | `Integer` (nullable) | 0-based UTF-16 end offset in `execute.body` when `scope == "BODY"` and valid position exists, else `null`. |
| `generatedLine` | `Integer` (nullable) | Raw 1-based line in generated `.java` (`null` if `Diagnostic.NOPOS` or `scope == "LOAD_VALIDATION"`). |
| `generatedColumn` | `Integer` (nullable) | Raw 1-based column in generated `.java` (`null` if `Diagnostic.NOPOS` or `scope == "LOAD_VALIDATION"`). |

Classification rules against generation geometry:

- **Body (`scope = "BODY"`):** When `generatedLine != Diagnostic.NOPOS` and `bodyStartLine <= generatedLine <= bodyEndLine`, compute `bodyLine = generatedLine - bodyStartLine + 1` and `bodyColumn = Math.max(1, generatedColumn - bodyIndentWidth)` (with `bodyIndentWidth = 0`, `bodyColumn = Math.max(1, generatedColumn)`). Valid start/end positions within the body span map to `bodyStartOffset` / `bodyEndOffset` relative to `bodyStartCharOffset`.
- **Wrapper (`scope = "GENERATED_WRAPPER"`):** When `generatedLine == Diagnostic.NOPOS`, `generatedLine < bodyStartLine`, or `generatedLine > bodyEndLine` (such as an unclosed `{` hitting the generated closing brace at `bodyEndLine + 1` or an invalid declared signature header), set `bodyLine`, `bodyColumn`, `bodyStartOffset`, and `bodyEndOffset` to `null` and preserve raw `generatedLine` and `generatedColumn` without clamping into body lines.
- **Load validation (`scope = "LOAD_VALIDATION"`):** Post-compile class-loading or structural verification failures (`VerifyError`, `NoClassDefFoundError`, superclass/family/constructor check failures) emit `severity = "ERROR"`, `scope = "LOAD_VALIDATION"`, and `null` for all line, column, and offset fields.

## Invocation, observation and owner interaction

The core assigns an execution ID and binds that execution context to the task before invoking the top-level Operation. Its IPC-facing registration converts the frontend `arguments.input` value to the declared Java input contract; failed conversion does not start execution. The core resolves a top-level Operation, supplies typed input and runs its `call` method in an execution task. Nested calls from `execute` directly invoke other bound `OperationCall` references. The common final method records **every installed Operation call**, not just the top-level IPC request. This does not require bytecode instrumentation or claiming to observe ordinary Java statements.

`RuntimeBindings.observe` captures Operation/implementation identity, input at entry, returned value or thrown failure at exit, elapsed time from `System.nanoTime()`, call ID and parent-call ID. The application side assigns session/execution identifiers and defines retained records and `execution.inspect`. A thread-local call scope relates synchronous nested calls; root calls have no parent and nested calls identify their immediate parent. The core supplies the execution ID to the observer, and any core-managed transfer to another thread must carry that context explicitly. Concurrent top-level work has independent call trees. Code creating its own Java threads (`new Thread(...)`) without propagated execution context does not imply an automatically inferred parent for their calls; `observe` must handle a missing thread-local execution context safely without throwing `NullPointerException` and record such calls as independent top-level observations (`parentCallId = null`) under the explicit `<unbound-thread>` marker (retaining `threadName`).

Use `java.util.logging` with the application-side observation records. Preserve actual Java values and types in the live call boundary. For persisted display and IPC inspection, use the canonical `ObservedValue` representation rules in [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md): preserve JSON-native values with their types as `EXACT` unless bounded by Stage 1 payload limits; for other Java objects use an explicit contract/Operation-provided representation or textual summary and label partial/textual views honestly (`partial = true`), never fabricating a reconstructed object graph. Capture representations before later mutation changes them. `reportEffect` associates only explicitly reported effects with the current call; owner-authored logging can provide more detail. No arbitrary side-effect inference is promised.

An owner-input Operation is a normal callable implementation: it requests input through the core-owned interaction facility, waits for its own answer and returns it to its Routine caller. The application worker owns pending `CompletableFuture` correlation, IPC requests/replies and detached frontend behavior. Other calls can continue during the wait. Calls do not receive automatic context from earlier executions; retaining and reading information is ordinary explicit data access.

## Stage 1 verification targets

Verify a standalone built-in, a family-conforming built-in and an interchangeable Routine; direct and nested typed calls; explicit implementation choice, raw-generic `Class<?>` token rejection, `TypeDescriptor` parameterized-component preservation, and missing references. Save/reopen/edit Java bodies (`routines/<id>/definition.json` and `execute.body`), show 10-field `RoutineDiagnostic` remapping across `BODY`, `GENERATED_WRAPPER`, and `LOAD_VALIDATION` without losing the saved editable source, and load an updated Routine from the packaged Java 25 image with `jdk.compiler` via the supported reload/restart path. Inspect actual inputs, outputs/failures, timing, parent relationships, `<unbound-thread>` calls, explicit `ObservedValue` partial/textual labeling, and reported effects for nested calls, including work continuing while the dashboard is closed. Verify an owner-input Operation returns an answer to its originating call while unrelated work proceeds. The application process, IPC and retained-log checks are specified in [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md), and GUI authoring/inspection checks are specified in [dashboard design](DASHBOARD.md). None of these checks is asserted as already executed.
