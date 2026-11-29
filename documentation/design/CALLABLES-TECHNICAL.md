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

The core supplies `RuntimeBindings` when constructing Operations. The built-in owner-input Operation alone receives the core's `requestOwner(prompt, answerType)` delivery bridge as a separate constructor dependency, outside `RuntimeBindings`. A text prompt and `String` answer suffice for Stage 1. Routines obtain owner input by resolving and calling that Operation through its normal observed `call` boundary. The core owns pending interaction and IPC correlation. The observer records completion or failure and propagates the original returned value or thrown exception/error. `execute` uses normal Java control flow, types, exceptions, collections, libraries and methods. It may retain information explicitly or report an effect; these are not automatically part of its return value. `RuntimeBindings` is a narrow dependency for existing callable needs, not a workflow engine or sandbox. All installed Operation implementations use the base class, so the `final call` method cannot be bypassed by an alternative implementation of an installed family.

The actual [referent chooser](operations/semantic-selection.md) declares `ChooseText extends OperationCall<SelectionRequest, ChoiceResult>`. An empty selected ID is a successful result. The criterion-based chooser accepts a different question and has its own standalone registration. Equal Java signatures alone never establish substitution.

## Registration, references and selection

The core explicitly registers each built-in and each successfully installed Routine under one unique stable `operationId`. Reject duplicate IDs without replacing the existing entry. A Routine keeps its ID across edits. Its loaded source revision distinguishes definitions. Store the callable instance, declared input/output types, optional concrete family interface, readable name and description, availability check, direct input converter (if any) and entry/exit observation functions together. A registration may reference shared converters and observers. Keep family identity and its Java types in the public callable API even when zero implementations are available. Use the concrete public family interface name as the wire family ID (e.g. `ChooseText`); map it explicitly to its class token. Registration checks family conformance, declared signature and the registration's callable type before exposing it. For a generic family, register a concrete typed subinterface when a class token would erase the distinguishing parameter. The standalone class-token overload is limited to reifiable input/output types. A lookup must not claim compatibility based on erased type arguments. The [six Operation designs](operations/README.md) own the concrete types, IDs, accepted inputs and outcomes.

Both IPC dispatch and `OperationLookup` use the same core resolver against one snapshot of registrations, availability and current family preferences:

| Target | Resolution |
|---|---|
| Specific ID, including a Routine ID | Return exactly that registration. Java `require(id, Family.class)` checks declared family and `require(id, Input.class, Result.class)` checks the declared reifiable types. Missing ID, incompatible contract and known temporary unavailability are distinct failures. |
| Family with explicit implementation ID | Require that ID and check family membership and availability. The choice applies to this invocation only. |
| Family alone, including Java `preferred(Family.class)` | Use the saved preferred ID when present. If it has disappeared, become incompatible or is unavailable, report that ID and reason. Keep the owner's preference until changed. With no saved preference, use the sole available member, return unavailable for zero, or return selection-required with eligible IDs for several. |

Resolve again at invocation even if a client previously listed the catalogue. Bind the selected instance for that call before converting direct input. An earlier choice, a later change of preference, or a failed computation cannot redirect an in-flight call. No ranking of algorithms is required. A Java lookup failure throws with the same reason as its wire counterpart. A valid call that returns no answer is observable as a successful call.

**Three representations.** A nested invocation passes the exact Java value to `call`. A direct invocation uses an explicitly registered input contract: a stable versioned key, a short description of accepted JSON fields/types and constraints, a valid shape example, and a decoder to that registration's Java input. The key identifies the accepted *wire meaning*, including units, nullability, defaults and any file acquisition. Registrations sharing that meaning reuse the same key and decoder; change the key for incompatible wire changes. For example, the `ChooseText` implementations share the direct `SelectionRequest` contract. Package its decoder with the corresponding callable types so a family Routine can use it as well. A standalone Routine can reuse the public input type’s designated direct decoder. For a type with multiple possible wire meanings, expose direct invocation only when its declaration has an unambiguous designated decoder. An ordinary JSON scalar or public record can use its explicitly mapped codec. Generic observation of unknown objects gives the declared/actual type and a bounded textual description where available. If a type has no suitable decoder, the callable remains available to typed Java callers and discovery says direct input is unsupported. A frontend maps optional editors to advertised keys and can always submit JSON for a supported key. Its choice of editor has no part in decoding or validation.

An observer snapshots the native entry or exit under the owning contract; it can produce a complete value, partial view or text description. It may mark an exact complete value with a direct contract key **only when those bytes interpreted as JSON denote a valid representation of that same value under that decoder**. Otherwise omit that key. For example, a reusable decimal representation preserves Java scale, integer counts retain all bits, optional absence and an empty string differ, and input order can determine the meaning of a returned index. OCR's direct contract acquires pixels from a path and accepts the language/layout and limits. Its Java input contains a raster. Even a complete recorded PNG does not supply that direct contract. The direct request path, when recorded, is provenance. Rereading the file would acquire its current contents. See [recognition](operations/recognition.md), [structural and numeric conversions](operations/learning-structural.md) and the [wire and inspection contracts](APPLICATION-TECHNICAL.md).

New implementations of a family supply their instance, registration and availability and reuse the family contracts where applicable. A new standalone contract supplies its own Java types, direct decoder/description when supported, and observations. Neither extension requires modifying core selection, IPC method dispatch or the dashboard to obtain generic invocation and inspection.

## Routine authoring and saved source

A Routine's editable body is the Java body of `execute`, not a whole class. The supplied class declaration uses the Routine's stable ID, declared input/output Java types, optional family, and a generated constructor accepting `RuntimeBindings`. The dashboard presents the body and declarations; its editing UI is owned by the application worker. For example:

