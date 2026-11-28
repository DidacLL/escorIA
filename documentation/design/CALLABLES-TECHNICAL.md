# Stage 1 callable technical architecture

This document implements [CALLABLES.md](CALLABLES.md) with **Java 25 / OpenJDK HotSpot** and the compiler/class-loading choices accepted in [TECHNOLOGY.md](TECHNOLOGY.md). It owns the Java callable contracts, Routine generation and installation, reference selection, and nested-call observation. [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md) owns IPC, processes, owner-reply delivery, and the inspection transport and storage; the [dashboard design](DASHBOARD.md) owns the JavaFX GUI, Routine authoring interface, and user-facing workflows. The examples below define an implementation direction, not existing code or an obligatory family catalogue.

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

For illustration only:

~~~java
public record TextChoiceRequest(
        java.util.List<String> candidates, String criterion) {}

public interface ChooseText
        extends OperationCall<TextChoiceRequest, java.util.Optional<String>> {}
~~~

A built-in chooser or a chooser Routine extends the appropriate `Operation<...>` / `Routine<...>` and implements `ChooseText`. A standalone Operation implements no family. A family chooses its own failure/no-answer semantics (here `Optional.empty()` can mean no selection); no universal outcome object is imposed. Generic family types such as `Compare<T>` are ordinary Java generics. Because `Class<Compare>` erases `T`, dynamic selection of a specific specialization needs a concrete non-generic typed subinterface (`getTypeParameters().length == 0`)—never a raw generic token (`Compare.class`), an unchecked cast, or a mere signature match.

## Registration, references and selection

The resident core holds a straightforward collection of available implementations with stable IDs, their declared input/output types, optional family interfaces, and an instance or constructor reference. Built-ins register explicitly; a compiled Routine registers under its stable Routine ID (`routineId`), **not** its generated class name. This is enough for discovery and lookup; it does not require classpath scanning or a separate plugin/provider framework.

The `OperationLookup` contract has two use cases:

- `require("regex-text", ChooseText.class)` returns that specific implementation only when it satisfies the named family. `preferred(ChooseText.class)` resolves the owner's saved preference/choice among compatible available implementations; if just one fits it can be used. Several eligible implementations without an applicable preference remain a selection question, not an invented "best" ranking.
- `require("saved-routine", Input.class, Result.class)` exposes a standalone Routine or Operation through its declared Java input/output types. This overload is for reifiable classes, typically Java request/result records, enums, `NoInput`, or reifiable JDK value types (`String`, `Path`, `URI`, `byte[]`, `BufferedImage`). If a signature needs runtime discrimination of parameterized types, use an appropriate concrete typed subinterface or concrete non-generic wrapper record (such as `SparseRetrievalRequest` or `DenseRetrievalRequest`).

A removed or incompatible reference fails at lookup; an implementation that becomes resource-unavailable while executing reports its failure according to its contract. Neither case silently triggers a different algorithm. Returned references expose an ordinary Java `call(input)`; their invocation does not go through IPC or a generic JSON argument format. Internal helpers and Java library calls are not automatically Operations.

### Type reflection, reifiability and `TypeDescriptor` metadata

Signature validation and discovery reflection enforce consistent rules across `OperationLookup`, Routine declarations (`routine.save`), and the core type/operation catalog (`operation.list` and `callable.types` in [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md)):

- **Raw-generic family rejection:** Any family interface with `contract.getTypeParameters().length > 0` (such as raw `Compare.class`) is rejected at `OperationLookup.require(id, contract)`, `OperationLookup.preferred(contract)`, Routine declaration validation, and registration. Only concrete non-generic subinterfaces (`getTypeParameters().length == 0`) are valid family contracts; implementing `Compare<String>` directly without implementing its named concrete subinterface does not satisfy `CompareText.class`.
- **Standalone reifiability check:** On `OperationLookup.require(id, Class<I>, Class<O>)` and standalone Routine `inputType`/`outputType` declarations, the core rejects raw generic classes (`getTypeParameters().length > 0`, such as `List.class`, `Map.class`, `Optional.class`, or `PreparedCandidate.class`), primitive classes, and unreifiable `ParameterizedType` expressions via `getGenericSuperclass()` inspection. Only concrete, reifiable types from the shared callable API are valid top-level `I` and `O` boundary types.
- **`TypeDescriptor` `ParameterizedType` preservation:** When reflecting over registered Operation signatures and public callable records to emit `TypeDescriptor` trees for `operation.list` and `callable.types`, the core inspects `RecordComponent.getGenericType()` rather than only the erased `RecordComponent.getType()`. Parameterized record components—such as `List<PreparedCandidate<DenseText>>` inside `DenseRetrievalRequest`, `List<TextSpan>`, `Map<K, V>`, or `Optional<String>`—preserve their full `ParameterizedType` arguments in `TypeDescriptor.javaType` and nested component/element/key/value descriptors rather than erasing `PreparedCandidate<DenseText>` to raw `PreparedCandidate`.

