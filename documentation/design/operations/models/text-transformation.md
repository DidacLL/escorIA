# text-transformation: public type model

Package: escoria.callable.text. Owning specification: [text-transformation](../text-transformation.md). [Notation and model index](../TYPE-MODELS.md). This view contains all 14 record, enum and concrete family declarations in the accepted Java blocks; registration IDs and standalone signatures are specified in the owning document. The exact Java component types and family bindings are recorded below each diagram. Family interfaces inherit call(I) from OperationCall with the specified type arguments and its throws Exception clause; they do not declare a separate call implementation. Generic fields retain the exact type in the table when simplified in the drawing.

## Source text and evidence

~~~mermaid
classDiagram
direction TB
class TextPart {
    <<record>>
    -String sourceId
    -String text
}
class TextSpan {
    <<record>>
    -String sourceId
    -int start
    -int end
    -String text
}
class PatternExtractionRequest {
    <<record>>
    -List~TextPart~ sources
    -String regex
    -int captureGroup
    -int maxMatches
}
PatternExtractionRequest --> "0..*" TextPart : sources
class EvidenceRequest {
    <<record>>
    -List~TextPart~ sources
    -String criterion
    -int maxMatches
}
EvidenceRequest --> "0..*" TextPart : sources
class EvidenceResult {
    <<record>>
    -List~TextSpan~ spans
}
EvidenceResult --> "0..*" TextSpan : spans
class ExtractEvidence {
    <<interface>>
}
OperationCall <|-- ExtractEvidence : EvidenceRequest, EvidenceResult
ExtractEvidence ..> EvidenceRequest : input
ExtractEvidence ..> EvidenceResult : result
class OperationCall {
    <<interface>>
}
~~~

| Type | Exact Java component types / binding |
|---|---|
| `TextPart` | `String sourceId; String text` |
| `TextSpan` | `String sourceId; int start; int end; String text` |
| `PatternExtractionRequest` | `List<TextPart> sources; String regex; int captureGroup; int maxMatches` |
| `EvidenceRequest` | `List<TextPart> sources; String criterion; int maxMatches` |
| `EvidenceResult` | `List<TextSpan> spans` |
| `ExtractEvidence` | `extends OperationCall<EvidenceRequest, EvidenceResult>` |

## Summary

~~~mermaid
classDiagram
direction TB
class SummaryRequest {
    <<record>>
    -List~TextPart~ sources
    -String focus
    -String languageTag
    -int maxChars
}
SummaryRequest --> "0..*" TextPart : sources
class SummaryResult {
    <<record>>
    -String text
    -List~TextSpan~ excerpts
}
SummaryResult --> "0..*" TextSpan : excerpts
class SummarizeText {
    <<interface>>
}
OperationCall <|-- SummarizeText : SummaryRequest, SummaryResult
SummarizeText ..> SummaryRequest : input
SummarizeText ..> SummaryResult : result
class TextPart {
    <<record>>
}
class TextSpan {
    <<record>>
}
class OperationCall {
    <<interface>>
}
~~~

| Type | Exact Java component types / binding |
|---|---|
| `SummaryRequest` | `List<TextPart> sources; String focus; String languageTag; int maxChars` |
| `SummaryResult` | `String text; List<TextSpan> excerpts` |
| `SummarizeText` | `extends OperationCall<SummaryRequest, SummaryResult>` |

## Reformulation

~~~mermaid
classDiagram
direction TB
class LineForm {
    <<enumeration>>
    BULLETS
    NUMBERED
    PARAGRAPH
}
class LineFormatRequest {
    <<record>>
    -String text
    -LineForm form
}
LineFormatRequest ..> LineForm : form
class ReformulationRequest {
    <<record>>
    -String text
    -String purpose
    -String languageTag
    -int maxChars
}
class ReformulationResult {
    <<record>>
    -String text
}
class ReformulateText {
    <<interface>>
}
OperationCall <|-- ReformulateText : ReformulationRequest, ReformulationResult
ReformulateText ..> ReformulationRequest : input
ReformulateText ..> ReformulationResult : result
class OperationCall {
    <<interface>>
}
~~~

| Type | Exact Java component types / binding |
|---|---|
| `LineForm` | `BULLETS, NUMBERED, PARAGRAPH` |
| `LineFormatRequest` | `String text; LineForm form` |
| `ReformulationRequest` | `String text; String purpose; String languageTag; int maxChars` |
| `ReformulationResult` | `String text` |
| `ReformulateText` | `extends OperationCall<ReformulationRequest, ReformulationResult>` |

The [callable catalog](../CATALOG.md) associates the actual registered IDs with these types and families. The owning specification defines behavioral contracts, settings, direct representations, initial implementation choices and verification fixtures. See the [cross-domain information model](../../INFORMATION-MODEL.md#cross-domain-semantic-associations) for the meaning of identities, source associations and retained representations.
