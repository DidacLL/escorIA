# Stage 1 Operation feasibility on Windows

The proof JVM used Temurin 25.0.5.1 on Windows 10 Pro 19045, an i7-8750H, and CPU inference. It ran in a locally linked runtime without the dashboard. PR #19 measured the application fixtures separately. The [integrated designs](../../../../documentation/design/operations/README.md) identify how these findings affect selection and composition.

## Findings that affect implementation

| Boundary | Executed fixture | Design consequence |
|---|---|---|
| Windows discovery | A directory junction pointing to a sibling fixture exposed its sentinel through a default NIO walk. A walkFileTree visitor using GetFileAttributesW saw FILE_ATTRIBUTE_REPARSE_POINT and skipped the subtree. | On Windows, check the root and directories before descent. Return the observed entry and skip reparse directories. Record an attribute-read failure and skip descent when the type cannot be established. This is discovery behavior on a changing filesystem. |
| Shell activation | PowerShell 5.1 STA enumerated and round-tripped 310 AppsFolder entries through JSON. Default-verb dispatch produced a separately observed new Character Map process in 436 ms and Calculator process in 148 ms. A missing identity failed lookup. | Keep the opaque Shell identity. Character Map used the system-folder GUID plus the executable name. Calculator used its packaged application ID. Dispatch can succeed without yielding a PID to the caller. |
| Screen and clipboard | On both attached displays at 100%, a 32×32 logical capture returned the expected fixture color and dimensions. A separate JVM forced to 150% returned 32×32 and 48×48 variants on both. The interactive clipboard was occupied. An isolated-station round trip stopped with Windows error 5 before writing. | Use the largest capture variant and device-relative coordinates. Physical mixed DPI and the system clipboard write/read round trip remain implementation checks on an available test desktop. |
| Matching | JGraphT 1.5.3 agreed with independent enumeration on the two design fixtures and all 512 edge masks of a 3×3 graph with fixed positive weights. The 514 checks took 114 ms in one run. | Keep tagged vertices and maximum total weight. Resolved graph dependencies included jheaps 0.14 and apfloat 1.14.0. Their POMs identify Apache-2.0 and MIT respectively. JGraphT offers EPL-2.0 or LGPL-2.1. |
| OCR | Rendered PDFBox pages at 144 dpi, then ran a single Tesseract pass through Tess4J 5.16.0. The English, Spanish and Catalan phrases matched exactly with 3, 4 and 4 in-bounds words. A blank multilingual page yielded zero words. A missing model failed initialization. | Keep the read-only BufferedImage handoff, UTF-8 text and TSV boxes. With native extraction caches warm, the first English PDF/OCR path took 989 ms and its repeat 86 ms. The first observed process took 12.8 s for that path. The harness did not isolate the source of the startup difference. Accuracy on three clean pages says little about scans. |
| Recorded speech | Vosk 0.3.45 loaded the three small models. The English sample yielded 15 time-located words over three utterances including the EOF result. On one FLEURS test clip per language, Spanish had 6 word edits / 29 reference words and Catalan 5 / 27. Counts use whitespace tokenization on the supplied normalized transcript. Last word end times were 12.00 s of 12.84 s and 14.94 s of 17.08 s. Catalan silence yielded no words. | Keep the integer-status binding with one JNA 5.17.0, explicit language and checked frame counts. One second of stereo 44.1 or 48 kHz PCM produced 16,001 mono frames. Validate the duration against source frames, account for the resampler tail, and reject premature source EOF. A truncated canonical fixture was detected. No decoder-internal failure was induced. |
| Multilingual retrieval | The pinned E5 graph took three int64 inputs and produced last_hidden_state. Six Java token-ID sequences matched the independent Python tokenizer. Maximum component error against Python on the same graph was 5.6e−17. Minimum cosine to the upstream float export was 0.99484. Railway queries in all three languages ranked the relevant passage ahead of the recipe. A 656-token input failed the length bound. | Keep profile-tagged masked mean pooling and L2 normalization. The unrelated chess query still scored 0.746 against the recipe. Ranked choice needs a separately evaluated abstention policy. Fresh JVMs initialized in 2.54 and 2.41 s with one and two inference threads. Preparing 100 short passages took 646 and 561 ms respectively. Scanning prepared vectors took about 0.55 ms. |
| Optional generation | CPU llama.cpp b12835 with Qwen3-0.6B-Q8_0 served all three request shapes from Java. All three positive extraction cases returned exact source substrings, though each selected the whole sentence when asked for the time alone. The absent-price fixture returned an irrelevant quotation. The Catalan summary and rewrite changed the departure verb. A one-token limit produced finish_reason=length and incomplete JSON. | One local CPU service supports the three proposed Java request shapes. The client observed the completion status, unrelated Java work completed during inference, and the owner process shut down its child. The extraction adapter can check quote membership in Java. The irrelevant quotation illustrates the separate question of whether a source span answers the request. |
| Shared process | OCR, Vosk and E5 all ran in the same linked JVM with E5 initialized before or after recognition. Both load orders exited successfully. | Ship matching native dependencies with explicit resolution. Calls succeeded with the four Vosk Windows DLLs together and their containing directory on the proof process's PATH. Clean installed bundle verification remains open. |

## Criterion choice and evidence judgment

A separate run reused the same pinned Java client, loopback CPU server, model, context and four inference threads. The criterion chooser used per-request C0/C1 labels plus NONE, validated the completed response and mapped the result back to the original candidate ID. The judgment fixture used the three verdicts in the design. Expected outcomes were specified in the fixture before execution.