## Routine authoring, generation and persistence

A Routine's editable body is the Java body of `execute`, not a whole class. The supplied class declaration uses an internal generated class name derived from the Routine's stable ID, declared input/output Java types, optional family, and a generated constructor accepting `RuntimeBindings`. The [dashboard design](DASHBOARD.md) owns the editing UI and diagnostic navigation; the core owns source generation, persistence, compilation, and loading. For example:

~~~java
package escoria.routines.generated;

import java.util.*;
import java.nio.file.*;
import java.math.*;
import java.time.*;
import java.net.URI;
import java.awt.image.BufferedImage;
import escoria.callables.*;
import escoria.operations.*;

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

Only the statements inside `execute` are owner-authored. They may use loops, branches, variables, lambdas, local classes, local `record`s, available libraries, explicit file access, and other Operations (sibling helper methods cannot be declared inside `execute`). To call another installed Routine without depending on a generated class name, use `operations().require("other-routine", Input.class, Result.class).call(value)`. Ordinary Java helpers are called normally, without an Operation wrapper. Java imports and the surrounding generated source are supplied by the class generator; fully qualified references remain usable from the method body. No arbitrary code inspection, permission scheme or execution sandbox is added.

### Generation invariants

The core Routine source generator enforces four structural invariants per compilation:

- **Isolated generated package:** Every generated Routine class is emitted in `package escoria.routines.generated;`, strictly separate from `Operation`'s own package (built-in Operations also reside outside `Operation`'s package). Keeping generated classes out of `Operation`'s package prevents callers from invoking `protected Operation.execute(...)` directly and avoids HotSpot `VerifyError` across the child `URLClassLoader` runtime-package boundary.
- **Fixed default imports:** Every generated compilation unit includes `java.util.*`, `java.nio.file.*`, `java.math.*`, `java.time.*`, `java.net.URI`, `java.awt.image.BufferedImage`, and the shared callable API (`escoria.callables.*`) and Operation record/enum (`escoria.operations.*`) packages.
- **Verbatim body emission (`bodyIndentWidth = 0`):** Emit `execute.body` lines verbatim between the method opening brace and closing brace without prepending extra indentation (`bodyIndentWidth = 0`), so body line numbers, 1-based column numbers, and UTF-16 character offsets map directly to the saved body buffer.
- **Exact geometry tracking:** Each generation records `bodyStartLine` (1-based line in the generated `.java` source where line 1 of `execute.body` begins), `bodyEndLine` (1-based line where the last line of `execute.body` ends), and `bodyStartCharOffset` (0-based UTF-16 character offset in the generated `.java` source where `execute.body` begins).

### Persistence and activation manifest

On initial creation (`routineId == null`), `routine.save` accepts an optional `requestedSlug` (validated `[a-z0-9-]+`); the core assigns and returns the authoritative unique `routineId` (for example `routine.<slug>` or `routine.<n>`). Persist each Routine in the current user's application-data directory under `routines/<id>/` using `java.nio.file` with atomic file replacement where supported:

- **Editable saved source & declaration:**
  - `routines/<id>/definition.json`: stores stable `routineId`, human metadata `displayName` and `description`, declared `inputType`, `outputType`, nullable `familyInterface`, `savedDigest` (SHA-256 hex digest over the canonical saved declaration and body), and `updatedAt`.
  - `routines/<id>/execute.body`: verbatim UTF-8 Java body of `execute`.
- **Activation manifest & active snapshot:**
  - `routines/<id>/activation.json`: stores `activated` (`boolean`), `activeDigest` (`String`, nullable), `activeClassName` (`String`, nullable), and `activatedAt` (nullable).
  - `routines/<id>/active/`: immutable snapshot of the currently activated version containing `definition.json`, `execute.body`, and compiled `.class` artifact(s).

