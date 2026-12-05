# recognition: public type model

Package: escoria.callable.recognition. Owning specification: [recognition](../recognition.md). [Notation and model index](../TYPE-MODELS.md). This view contains all 9 record, enum and concrete family declarations in the accepted Java blocks; registration IDs and standalone signatures are specified in the owning document. The exact Java component types and family bindings are recorded below each diagram. Family interfaces inherit call(I) from OperationCall with the specified type arguments and its throws Exception clause; they do not declare a separate call implementation. Generic fields retain the exact type in the table when simplified in the drawing.

## Image text recognition

~~~mermaid
classDiagram
direction TB
class OcrLayout {
    <<enumeration>>
    AUTO
    SINGLE_BLOCK
    SPARSE_TEXT
}
class OcrInput {
    <<record>>
    -BufferedImage image
    -List~String~ languageTags
    -OcrLayout layout
}
OcrInput ..> OcrLayout : layout
class OcrWord {
    <<record>>
    -String text
    -int left
    -int top
    -int width
    -int height
    -Double confidence
}
class OcrResult {
    <<record>>
    -String text
    -int imageWidth
    -int imageHeight
    -List~OcrWord~ words
}
OcrResult --> "0..*" OcrWord : words
class RecognizeImageText {
    <<interface>>
}
OperationCall <|-- RecognizeImageText : OcrInput, OcrResult
RecognizeImageText ..> OcrInput : input
RecognizeImageText ..> OcrResult : result
class OperationCall {
    <<interface>>
}
~~~

| Type | Exact Java component types / binding |
|---|---|
| `OcrLayout` | `AUTO, SINGLE_BLOCK, SPARSE_TEXT` |
| `OcrInput` | `BufferedImage image; List<String> languageTags; OcrLayout layout` |
| `OcrWord` | `String text; int left; int top; int width; int height; Double confidence` |
| `OcrResult` | `String text; int imageWidth; int imageHeight; List<OcrWord> words` |
| `RecognizeImageText` | `extends OperationCall<OcrInput, OcrResult>` |

## Recorded speech recognition

~~~mermaid
classDiagram
direction TB
class TranscribeInput {
    <<record>>
    -Path recording
    -String languageTag
}
class SpeechWord {
    <<record>>
    -String text
    -double startSeconds
    -double endSeconds
    -Double confidence
}
class Transcript {
    <<record>>
    -String text
    -List~SpeechWord~ words
}
Transcript --> "0..*" SpeechWord : words
class TranscribeSpeech {
    <<interface>>
}
OperationCall <|-- TranscribeSpeech : TranscribeInput, Transcript
TranscribeSpeech ..> TranscribeInput : input
TranscribeSpeech ..> Transcript : result
class OperationCall {
    <<interface>>
}
~~~

| Type | Exact Java component types / binding |
|---|---|
| `TranscribeInput` | `Path recording; String languageTag` |
| `SpeechWord` | `String text; double startSeconds; double endSeconds; Double confidence` |
| `Transcript` | `String text; List<SpeechWord> words` |
| `TranscribeSpeech` | `extends OperationCall<TranscribeInput, Transcript>` |

The [callable catalog](../CATALOG.md) associates the actual registered IDs with these types and families. The owning specification defines behavioral contracts, settings, direct representations, initial implementation choices and verification fixtures. See the [cross-domain information model](../../INFORMATION-MODEL.md#cross-domain-semantic-associations) for the meaning of identities, source associations and retained representations.
