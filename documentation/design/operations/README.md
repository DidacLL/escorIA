# Initial Operation implementations

The [repertoire](../INITIAL-REPERTOIRE.md) selects useful contributions independently of their implementation. The [callable design](../CALLABLES.md) and [Java design](../CALLABLES-TECHNICAL.md) govern exposure and composition. Use ordinary Java types and code; there is no public type or Operation for each supporting step.

| Domain | Initial implementation notes |
|---|---|
| [Documents and differences](files-documents.md) | Structured document acquisition and line differences; ordinary file APIs remain Java. |
| [Computer and owner interaction](computer-interaction.md) | Owner replies and direct ordinary OS facilities. |
| [Semantic computation](semantic-selection.md) | Comparison, representations, relevance, choice and evidence. |
| [Text computation](text-transformation.md) | Source extraction, summarization and optional linguistic generation. |
| [Learning and structural computation](learning-structural.md) | Classification, estimates, matching and allocation. |
| [Recognition](recognition.md) | OCR and recorded speech. |

The notes select direct techniques, not an exhaustive set of mandatory registrations. Family contracts express common meanings; distinct representations or different functional contributions need not share one. Implementations use compatible resources supplied through their own simple configuration when necessary. Owner data such as examples, dictionaries, rules, mappings and preferences is ordinary supplied or retained data, not a required settings-file workflow. No general computational engine, model registry, resource manager or output-certification mechanism.

## Direct input

Use the actual Java declaration for in-process calls. The dashboard can use ordinary controls and JSON for structured direct input; the core performs focused conversion for values such as paths and images. Native Java calls do not serialize anything. Direct input is not a new domain contract, and observation of an actual value is not a requirement to make every intermediate Java type directly editable.

## Dependencies and packaging

Keep dependencies proportional to actual selected implementations. Initial compatible candidates already investigated include PDFBox 3.0.8, POI OOXML 5.5.1, java-diff-utils 4.12, JGraphT 1.5.3, Tess4J 5.16.0, Vosk 0.3.45 native resources, ONNX Runtime 1.22.0 and DJL tokenizers 0.34.0. Use the existing Jackson/JavaFX/JDK stack. These are implementation selections, not mandatory common abstractions or resource identities. Optional plain text generation can use a compatible local executable directly (llama.cpp was investigated). Do not require a particular LLM to install or run the application.

Resolve the actual Maven dependency graph, avoid redundant versions, include the required native libraries and codec dependencies of the selected implementations and applicable license notices. Use ordinary jlink/jpackage delivery with jdk.compiler and actual runtime modules. Windows native layout and launch arguments follow the real selected binaries. Keep settings, models and owner data outside the installed binaries. Verify the actual installed application; do not treat an earlier feasibility fixture as a current delivery requirement or proof.
