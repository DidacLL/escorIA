# semantic-selection: public type model

Package: escoria.callable.semantic. Owning specification: [semantic-selection](../semantic-selection.md). [Notation and model index](../TYPE-MODELS.md). The diagrams show the public records, enums and concrete family interfaces. Contract notes express selected semantic constraints; complete declarations and contracts remain in the owning specification.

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
class ChooseByCriterion {
    <<interface>>
}
OperationCall <|-- ChooseByCriterion : CriterionChoiceRequest, ChoiceResult
ChooseByCriterion ..> CriterionChoiceRequest : input
ChooseByCriterion ..> ChoiceResult : result
class WeightedCandidate {
    <<record>>
    -String id
    -Map attributes
}
class WeightedSelectionRequest {
    <<record>>
    -List~WeightedCandidate~ candidates
    -Map weights
}
WeightedSelectionRequest --> "0..*" WeightedCandidate : candidates
WeightedSelectionRequest ..> RankedResult : rank.weighted result
WeightedSelectionRequest ..> ChoiceResult : choose.weighted result
class OperationCall {
    <<interface>>
}
note for ChoiceResult "selectedId is absent or identifies a supplied candidate. IDs are unique within that request."
~~~

Rank returns every supplied ID ordered by score; retrieve returns at most limit original IDs. Equal rank/retrieval scores preserve input order; choice ties are not resolved by ordering. Scores identify their actual measure, not confidence. Referent selection and criterion-based choice have different input meanings and families. WeightedCandidate.attributes and WeightedSelectionRequest.weights are `Map<String, Double>`; NumericJudgmentRequest.observations is `Map<String, Double>` and its bounds are `Map<String, NumericBounds>`. Weighted ranking and choice take actual numeric attributes and signed weights; they are standalone computations with their own input contract. See [callable semantics](../semantic-selection.md#callable-values-and-semantics), [rank and retrieve](../semantic-selection.md#retrieve-and-rank) and [choose](../semantic-selection.md#choose).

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
    -List~PreparedCandidate~ collection
    -int limit
}
SparseRetrievalRequest --> SparseText : query
SparseRetrievalRequest ..> SparseText : collection type argument
SparseRetrievalRequest --> "0..*" PreparedCandidate : collection (V = SparseText)
class DenseRetrievalRequest {
    <<record>>
    -DenseText query
    -List~PreparedCandidate~ collection
    -int limit
}
DenseRetrievalRequest --> DenseText : query
DenseRetrievalRequest ..> DenseText : collection type argument
DenseRetrievalRequest --> "0..*" PreparedCandidate : collection (V = DenseText)
note for DenseRetrievalRequest "Query role QUERY; candidate role PASSAGE. Vectors have equal dimensions and compatible E5 encoding."
~~~

Sparse representations use sorted distinct terms. Dense representations use nonempty finite normalized vectors with the configured encoder's dimension, not a fixed reference dimension. Dot products require equal dimensions and caller-established compatible encoding. Prepared scoring uses supplied compatible representations, without loading the encoder. Candidate IDs still refer to the caller's original items; the limit and stable ordering retain the raw retrieval semantics. See [represent text](../semantic-selection.md#represent-text) and [prepared retrieval](../semantic-selection.md#prepared-retrieval).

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
class JudgeEvidence {
    <<interface>>
}
class OperationCall {
    <<interface>>
}
OperationCall <|-- JudgeEvidence : EvidenceClaim, EvidenceVerdict
JudgeEvidence ..> EvidenceClaim : input
JudgeEvidence ..> EvidenceVerdict : result
class NumericBounds {
    <<record>>
    -Optional~Double~ minimum
    -Optional~Double~ maximum
}
class NumericJudgmentRequest {
    <<record>>
    -Map observations
    -Map bounds
}
NumericJudgmentRequest --> "1..*" NumericBounds : bounds values
NumericJudgmentRequest ..> EvidenceVerdict : judge.bounds result
note for Judgment "A returned match indexes the supplied evidence string, including a possible zero-length regex match."
~~~

Explicit text conditions have literal/regex semantics. Numerical bounds evaluate actual observations, while JudgeEvidence evaluates supplied textual material against a claim using conventional or model-based methods. TextRange uses original UTF-16 indices; EvidenceVerdict represents the computational judgement, not certainty about truth. See [judge evidence against a criterion](../semantic-selection.md#judge-evidence-against-a-criterion).

The [callable catalog](../CATALOG.md) associates the actual registered IDs with these types and families. The owning specification defines behavioral contracts, settings, direct representations, initial implementation choices and verification fixtures. See the [cross-domain information model](../../INFORMATION-MODEL.md#cross-domain-semantic-associations) for the meaning of identities, source associations and retained representations.