~~~java
public final class Routine_42
        extends Routine<SelectionRequest, ChoiceResult>
        implements ChooseText {
    public Routine_42(RuntimeBindings bindings) {
        super(bindings);
    }

    @Override
    protected ChoiceResult execute(SelectionRequest input)
            throws Exception {
        return operations()
                .require("choose.alias", ChooseText.class)
                .call(input);
    }
}
~~~

Only the statements inside `execute` are owner-authored. They may use loops, branches, variables, available libraries, explicit file access, and other Operations. To call another installed Routine without depending on a generated class name, use `operations().require("other-routine", Input.class, Result.class).call(value)`. Ordinary Java helpers are called normally, without an Operation wrapper. Java imports and the surrounding generated source are supplied by the class generator; fully qualified references remain usable from the method body. No arbitrary code inspection, permission scheme or execution sandbox is added.

Store one atomically replaced definition per Routine ID under the user's application data, containing display name, declaration and the verbatim body string. JSON escaping preserves the submitted Java text, including original line endings. An opaque content revision identifies that complete saved definition. Serialize saves per ID and compare the editor's base revision before replacing it. Publish validation results only for their matching revision. An invalid body is still editable source. Report write failures without changing the saved or loaded definition.

## Compilation, loading and edits

1. Compile the saved definition on save for diagnostics and again as needed at core startup. Generate the class in a package distinct from the base Operation package. Retain its body start offset and exact submitted UTF-16 text. A family declaration fixes both Java types; a standalone declaration specifies them. Resolve declarations against the packaged callable API and available dependencies. Unknown types or Java errors become diagnostics. The shared classpath must include the repertoire's public request/result classes and family interfaces.
2. Use `JavaCompiler`, a standard file manager and `DiagnosticCollector`. Record severity, message and origin. Map a compiler's valid half-open start/end offsets wholly inside the inserted body by subtracting its start offset. Preserve zero-width positions. Missing positions, wrapper/declaration positions and ranges straddling the boundary have no body range. Never derive UTF-16 offsets from displayed line/column numbers. The dashboard applies positions to the saved revision in its own text display.
3. A successful save-time compile changes the saved-source status only. **Restart is the Stage 1 activation path.** At startup, compile/load the current saved revision using a child `URLClassLoader` whose parent supplies the same public API classes. Validate superclass, family and signature, instantiate with core bindings, then publish the registration. Compilation, linkage or construction failure leaves that Routine unloaded with diagnostics, while other registrations remain usable. Distinguish compilation success from a later installation failure.
4. During the current session an older loaded definition remains callable through invalid or valid subsequent saves. After restart a broken saved definition has no active registration; never report the previous session's class as live. Distinguish the loaded revision, saved revision, compile status and any activation failure in the [Routine protocol](APPLICATION-TECHNICAL.md#routine-source-and-activation). The packaged runtime supplies `jdk.compiler`, JAR access and the same dependencies used when loading. Callers refer to stable IDs and typed contracts. A signature change can cause a subsequent lookup to fail.

## Invocation, observation and owner interaction

The core assigns an execution ID and binds that execution context to the task before invoking the top-level Operation. Its IPC-facing registration converts the frontend `arguments.input` value to the declared Java input contract; failed conversion does not start execution. The core resolves a top-level Operation, supplies typed input and runs its `call` method in an execution task. Nested calls from `execute` directly invoke other bound `OperationCall` references. The common final method records **every installed Operation call**, not just the top-level IPC request. This does not require bytecode instrumentation or claiming to observe ordinary Java statements.

`RuntimeBindings.observe` captures Operation/implementation identity, input at entry, returned value or thrown failure at exit, elapsed time from `System.nanoTime()`, call ID and parent-call ID. The application side assigns session/execution identifiers and defines retained records and `execution.inspect`. A thread-local call scope relates synchronous nested calls; root calls have no parent and nested calls identify their immediate parent. The core supplies the execution ID to the observer, and any core-managed transfer to another thread must carry that context explicitly. Concurrent top-level work has independent call trees. If trusted owner code starts a thread without a bound execution context and calls an installed Operation, the core observes that call under a fresh execution ID with no parent, marked unbound in its origin. Bind that scope for its descendants and restore the previous thread state in a finally block, also on exceptions and errors.

Use `java.util.logging` with the application-side observation records. Preserve actual Java values and types in the live call boundary. For persisted display, preserve JSON-native values with their types; for other Java objects use an explicit contract/Operation-provided representation and label partial/textual views honestly. Capture representations before later mutation changes them. `reportEffect` associates only explicitly reported effects with the current call; owner-authored logging can provide more detail. No arbitrary side-effect inference is promised.

An owner-input Operation is a normal callable implementation: it requests input through the core-owned interaction facility, waits for its own answer and returns it to its Routine caller. The resident core owns pending `CompletableFuture` correlation, IPC requests/replies and detached frontend behavior. Other calls can continue during the wait. Calls do not receive automatic context from earlier executions; retaining and reading information is ordinary explicit data access.

## Stage 1 verification targets

Verify a standalone built-in, a family-conforming built-in and an interchangeable Routine; direct and nested typed calls; explicit implementation choice and missing references. Save/reopen/edit Java bodies, show compiler diagnostics without losing the saved editable source, and load an updated Routine from the packaged Java 25 image with `jdk.compiler`. Inspect actual inputs, outputs/failures, timing, parent relationships and reported effects for nested calls, including work continuing while the dashboard is closed. Verify an owner-input Operation returns an answer to its originating call while unrelated work proceeds. The application process, IPC and retained-log checks are specified in [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md). None of these checks is asserted as already executed.
