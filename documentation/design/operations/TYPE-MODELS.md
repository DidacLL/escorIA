# Public Operation domain type models

Class models derived from the accepted Java declarations in the six domain specifications. These are design models, not as-built inventories. Record components are private final Java fields with public accessors; the diagrams omit generated constructors/accessors. Associations denote field types or interface parameter/result dependencies, not storage ownership. A collection multiplicity means the type admits multiple members; its actual non-null, size, uniqueness and validity constraints remain those in the owning specification. Scalar field nullability is not inferred from a diagram. Each interface inherits the shared OperationCall contract with the input/result parameters shown; no extra method implementation is declared by the family. The relationship from a record to another value denotes a component type, not a lifecycle or containment policy. Generic collections and scalar nullability are represented by their exact Java declarations; validation and cardinality restrictions beyond the type are in the owning specification. Standalone Operations have concrete signatures and stable registrations in the owning document; no invented family or implementation class is added.

- [files-documents — 22 types](models/files-documents.md)
- [computer-interaction — 21 types](models/computer-interaction.md)
- [semantic-selection — 28 types](models/semantic-selection.md)
- [text-transformation — 14 types](models/text-transformation.md)
- [learning-structural — 25 types](models/learning-structural.md)
- [recognition — 9 types](models/recognition.md)

The six models cover 119 explicit public domain declarations. The [shared callable model](../STRUCTURAL-MODEL.md#shared-callable-api) covers the seven common declarations. The exact code remains in the owning specifications until implementation; update the views against the implemented public API as it becomes available. The [domain overview](README.md) defines composition and direct input conventions.
