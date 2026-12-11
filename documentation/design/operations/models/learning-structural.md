# learning-structural: public type model

Package: escoria.callable.learning. Owning specification: [learning-structural](../learning-structural.md). [Notation and model index](../TYPE-MODELS.md). The diagrams show the public records, enums and concrete family interfaces. Contract notes express selected semantic constraints; complete declarations and contracts remain in the owning specification.

## Classification and fitted model

~~~mermaid
classDiagram
direction TB
class LabeledText {
    <<record>>
    -String label
    -String text
}
class ClassifyExamplesRequest {
    <<record>>
    -String text
    -List~LabeledText~ examples
}
ClassifyExamplesRequest --> "0..*" LabeledText : examples
class Classification {
    <<record>>
    -Optional~String~ label
}
class ClassifyExamples {
    <<interface>>
}
OperationCall <|-- ClassifyExamples : ClassifyExamplesRequest, Classification
ClassifyExamples ..> ClassifyExamplesRequest : input
ClassifyExamples ..> Classification : result
class FitNbRequest {
    <<record>>
    -List~LabeledText~ examples
}
FitNbRequest --> "0..*" LabeledText : examples
class NbLabel {
    <<record>>
    -String label
    -long documentCount
    -Map termCounts
}
class NbModel {
    <<record>>
    -List~NbLabel~ labels
}
NbModel --> "0..*" NbLabel : labels
class ClassifyNbRequest {
    <<record>>
    -String text
    -NbModel model
}
ClassifyNbRequest --> NbModel : model
class OperationCall {
    <<interface>>
}
note for Classification "label is absent or a label supplied by the examples or fitted model."
~~~

A fitted NbModel holds per-label document and token occurrence counts. NbLabel.termCounts is a `Map<String, Long>` from canonical lexical terms to positive integral occurrence counts. Unique nonblank labels, positive document counts and positive term counts are required; an empty model is valid. ClassifyExamples does not require lexical overlap; the selected lexical methods do. Raw classification and fitted classification use different input contracts; repeated examples can contribute counts without establishing certainty. The retained model does not reconstruct the original documents. See [classification](../learning-structural.md#2-classification-from-examples).

## Numerical estimation

~~~mermaid
classDiagram
direction TB
class Observations {
    <<record>>
    -List~BigDecimal~ values
}
class Estimate {
    <<record>>
    -Optional~BigDecimal~ value
    -long count
}
class MeanState {
    <<record>>
    -long count
    -BigDecimal sum
}
class UpdateMeanRequest {
    <<record>>
    -MeanState previous
    -List~BigDecimal~ added
}
UpdateMeanRequest --> MeanState : previous
note for MeanState "count >= 0; count = 0 requires numerical sum = 0."
~~~

An update adds the batch's count and exact decimal sum; a prepared estimate divides the supplied sum by count using DECIMAL128 when count is positive. No observations yields an absent estimate. Median is a different statistic and cannot generally be recovered from MeanState. See [estimate quantity](../learning-structural.md#3-estimate-quantity-including-prepared-mean).

## Correspondence

~~~mermaid
classDiagram
direction TB
class KeyedItem {
    <<record>>
    -String id
    -String key
}
class MatchKeysRequest {
    <<record>>
    -List~KeyedItem~ left
    -List~KeyedItem~ right
}
MatchKeysRequest --> "0..*" KeyedItem : left
MatchKeysRequest --> "0..*" KeyedItem : right
class PairEvidence {
    <<record>>
    -String leftId
    -String rightId
    -int weight
}
class WeightedMatchRequest {
    <<record>>
    -List~String~ leftIds
    -List~String~ rightIds
    -List~PairEvidence~ evidence
}
WeightedMatchRequest --> "0..*" PairEvidence : evidence
class MatchedPair {
    <<record>>
    -String leftId
    -String rightId
}
class Correspondences {
    <<record>>
    -List~MatchedPair~ pairs
    -List~String~ unmatchedLeft
    -List~String~ unmatchedRight
}
Correspondences --> "0..*" MatchedPair : pairs
class WeightedMatch {
    <<record>>
    -Correspondences matches
    -long totalWeight
}
WeightedMatch --> Correspondences : matches
note for MatchedPair "Each endpoint identifies one supplied item in its own side; no endpoint appears twice."
~~~

Exact keys pair only keys occurring once on each side. Weighted matching selects supplied positive-weight eligible edges maximizing total weight, not cardinality or individual highest score. Unmatched lists preserve the original remaining IDs; equal optima may differ. See [match corresponding items](../learning-structural.md#4-match-corresponding-items).

## Feasible allocation

~~~mermaid
classDiagram
direction TB
class AllocationItem {
    <<record>>
    -String id
    -long demand
    -List~String~ eligibleDestinations
}
class AllocationDestination {
    <<record>>
    -String id
    -long capacity
}
class AllocationRequest {
    <<record>>
    -List~AllocationItem~ items
    -List~AllocationDestination~ destinations
    -long maxNodes
    -long maxMillis
}
AllocationRequest --> "0..*" AllocationItem : items
AllocationRequest --> "0..*" AllocationDestination : destinations
class Placement {
    <<record>>
    -String itemId
    -String destinationId
}
class AllocationStatus {
    <<enumeration>>
    FEASIBLE
    INFEASIBLE
    NODE_LIMIT
    TIME_LIMIT
}
class AllocationResult {
    <<record>>
    -AllocationStatus status
    -List~Placement~ placements
    -long visitedNodes
}
AllocationResult ..> AllocationStatus : status
AllocationResult --> "0..*" Placement : placements
note for AllocationResult "FEASIBLE: every item occurs exactly once at an eligible destination within capacity. Other statuses: no placements."
~~~

Demand and capacity use exact integers in one caller-defined unit. The sum of demands assigned to each destination cannot exceed its original capacity. Infeasibility follows from exhausted search; node/time limits establish neither infeasibility nor a partial witness. The Operation applies no file or other external effects. See [construct a feasible allocation](../learning-structural.md#5-construct-a-feasible-allocation).

The [callable catalog](../CATALOG.md) associates the actual registered IDs with these types and families. The owning specification defines behavioral contracts, settings, direct representations, initial implementation choices and verification fixtures. See the [cross-domain information model](../../INFORMATION-MODEL.md#cross-domain-semantic-associations) for the meaning of identities, source associations and retained representations.