Generated `.java` files are compilation artifacts, not separately authored Routine definitions. Saving source (`routine.save`) updates only the editable `definition.json` and `execute.body` without mutating `activation.json`, `active/`, or the live registry.

## Compilation, loading, activation and diagnostics

The resident core, not JavaFX, compiles, loads, and activates Routine definitions:

1. Generate a complete Java compilation unit from the saved `execute.body` and `definition.json` in `escoria.routines.generated` with `bodyIndentWidth = 0` and exact geometry tracking. Use the declared method signature and optional family interface, not types inferred from arbitrary body statements.
2. Use the JDK `JavaCompiler` API (`jdk.compiler`), a `DiagnosticCollector`, and standard file manager to compile against the packaged callable API and deliberately available Java dependencies. `jlink` / `jpackage` must include `jdk.compiler` capability; an owner does not need a separately installed JDK.
3. On compiler errors during save checks (`compileCheck: true`) or activation (`routine.activate`), return the remapped `RoutineDiagnostic` list while keeping `execute.body` and `definition.json` intact and reopenable. An unsuccessful compilation or load never replaces or activates a broken definition.
4. Load the compiled `.class` artifacts through a fresh child `URLClassLoader` with the application class loader as parent. This ensures generated classes share the **same** `Operation`, `Routine`, callable records, and family interfaces. Verify the `Routine` superclass, declared `familyInterface`, signature, and `(RuntimeBindings)` constructor, and instantiate using the core's `RuntimeBindings`. Reflection is used for loading/construction, not per-call invocation.
5. **Activation (`routine.activate`), prior-active retention, deactivation, and startup:**
   - **Live activation:** `routine.activate` compiles the saved source, loads it in a fresh child `URLClassLoader`, atomically updates `routines/<id>/active/` and `routines/<id>/activation.json` (`activated = true`, `activeDigest = savedDigest`), and atomically registers or replaces the callable under `routineId`. Existing in-flight executions already holding the prior `OperationCall` instance complete cleanly on that instance; subsequent lookups and invocations resolve the newly activated instance.
   - **Retaining prior working callable on invalid activation (`INVALID_PRIOR_ACTIVE_RETAINED`):** If compilation or load validation fails during `routine.activate`, the core **retains any prior working callable** in the live registry, `routines/<id>/active/`, and `activation.json`. Callers and dependent Routines continue invoking the prior active version without silent breakage while diagnostics are surfaced for the newer saved draft.
   - **Deactivation and deletion:** `routine.deactivate` unregisters the active callable from the live registry and `operation.list`, sets `activated = false` in `activation.json`, and retains the editable `definition.json` and `execute.body` (`DRAFT_NEVER_ACTIVATED`, or `INVALID_NO_ACTIVE` if the saved draft has errors); in-flight calls finish cleanly. `routine.delete` deactivates the Routine if active (letting in-flight calls finish cleanly) and removes `routines/<id>/`.
   - **Core startup and `core.reload`:** On core startup, scan `routines/<id>/` and load **only** Routines whose `activation.json` has `activated == true` from their `routines/<id>/active/` compiled `.class` snapshot into a fresh child `URLClassLoader`—never auto-activating unactivated drafts or compiling broken saved edits on restart. Likewise, `core.reload` (with `reloadRoutines: true`) reloads only previously activated Routines (`activated == true`).

Runtime dependencies must be visible both on the compiler classpath and to the class loader. Routine-to-Routine calls use stable IDs and the shared `OperationCall`/family API rather than generated class names. A changed Java signature can invalidate callers; report normal compilation/resolution failures instead of converting types implicitly.

### Saved-vs-active status (`RoutineActivationStatus`)

The core reports one authoritative 5-state `RoutineActivationStatus` across `routine.list`, `routine.get`, `routine.save`, and `routine.activate`:

