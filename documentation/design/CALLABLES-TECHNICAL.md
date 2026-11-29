# Stage 1 callable technical architecture

This document implements [CALLABLES.md](CALLABLES.md) with **Java 25 / OpenJDK HotSpot** and the compiler/class-loading choices accepted in [TECHNOLOGY.md](TECHNOLOGY.md). It owns the Java callable contracts, Routine generation and installation, reference selection, and nested-call observation. [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md) owns IPC, processes, owner-reply delivery, and the inspection transport and storage. The Java declarations below and the selected domain specifications define the implementation. They are design source, not a claim that the application is already built.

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

The core explicitly registers each built-in and each successfully installed Routine under a stable unique ID. Each entry supplies the callable instance, declared types, optional family, a readable name/description and any applicable availability information. Use the same registration for discovery and lookup. Concrete public family interfaces and their Java types belong to the shipped API, even when no member is currently available. Map their names to class tokens explicitly. Reject duplicate IDs and incompatible declared types. The selected family interfaces have concrete signatures. The standalone overload uses Java class tokens; standalone input/result declarations are ordinary reifiable reference types available to the core (including records, String, Path, URI, arrays and boxed values). Generic values and helpers can be used freely inside the body.

Both IPC dispatch and `OperationLookup` use the same core resolver against one snapshot of registrations, availability and current family preferences:

| Target | Resolution |
|---|---|
| Specific ID, including a Routine ID | Return exactly that registration. Java `require(id, Family.class)` checks declared family and `require(id, Input.class, Result.class)` checks the declared reifiable types. Missing ID, incompatible contract and known temporary unavailability are distinct failures. |
| Family with explicit implementation ID | Require that ID and check family membership and availability. The choice applies to this invocation only. |
| Family alone, including Java `preferred(Family.class)` | Use the saved preferred ID when present. If it has disappeared, become incompatible or is unavailable, report that ID and reason. Keep the owner's preference until changed. With no saved preference, use the sole available member, return unavailable for zero, or return selection-required with eligible IDs for several. |

Resolve again at invocation even if a client previously listed the catalogue. Bind the selected instance for that call before converting direct input. An earlier choice, a later change of preference, or a failed computation cannot redirect an in-flight call. No ranking of algorithms is required. A Java lookup failure throws with the same reason as its wire counterpart. A valid call that returns no answer is observable as a successful call.

**Direct invocation and observation.** A nested call passes the actual Java value. At the IPC boundary the core converts the selected callable's supported JSON input to its declared type, using ordinary JSON-library conversion for scalars and records and a focused conversion when needed. For example, a direct OCR invocation supplies an image path and recognition parameters; its Java argument contains the decoded raster. Directly callable implementations of a family use the same direct input meaning where supported. Discovery indicates the available direct input; the dashboard uses the appropriate existing form or a simple JSON field. A Routine uses the existing family or declared Java input type's supported conversion when applicable. Java-only values can be supplied within Routines. The public Java API and actual direct input examples are described in the [Operation specifications](operations/README.md).

The observer records the actual entry and exit values using the same ordinary logging and JSON facilities, with a specific representation for values such as images where useful. An inspection representation need not be a valid invocation argument: a rejected relative path remains the actual observed path, and a recorded raster is not a request to read today's file. Record measurements and explicit effects independently. Where a display or capture is incomplete, say what was captured rather than imply an exact value. Ordinary Java code and files are the means of composing functionality and retaining results; copying a known compatible value into a form is a convenience.

Developing another built-in is ordinary application development: implement its class, register it, use or add a direct conversion when applicable, test and build. Add or adapt a presentation component where it improves use. A compatible new implementation can reuse existing controls. The owner writes Routine bodies against the shipped callable API; there is no separate contract authoring step.

## Routine authoring and saved source

The owner writes only the raw Java statements inside the overridden `execute` method. For an owner Routine implementing the existing ChooseText family, the entire editable code can be:

~~~java
return operations()
        .require("choose.alias", ChooseText.class)
        .call(input);
