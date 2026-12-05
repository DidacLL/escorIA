# learning-structural: public type model

Package: escoria.callable.learning. Owning specification: [learning-structural](../learning-structural.md). [Notation and model index](../TYPE-MODELS.md). This view contains all 25 record, enum and concrete family declarations in the accepted Java blocks; registration IDs and standalone signatures are specified in the owning document. The exact Java component types and family bindings are recorded below each diagram. Family interfaces inherit call(I) from OperationCall with the specified type arguments and its throws Exception clause; they do not declare a separate call implementation. Generic fields retain the exact type in the table when simplified in the drawing.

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
~~~

| Type | Exact Java component types / binding |
|---|---|
| `LabeledText` | `String label; String text` |
| `ClassifyExamplesRequest` | `String text; List<LabeledText> examples` |
| `Classification` | `Optional<String> label` |
| `ClassifyExamples` | `extends OperationCall<ClassifyExamplesRequest, Classification>` |
| `FitNbRequest` | `List<LabeledText> examples` |
| `NbLabel` | `String label; long documentCount; Map<String, Long> termCounts` |
| `NbModel` | `List<NbLabel> labels` |
| `ClassifyNbRequest` | `String text; NbModel model` |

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
~~~

| Type | Exact Java component types / binding |
|---|---|
| `Observations` | `List<BigDecimal> values` |
| `Estimate` | `Optional<BigDecimal> value; long count` |
| `MeanState` | `long count; BigDecimal sum` |
| `UpdateMeanRequest` | `MeanState previous; List<BigDecimal> added` |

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
~~~

| Type | Exact Java component types / binding |
|---|---|
| `KeyedItem` | `String id; String key` |
| `MatchKeysRequest` | `List<KeyedItem> left; List<KeyedItem> right` |
| `PairEvidence` | `String leftId; String rightId; int weight` |
| `WeightedMatchRequest` | `List<String> leftIds; List<String> rightIds; List<PairEvidence> evidence` |
| `MatchedPair` | `String leftId; String rightId` |
| `Correspondences` | `List<MatchedPair> pairs; List<String> unmatchedLeft; List<String> unmatchedRight` |
| `WeightedMatch` | `Correspondences matches; long totalWeight` |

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
~~~

| Type | Exact Java component types / binding |
|---|---|
| `AllocationItem` | `String id; long demand; List<String> eligibleDestinations` |
| `AllocationDestination` | `String id; long capacity` |
| `AllocationRequest` | `List<AllocationItem> items; List<AllocationDestination> destinations; long maxNodes; long maxMillis` |
| `Placement` | `String itemId; String destinationId` |
| `AllocationStatus` | `FEASIBLE, INFEASIBLE, NODE_LIMIT, TIME_LIMIT` |
| `AllocationResult` | `AllocationStatus status; List<Placement> placements; long visitedNodes` |

The [callable catalog](../CATALOG.md) associates the actual registered IDs with these types and families. The owning specification defines behavioral contracts, settings, direct representations, initial implementation choices and verification fixtures. See the [cross-domain information model](../../INFORMATION-MODEL.md#cross-domain-semantic-associations) for the meaning of identities, source associations and retained representations.
