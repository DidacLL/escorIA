# files-documents: public type model

Package: escoria.callable.files. Owning specification: [files-documents](../files-documents.md). [Notation and model index](../TYPE-MODELS.md). This view contains all 22 record, enum and concrete family declarations in the accepted Java blocks; registration IDs and standalone signatures are specified in the owning document. The exact Java component types and family bindings are recorded below each diagram. Family interfaces inherit call(I) from OperationCall with the specified type arguments and its throws Exception clause; they do not declare a separate call implementation. Generic fields retain the exact type in the table when simplified in the drawing.

## Filesystem discovery and transfer

~~~mermaid
classDiagram
direction TB
class EntryKind {
    <<enumeration>>
    REGULAR_FILE
    DIRECTORY
    SYMBOLIC_LINK
    OTHER
}
class FileInfo {
    <<record>>
    -Path path
    -EntryKind kind
    -Long sizeBytes
    -Instant lastModified
    -Instant lastAccess
    -Instant creationTime
}
FileInfo ..> EntryKind : kind
class FileProblem {
    <<record>>
    -Path path
    -String message
}
class DiscoverFilesInput {
    <<record>>
    -Path root
    -int maxDepth
    -int maxEntries
}
class DiscoverFilesResult {
    <<record>>
    -List~FileInfo~ entries
    -List~FileProblem~ problems
    -boolean limitReached
}
DiscoverFilesResult --> "0..*" FileInfo : entries
DiscoverFilesResult --> "0..*" FileProblem : problems
class Collision {
    <<enumeration>>
    FAIL_IF_EXISTS
    REPLACE
}
class ReadTextInput {
    <<record>>
    -Path path
    -String charset
}
class WriteTextInput {
    <<record>>
    -Path path
    -String text
    -String charset
    -Collision collision
}
WriteTextInput ..> Collision : collision
class WriteBytesInput {
    <<record>>
    -Path path
    -byte[] bytes
    -Collision collision
}
WriteBytesInput ..> Collision : collision
class TransferFileInput {
    <<record>>
    -Path source
    -Path destination
    -Collision collision
}
TransferFileInput ..> Collision : collision
~~~

| Type | Exact Java component types / binding |
|---|---|
| `EntryKind` | `REGULAR_FILE, DIRECTORY, SYMBOLIC_LINK, OTHER` |
| `FileInfo` | `Path path; EntryKind kind; Long sizeBytes; Instant lastModified; Instant lastAccess; Instant creationTime` |
| `FileProblem` | `Path path; String message` |
| `DiscoverFilesInput` | `Path root; int maxDepth; int maxEntries` |
| `DiscoverFilesResult` | `List<FileInfo> entries; List<FileProblem> problems; boolean limitReached` |
| `Collision` | `FAIL_IF_EXISTS, REPLACE` |
| `ReadTextInput` | `Path path; String charset` |
| `WriteTextInput` | `Path path; String text; String charset; Collision collision` |
| `WriteBytesInput` | `Path path; byte[] bytes; Collision collision` |
| `TransferFileInput` | `Path source; Path destination; Collision collision` |

## Document acquisition

~~~mermaid
classDiagram
direction TB
class SourceRef {
    <<record>>
    -Path path
    -Integer pageNumber
}
class DocumentPart {
    <<record>>
    -SourceRef source
    -String text
}
DocumentPart --> SourceRef : source
class DocumentFormat {
    <<enumeration>>
    PLAIN_TEXT
    PDF
    DOCX
}
class DocumentTextInput {
    <<record>>
    -Path path
    -DocumentFormat format
    -String charset
}
DocumentTextInput ..> DocumentFormat : format
class DocumentTextResult {
    <<record>>
    -List~DocumentPart~ parts
}
DocumentTextResult --> "0..*" DocumentPart : parts
class RenderPdfPageInput {
    <<record>>
    -Path path
    -int pageNumber
    -int dpi
}
class PageImage {
    <<record>>
    -SourceRef source
    -int dpi
    -BufferedImage image
}
PageImage --> SourceRef : source
~~~

| Type | Exact Java component types / binding |
|---|---|
| `SourceRef` | `Path path; Integer pageNumber` |
| `DocumentPart` | `SourceRef source; String text` |
| `DocumentFormat` | `PLAIN_TEXT, PDF, DOCX` |
| `DocumentTextInput` | `Path path; DocumentFormat format; String charset` |
| `DocumentTextResult` | `List<DocumentPart> parts` |
| `RenderPdfPageInput` | `Path path; int pageNumber; int dpi` |
| `PageImage` | `SourceRef source; int dpi; BufferedImage image` |

## Line changes

~~~mermaid
classDiagram
direction TB
class TextVersions {
    <<record>>
    -List~String~ before
    -List~String~ after
}
class LineRange {
    <<record>>
    -int startInclusive
    -int endExclusive
}
class LineEdit {
    <<record>>
    -LineRange before
    -LineRange after
}
LineEdit --> LineRange : before
LineEdit --> LineRange : after
class TextEdits {
    <<record>>
    -List~LineEdit~ edits
}
TextEdits --> "0..*" LineEdit : edits
class IdentifyLineEdits {
    <<interface>>
}
OperationCall <|-- IdentifyLineEdits : TextVersions, TextEdits
IdentifyLineEdits ..> TextVersions : input
IdentifyLineEdits ..> TextEdits : result
class OperationCall {
    <<interface>>
}
~~~

| Type | Exact Java component types / binding |
|---|---|
| `TextVersions` | `List<String> before; List<String> after` |
| `LineRange` | `int startInclusive; int endExclusive` |
| `LineEdit` | `LineRange before; LineRange after` |
| `TextEdits` | `List<LineEdit> edits` |
| `IdentifyLineEdits` | `extends OperationCall<TextVersions, TextEdits>` |

The [callable catalog](../CATALOG.md) associates the actual registered IDs with these types and families. The owning specification defines behavioral contracts, settings, direct representations, initial implementation choices and verification fixtures. See the [cross-domain information model](../../INFORMATION-MODEL.md#cross-domain-semantic-associations) for the meaning of identities, source associations and retained representations.
