# files-documents: public type model

Package: escoria.callable.files. Owning specification: [files-documents](../files-documents.md). [Notation and model index](../TYPE-MODELS.md). The diagrams show the public records, enums and concrete family interfaces. Contract notes express selected semantic constraints; complete declarations and contracts remain in the owning specification.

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
note for FileInfo "An absolute Path identifies a location, not immutable content. sizeBytes is null for non-regular entries."
~~~

The discovery contract reports actual entries, descendant problems and whether its entry limit was reached. The write and transfer contracts specify the exact destination and collision policy; inspect actual effects and failures. See [file discovery and properties](../files-documents.md#file-discovery-and-properties) and [ordinary reads, writes and transfers](../files-documents.md#ordinary-reads-writes-and-transfers).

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
note for SourceRef "pageNumber is one-based for PDF pages, null for unpaginated sources."
~~~

Document text contains one part for each PDF page, including empty pages; rendering returns the actual raster for the selected page and DPI. A source location is not a content version. Retain the exact text with its source association when later offsets matter. See [document text](../files-documents.md#document-text) and [page images](../files-documents.md#document-page-images).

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
note for LineEdit "Ranges index the original before and after lists. At least one range is nonempty."
~~~

The ordered, non-overlapping half-open ranges describe a minimal insertion/deletion edit distance. Unchanged gaps must contain identical lines; applying the indicated after slices and unchanged before slices reconstructs after exactly. Multiple minimal alignments may be valid. See [text version edits](../files-documents.md#text-version-edits).

The [callable catalog](../CATALOG.md) associates the actual registered IDs with these types and families. The owning specification defines behavioral contracts, settings, direct representations, initial implementation choices and verification fixtures. See the [cross-domain information model](../../INFORMATION-MODEL.md#cross-domain-semantic-associations) for the meaning of identities, source associations and retained representations.
