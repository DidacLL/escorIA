# Authoring Routines

Design-based guide for the Stage 1 dashboard and public Java API. These examples use the accepted [callable technical design](design/CALLABLES-TECHNICAL.md), [domain contracts](design/operations/README.md) and [dashboard design](design/DASHBOARD.md). They are examples an owner can author, not additional preinstalled Routines or claims that the current application has been delivered. The authoring steps and example execution are to be checked against the actual installed application as it becomes available.

## Choosing the callable contract

A Routine is an Operation whose Java execution-method body composes Operations, including other Routines. It can expose its own input/result contract or implement an existing family. The author chooses the functionality needed by its callers. Use ordinary Java values, methods, libraries, variables, conditions and loops. Internal helpers do not need to be Operations.

The [callable catalog](design/operations/CATALOG.md) identifies the initial registered IDs, Java input/result types and optional family contracts. The domain specifications give exact semantics, including what an empty result or failure means.

There are three reference-selection forms in the shared Java API:

~~~java
// Specific standalone implementation; check declared input and result classes.
operations().require("files.properties", Path.class, FileInfo.class);

// Specific implementation of an existing family.
operations().require("choose.alias", ChooseText.class);

// Use the owner's saved family preference, or sole available member.
operations().preferred(ChooseText.class);
~~~

Each returns the actual installed callable reference. Calling it uses Java arguments directly. A missing, incompatible or unavailable implementation causes a lookup failure. The core applies the same selection semantics when invoking through the dashboard. With no saved family preference, the sole available member is selected; if none or several are available, the core reports unavailable or selection needed respectively. A saved unavailable choice remains visible. A Routine can deliberately implement its own choice of implementation or error handling; a failed call does not trigger an implicit retry.

## Create, save and apply

In the dashboard's Routines page, choose a family or declare input and output classes, enter a display name and edit the Java body of execute. The surrounding class declaration, imports, constructor, annotation and method signature are supplied by the application. The editor exposes callable references and the generated wrapper. Save the definition, reopen it to edit, and apply through the deliberate core restart specified for Stage 1. Restart ends current executions and pending interactions without resuming them; saved definitions, settings, retained information and existing inspection records remain.

The startup compiler uses the installed API and available classpath. Successful definitions become callable under their stable IDs. Invalid definitions remain editable and startup diagnostics show source positions relative to the body where available. Other valid definitions still load. The saved source can differ from the currently installed class until restart.

