# Packaged Routine compilation proof — Windows

Issue #25; Plan #19. Result: **passed for this app-image experiment** on Windows, subject to the limits below. This is not an escorIA application or installation test.

## Environment and reproduction

- Windows 10 x64, build 19045 (PowerShell); Eclipse Temurin OpenJDK 25.0.5.1+2 LTS, Windows x64, downloaded as a temporary JDK from Adoptium. No external Java library, build system or installer tool was used.
- From this folder, run `powershell -ExecutionPolicy Bypass -File .\run.ps1 -Jdk 'C:\path\to\jdk-25'`. The script creates a unique directory under `%TEMP%` and prints its path; artifacts are retained for inspection. It needs a Windows JDK 25 containing `javac`, `jar`, `jlink`, and `jpackage`.
- The script compiles and jars the small host and shared API; jlink includes `java.base,java.compiler,jdk.compiler,jdk.zipfs`; jpackage creates a Windows `app-image` with that runtime and a console launcher. The compiler receives the packaged host JAR as its classpath. It compiles generated Java around a separately saved body to an owner-writable temporary directory. A child `URLClassLoader` delegates to the host class loader for shared types.
- The launcher runs with `PATH` limited to Windows system directories and `JAVA_HOME`, `JAVA_TOOL_OPTIONS`, `JDK_JAVA_OPTIONS`, and `CLASSPATH` unset. It reports `java.home` inside the generated app image and `java.class.path` as that image's `app\proof.jar`. This tests in-process compilation without using a developer JDK from the environment; it is not a clean-machine test.

## Observed result

Executed on 2026-11-28 with the above JDK. The generated `RoutineProof.exe` exited 0 and printed `ALL CHECKS PASSED`. The runtime reported `jdk.compiler=true`. A body was saved and reopened verbatim; the generated Routine compiled, shared its parent-loaded `Routine` type, and made a normal typed Java call through `Lookup`/`Call` to return `HELLO!`.

An edit calling nonexistent `String.missingMethod()` produced an `ERROR` diagnostic (generated source line 6, `cannot find symbol`); the invalid body remained readable, no invalid class was activated, and the earlier callable still returned `HELLO!`. A valid edit was compiled and activated using a new child loader; it returned `HELLO?`, with a distinct generated class identity. The test deliberately uses the same generated class name for both successful versions.

A second run used the installed JDK at `C:\Program Files\Eclipse Adoptium\jdk-25.0.5.10002-hotspot` (the same Temurin 25.0.5.1+2 build). It also exited 0 with `ALL CHECKS PASSED`; its packaged launcher reported its own image runtime and host JAR, and produced the expected invalid-edit diagnostic.

## Supplementary WSL 2 evaluation

On 2026-11-28, Ubuntu 26.04 LTS x86_64 under WSL 2 (kernel 6.18.58.1-microsoft-standard-WSL2) ran the same Java proof using a temporary Adoptium Temurin Linux JDK 25.0.5.1+2. Reproduce from this directory with `sh run-linux.sh /absolute/path/to/linux-jdk-25`. The script retains a unique build directory in `${TMPDIR:-/tmp}` and prints its path. It uses Linux `javac`, `jar`, `jlink` and `jpackage --type app-image`, with the same runtime modules as the Windows script; the packaged launcher runs with Java environment variables unset and PATH limited to `/usr/bin:/bin`.

The launcher exited 0 with `ALL CHECKS PASSED`; `java.home` pointed inside the generated Linux app image, its classpath pointed to the packaged host JAR, and `jdk.compiler=true`. The valid body and shared typed call, expected invalid-edit diagnostic and retained body, previous callable, and fresh-loader activation all passed. Java was absent from the WSL PATH before the temporary JDK was supplied.

This is an app-image run in WSL, not a native Linux installation, clean-machine, package-manager, GUI, or cross-platform installer test. The existing proof limitations still apply; this does not change the Windows result or establish Linux application support.

## Implications and limits

The selected compiler/class-loader approach is feasible for this narrow classpath-based Windows app image, with compiler capability and JAR-reading support included in the image. Explicitly supplying the host JAR classpath and delegating to the host loader permits compiler and loaded class to use the same API. This does not determine the eventual application module layout, dependency policy or generated-source diagnostic-to-editor line mapping. The example maps no diagnostics back to body lines and uses simplified representative contracts; it does not test family validation, generic metadata, nested observation, lifecycle/unloading, concurrent compilation, hostile code, or application UI.

The previous callable remains active after an invalid edit as an experiment; retention is optional in the accepted design. The proof uses `jpackage --type app-image`, not an MSI/EXE installer, and does not test installation, upgrades, signing, other OSes, JavaFX, external dependencies, or a clean Windows account. Compiler output and saved source are local writable files; generated files are not production persistence. This establishes no full installed-application result: repeat the relevant workflow in the packaged Stage 1 application, including its actual API/dependency layout and owner-facing status and diagnostics.