~~~

The name and an existing family or standalone Java input/result types determine the signature. The application supplies the class, imports, constructor, annotation and method declaration. The preceding example becomes the following Java class internally (imports omitted here):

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

The body has the same Java language and library access as a shipped Routine in the core. It may use normal code, helpers, files, programs and Operation calls. Ordinary compiler checks and the owner's OS permissions apply. The generated source supplies common JDK and public callable API imports; fully qualified names can refer to other available classes. The owner does not write boilerplate or maintain a separate classpath, permission manifest or code schema.

Store one ordinary JSON definition per Routine ID in the user's application data: display name, declaration and verbatim body. Saving changes the file, not the loaded Java instance. A stable ID identifies the Routine for lookup and saved actions.

## Compilation, loading and edits

At core startup, generate the class in `escoria.routines` from its saved declaration and body. Use the bundled JDK's `JavaCompiler` with the core's actual application classpath (`System.getProperty("java.class.path")`) and linked Java modules. Write the compiled class to user-writable storage. Load it through a child `URLClassLoader` parented to the core's loader, construct it with the existing RuntimeBindings and register it like a shipped Routine. Java compilation establishes its inheritance and signature. Each Routine uses the same API classes as the other Operations. The compiler and loader operate on the same core environment, not a second set of supported libraries.

A saved edit becomes active on restart. A source or loading error leaves that definition saved and editable; other valid Operations still load. The optional Check source action runs the same compiler without installing the class. Display ordinary compiler messages and body-relative UTF-16 locations when available. Show whether saved code matches the loaded class. Callers use the stable ID and typed lookup rather than the generated class name.

## Invocation, observation and owner interaction

The core assigns an execution ID and binds that execution context to the task before invoking the top-level Operation. Its IPC-facing registration converts the frontend `arguments.input` value to the declared Java input contract; failed conversion does not start execution. The core resolves a top-level Operation, supplies typed input and runs its `call` method in an execution task. Nested calls from `execute` directly invoke other bound `OperationCall` references. The common final method records **every installed Operation call**, not just the top-level IPC request. This does not require bytecode instrumentation or claiming to observe ordinary Java statements.

`RuntimeBindings.observe` captures Operation identity, actual entry and exit values or thrown failure, elapsed time from `System.nanoTime()`, call ID and immediate parent-call ID. The core assigns the session/execution identities and binds a call scope to the execution task. Ordinary synchronous nested calls inherit that scope; core-managed transfers carry it explicitly. Observe an installed Operation called by owner-created code without a scope as its own root execution. Restore the previous scope on return or failure.

Use `java.util.logging` with the application-side observation records. Preserve actual Java values and types in the live call boundary. For persisted display, use ordinary JSON serialization of the actual values with their Java types, with focused representations for other values such as images. Label partial or textual views honestly. Capture representations before later mutation changes them. `reportEffect` associates only explicitly reported effects with the current call; owner-authored logging can provide more detail. No arbitrary side-effect inference is promised.

An owner-input Operation is a normal callable implementation: it requests input through the core-owned interaction facility, waits for its own answer and returns it to its Routine caller. The resident core owns pending `CompletableFuture` correlation, IPC requests/replies and detached frontend behavior. Other calls can continue during the wait. Calls do not receive automatic context from earlier executions; retaining and reading information is ordinary explicit data access.

## Stage 1 verification targets

Verify a standalone built-in, a family-conforming built-in and an interchangeable Routine; direct and nested typed calls; explicit implementation choice and missing references. Save/reopen/edit Java bodies, show compiler diagnostics without losing the saved editable source, and load an updated Routine from the packaged Java 25 image with `jdk.compiler`. Inspect actual inputs, outputs/failures, timing, parent relationships and reported effects for nested calls, including work continuing while the dashboard is closed. Verify an owner-input Operation returns an answer to its originating call while unrelated work proceeds. The application process, IPC and retained-log checks are specified in [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md). None of these checks is asserted as already executed.
