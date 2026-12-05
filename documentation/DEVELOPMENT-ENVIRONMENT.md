# Technical development environment

escorIA uses an ordinary Java toolchain, source-controlled engineering documentation, platform-specific execution environments and reproducible evidence. The [development methodology](DEVELOPMENT-METHODOLOGY.md) explains how engineering work is organized; [AI-assisted collaboration](AI-COLLABORATION.md) describes the external collaboration environment. This document describes the tools and technical working conditions used to construct and verify the software.

## Reference development and verification platform

The following environment is the one actually recorded by the [28 November resource proof](https://github.com/DidacLL/escorIA/blob/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/worker/technical-feasibility/resources/REPORT.md) and [1 December installed witness](https://github.com/DidacLL/escorIA/blob/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/worker/stage1-recovery-sdd/installed-feasibility/REPORT.md).

| Resource | Observed environment |
|---|---|
| Development/reference computer | MSI P65 Creator 8RD, Intel Core i7-8750H (6 cores, 12 logical processors), 24 GiB installed RAM |
| Operating system | Windows 10 Pro 22H2 x64, build 19045.7846; actual interactive user session |
| Java | Temurin OpenJDK HotSpot 25.0.5.1+2 x64 |
| UI | OpenJFX 25.0.5.1 Windows SDK and JMODs, runtime 25.0.5.1+1 |
| Build | Apache Maven 3.9.11, Java compiler and JAR tooling |
| Windows installer | WiX 3.14.1 portable binaries, jlink and jpackage |
| Shell | PowerShell 7 (7.6.9 in the resource proof), Windows PowerShell for applicable OS facilities |
| Graphics in reference desktop proof | GTX 1050 Ti, JavaFX Direct3D pipeline, 100% scaling |
| Computation assets | Local OCR traineddata, Vosk small speech models, E5 model/tokenizer, optional CPU Qwen/llama.cpp fixtures |

The reference host is not a minimum hardware specification. The design includes commodity CPU-only machines and does not require an LLM. A real Windows desktop is required for verification of OS effects, screen acquisition, clipboard, visual layout and installed launch behavior. Headless Linux/WSL and repository-only chat can support other engineering questions but do not substitute for those checks.

## Source and build organization

The accepted design selects four ordinary Maven modules: callable-api, local-protocol, core, dashboard. The [structural model](design/STRUCTURAL-MODEL.md#module-and-package-structure) shows dependency directions and public package organization. Java 25 is the language/runtime and the installed Java compiler compiles owner Routine bodies against the same callable API as the core. JavaFX is the desktop frontend. UTF-8 newline-delimited local TCP messages use Jackson; Operations within a Routine call Java objects directly.

The production Maven graph and build entry point are the responsibility of [Plan A](https://github.com/DidacLL/escorIA/pull/85), and package assembly is the responsibility of [Plan F](https://github.com/DidacLL/escorIA/pull/90). At the accepted design baseline these are pending implementation; the historical witness Maven POM is not the production POM. Use actual module builds and dependency trees from the implementation once published. The [selected dependency versions](design/operations/README.md#dependencies-and-packaging) are the integration basis, not an assertion that all optional assets are installed.

| Functionality | Selected integration basis |
|---|---|
| JSON messages and records | Jackson 2.19.4, matching core/annotations, JDK8 and Java Time modules |
| Native document text/raster and line edits | PDFBox 3.0.8, POI OOXML 5.5.1, java-diff-utils 4.12 |
| Matching | JGraphT 1.5.3, resolved jheaps/apfloat |
| Native Windows / recognition | JNA 5.17.0, Tess4J 5.16.0, staged Windows Vosk 0.3.45 native payload |
| Optional encoder | ONNX Runtime 1.22.0, DJL tokenizers 0.34.0, compatible local E5 assets |
| Optional generator | Local CPU llama-server (proof b12835), Qwen3-0.6B-Q8_0.gguf; local HTTP |

The [owning dependency specification](design/operations/README.md#dependencies-and-packaging) records the selected graph, exclusions, staged DLLs, local assets, notices and tested loading paths. These are the result of concrete integration findings, not additional environment-wide rules. The production Maven dependency tree and installed native loading are verified against actual assembled outputs.

## Development access and execution tools

The project uses Git and GitHub for versioned sources, branches, issues, PRs and actual integration evidence. GitHub-connected chat supports reading the relevant revision, technical design, documentation, reviewing diffs and publishing coherent authorized changes; a connector's access is not equivalent to an interactive shell. Local coding sessions, such as Codex in the documented Windows work, can use the compiler, local filesystem, target OS and application tools where provided. escorIAdev supplies short repository-grounded skill entry points for the project responsibilities. These are development tools, not dependencies of the installed personal assistant.

The actual capability distinctions are documented in [AI-assisted collaboration](AI-COLLABORATION.md#capability-aware-execution-and-continuity). The engineer chooses suitable environments for investigations and tests. A published report and executable fixture establish what was exercised; a chat handoff alone does not establish a local test result.

## Git and reproducible working copies

Git preserves source and identifiable revisions; GitHub preserves integration requests, issue evidence and shared state. The accepted sources describe product behavior and contracts, and verification reports identify actual executed checks. A clean checkout at the assigned revision is the basis for a build or review. Independent concurrent edits use separate working copies where practical, and related changes are committed coherently. Use actual committed revisions to reproduce evidence instead of assuming a current branch name still identifies an old experiment. The [development methodology](DEVELOPMENT-METHODOLOGY.md#implementation-and-integration-method) describes the delivery decomposition and the [collaboration documentation](AI-COLLABORATION.md) explains coordination.

## Technical feasibility evidence and reproduction

### Isolated Java and desktop mechanisms

[PR #19's integrated assessment](https://github.com/DidacLL/escorIA/pull/19#issuecomment-7241719962) summarizes the original proofs. The following reports identify the executed fixtures and their reproduction commands:

- [Typed callable model](https://github.com/DidacLL/escorIA/blob/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/worker/technical-feasibility/callable-java/REPORT.md): Java declaration and composition behavior.
- [Core IPC](https://github.com/DidacLL/escorIA/blob/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/worker/technical-feasibility/core-ipc/REPORT.md): separate processes, correlated messages, concurrent work and reattachment.
- [JavaFX desktop](https://github.com/DidacLL/escorIA/blob/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/worker/technical-feasibility/javafx-windows/REPORT.md): real interactive display and controls.
- [Resource measurements](https://github.com/DidacLL/escorIA/blob/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/worker/technical-feasibility/resources/REPORT.md): two trials, process memory/CPU boundaries, compiler workload and detached wait.
- [Dashboard mechanism checks](https://github.com/DidacLL/escorIA/blob/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/orchestrator/dashboard-design/proofs/README.md): editor/input preservation and JavaFX mechanisms.
- [Domain proof](https://github.com/DidacLL/escorIA/blob/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/worker/operation-design/windows-proof/REPORT.md): actual target-platform fixtures for selected Operation techniques.

The resource report covers two trials on one reference host, using the isolated IPC core, a JavaFX JVM with dashboard and companion fixtures, and a separate compiler JVM. Memory ranges below are the reported trial medians except the compiler peak; CPU percentages are whole-phase averages.

| Fixture and phase | Working set (MiB) | Private bytes (MiB) | CPU |
|---|---:|---:|---:|
| Core alone, idle | 45.5–45.6 | 481.7–482.7 | 0.00% |
| JavaFX dashboard and companion, idle | 158.4–159.1 | 577.0–577.1 | 4.03–6.85% |
| Core + JavaFX, idle | 204.0–204.9 | 1058.7–1059.9 | 4.19–6.85% |
| Core, detached owner-question wait | 48.3–48.5 | 483.2–483.4 | 0.00% |
| Compiler JVM, before compilation | 40.8–40.9 | 477.2–477.4 | 0.00–0.31% |
| Compiler JVM, compile/load (memory peak) | 99.6–114.7 | 494.4–509.9 | 206.76–236.67% |
| Compiler JVM, ten seconds after compilation | 93.2–93.7 | 487.4–488.1 | 0.00–0.47% |

CPU utilization uses one fully occupied logical processor as 100%; the combined working-set sum may double-count shared pages. Private bytes include allocated pages outside the working set, and JVM heap/non-heap counters do not cover all native memory. The compiler fixture's three compile/load attempts (two successful calls and one rejected compilation) took 1.23–1.61 CPU-seconds and 518–626 ms internally. Its memory remained above the pre-compile reading throughout the ten-second post-work sample. The detached wait showed no additional core CPU ticks during the eight-second sample. The JavaFX process consumed measurable CPU while idle. These are observations of the fixtures under the tested JVM defaults, not measurements of the completed product. The report retains the exact workload, sampling boundaries and raw evidence; the older fixture's source is not the current implementation design.

### Installed Windows witness

[Installed witness report](https://github.com/DidacLL/escorIA/blob/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/worker/stage1-recovery-sdd/installed-feasibility/REPORT.md) exercised the selected mechanisms in an installed per-user MSI. From that historical directory, with its documented fixture assets and tool installations, the recorded invocation was:

~~~powershell
pwsh -NoProfile -File .\run.ps1 -Jdk 'C:\tools\jdk-25' -JavaFxJmods 'C:\tools\javafx-jmods-25.0.5.1' -Maven 'C:\tools\maven\bin\mvn.cmd' -Wix 'C:\tools\wix314' -OperationAssets 'C:\fixtures\escoria-pr38'
~~~

The paths are example locations from the report, not required installation directories. The asset directory contains the original eng.traineddata, test.wav, vosk-model-small-en-us-0.15.zip, e5.onnx and tokenizer.json from the earlier proof; verify the report's referenced hashes. The fixture script resolves dependencies, builds classpath JARs, links runtime, packages the two launchers and installs/uninstalls the witness. It reduces PATH to Windows system directories, clears developer Java and DJL overrides and tests native load orders with fresh extraction locations and absent DJL cache. The installed files remained unchanged and uninstall preserved separate writable data.

The observed successful MSI was 281,004,730 bytes. The two installed processes used the linked runtime, a competing core exited after failing the lock, the detached Routine completed before reattachment, and valid/invalid/corrected saved bodies behaved as intended. A real nested raster was inspected with unchanged dimensions and known pixel. OCR, Vosk and E5 completed in both tested native-load orders. Native calls were sequential within each process, so these checks establish compatibility for the exercised binaries and inputs, not concurrent model execution or acceptable contention. The test host still had existing system runtimes; clean-host prerequisites, representative concurrent resource use and final package behavior remain production verification.

The application design uses jlink with Java 25 and matching JavaFX JMODs, including compiler capability, then jpackage with sibling core launcher and per-user MSI. The tested single install directory under LocalAppData avoids the extra parent-directory ICE64 problem. Owner application data is separate under LocalAppData/escorIA. Do not assume the witness directory, temporary logs or executable names are production interfaces. The final [application packaging specification](design/APPLICATION-TECHNICAL.md#installation-and-verification) and [dependency specification](design/operations/README.md#dependencies-and-packaging) govern assembly.

## Verification by environment

| Work | Required evidence |
|---|---|
| Public callable and protocol definitions | Java 25 compilation, representative typed compositions and actual message framing/correlation |
| Algorithm and contract behavior | Concrete domain fixtures, known expected results, bounds, failure/absence cases and independent oracles where appropriate |
| Computer and native integration | Actual Windows OS behavior and native libraries/assets on the target environment |
| Desktop presentation | Interactive JavaFX checks of actual input, outcome and observed values, including non-text values |
| Complete delivery | Installed core/dashboard, detached work, saved Routine compilation, concurrent owner replies, retained information, real effects and resource measurements |
| Experimental comparison | Defined inputs, techniques, versions, settings, hardware, outcome quality and measurement scope |

The [readiness document](design/READINESS.md) and per-domain specifications contain concrete checks. Document exact execution conditions and limitations, including checks that could not be performed. Production build instructions and test commands should be verified at the relevant implementation revision, rather than copied from isolated proofs.

## Academic documentation toolchain

The Catalan TeX sources are independent of the application build. They use the public [P3CTeX](https://github.com/DidacLL/P3CTeX) class and shared TFG preamble. The repository's [PowerShell build script](tex/build.ps1) runs pdfLaTeX, BibTeX where required and subsequent passes; the [LaTeX workflow](../workflows/LATEX-EXPERT.md) prescribes targeted builds and inspection of changed pages. GitHub Actions selects affected TeX entry points and checks them in a TeX Live container with P3CTeX, uploading generated PDFs. See [CI definition](../.github/workflows/latex.yml). The local package and the CI TeX dependency graph can differ; a compile pass does not establish layout or technical correctness.

Application CI and final build automation are separate concerns and must reflect real production targets. Successful academic CI is not evidence that the application builds or runs. The academic Plan maintains its sources and presentation independently of the software delivery.