| Status | `hasActiveCallable` | `savedMatchesActive` | Meaning |
|---|---|---|---|
| `DRAFT_NEVER_ACTIVATED` | `false` | `false` | Saved source has not been activated (or was deactivated) and has no compile/load errors; absent from `operation.list`. |
| `ACTIVE_MATCHES_SAVED` | `true` | `true` | Active callable matches `savedDigest` (`activeDigest == savedDigest`); callable in `operation.list`. |
| `ACTIVE_DIFFERS_FROM_SAVED` | `true` | `false` | Prior working version remains active in `operation.list`, while newer valid saved edits differ (`savedDigest != activeDigest`) and await `routine.activate`. |
| `INVALID_NO_ACTIVE` | `false` | `false` | No active callable exists and the latest compile check or activation failed with `ERROR` diagnostics or load failure; absent from `operation.list`. |
| `INVALID_PRIOR_ACTIVE_RETAINED` | `true` | `false` | Prior working callable remains active in `operation.list`, while the latest compile check or activation attempt on saved edits failed. |

### Canonical `RoutineDiagnostic` contract and boundary classification

Every diagnostic returned by `routine.get`, `routine.save`, `routine.activate`, and `core.reload` uses the 10-field `RoutineDiagnostic` structure:

| Field | Type | Contract |
|---|---|---|
| `severity` | `String` enum | `"ERROR"`, `"WARNING"`, `"MANDATORY_WARNING"`, `"NOTE"`, or `"OTHER"` (from `javax.tools.Diagnostic.Kind`). |
| `scope` | `String` enum | `"BODY"`, `"GENERATED_WRAPPER"`, or `"LOAD_VALIDATION"`. |
| `code` | `String` (nullable) | Compiler diagnostic key (`Diagnostic.getCode()`) or load error identifier. |
| `message` | `String` | Human-readable compiler or loader message (`Diagnostic.getMessage(Locale.ENGLISH)`). |
| `bodyLine` | `Integer` (nullable) | 1-based line in `execute.body` when `scope == "BODY"`, else `null`. |
| `bodyColumn` | `Integer` (nullable) | 1-based column in `execute.body` when `scope == "BODY"`, else `null`. |
| `bodyStartOffset` | `Integer` (nullable) | 0-based UTF-16 start offset in `execute.body` when `scope == "BODY"` and valid position exists, else `null`. |
| `bodyEndOffset` | `Integer` (nullable) | 0-based UTF-16 end offset in `execute.body` when `scope == "BODY"` and valid position exists, else `null`. |
| `generatedLine` | `Integer` (nullable) | Raw 1-based line in generated `.java` (`null` if `Diagnostic.NOPOS` or `scope == "LOAD_VALIDATION"`). |
| `generatedColumn` | `Integer` (nullable) | Raw 1-based column in generated `.java` (`null` if `Diagnostic.NOPOS` or `scope == "LOAD_VALIDATION"`). |

Each `javax.tools.Diagnostic` from `DiagnosticCollector` is classified against the generation geometry:

- **Body diagnostic (`scope = "BODY"`):** When `generatedLine != Diagnostic.NOPOS` and `bodyStartLine <= generatedLine <= bodyEndLine`, compute `bodyLine = generatedLine - bodyStartLine + 1` and `bodyColumn = Math.max(1, generatedColumn - bodyIndentWidth)` (with `bodyIndentWidth = 0`, `bodyColumn = Math.max(1, generatedColumn)`). When `getStartPosition()` and `getEndPosition()` are valid (`!= Diagnostic.NOPOS`) and lie within the generated body span, remap `bodyStartOffset` and `bodyEndOffset` relative to `bodyStartCharOffset` (`Math.max(0, pos - bodyStartCharOffset)`).
- **Wrapper diagnostic (`scope = "GENERATED_WRAPPER"`):** When `generatedLine == Diagnostic.NOPOS`, `generatedLine < bodyStartLine`, or `generatedLine > bodyEndLine` (including boundary cases such as an unclosed `{` or missing `;` at the end of `execute.body` causing `javac` to report on the generated closing `}` at `bodyEndLine + 1`), set `bodyLine`, `bodyColumn`, `bodyStartOffset`, and `bodyEndOffset` to `null` and preserve raw `generatedLine` and `generatedColumn` without clamping into body lines.
- **Load validation diagnostic (`scope = "LOAD_VALIDATION"`):** Post-compile class-loading or structural verification failures (`VerifyError`, `NoClassDefFoundError`, superclass/family/constructor check failures) emit `severity = "ERROR"`, `scope = "LOAD_VALIDATION"`, and `null` for all line, column, and offset fields.

## Invocation, observation and owner interaction

