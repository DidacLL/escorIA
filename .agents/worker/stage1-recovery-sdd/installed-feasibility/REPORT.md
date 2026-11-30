# Installed Windows feasibility witness

Issue [#81](https://github.com/DidacLL/escorIA/issues/81) · Plan [#71](https://github.com/DidacLL/escorIA/pull/71). The accepted design basis was [#70 at dc19f7a](https://github.com/DidacLL/escorIA/commit/dc19f7a0108084bff9f9aa9a4185edfc76ea83bd). The witness uses the selected build and installation mechanisms with fixture callables. Full application verification is specified in [READINESS](../../../../documentation/design/READINESS.md#installed-windows-acceptance).

## Environment and inputs

- Executed 1 December 2026 on Windows 10 Pro x64, build 19045.7846, in an interactive user session on an i7-8750H CPU. Temurin OpenJDK 25.0.5.1+2 x64, OpenJFX 25.0.5.1 x64 JMODs (runtime 25.0.5.1+1), Apache Maven 3.9.11, WiX 3.14.1 portable binaries and PowerShell 7.
- [Witness Maven graph](pom.xml). One Jackson 2.19.4 graph with JDK8 and Java Time modules, PDFBox 3.0.8, POI 5.5.1, java-diff-utils 4.12, JGraphT 1.5.3, JNA 5.17.0, Tess4J 5.16.0, Vosk 0.3.45 native payload, ONNX Runtime 1.22.0 and DJL Tokenizers 0.34.0. OCR, speech and E5 run the prior [Windows proof sources](../../operation-design/windows-proof/REPORT.md) using the existing English PDF/OCR and recorded-speech fixtures plus the pinned E5 graph and tokenizer.
- Before execution, the script reduces PATH to Windows system directories and clears developer Java and DJL overrides. The jpackage launcher adds its own app directory. Each native order uses a new empty TEMP/TMP directory and an absent DJL cache. Local fixture assets are SHA-256 checked against the earlier [manifest](../../operation-design/windows-proof/SHA256.txt). The run used DJL offline mode and local model files. Windows networking was available.

## Reproduce

From this directory in a separate PowerShell 7 process, run:

~~~powershell
pwsh -NoProfile -File .\run.ps1 -Jdk 'C:\tools\jdk-25' -JavaFxJmods 'C:\tools\javafx-jmods-25.0.5.1' -Maven 'C:\tools\maven\bin\mvn.cmd' -Wix 'C:\tools\wix314' -OperationAssets 'C:\fixtures\escoria-pr38'
~~~

The asset directory needs the original files named eng.traineddata, test.wav, vosk-model-small-en-us-0.15.zip, e5.onnx and tokenizer.json from the earlier proof. The two native payloads are staged from the resolved Maven artifacts. The script runs Maven dependency resolution, javac and jar for the four classpath fixture JARs, jlink with the SDD module list, and jpackage for an app image and then a per-user MSI. It uses msiexec to install and uninstall the unique witness package. Its independent build and data directories are printed at startup and retained with logs for inspection. Use the optional AppImageOnly switch to diagnose the same launchers before packaging an MSI.

Tool archives used were [OpenJFX 25.0.5.1 Windows JMODs](https://gluonhq.com/products/javafx/) (SHA-256 760434BC6DE50BD465D05BF9B06F96498F9CE030BA5699911E6447753010CFF0) and [WiX 3.14.1 portable binaries](https://github.com/wixtoolset/wix3/releases/tag/wix3141rtm) (SHA-256 6AC824E1642D6F7277D0ED7EA09411A508F6116BA6FAE0AA5F2C7DAA2FF43D31).

## Observations

| Exercise | Result |
|---|---|
| Package and user data | The 281,004,730-byte per-user MSI installed and uninstalled with status 0. Both EXEs ran from the installed directory, and both JVMs reported the linked runtime there. File hashes of the installed image agreed before and after the exercises. The image was removed by uninstall and the separate LocalAppData directory retained the saved body, generated classes, JSONL log and raster. |
| JavaFX and loopback IPC | A JavaFX stage opened on each dashboard run. An unusable descriptor led to startup through the sibling core launcher. A competing core launcher exited after the file lock check. The dashboard exited before the fixture released the waiting Routine. The Routine completed before reattachment and the next dashboard opened its result on the same core PID. |
| Installed compiler and inspection | The generated class compiled against the installed witness API and Jackson by using the launcher's actual classpath. The installed child class shared the core's Routine superclass. Direct invocation converted a JSON record to its Java Path and String. Observed root/nested call IDs, the actual Path, nested bytes aGk=, returned String and elapsed time matched. Explicit image acquisition built a Java record containing the raster. A 3×2 PNG of the actual raster was read by JavaFX at its original dimensions and a known pixel matched. A non-string image path was rejected before execution. |
| Startup edits and persistence | A deliberately invalid body remained saved, produced a compiler diagnostic and was unavailable on the next core start. The earlier log remained readable. A corrected edit loaded on the following start and returned the changed value. |
| Native load orders | Both fresh installed core processes completed, one with E5 before OCR and speech, and one with OCR and speech before E5. OCR returned Invoice number 123 exactly with three in-bounds words. Vosk emitted 15 timed words, including the final utterance, ending at 7.98 s of an 8.31 s recording. E5 returned a 384-component vector and scored railway text 0.8883 versus recipe text 0.8223. |
| Resolved graph | The installed witness used one JNA 5.17.0 and one PDFBox 3.0.8 graph. Tess4J's PDF tools and extra image codec dependencies were excluded. The OCR fixture still rendered its PDF page and recognized the actual raster. |

## Consequences for the SDD

- The original per-user MSI path used an extra Programs parent. On JDK 25.0.5.1+2 and WiX 3.14.1 this failed ICE64, which identified the missing RemoveFile entry for that parent. One directory directly under LocalAppData passed with validation enabled and still kept data separate. WiX also emitted an ICE61 downgrade warning on the successful build. Installer upgrade/downgrade policy remains implementation verification.
- Vosk used the absolute path to the shipped libvosk.dll with the DLL-load-directory and System32 search flags. The earlier image exposed Vosk's JAR on the classpath and Tess4J copied its duplicate Windows resources into the OCR extraction directory. The final run staged just the four Vosk DLLs and neither OCR extraction folder contained a copy of libvosk.dll. The JNA binding continues to use the exact Maven native payload. [Windows loader flags](https://learn.microsoft.com/en-us/windows/win32/api/libloaderapi/nf-libloaderapi-loadlibraryexw)
- DJL 0.34.0's directory override failed on this CPU build with a null CUDA architecture. The absolute tokenizers.dll file override succeeded with the matching companion DLLs, no pre-seeded cache and offline mode. Keep the two native payloads in distinct directories. Matching basenames among compiler runtime DLLs are a reason to repeat both installed orders when changing these artifacts. [Pinned DJL loader source](https://github.com/deepjavalibrary/djl/blob/v0.34.0/extensions/tokenizers/src/main/java/ai/djl/huggingface/tokenizers/jni/LibUtils.java)

## Limits

This was a previously used Windows account with existing system runtimes and an installed developer JDK outside the launch environment. A clean Windows host, redistribution notices, signing and upgrade paths still need verification. The native calls ran sequentially in each process. The fixture establishes load-order compatibility for the exercised binaries and inputs. Representative model contention, installed application resources, broad model quality, mixed-DPI capture and clipboard behavior remain implementation checks. The witness used a JavaFX stage and scripted fixture requests. Native fixture dependencies emitted missing SLF4J and Log4j provider warnings and the checks completed. Production messages, full owner-interaction flows, settings, dashboard journeys, and the complete repertoire remain implementation acceptance checks. Earlier loopback and owner-wait feasibility stays in [PR #19](https://github.com/DidacLL/escorIA/pull/19#issuecomment-7241719962).
