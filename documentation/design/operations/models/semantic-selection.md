# semantic-selection: public type model

Package: escoria.callable.semantic. Owning specification: [semantic-selection](../semantic-selection.md). [Notation and model index](../TYPE-MODELS.md). This view contains all 28 record, enum and concrete family declarations in the accepted Java blocks; registration IDs and standalone signatures are specified in the owning document. The exact Java component types and family bindings are recorded below each diagram. Family interfaces inherit call(I) from OperationCall with the specified type arguments and its throws Exception clause; they do not declare a separate call implementation. Generic fields retain the exact type in the table when simplified in the drawing.

## Comparison, ranking, retrieval and referent choice

~~~mermaid
classDiagram
direction TB
class TextPair {
    <<record>>
    -String left
    -String right
}
class TextInput {
    <<record>>
    -String text
}
class TextCandidate {
    <<record>>
    -String id
    -String text
    -List~String~ aliases
}
class SelectionRequest {
    <<record>>
    -String query
    -List~TextCandidate~ candidates
}
SelectionRequest --> "0..*" TextCandidate : candidates
class RetrievalRequest {
    <<record>>
    -String query
    -List~TextCandidate~ collection
    -int limit
}
RetrievalRequest --> "0..*" TextCandidate : collection
class Score {
    <<record>>
    -String measure
    -double value
}
class ScoredId {
    <<record>>
    -String id
    -Score score
}
ScoredId --> Score : score
class RankedResult {
    <<record>>
    -List~ScoredId~ items
}
RankedResult --> "0..*" ScoredId : items
class RetrievedResult {
    <<record>>
    -List~ScoredId~ hits
}
RetrievedResult --> "0..*" ScoredId : hits
class ChoiceResult {
    <<record>>
    -Optional~String~ selectedId
}
class RankText {
    <<interface>>
}
OperationCall <|-- RankText : SelectionRequest, RankedResult
RankText ..> SelectionRequest : input
RankText ..> RankedResult : result
class RetrieveText {
    <<interface>>
}
OperationCall <|-- RetrieveText : RetrievalRequest, RetrievedResult
RetrieveText ..> RetrievalRequest : input
RetrieveText ..> RetrievedResult : result
class ChooseText {
    <<interface>>
}
OperationCall <|-- ChooseText : SelectionRequest, ChoiceResult
ChooseText ..> SelectionRequest : input
ChooseText ..> ChoiceResult : result
class CriterionChoiceRequest {
    <<record>>
    -String criterion
    -List~TextCandidate~ candidates
}
CriterionChoiceRequest --> "0..*" TextCandidate : candidates
class OperationCall {
    <<interface>>
}
~~~

| Type | Exact Java component types / binding |
|---|---|
| `TextPair` | `String left; String right` |
| `TextInput` | `String text` |
| `TextCandidate` | `String id; String text; List<String> aliases` |
| `SelectionRequest` | `String query; List<TextCandidate> candidates` |
| `RetrievalRequest` | `String query; List<TextCandidate> collection; int limit` |
| `Score` | `String measure; double value` |
| `ScoredId` | `String id; Score score` |
| `RankedResult` | `List<ScoredId> items` |
| `RetrievedResult` | `List<ScoredId> hits` |
| `ChoiceResult` | `Optional<String> selectedId` |
| `RankText` | `extends OperationCall<SelectionRequest, RankedResult>` |
| `RetrieveText` | `extends OperationCall<RetrievalRequest, RetrievedResult>` |
| `ChooseText` | `extends OperationCall<SelectionRequest, ChoiceResult>` |
| `CriterionChoiceRequest` | `String criterion; List<TextCandidate> candidates` |

## Prepared representations

~~~mermaid
classDiagram
direction TB
class SparseText {
    <<record>>
    -List~String~ terms
}
class E5Role {
    <<enumeration>>
    QUERY
    PASSAGE
}
class EncodeTextRequest {
    <<record>>
    -String text
    -E5Role role
}
EncodeTextRequest ..> E5Role : role
class DenseText {
    <<record>>
    -E5Role role
    -float[] values
}
DenseText ..> E5Role : role
class PreparedCandidate~V~ {
    <<record>>
    -String id
    -V representation
}
class SparseRetrievalRequest {
    <<record>>
    -SparseText query
    -List collection
    -int limit
}
SparseRetrievalRequest --> SparseText : query
SparseRetrievalRequest ..> SparseText : collection type argument
SparseRetrievalRequest --> "0..*" PreparedCandidate : collection (V = SparseText)
class DenseRetrievalRequest {
    <<record>>
    -DenseText query
    -List collection
    -int limit
}
DenseRetrievalRequest --> DenseText : query
DenseRetrievalRequest ..> DenseText : collection type argument
DenseRetrievalRequest --> "0..*" PreparedCandidate : collection (V = DenseText)
~~~

| Type | Exact Java component types / binding |
|---|---|
| `SparseText` | `List<String> terms` |
| `E5Role` | `QUERY, PASSAGE` |
| `EncodeTextRequest` | `String text; E5Role role` |
| `DenseText` | `E5Role role; float[] values` |
| `PreparedCandidate` | `Type parameter <V>; String id; V representation` |
| `SparseRetrievalRequest` | `SparseText query; List<PreparedCandidate<SparseText>> collection; int limit` |
| `DenseRetrievalRequest` | `DenseText query; List<PreparedCandidate<DenseText>> collection; int limit` |

## Criteria and evidence

~~~mermaid
classDiagram
direction TB
class TextCriterionMode {
    <<enumeration>>
    CONTAINS_LITERAL
    CONTAINS_REGEX
    MATCHES_REGEX
}
class TextCriterion {
    <<record>>
    -TextCriterionMode mode
    -String expression
    -boolean ignoreCase
}
TextCriterion ..> TextCriterionMode : mode
class JudgeRequest {
    <<record>>
    -String evidence
    -TextCriterion criterion
}
JudgeRequest --> TextCriterion : criterion
class TextRange {
    <<record>>
    -int startInclusive
    -int endExclusive
}
class Judgment {
    <<record>>
    -boolean satisfied
    -Optional~TextRange~ match
}
Judgment --> "0..1" TextRange : match
class EvidenceClaim {
    <<record>>
    -String evidence
    -String claim
}
class EvidenceVerdict {
    <<enumeration>>
    SUPPORTED
    CONTRADICTED
    UNDETERMINED
}
~~~

| Type | Exact Java component types / binding |
|---|---|
| `TextCriterionMode` | `CONTAINS_LITERAL, CONTAINS_REGEX, MATCHES_REGEX` |
| `TextCriterion` | `TextCriterionMode mode; String expression; boolean ignoreCase` |
| `JudgeRequest` | `String evidence; TextCriterion criterion` |
| `TextRange` | `int startInclusive; int endExclusive` |
| `Judgment` | `boolean satisfied; Optional<TextRange> match` |
| `EvidenceClaim` | `String evidence; String claim` |
| `EvidenceVerdict` | `SUPPORTED, CONTRADICTED, UNDETERMINED` |

The [callable catalog](../CATALOG.md) associates the actual registered IDs with these types and families. The owning specification defines behavioral contracts, settings, direct representations, initial implementation choices and verification fixtures. See the [cross-domain information model](../../INFORMATION-MODEL.md#cross-domain-semantic-associations) for the meaning of identities, source associations and retained representations.