The core assigns an execution ID and binds that execution context to the task before invoking the top-level Operation. Its IPC-facing registration converts the frontend `arguments.input` value to the declared Java input contract; failed conversion does not start execution. The core resolves a top-level Operation, supplies typed input and runs its `call` method in an execution task. Nested calls from `execute` directly invoke other bound `OperationCall` references. The common `final call` method records **every installed Operation call**, not just the top-level IPC request. This does not require bytecode instrumentation or claiming to observe ordinary Java statements.

`RuntimeBindings.observe` captures Operation/implementation identity, input at entry, returned value or thrown failure at exit, elapsed time from `System.nanoTime()`, call ID, and parent-call ID. The application side assigns session/execution identifiers and defines retained records and `execution.inspect`. A thread-local call scope relates synchronous nested calls; root calls have no parent (`parentCallId = null`) and nested calls identify their immediate parent. Pooled threads cleanly reset their thread-local scope after normal return, checked/runtime exceptions, or `Error`. The core supplies the execution ID to the observer, and any core-managed transfer to another thread must carry that context explicitly. Concurrent top-level work has independent call trees. Code creating its own Java threads (`new Thread(...)`) without propagated execution context does not imply an automatically inferred parent for their calls; `observe` must handle a missing thread-local execution context without throwing `NullPointerException` and record such calls as independent top-level observations (`parentCallId = null`) under the explicit `<unbound-thread>` marker (retaining `threadName`).

Use `java.util.logging` with the application-side observation records. Preserve actual Java values and reference identity (`==`) across the live in-process call boundary, while capturing entry and exit observation representations eagerly before any in-`execute` or post-return mutation alters mutable objects. For persisted and IPC inspection, represent observed inputs and outcomes using the canonical `ObservedValue` rules defined in [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md):

- Preserve JSON-native scalars and public Operation records/enums with their `javaType` as `EXACT` (`partial = false`) unless bounded by Stage 1 payload limits.
- For non-JSON or bounded Java objects—such as `BufferedImage` (`RASTER` encoded as lossless PNG bytes or downscaled `PARTIAL_IMAGE_PREVIEW`), oversized strings/byte arrays/collections (`TRUNCATED_TEXT`, `TRUNCATED_BYTES`, `BOUNDED_COLLECTION`), or arbitrary `OPAQUE` Java instances—use an explicit contract/Operation-provided representation or `TEXTUAL_SUMMARY`, setting `partial = true` (`partial == (representation != "EXACT")`) and supplying explicit `metadata` (`omittedReason` and original metrics), never fabricating a reconstructed object graph.

`reportEffect` associates only explicitly reported effects with the current call; owner-authored logging can provide more detail. No arbitrary side-effect inference is promised.

An owner-input Operation is a normal callable implementation: it requests input through the core-owned interaction facility, waits for its own answer and returns it to its Routine caller. The application worker owns pending `CompletableFuture` correlation, IPC requests/replies and detached frontend behavior. Other calls can continue during the wait. Calls do not receive automatic context from earlier executions; retaining and reading information is ordinary explicit data access.

## Stage 1 verification targets

Verify a standalone built-in, a family-conforming built-in and an interchangeable Routine; direct and nested typed calls; explicit implementation choice, raw-generic family rejection (`getTypeParameters().length > 0`), standalone reifiability enforcement, `ParameterizedType` preservation in `TypeDescriptor` reflection, and missing references. Save/reopen/edit Java bodies under `routines/<id>/`, verify 10-field `RoutineDiagnostic` remapping across `BODY`, `GENERATED_WRAPPER`, and `LOAD_VALIDATION` without losing editable source, verify retaining prior working callables on invalid activation (`INVALID_PRIOR_ACTIVE_RETAINED`), verify `routine.activate` / `routine.deactivate` / `routine.delete` and startup loading strictly from `activation.json` (`activated == true`) and `active/`, and load an updated Routine from the packaged Java 25 image with `jdk.compiler`. Inspect actual inputs, outputs/failures, timing, parent relationships, `<unbound-thread>` calls, explicit `ObservedValue` partial/textual labeling, and `reportEffect` records for nested calls, including work continuing while the dashboard is closed. Verify an owner-input Operation returns an answer to its originating call while unrelated work proceeds. The application process, IPC and retained-log checks are specified in [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md), and GUI authoring/inspection checks are specified in [dashboard design](DASHBOARD.md). None of these checks is asserted as already executed.
