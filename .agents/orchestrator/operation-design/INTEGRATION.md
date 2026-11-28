# Operation design — integration scope

Use the accepted [initial repertoire](../../../documentation/design/INITIAL-REPERTOIRE.md) as the selection basis. Independent groups own the following design areas:

| Group | Contributions |
|---|---|
| Files and documents | File discovery, properties, read/write, copy/move, document text and page images, text-version edits |
| Computer and owner interaction | Application discovery/launch, open file/URI, program execution, clipboard, image/screen acquisition, process/system observations, owner answer/choice |
| Semantic selection | Comparison, text representation, retrieval, ranking, choice, criterion judgment |
| Text transformation | Extraction, summarization, reformulation |
| Learning and quantitative/structural computation | Classification from examples, estimation, matching, feasible allocation |
| Recognition | OCR and recorded-speech transcription |

Each group publishes its own concrete design in documentation/design/operations/. The orchestrator reconciles shared Java types and family semantics, source identities, retained data and representations, model/dependency reuse, availability, direct invocation representations and inspection requirements before acceptance. A group's provisional common type or dependency choice does not bind other groups without integration. Use the existing callable/application contracts; propose only necessary changes supported by a concrete incompatibility. Design for the selected repertoire, not speculative companion features.

Relevant technical evidence: [PR #19](https://github.com/DidacLL/escorIA/pull/19) (including class-token limitations, installed compilation, independent core and frontend, and measured resource constraints). [Technical context](../computational-discovery/TECHNICAL-CONTEXT.md) identifies the reference hardware and accepted stack. Use targeted shell checks only where they materially affect an implementation choice.


The [integrated Operation designs](../../../documentation/design/operations/README.md) resolve the shared contract decisions. The [Windows proof](../../worker/operation-design/windows-proof/REPORT.md) records the tested combinations and remaining limits. Engineer acceptance is pending.
