# Stage 1 callable technical architecture

This document realizes [CALLABLES.md](CALLABLES.md) using Java 25 / OpenJDK HotSpot and the compiler and loading facilities selected in [TECHNOLOGY.md](TECHNOLOGY.md). It defines the Java callable API, reference selection, Routine authoring and installation, and the callable inspection boundary. The [Operation designs](operations/README.md) define the actual functional contracts. [APPLICATION-TECHNICAL.md](APPLICATION-TECHNICAL.md) owns processes, frontend communication and inspection delivery/storage; [DASHBOARD.md](DASHBOARD.md) owns presentation.

## Java callable model

An Operation accepts and returns ordinary typed Java values. A Routine specializes Operation; an optional family interface defines an interchangeable functional contract, not merely a matching signature.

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

The core supplies the bindings when constructing callable instances. The common final `call` method is the invocation and inspection boundary for installed Operations, including Routines. `execute` uses ordinary Java control flow, libraries and methods. Internal helpers need not be Operations. A built-in can receive its own dependencies in its constructor; they do not belong in the common bindings. For example, `owner.ask` uses the core's owner-interaction facility, not a special Routine primitive.

The [semantic selection design](operations/semantic-selection.md) defines `ChooseText extends OperationCall<SelectionRequest, ChoiceResult>`. A built-in chooser and a chooser Routine can implement this interface. A successful `ChoiceResult` with an empty selected ID is no resolution, not an execution failure. The criterion-based chooser has a different input meaning and is a standalone Operation. Families can use Java generics; for lookup through a class token use a concrete family interface for the applicable specialization. Generic helpers and values remain ordinary Java; no general runtime generic-type description system is needed for the initial repertoire.

## Registration, references and selection

Keep an explicit core collection of available callable instances, keyed by their unique Operation or Routine IDs. Register built-ins in ordinary application source and installed Routines after compilation and loading. A registration identifies the instance, its declared input/output classes and family (if any), and the name/description needed for discovery. A Routine's ID is independent of its generated class name. Derive family membership from the implemented callable interface; check declared types against the registered callable when adding it. Use the same registration for direct invocation and Java lookup. No runtime creation of new built-in contracts is required.

- `require("choose.alias", ChooseText.class)` returns that specific compatible implementation. A missing ID, incompatible contract or known unavailable implementation produces an informative lookup failure.
- `require("files.read-bytes", ReadBytesInput.class, byte[].class)` returns the standalone callable with those declared classes. This overload checks both classes before exposing the typed reference. A localized cast after the check is sufficient; do not infer generic arguments from an arbitrary runtime object.
- `preferred(ChooseText.class)` uses the owner's saved compatible implementation choice. With no preference, use the sole available member; if none or several are available, report unavailable or the need for selection respectively. A saved unavailable or removed choice remains visible until changed; report its failure rather than silently substitute a different implementation. The application uses the same resolution for direct family invocation. An explicit selection overrides the preference for that invocation.

The resolved reference calls the actual Java object, not IPC. A computation that fails does not trigger an implicit retry with another implementation. A Routine may deliberately choose another reference or branch on the result according to its own logic.

Direct invocation resolves the same callable, constructs its declared Java argument and calls it. Use ordinary conversion for supported input types and focused acquisition/conversion where the actual frontend input differs from the Java input (e.g. selecting an image file for OCR). Conversion failures occur before the call. Frontend input and observed Java values need not have the same representation. No common codec, round-trip guarantee or transport-specific metadata belongs to the Java API. The application and dashboard designs establish the direct input and presentation for the repertoire. New built-ins are ordinary development: implement and register a class, add any necessary direct input handling and useful presentation, test and build. A compatible new implementation can reuse existing handling.

## Routine authoring and saved source

The owner edits the raw Java body of `execute`. Choose an existing family or standalone input/output types from the shipped callable API and Java types supported for direct invocation. Family selection supplies its signature. The application supplies the class declaration, imports, constructor, annotation and method signature. For example, a Routine implementing the existing chooser family could have this entire editable body:

~~~java
return operations().require("choose.alias", ChooseText.class).call(input);
~~~

The generated class (imports omitted) is:

~~~java
public final class Routine_42
        extends Routine<SelectionRequest, ChoiceResult>
        implements ChooseText {
    public Routine_42(RuntimeBindings bindings) {
        super(bindings);
    }

    @Override
    protected ChoiceResult execute(SelectionRequest input) throws Exception {
        return operations().require("choose.alias", ChooseText.class).call(input);
    }
}
~~~

The owner can call another installed Routine through its ID and family or input/result classes, use variables, branches, loops, ordinary Java helpers and available libraries, and read/write files. Generated source supplies common Java and shipped API imports; fully qualified names are usable from the body. The owner writes code under their existing OS permissions.

Keep one ordinary saved definition per Routine in the user's application data: its ID, display name, declaration and verbatim body. An ordinary JSON file is sufficient. The declaration holds the family or standalone input and output class names, not a new type definition. Generated Java source and compiled classes are artifacts. Saving changes the definition on disk, not the loaded instance. Direct invocation of a Routine uses the existing family or declared type's input handling; it does not require the owner to author a codec, descriptor or presentation component. Java values used internally in a body are not limited to those used by direct input handling.

