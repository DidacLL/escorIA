# Input experience — source review

Scope: existing Stage 1 application as exposed to a user with basic Java and light computational knowledge. This is a source review, supplementing the Windows walkthrough in [PRODUCT-REVIEW.md](PRODUCT-REVIEW.md); the scenarios below were not all exercised interactively.

| Actual examples | Current input | Experience to investigate |
|---|---|---|
| TextSimilarity, Extract, LineDiff | short strings, longer source text, two versions | Clearly distinguish short inputs and multiline text; enter or paste text without losing structure. #147 |
| OCR, DocumentTextExtract | existing image/PDF or PDF/DOCX path | Path entry and appropriate file selection; copied-image paste and app screen capture for OCR, as requested. #145, #147 |
| SpeechRecognize | WAV/PCM path; optional model directory | Choose or enter a supported audio file, understand format and resource setup. Direct recording is a possibility to research, not established functionality. #147 |
| Rank, Cluster, NaiveBayesFit | ordered text lists and nested text/label examples | Practical entry and review of multiple values and examples; preserve ordering and labels. #146 |
| LinearTrend, DescriptiveStats, VectorSimilarity, VectorScoreMatrix | numeric sequences, aligned x/y values, vectors and matrices | Appropriate entry and validation of structured numeric data and alignment, without assuming all lists mean the same thing. #146 |
| EvidenceEvaluate and StructuredPredicateEvaluate | prose claims, optional nested predicates and typed facts | Express real alternatives and absence; preserve false, zero, empty and null as distinct where required. #149 |
| PreparedRank, PreparedClassify, BaselineDeviation | name of a saved collection, model or baseline | Help find and reuse relevant existing information and suitable previous results; availability depends on the owning functionality. #148 |

[OperationInput](https://github.com/DidacLL/escorIA/blob/stage2-dashboard/dashboard/src/main/java/escoria/dashboard/OperationInput.java) recursively displays records and collection elements, uses a checkbox for booleans, a selection for enums and single-line fields for supported scalar values. It cannot determine that a `String` is prose, a path or a retained artifact name from its Java type alone. [TypeDTO](https://github.com/DidacLL/escorIA/blob/stage2/local-protocol/src/main/java/escoria/protocol/TypeDTO.java) carries structure and descriptions, but not explicit requiredness or defaults. Any richer metadata or shared changes require a concrete need, not an assumed framework.

The Companion prototype has a separate generic input form; that Dashboard-like interface is inconsistent with its intended role and is tracked for removal in #153. The pet has specific assigned Routines; its interactions remain undesigned. Operations may also obtain information and act directly: this review does not reduce desktop capabilities #141/#142 to input selection.

[General input work #138](https://github.com/DidacLL/escorIA/issues/138) connects these findings. Explore candidate interactions with real Operations and verify the whole path, including resource requirements and actual values received; distinguish proposed ideas from confirmed usability defects.