See [Routine authoring](design/CALLABLES-TECHNICAL.md#routine-authoring-and-saved-source) and [dashboard Routine editor](design/DASHBOARD.md#43-routine-authoring-raw-text-java-method-body-editing).

## Complete example bodies

The following declarations are selected in the editor. Only the body in each code block is entered as editable source. The generated wrapper supplies the declared input parameter named input; common imports and the public API are available as specified by the callable design. Fully qualified class names are also usable in the body.

### Inspect a file

Standalone declaration: Path → FileInfo.

~~~java
return operations()
        .require("files.properties", Path.class, FileInfo.class)
        .call(input);
~~~

A direct invocation supplies an absolute path string, for example:

~~~json
"C:/Notes/index.txt"
~~~

The core constructs the actual Path. The Operation observes real filesystem attributes and returns FileInfo; an inaccessible or missing path fails rather than returning synthetic properties. Inspect the nested input and outcome in the dashboard. The source contract is [files and documents](design/operations/files-documents.md#file-discovery-and-properties).

### Provide a compatible chooser

Family declaration: ChooseText (SelectionRequest → ChoiceResult).

~~~java
return operations()
        .require("choose.alias", ChooseText.class)
        .call(input);
~~~

The example uses a specific built-in, not preferred(ChooseText.class), because the Routine itself could become the selected family preference. A direct input can be:

~~~json
{
  "query": "firefox",
  "candidates": [
    {"id": "browser-1", "text": "Mozilla Firefox", "aliases": ["Firefox"]},
    {"id": "editor-1", "text": "Notes", "aliases": []}
  ]
}
~~~

Under the alias contract, the unique match returns {"selectedId":"browser-1"}. The caller retains the original association between candidate ID and the object it describes. An ambiguous or missing match returns no selection; it is not an execution failure. The installed Routine can be invoked as a concrete ID or selected as a compatible ChooseText implementation. The family semantics belong to [semantic selection](design/operations/semantic-selection.md#choose).

### Prepare and reuse numerical information

Standalone declaration: UpdateMeanRequest → MeanState.

~~~java
return operations()
        .require("estimate.mean.update", UpdateMeanRequest.class, MeanState.class)
        .call(input);
~~~

Example direct input:

~~~json
{"previous":{"count":3,"sum":"30"},"added":["20"]}
~~~

The result is a MeanState with count 4 and exact sum 50. To reuse it after the first invocation, deliberately retain it in an ordinary file or other suitable representation. This body returns the value; it does not save it automatically.

A separate standalone Routine can accept MeanState and return Estimate:

~~~java
return operations()
        .require("estimate.mean.prepared", MeanState.class, Estimate.class)
        .call(input);
~~~

For the retained state above, the result has count 4 and value 12.5. The consuming functionality may construct the argument from its explicitly retained file; direct input can also supply the same state as JSON. The log is inspection information, not an implicit data store supplying the later argument. Keep the sum exact and use the domain's decimal conventions. This is the [advance-preparation verification case](design/READINESS.md#integrated-use-and-extension-verification) and [numerical contract](design/operations/learning-structural.md#3-estimate-quantity-including-prepared-mean).

### Render a PDF page and recognize its text

Standalone declaration: RenderPdfPageInput → OcrResult.

~~~java
var page = operations()
        .require("documents.render-pdf-page", RenderPdfPageInput.class, PageImage.class)
        .call(input);
return operations()
        .require("recognition.ocr.tesseract", RecognizeImageText.class)
        .call(new OcrInput(page.image(), java.util.List.of("ca"), OcrLayout.AUTO));
~~~

Example direct input:

~~~json
{"path":"C:/Notes/scanned.pdf","pageNumber":1,"dpi":200}
~~~

The example chooses the supplied page, requests Catalan printed-text recognition and returns its recognition result. Tesseract and the Catalan traineddata must be available. The raster passed between constituent Java calls is the actual BufferedImage. Its word boxes use the actual image coordinates. If later functionality needs the original page identity together with recognition, the caller retains PageImage.source and the relevant result; returning OcrResult alone does not automatically retain that association.

The original file is not modified. Native document text extraction is a separate contribution; the example intentionally starts from rendering rather than assuming every PDF requires OCR. See [PDF rendering](design/operations/files-documents.md#document-page-images) and [recognition composition](design/operations/recognition.md#composition-and-integration).

## Interaction, inspection and effects

When a Routine needs an answer, its body calls the corresponding Operation, for example the following standalone OwnerQuestion → String body:

~~~java
return operations()
        .require("owner.ask", OwnerQuestion.class, String.class)
        .call(input);
~~~

The owner.ask call waits for the actual string answer, including an empty reply. A Routine that needs a choice among supplied alternatives can call owner.choose and interpret its optional zero-based index according to that contract. A choice result is not a launch identity unless the caller maps it to the original object. There is no implicit retention or repeated prompting. Other work can proceed and the question survives dashboard detachment while the core remains running. See [owner answer and choice](design/operations/computer-interaction.md#owner-answer-and-choice).

Each installed Operation call passes through the common observed final call boundary. Ordinary Java statements are not separately observed. reportEffect associates a description with the current call when the body has an effect to report; it does not infer arbitrary changes or certify external application success. Deliberate logging can expose additional values. The author decides what data to retain and how later functionality will use it. A handled nested exception need not fail the enclosing Routine.

## Extending the distributed software

Built-ins and new callable contracts are added by ordinary Java development rather than by adding a new workflow definition or runtime type-description system. The [shared API](design/CALLABLES-TECHNICAL.md#java-callable-model) defines the Operation<I,O> superclass and OperationLookup. Implement the necessary execute method; the inherited final call supplies the observation boundary. A compatible new implementation realizes the existing family interface; a standalone contract uses its actual declared input/result classes. Constructor dependencies serve the particular implementation rather than expanding RuntimeBindings.

Register the actual instance with its stable ID, declared input/output classes and family where applicable. Use the public domain package for callable-facing types, and keep platform/computational details with the implementation. A compatible new member can reuse existing direct argument handling and presentation. A new input or result may need focused acquisition or a useful viewer; this does not require making the Java API depend on JSON or the frontend. Verify direct and nested calls, actual values and outcomes, family selection where relevant, and any actual effects. See [practical extension verification](design/READINESS.md#integrated-use-and-extension-verification) and the [selected module structure](design/STRUCTURAL-MODEL.md#module-and-package-structure).

Build commands, installed classpath details and extension instructions tied to source paths will follow the actual Maven outputs. The historical witness is not production source or a substitute for checking these examples in the delivered dashboard.
