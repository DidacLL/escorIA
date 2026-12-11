# Stage 1 callable catalog

Design reference for the accepted initial repertoire and public API, not an installed availability list. Stable IDs, Java input/result types, family membership and initial implementation technique come from the six owning domain specifications. A dash in the family column denotes a standalone Operation; matching signatures do not create a family. Runtime availability depends on installed implementation, OS and configured resources. Direct input representations and result semantics are specified in the owning documents, not inferred from the Java class name.

The prompt-centric selections and discarded C/D/J/K/#106 implementations do not govern this repertoire. This reference includes the concrete methods and contracts in the recovered owning designs, pending completion and acceptance of the project recovery. Configured resources are not Operation identities. A design registration is not a claim of implementation or runtime availability.

## Files and documents

[Owning specification](files-documents.md) · [Public class model](models/files-documents.md)

| Registered ID | Java input | Java result | Family | Contribution |
|---|---|---|---|---|
| `files.discover` | `DiscoverFilesInput` | `DiscoverFilesResult` | — | NIO traversal |
| `files.properties` | `Path` | `FileInfo` | — | NIO attributes |
| `files.read-text` | `ReadTextInput` | `String` | — | NIO and explicit charset |
| `files.read-bytes` | `Path` | `byte[]` | — | NIO |
| `files.write-text` | `WriteTextInput` | `Path` | — | NIO and explicit charset |
| `files.write-bytes` | `WriteBytesInput` | `Path` | — | NIO |
| `files.copy` | `TransferFileInput` | `Path` | — | NIO |
| `files.move` | `TransferFileInput` | `Path` | — | NIO |
| `documents.text` | `DocumentTextInput` | `DocumentTextResult` | — | JDK/PDFBox/POI |
| `documents.render-pdf-page` | `RenderPdfPageInput` | `PageImage` | — | PDFBox |
| `text.line-edits.myers` | `TextVersions` | `TextEdits` | `IdentifyLineEdits` | Myers |

## Computer and owner interaction

[Owning specification](computer-interaction.md) · [Public class model](models/computer-interaction.md)

| Registered ID | Java input | Java result | Family | Contribution |
|---|---|---|---|---|
| `computer.apps.discover` | `NoInput` | `ApplicationCatalog` | — | Windows Shell and configured executables |
| `computer.apps.launch` | `ApplicationRef` | `LaunchReceipt` | — | Shell dispatch / ProcessBuilder |
| `computer.file.open` | `Path` | `DispatchReceipt` | — | AWT Desktop |
| `computer.uri.open` | `URI` | `DispatchReceipt` | — | AWT Desktop |
| `computer.program.run` | `ProgramRequest` | `ProgramResult` | — | ProcessBuilder |
| `computer.clipboard.read` | `NoInput` | `ClipboardText` | — | AWT |
| `computer.clipboard.write` | `String` | `ClipboardWriteReceipt` | — | AWT |
| `computer.image.read` | `Path` | `BufferedImage` | — | ImageIO |
| `computer.screen.capture` | `ScreenRegion` | `BufferedImage` | — | AWT Robot |
| `computer.processes.list` | `NoInput` | `ProcessSnapshot` | — | ProcessHandle |
| `computer.system.observe` | `SystemRequest` | `SystemObservation` | — | JDK management/NIO/AWT |
| `owner.ask` | `OwnerQuestion` | `String` | — | Private core delivery bridge |
| `owner.choose` | `OwnerChoiceRequest` | `OwnerChoice` | — | Routine composing owner.ask |

## Semantic selection

[Owning specification](semantic-selection.md) · [Public class model](models/semantic-selection.md)

| Registered ID | Java input | Java result | Family | Contribution |
|---|---|---|---|---|
| `compare.exact` | `TextPair` | `Score` | — | String.equals |
| `compare.edit` | `TextPair` | `Score` | — | Normalized codepoint Levenshtein |
| `compare.tokens` | `TextPair` | `Score` | — | Token-set Jaccard |
| `compare.e5` | `TextPair` | `Score` | — | Optional E5 QUERY/QUERY |
| `represent.lexical` | `TextInput` | `SparseText` | — | Sorted unique tokens |
| `represent.e5` | `EncodeTextRequest` | `DenseText` | — | Optional E5 encoder |
| `retrieve.lexical` | `RetrievalRequest` | `RetrievedResult` | `RetrieveText` | Lexical relevance |
| `retrieve.e5` | `RetrievalRequest` | `RetrievedResult` | `RetrieveText` | Optional E5 |
| `rank.lexical` | `SelectionRequest` | `RankedResult` | `RankText` | Lexical relevance |
| `rank.e5` | `SelectionRequest` | `RankedResult` | `RankText` | Optional E5 |
| `retrieve.prepared.lexical` | `SparseRetrievalRequest` | `RetrievedResult` | — | Prepared lexical scoring |
| `retrieve.prepared.e5` | `DenseRetrievalRequest` | `RetrievedResult` | — | Prepared vector scoring without loaded encoder |
| `choose.alias` | `SelectionRequest` | `ChoiceResult` | `ChooseText` | Exact normalized names/aliases |
| `choose.ranked.lexical` | `SelectionRequest` | `ChoiceResult` | `ChooseText` | Alias and lexical rank/policy |
| `choose.ranked.e5` | `SelectionRequest` | `ChoiceResult` | `ChooseText` | Optional E5 and explicit policy |
| `judge.text-condition` | `JudgeRequest` | `Judgment` | — | Explicit literal/regex |
| `rank.weighted` | `WeightedSelectionRequest` | `RankedResult` | — | Weighted numerical attributes |
| `choose.weighted` | `WeightedSelectionRequest` | `ChoiceResult` | — | Unique highest weighted score |
| `choose.criterion.rules` | `CriterionChoiceRequest` | `ChoiceResult` | `ChooseByCriterion` | Retained eligibility and preference rules |
| `choose.criterion.logits` | `CriterionChoiceRequest` | `ChoiceResult` | `ChooseByCriterion` | Single-pass causal label discrimination |
| `choose.criterion.constrained` | `CriterionChoiceRequest` | `ChoiceResult` | `ChooseByCriterion` | Constrained decoding with compatible model |
| `judge.bounds` | `NumericJudgmentRequest` | `EvidenceVerdict` | — | Explicit inclusive numerical bounds |
| `judge.evidence.rules` | `EvidenceClaim` | `EvidenceVerdict` | `JudgeEvidence` | Retained support/contradiction predicates |
| `judge.evidence.nli` | `EvidenceClaim` | `EvidenceVerdict` | `JudgeEvidence` | Premise/hypothesis classifier |
| `judge.evidence.constrained` | `EvidenceClaim` | `EvidenceVerdict` | `JudgeEvidence` | Constrained textual verdict |