| Fixture | Expected | Observed |
|---|---|---|
| Select a train departing before 09:00 from 11:00 (trip-42), 08:00 (trip-17) | trip-17 | trip-42 |
| Same choices in reverse order | trip-17 | trip-17 |
| Price criterion with no supplied price | No resolution | trip-17 |
| Two equally eligible 08:00 departures | No resolution | trip-17 |
| Arrival at 08:00 supports arrival before 09:00 | SUPPORTED | SUPPORTED |
| Service expressly unavailable on Sunday, claim says it runs on Sunday | CONTRADICTED | SUPPORTED |
| Ticket price absent from the evidence | UNDETERMINED | SUPPORTED |
| Platform confirmation pending, claim says it has been confirmed | CONTRADICTED | SUPPORTED |

All eight nonempty model requests returned a complete, allowed label. One choice and one judgment agreed with the expected decision. Empty candidates returned no selection and duplicate IDs raised an input error in Java before inference. The ordinary time comparison selects trip-17 regardless of order. The earlier E5 proof measured retrieval similarity and the earlier Qwen proof checked exact source membership. Neither operation evaluates the meaning of the negation in the Sunday example. These small fixtures establish that the bounded request shapes run locally and expose concrete semantic failures. They do not estimate general accuracy. Run `linked/bin/java -cp ".;lib/*" GeneratorProof selection` in the prepared proof directory to repeat them.

## Resource observations

Fresh linked JVM for each row. A PowerShell sampler polled every 125 ms. Working set is the largest reported peak working set, private bytes the largest sampled value. Values are rounded MiB. Process lifetime includes startup and teardown. Native and Java memory are included where they share a process. These figures came from fixture runs on one host.

| Work | Wall seconds | JVM working set | JVM private | Separate server working set / private |
|---|---:|---:|---:|---:|
| OCR including repeats, blank and missing language | 2.10 | 154 | 516 | — |
| Speech, three languages, silence and audio checks | 6.56 | 241 | 1,039 | — |
| E5, one inference thread | 4.05 | 708 | 961 | — |
| E5, two inference threads | 3.77 | 704 | 1,077 | — |
| Generator, eleven HTTP requests | 22.94 | 134 | 500 | 1,237 / 706 |

The generator became ready in 940 ms in the measured run. Complete responses took 1.21–2.52 s. Java/native shutdown after exceptions, hard request deadlines, actual model contention with the dashboard and a clean redistributable installer remain implementation verification. The recognition clips and generator prompts are fixtures, not a language-quality benchmark.

## Reproducing the measurements

Use the included proof sources in an empty work directory on Windows with Java 25 and Maven. Resolve the libraries in `pom.xml` with `mvn dependency:copy-dependencies -DoutputDirectory=lib`. Compile the fixtures with `javac -encoding UTF-8 -cp "lib/*" *.java`. Build the linked runtime with `jlink --add-modules java.se,jdk.unsupported,jdk.crypto.ec,jdk.charsets,jdk.zipfs,jdk.compiler,jdk.localedata --output linked`. The proof root contains these named assets:

- `eng.traineddata`, `spa.traineddata` and `cat.traineddata` from tessdata_fast tag 4.1.0. Extract the three Vosk model directories at the root and extract the Vosk JAR's win32-x86-64 directory under native-speech. Use vosk-api tag v0.3.45's python/example/test.wav. The FLEURS test clips are ca_es/10018077008877674978.wav and es_419/1001146817223348054.wav. Decode each to 16 kHz mono PCM16 WAVE named ca_es-canonical.wav and es_419-canonical.wav. [Tesseract weights](https://github.com/tesseract-ocr/tessdata_fast/tree/4.1.0) · [Vosk models](https://alphacephei.com/vosk/models) · [FLEURS](https://huggingface.co/datasets/google/fleurs)
- `e5.onnx` is onnx/model_quantized.onnx from Xenova/multilingual-e5-small revision 761b726dd34fb83930e26aab4e9ac3899aa1fa78, with tokenizer.json from that revision. For the independent reference use Python 3.12, onnxruntime 1.22.0, tokenizers 0.21.4 and the official ONNX float export named e5-reference.onnx. [Quantized conversion](https://huggingface.co/Xenova/multilingual-e5-small/tree/761b726dd34fb83930e26aab4e9ac3899aa1fa78) · [Upstream model](https://huggingface.co/intfloat/multilingual-e5-small)
- `qwen.gguf` is Qwen3-0.6B-Q8_0.gguf at revision 23749fe. Extract the official b12835 Windows x64 CPU archive under llama. The test uses a loopback-only owned child and a disposable per-run key. Keep its diagnostic log local. [Qwen weights](https://huggingface.co/Qwen/Qwen3-0.6B-GGUF/tree/23749fe) · [llama.cpp release](https://github.com/ggml-org/llama.cpp/releases/tag/b12835)

From the repository checkout, run `python check_contracts.py` in this report's directory. The initial run compiled 119 public declarations. The choice and judgment revision compiled 122 against the PR #19 callable API and executed typed snapshot, raster-to-evidence, duplicate-label and absent-choice fixtures. The adapter implementations for those composition checks are test doubles.

Run `measure.ps1 -Root <proof-directory>`, then `python reference.py` in that directory. The other JVM fixtures use the same classpath and native access switch. For the traversal and matching fixtures, create junction-walk/link as a junction to a separate junction-target directory containing sentinel.txt. Run PlatformProof and BoundaryProof. For CombinedProof, add native-speech/win32-x86-64 to the process PATH and run once with encoder-first and once with speech-first. The Shell activation fixtures use Character Map and Calculator in the current interactive session. Run ShellProof.ps1 with Windows PowerShell 5.1 STA. Compare the public artifact hashes in [SHA256.txt](SHA256.txt) before interpreting results.

Machine-level library loading, codecs and inference were exercised. Distributor notices, clean-host installation, population-level accuracy, post-release memory behavior and full application IPC remain separate from these results.
