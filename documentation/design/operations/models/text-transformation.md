# text-transformation: public type model

Package: escoria.callable.text. Owning specification: [text-transformation](../text-transformation.md). [Notation and model index](../TYPE-MODELS.md). The diagrams show the public records, enums and concrete family interfaces. Contract notes express selected semantic constraints; complete declarations and contracts remain in the owning specification.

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
class LiteralExtractionRequest {
    <<record>>
    -List~TextPart~ sources
    -String expression
    -int maxMatches
}
LiteralExtractionRequest --> "0..*" TextPart : sources
class DictionaryExtractionRequest {
    <<record>>
    -List~TextPart~ sources
    -String key
    -int maxMatches
}
DictionaryExtractionRequest --> "0..*" TextPart : sources
class FieldExtractionRequest {
    <<record>>
    -List~TextPart~ sources
    -String field
    -int maxMatches
}
FieldExtractionRequest --> "0..*" TextPart : sources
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
note for TextSpan "sourceId resolves to one supplied TextPart; text equals its exact substring(start,end)."
~~~

Only EvidenceRequest denotes a request for the information described by a criterion; QA and verified quotation implement ExtractEvidence. Pattern, literal, dictionary-key and labelled-field requests are standalone contracts with the same useful source-span result. Source IDs are unique within the request. Offsets are zero-based, half-open UTF-16 indices within the supplied String; spans are nonempty, within bounds and do not split surrogate pairs. Offsets refer to the exact supplied text. A caller can retain that text with its source association; a later reading of the same file need not contain the same text. See [text and source association](../text-transformation.md#1-text-and-source-association) and [extract source evidence](../text-transformation.md#2-extract-source-evidence).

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
note for SummaryResult "Excerpts, where present, identify exact spans of supplied text."
~~~

Summary text obeys the particular summary contract and maxChars. Generated prose is not itself an exact source span. See [summarize](../text-transformation.md#3-summarize).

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
class DictionaryRewriteRequest {
    <<record>>
    -String text
    -Map replacements
}
class TemplateRequest {
    <<record>>
    -String template
    -Map values
}
DictionaryRewriteRequest ..> ReformulationResult : result
TemplateRequest ..> ReformulationResult : result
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
note for ReformulationResult "Reformulated text is a new text value, not source evidence offsets."
~~~

DictionaryRewriteRequest.replacements and TemplateRequest.values are `Map<String, String>`. Line formatting, dictionary substitution, template filling and flexible same-language reformulation have different input meanings. Only the two flexible methods implement ReformulateText; the other transformations remain standalone and share the useful text result. See [reformulate](../text-transformation.md#4-reformulate).

The [callable catalog](../CATALOG.md) associates the actual registered IDs with these types and families. The owning specification defines behavioral contracts, settings, direct representations, initial implementation choices and verification fixtures. See the [cross-domain information model](../../INFORMATION-MODEL.md#cross-domain-semantic-associations) for the meaning of identities, source associations and retained representations.