## Text transformation

[Owning specification](text-transformation.md) · [Public class model](models/text-transformation.md)

| Registered ID | Java input | Java result | Family | Contribution |
|---|---|---|---|---|
| `text.extract.regex` | `PatternExtractionRequest` | `EvidenceResult` | — | JDK regex |
| `text.extract.literal` | `LiteralExtractionRequest` | `EvidenceResult` | — | Literal expression occurrences |
| `text.summarize.extractive` | `SummaryRequest` | `SummaryResult` | `SummarizeText` | Sentence/word segmentation and lexical ranking |
| `text.reformulate.lines` | `LineFormatRequest` | `ReformulationResult` | — | Deterministic formatting |
| `text.extract.dictionary` | `DictionaryExtractionRequest` | `EvidenceResult` | — | Occurrences of retained vocabulary for a key |
| `text.extract.fields` | `FieldExtractionRequest` | `EvidenceResult` | — | Labelled field value parsing |
| `text.extract.qa` | `EvidenceRequest` | `EvidenceResult` | `ExtractEvidence` | Extractive QA spans |
| `text.extract.quote` | `EvidenceRequest` | `EvidenceResult` | `ExtractEvidence` | Model-proposed verbatim quotation with source matching |
| `text.summarize.e5` | `SummaryRequest` | `SummaryResult` | `SummarizeText` | Semantic focus ranking and extractive selection |
| `text.summarize.abstractive` | `SummaryRequest` | `SummaryResult` | `SummarizeText` | Abstractive summary |
| `text.reformulate.dictionary` | `DictionaryRewriteRequest` | `ReformulationResult` | — | Literal substitutions |
| `text.reformulate.template` | `TemplateRequest` | `ReformulationResult` | — | Named template placeholders |
| `text.reformulate.generate` | `ReformulationRequest` | `ReformulationResult` | `ReformulateText` | Direct linguistic transformation |
| `text.reformulate.edits` | `ReformulationRequest` | `ReformulationResult` | `ReformulateText` | Localized proposed edits and ordinary source composition |

## Learning and structural computation

[Owning specification](learning-structural.md) · [Public class model](models/learning-structural.md)

| Registered ID | Java input | Java result | Family | Contribution |
|---|---|---|---|---|
| `classify.examples.nearest` | `ClassifyExamplesRequest` | `Classification` | `ClassifyExamples` | Nearest lexical examples |
| `classify.examples.nb` | `ClassifyExamplesRequest` | `Classification` | `ClassifyExamples` | Fit multinomial NB and classify |
| `classify.nb.fit` | `FitNbRequest` | `NbModel` | — | Produce reusable counts |
| `classify.nb.fitted` | `ClassifyNbRequest` | `Classification` | — | Use supplied fitted counts |
| `estimate.mean` | `Observations` | `Estimate` | — | Exact sum/count |
| `estimate.median` | `Observations` | `Estimate` | — | Sorted central value(s) |
| `estimate.mean.update` | `UpdateMeanRequest` | `MeanState` | — | Update sufficient statistics |
| `estimate.mean.prepared` | `MeanState` | `Estimate` | — | Use supplied state |
| `match.keys` | `MatchKeysRequest` | `Correspondences` | — | Unique exact keys |
| `match.weighted` | `WeightedMatchRequest` | `WeightedMatch` | — | Maximum total weight matching |
| `allocate.feasible.search` | `AllocationRequest` | `AllocationResult` | — | Feasible search with budgets |

## Recognition

[Owning specification](recognition.md) · [Public class model](models/recognition.md)

| Registered ID | Java input | Java result | Family | Contribution |
|---|---|---|---|---|
| `recognition.ocr.tesseract` | `OcrInput` | `OcrResult` | `RecognizeImageText` | Tesseract/Tess4J CPU |
| `recognition.speech.vosk` | `TranscribeInput` | `Transcript` | `TranscribeSpeech` | Vosk CPU |

The catalog indexes the initial design IDs at this revision; it does not prescribe a final number of Operations. Use `operation.list` to discover registered Operations and their availability. See [composition and representation conventions](README.md), [shared API](../CALLABLES-TECHNICAL.md) and [type models](TYPE-MODELS.md).
