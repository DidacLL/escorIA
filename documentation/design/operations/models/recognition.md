# recognition: public type model

Package: escoria.callable.recognition. Owning specification: [recognition](../recognition.md). [Notation and model index](../TYPE-MODELS.md). The diagrams show the public records, enums and concrete family interfaces. Contract notes express selected semantic constraints; complete declarations and contracts remain in the owning specification.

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
note for OcrWord "Boxes describe actual input raster pixels; coordinates are within the returned image dimensions."
~~~

RecognizeImageText consumes the actual BufferedImage, not a filename or image reference. A caller can retain its original source association with the resulting text; OCR word boxes do not define a general mapping from later text spans to pixels. See [image text](../recognition.md#image-text-tesseract).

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
note for SpeechWord "startSeconds and endSeconds refer to the supplied recording."
~~~

TranscribeSpeech reads the supplied recording. The text may preserve punctuation, capitalization and structure supplied by its recognizer; joining finalized utterances is specific to the Vosk implementation. The transcript can be retained as text or with its timed words; later text offsets index the supplied text, not recording time. See [recorded speech](../recognition.md#recorded-speech-vosk) and [composition](../recognition.md#composition-and-integration).

The [callable catalog](../CATALOG.md) associates the actual registered IDs with these types and families. The owning specification defines behavioral contracts, settings, direct representations, initial implementation choices and verification fixtures. See the [cross-domain information model](../../INFORMATION-MODEL.md#cross-domain-semantic-associations) for the meaning of identities, source associations and retained representations.
