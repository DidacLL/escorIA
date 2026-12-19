# escorIA — UX debt

Record deferred improvements to the owner's experience, including writing Routines in Java. These are refinements to revisit, not new requirements for the current skeleton.

## Model configuration and downloads

- **Model configuration and download UI in Dashboard.** Owners currently configure or swap local models (ONNX weights, GGUF files, Tesseract `traineddata`, Vosk models) by editing configuration files under `ApplicationPaths.CONFIGURATION` or placing files in escorIA directories. A dedicated Dashboard Configuration section to browse installed models, download/install models into escorIA folders, switch active models, and see which Operations become available as a result is deferred for design discussion.

## Routine authoring

- **Input/output record helper in the Routine form.** Keeping Operation contracts as concrete `Class<?>` (simple types, arrays or plain `record`s) eliminates type and serialization complexity across the Core. Later, adding a small input/output `record` generator to the Dashboard's Routine form can make defining multi-field Routine contracts even simpler without adding any machinery to the Core.
- **Authoring shortcuts.** Routine composition works directly with `core.run(...)` and `run.await()`. Optional static helper methods in the Developer Toolkit can be added later if desired, once real Routines are being written.

## Run inspection

- **Computational value presentation.** Run inspection now separates metadata and computational values using expandable JSON trees. Deferred refinements include richer type-specific rendering, convenient copying, long text presentation and preserving expansion state within changing structured values.