## Compilation, loading and edits

At core startup:

1. Generate a complete compilation unit using the saved declaration and raw body. Use the selected method signature rather than infer one from the code.
2. Use the bundled JDK's `JavaCompiler` API (`jdk.compiler`), standard file manager and `DiagnosticCollector` to compile into user-writable storage against the actual core API and available dependencies. The packaged runtime includes the compiler; no separately installed JDK is required. Compiler classpath and runtime class loading must expose the same API and dependencies.
3. Load the compiled class with a child `URLClassLoader` parented to the core's application class loader. The parent supplies the existing Operation, Routine and family classes. Construct with the core's bindings and register under the saved Routine ID. Java compilation establishes its inheritance and signature; reflection is needed for construction, not invocation.
4. A failed compilation or load leaves the saved definition editable and uninstalled; other valid Operations still load. Expose actual compiler diagnostics and source locations within the body where available.

Use core restart to apply edits initially; a fresh child-loader reload can replace this later without changing authoring. The dashboard can check the saved body with the same compiler before restart and show diagnostics without installing it. Distinguish the saved definition from the active instance (not loaded, loaded saved code, or saved changes not yet applied); no historical source versions are needed. A changed signature can invalidate callers; typed lookup reports the mismatch rather than converting it. Routine-to-Routine references use IDs and shared API classes, not generated class names.

## Invocation and inspection

A top-level call runs in the resident core. Synchronous constituent calls use the same final `call` boundary. The observer records the actual Operation, input on entry, result or failure on exit, elapsed execution time (monotonic `System.nanoTime()`) and explicitly reported effects. It returns the original Java result or propagates the original failure. Capture values at the call boundary before later mutation alters what would be inspected. Logging/representation must not change the argument or result supplied to Java code. The callable duration excludes frontend argument acquisition/conversion and presentation; a call that waits for the owner includes that wait.

A simple thread-local call scope relates nested invocations to their immediate parent and root, restored on return or failure. Concurrent roots are independent; core-managed thread transfers carry the scope when needed. Calls on owner-created threads without a scope are observed as their own roots, not assigned an inferred parent. The application owns how these observations are retained and displayed, using ordinary logging and appropriate representations of actual values. A recorded relative Path is still the actual argument even if the operation rejects it. A recorded OCR raster is the image actually passed, not a path to reread. Preserve the actual values for inspection, not just a generic textual summary; use specific representation when the value needs it. A preview is presentation of a value, not a reason to discard the value at capture. No general observation schema or mandatory per-type converter is imposed by the callable contract.

`reportEffect` associates an explicit description with the current call; ordinary logging can supply further details. Java statements or arbitrary environmental effects are not independently observed. `owner.ask` takes an `OwnerQuestion` and returns a String to its caller through the ordinary call boundary. The core interaction facility handles waiting and delivery while unrelated work continues. Retaining information across calls is explicit data access.

## Representative repertoire compositions

These use the existing [files/document](operations/files-documents.md), [recognition](operations/recognition.md), [semantic selection](operations/semantic-selection.md) and [computer/owner](operations/computer-interaction.md) signatures. Parameters are example call values, not application limits.

Standalone binary read (the Routine input is a `Path`):

~~~java
return operations().require("files.read-bytes", ReadBytesInput.class, byte[].class)
        .call(new ReadBytesInput(input, 4096));
~~~

A standalone PDF-to-text Routine can take a `RenderPdfPageInput` and return an `OcrResult`; the rendered image passes as a Java object without conversion to a frontend representation:

~~~java
var page = operations()
        .require("documents.render-pdf-page", RenderPdfPageInput.class, PageImage.class)
        .call(input);
return operations().require("recognition.ocr.tesseract", RecognizeImageText.class)
        .call(new OcrInput(page.image(), java.util.List.of("ca"), OcrLayout.AUTO, 20_000_000));
~~~

An installed chooser Routine is usable through `operations().require("routine-42", ChooseText.class).call(input)` or as the selected family preference. The caller interprets the returned candidate ID under the family contract. To obtain an owner answer where its logic requires one, the body uses:

~~~java
var answer = operations().require("owner.ask", OwnerQuestion.class, String.class)
        .call(new OwnerQuestion("Which description should I use?"));
~~~

These are composition examples, not additional shipped Routines or policies.

## Stage 1 verification

Verify real standalone and family calls from both the dashboard and Routines, a family-conforming owner Routine substituted for a built-in, explicit reference selection and mismatches, and the actual Java raster handoff. Save, reopen, edit and compile a body; show diagnostics while keeping invalid saved code editable, then restart and run the corrected definition using the packaged Java 25 compiler. Inspect actual entry/exit values, failures, elapsed time, nested calls and explicit effects, including work continuing with the dashboard closed. Confirm an owner answer returns to the originating call while unrelated work proceeds. Application delivery, native implementations and Windows packaging have their own verification in the owning specifications. These are implementation verification targets, not claims of completed production tests.
